package com.ljq.nursing.modules.nursetask.infra

import com.ljq.nursing.common.audit.AuditTimes
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository.TaskRow
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

data class CareItemTaskCounts(val done: Int, val pending: Int)

/**
 * 护理任务读路径：单表 lmn_nurse_task 查询、过滤拼接与行映射。
 * 写路径见 [NurseTaskWriter]，状态操作见 [NurseTaskStatusOps]；
 * 对外仍由 [NurseTaskJdbcRepository] 门面统一暴露。
 */
@Repository
class NurseTaskReader(
	private val jdbc: JdbcTemplate,
) {
	companion object {
		/**
		 * 列表排序：物化列 list_open（开放置顶）+ 加急/ST 优先 + list_rank_time（倒序）。
		 * 加急口径与 [com.ljq.nursing.modules.nursetask.application.PriorityCodes.isUrgent] 一致，
		 * 使 LIMIT 截断与展示排序同口径（截断前加急任务不被丢掉）。
		 * 列必须带表别名 t.：病区列表 JOIN 后裸列名会 ambiguous。
		 */
		private const val TASK_LIST_ORDER_SQL =
			" ORDER BY t.list_open DESC, CASE WHEN UPPER(IFNULL(JSON_UNQUOTE(JSON_EXTRACT(t.payload, '$.priorityCode')), '')) IN ('ST','STAT','IMMEDIATE','URGENT','立即') THEN 1 ELSE 0 END DESC, t.list_rank_time DESC"

		/** UNION 外包层排序（列无表别名）。 */
		private const val TASK_LIST_ORDER_OUTER_SQL =
			" ORDER BY list_open DESC, CASE WHEN UPPER(IFNULL(JSON_UNQUOTE(JSON_EXTRACT(payload, '$.priorityCode')), '')) IN ('ST','STAT','IMMEDIATE','URGENT','立即') THEN 1 ELSE 0 END DESC, list_rank_time DESC"
	}

	private val selectCols = """
		id, care_item_id, task_type, title, content, usage_text, freq, status,
		list_open, list_rank_time,
		patient_id, visit_id, cure_no, ward_code,
		plan_time, due_time, assignee_emp_no, assignee_name, executor_emp_no, executor_name,
		source_type, source_ref_id,
		source_event, source_record_id, source_sub_code, sheet_code, payload,
		complete_time, complete_by, complete_name,
		create_time, create_by, create_name, update_time, update_by, update_name
	""".trimIndent()

	/**
	 * 按病人查任务。
	 * [viewerEmpNo] 非空时：有指派仅本人可见，无指派该病人页仍可见。
	 */
	fun findByCureNo(
		cureNo: String,
		status: Int? = null,
		sourceType: String? = null,
		taskType: String? = null,
		viewerEmpNo: String? = null,
		limit: Int? = null,
	): List<TaskRow> {
		val sql = StringBuilder(
			"""
			SELECT $selectCols
			FROM lmn_nurse_task t WHERE t.cure_no = ?
			""".trimIndent(),
		)
		val args = mutableListOf<Any>(cureNo.trim())
		appendTaskFilters(sql, args, status, cureKey = null, sourceType, taskType, alias = "t")
		val viewer = viewerEmpNo?.trim()?.takeIf { it.isNotEmpty() }
		if (viewer != null) {
			sql.append(
				"""
				 AND (
					NULLIF(TRIM(t.assignee_emp_no), '') IS NULL
					OR UPPER(t.assignee_emp_no) = UPPER(?)
				)
				""".trimIndent(),
			)
			args.add(viewer)
		}
		sql.append(TASK_LIST_ORDER_SQL)
		appendLimit(sql, args, limit)
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	/**
	 * 按病区查任务：
	 * 1) 有就诊号：经 lmn_visit 关联病区；
	 * 2) 无就诊号：用任务 ward_code 锚病区（检查整改等）。
	 * wardKeys 同时匹配 ward_code / 科室 code / his_code。keys 为空返回空。
	 */
	fun findByWardKeys(
		wardKeys: Collection<String>,
		status: Int? = null,
		cureNo: String? = null,
		sourceType: String? = null,
		taskType: String? = null,
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int? = null,
	): List<TaskRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val wardCodes = resolveWardCodes(keys)
		if (wardCodes.isEmpty()) return emptyList()

		val keyPh = wardCodes.joinToString(",") { "?" }
		val cureKey = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val args = mutableListOf<Any>()

		val patientSql = StringBuilder(patientTaskSelect(keyPh))
		args.addAll(wardCodes)
		appendTaskFilters(patientSql, args, status, cureKey, sourceType, taskType, alias = "t")
		appendWardViewerFilter(patientSql, args, viewerEmpNo, myPatients)

		// 筛了具体病人时，不再混入无就诊号的病区级任务
		val sql = if (cureKey != null) {
			patientSql
		} else {
			val wardSql = StringBuilder(
				"""
				SELECT
					t.id, t.care_item_id, t.task_type, t.title, t.content, t.usage_text, t.freq, t.status,
					t.list_open, t.list_rank_time,
					t.patient_id, t.visit_id, t.cure_no, t.ward_code,
					NULL AS bed_no, NULL AS patient_name,
					t.plan_time, t.due_time, t.assignee_emp_no, t.assignee_name,
					t.executor_emp_no, t.executor_name,
					t.source_type, t.source_ref_id,
					t.source_event, t.source_record_id, t.source_sub_code, t.sheet_code, t.payload,
					t.complete_time, t.complete_by, t.complete_name,
					t.create_time, t.create_by, t.create_name, t.update_time, t.update_by, t.update_name
				FROM lmn_nurse_task t
				WHERE NULLIF(TRIM(t.cure_no), '') IS NULL
					AND NULLIF(TRIM(t.ward_code), '') IS NOT NULL
					AND t.ward_code IN ($keyPh)
				""".trimIndent(),
			)
			args.addAll(wardCodes)
			appendTaskFilters(wardSql, args, status, cureKey = null, sourceType, taskType, alias = "t")
			val viewer = viewerEmpNo?.trim()?.takeIf { it.isNotEmpty() }
			if (viewer != null) {
				if (myPatients) {
					wardSql.append(" AND UPPER(IFNULL(t.assignee_emp_no,'')) = UPPER(?)")
					args.add(viewer)
				} else {
					wardSql.append(
						"""
						 AND (
							NULLIF(TRIM(t.assignee_emp_no), '') IS NULL
							OR UPPER(t.assignee_emp_no) = UPPER(?)
						)
						""".trimIndent(),
					)
					args.add(viewer)
				}
			}
			// 单查询 UNION ALL + 外层统一排序 LIMIT，避免两段各 LIMIT 再内存截断失真
			StringBuilder("SELECT * FROM (").append(patientSql).append(" UNION ALL ").append(wardSql).append(") x")
		}

		sql.append(if (cureKey != null) TASK_LIST_ORDER_SQL else TASK_LIST_ORDER_OUTER_SQL)
		appendLimit(sql, args, limit)
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs, withPatient = true) }, *args.toTypedArray())
	}

	/**
	 * 时间轴：病区已生成的病人任务；`cureNos` 为空即整个病区。
	 * 不设未来上限，凡 [historyFloor]（当天 00:00）之后的计划时间全部返回，
	 * 保证「无需执行」等远期任务不会因固定 24 小时窗口被丢掉；
	 * 早于当天只保留未完成/无需执行任务（逾期不丢），终态不追溯历史；
	 * 计划时间为空且未完成的也返回，由前端落「未排期」列。
	 */
	fun findTimelineByWardKeys(
		wardKeys: Collection<String>,
		historyFloor: Instant,
		cureNos: Collection<String> = emptyList(),
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int = 2000,
	): List<TaskRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val wardCodes = resolveWardCodes(keys)
		if (wardCodes.isEmpty()) return emptyList()
		val cureKeys = cureNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		val keyPh = wardCodes.joinToString(",") { "?" }
		val args = mutableListOf<Any>()
		val sql = StringBuilder(patientTaskSelect(keyPh))
		sql.append(
			"""
			AND (
					t.plan_time >= ?
					OR (t.plan_time < ? AND t.status IN (${NurseTaskStatus.PENDING}, ${NurseTaskStatus.NOT_REQUIRED}))
					OR (t.plan_time IS NULL AND t.status IN (${NurseTaskStatus.PENDING}, ${NurseTaskStatus.NOT_REQUIRED}))
				)
			""".trimIndent(),
		)
		args.addAll(wardCodes)
		args.add(Timestamp.from(historyFloor))
		args.add(Timestamp.from(historyFloor))
		if (cureKeys.isNotEmpty()) {
			sql.append(" AND t.cure_no IN (${cureKeys.joinToString(",") { "?" }})")
			args.addAll(cureKeys)
		}
		appendWardViewerFilter(sql, args, viewerEmpNo, myPatients)
		sql.append(" ORDER BY t.plan_time IS NULL, t.plan_time ASC, t.id")
		appendLimit(sql, args, limit)
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs, withPatient = true) }, *args.toTypedArray())
	}

	/**
	 * 病人任务公共投影 + 病区条件（时间轴与病区列表共用，避免两份 20 列投影漂移）。
	 * [keyPh] 个数须与 [resolveWardCodes] 返回集合一致。
	 */
	private fun patientTaskSelect(keyPh: String): String = """
		SELECT
			t.id, t.care_item_id, t.task_type, t.title, t.content, t.usage_text, t.freq, t.status,
			t.list_open, t.list_rank_time,
			t.patient_id, t.visit_id, t.cure_no, t.ward_code,
			v.bed_no AS bed_no, p.name AS patient_name,
			t.plan_time, t.due_time, t.assignee_emp_no, t.assignee_name,
			t.executor_emp_no, t.executor_name,
			t.source_type, t.source_ref_id,
			t.source_event, t.source_record_id, t.source_sub_code, t.sheet_code, t.payload,
			t.complete_time, t.complete_by, t.complete_name,
			t.create_time, t.create_by, t.create_name, t.update_time, t.update_by, t.update_name
		FROM lmn_nurse_task t
		INNER JOIN lmn_visit v ON v.cure_no = t.cure_no AND NULLIF(TRIM(t.cure_no), '') IS NOT NULL
		INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
		WHERE v.ward_code IN ($keyPh)
			AND v.status IN (${VisitStatuses.ON_BED_SQL_IN})
	""".trimIndent()

	/**
	 * 病区键（科室 code / his_code）解析为可落到 lmn_visit.ward_code 的集合。
	 * 原 SQL 用 LEFT JOIN 三列 OR 匹配；先解析成集合再 IN，避免 JOIN 导致索引失效，语义不变。
	 */
	private fun resolveWardCodes(keys: List<String>): List<String> {
		if (keys.isEmpty()) return emptyList()
		val ph = keys.joinToString(",") { "?" }
		val args = keys + keys
		val matched = jdbc.query(
			"""
			SELECT code, his_code FROM lmn_sys_dept
			WHERE type = 'WARD' AND enabled = 1
				AND (code IN ($ph) OR his_code IN ($ph))
			""".trimIndent(),
			{ rs, _ -> listOfNotNull(rs.getString("code"), rs.getString("his_code")) },
			*args.toTypedArray(),
		).flatten()
		return (keys + matched).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
	}

	private fun appendLimit(sql: StringBuilder, args: MutableList<Any>, limit: Int?) {
		if (limit == null || limit <= 0) return
		sql.append(" LIMIT ?")
		args.add(limit)
	}

	private fun appendTaskFilters(
		sql: StringBuilder,
		args: MutableList<Any>,
		status: Int?,
		cureKey: String?,
		sourceType: String?,
		taskType: String?,
		alias: String,
	) {
		if (status != null) {
			sql.append(" AND $alias.status = ?")
			args.add(status)
		}
		if (cureKey != null) {
			sql.append(" AND $alias.cure_no = ?")
			args.add(cureKey)
		}
		if (sourceType != null) {
			sql.append(" AND $alias.source_type = ?")
			args.add(sourceType)
		}
		if (taskType != null) {
			sql.append(" AND $alias.task_type = ?")
			args.add(taskType)
		}
	}

	/**
	 * 病区任务可见性（须带 viewer）：
	 * - 有指派 → 仅指派人
	 * - 无指派 → 默认病区全员；[myPatients]=true 时仅责护=本人
	 */
	private fun appendWardViewerFilter(
		sql: StringBuilder,
		args: MutableList<Any>,
		viewerEmpNo: String?,
		myPatients: Boolean,
	) {
		val viewer = viewerEmpNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		if (myPatients) {
			sql.append(
				"""
				 AND (
					(NULLIF(TRIM(t.assignee_emp_no), '') IS NOT NULL AND UPPER(t.assignee_emp_no) = UPPER(?))
					OR (
						NULLIF(TRIM(t.assignee_emp_no), '') IS NULL
						AND NULLIF(TRIM(v.duty_nurse_emp_no), '') IS NOT NULL
						AND UPPER(v.duty_nurse_emp_no) = UPPER(?)
					)
				)
				""".trimIndent(),
			)
			args.add(viewer)
			args.add(viewer)
			return
		}
		sql.append(
			"""
			 AND (
				NULLIF(TRIM(t.assignee_emp_no), '') IS NULL
				OR UPPER(t.assignee_emp_no) = UPPER(?)
			)
			""".trimIndent(),
		)
		args.add(viewer)
	}

	fun findById(id: String): TaskRow? {
		val sql = """
			SELECT $selectCols
			FROM lmn_nurse_task WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRow(rs) }, id).firstOrNull()
	}

	fun findBySource(sourceType: String, sourceRefId: String): TaskRow? {
		return jdbc.query(
			"""
			SELECT $selectCols
			FROM lmn_nurse_task WHERE source_type = ? AND source_ref_id = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			sourceType,
			sourceRefId.trim(),
		).firstOrNull()
	}

	fun listBySourcePrefix(sourceType: String, sourceRefPrefix: String): List<TaskRow> {
		return jdbc.query(
			"""
			SELECT $selectCols
			FROM lmn_nurse_task
			WHERE source_type = ? AND source_ref_id LIKE ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			sourceType,
			"$sourceRefPrefix%",
		)
	}

	/** 措施下未完成任务（高危加码打标用）。 */
	fun listOpenByCareItemId(careItemId: String): List<TaskRow> {
		val id = careItemId.trim()
		if (id.isEmpty()) return emptyList()
		return jdbc.query(
			"""
			SELECT $selectCols FROM lmn_nurse_task
			WHERE care_item_id = ? AND status = ${NurseTaskStatus.PENDING}
			ORDER BY plan_time, id
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			id,
		)
	}

	fun countDoneAndPendingByCareItemIds(careItemIds: Collection<String>): Map<String, CareItemTaskCounts> {
		val ids = careItemIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return emptyMap()
		val placeholders = ids.joinToString(",") { "?" }
		val out = LinkedHashMap<String, CareItemTaskCounts>()
		jdbc.query(
			"""
				SELECT care_item_id,
					COUNT(CASE WHEN status = ${NurseTaskStatus.DONE} THEN 1 END) AS done_cnt,
					COUNT(CASE WHEN status = ${NurseTaskStatus.PENDING} THEN 1 END) AS pending_cnt
				FROM lmn_nurse_task
				WHERE status IN (${NurseTaskStatus.DONE}, ${NurseTaskStatus.PENDING})
					AND care_item_id IN ($placeholders)
				GROUP BY care_item_id
			""".trimIndent(),
			{ rs, _ ->
				val id = rs.getString("care_item_id")?.trim().orEmpty()
				if (id.isNotEmpty()) {
					out[id] = CareItemTaskCounts(rs.getInt("done_cnt"), rs.getInt("pending_cnt"))
				}
			},
			*ids.toTypedArray(),
		)
		return out
	}

	fun countDoneByCareItemIds(careItemIds: Collection<String>): Map<String, Int> =
		countDoneAndPendingByCareItemIds(careItemIds).mapValues { (_, counts) -> counts.done }

	fun countExecutedByCareItemIds(careItemIds: Collection<String>): Map<String, Int> {
		val ids = careItemIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return emptyMap()
		val placeholders = ids.joinToString(",") { "?" }
		val out = LinkedHashMap<String, Int>()
		jdbc.query(
			"""
				SELECT care_item_id, COUNT(1) AS executed_cnt
				FROM lmn_nurse_task
				WHERE status IN (${NurseTaskStatus.DONE}, ${NurseTaskStatus.DONE_CANCELLED})
					AND care_item_id IN ($placeholders)
				GROUP BY care_item_id
			""".trimIndent(),
			{ rs, _ -> out[rs.getString("care_item_id")] = rs.getInt("executed_cnt") },
			*ids.toTypedArray(),
		)
		return out
	}

	fun lockByCareItemId(careItemId: String) {
		jdbc.query(
			"SELECT id FROM lmn_nurse_task WHERE care_item_id=? ORDER BY id FOR UPDATE",
			{ rs, _ -> rs.getString("id") },
			careItemId.trim(),
		)
	}

	fun findPatientValues(cureNo: String): Map<String, String> =
		findPatientValuesByCureNos(listOf(cureNo))[cureNo.trim()].orEmpty()

	/** 列表扫码期望值：一次 IN 加载多就诊，避免按 cureNo N+1。 */
	fun findPatientValuesByCureNos(cureNos: Collection<String>): Map<String, Map<String, String>> {
		val keys = cureNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyMap()
		val ph = keys.joinToString(",") { "?" }
		val sql = """
			SELECT v.bed_no, v.cure_no, v.patient_id, p.medical_record_no, v.dept_name, v.ward_name,
				v.nurse_level, v.danger_level, v.main_diag, p.name, p.sex, p.age_text
			FROM lmn_visit v
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no IN ($ph)
		""".trimIndent()
		val out = LinkedHashMap<String, Map<String, String>>()
		jdbc.query(sql, { rs, _ ->
			val cure = rs.getString("cure_no").orEmpty()
			if (cure.isNotEmpty() && cure !in out) {
				out[cure] = linkedMapOf(
					"bedNo" to rs.getString("bed_no").orEmpty(),
					"cureNo" to cure,
					"patientId" to rs.getString("patient_id").orEmpty(),
					"medicalRecordNo" to rs.getString("medical_record_no").orEmpty(),
					"deptName" to rs.getString("dept_name").orEmpty(),
					"wardName" to rs.getString("ward_name").orEmpty(),
					"nurseLevel" to rs.getString("nurse_level").orEmpty(),
					"dangerLevel" to com.ljq.nursing.modules.metadata.domain.DangerLevelCodes
						.label(rs.getString("danger_level")).orEmpty(),
					"mainDiag" to rs.getString("main_diag").orEmpty(),
					"patientName" to rs.getString("name").orEmpty(),
					"sex" to rs.getString("sex").orEmpty(),
					"ageText" to rs.getString("age_text").orEmpty(),
				)
			}
		}, *keys.toTypedArray())
		return out
	}

	private fun mapRow(rs: ResultSet, withPatient: Boolean = false) = TaskRow(
		id = rs.getString("id"),
		careItemId = rs.getString("care_item_id"),
		taskType = rs.getString("task_type"),
		title = rs.getString("title"),
		content = rs.getString("content"),
		usageText = rs.getString("usage_text"),
		freq = rs.getString("freq"),
		status = rs.getInt("status"),
		listOpen = rs.getObject("list_open")?.let { (it as Number).toInt() }
			?: NurseTaskStatus.listOpenFlag(rs.getInt("status")),
		listRankTime = rs.getTimestamp("list_rank_time")?.toInstant(),
		patientId = rs.getString("patient_id") ?: "",
		visitId = rs.getString("visit_id"),
		cureNo = rs.getString("cure_no") ?: "",
		wardCode = rs.getString("ward_code"),
		bedNo = if (withPatient) rs.getString("bed_no") else null,
		patientName = if (withPatient) rs.getString("patient_name") else null,
		planTime = rs.getTimestamp("plan_time")?.toInstant(),
		dueTime = rs.getTimestamp("due_time")?.toInstant(),
		assigneeEmpNo = rs.getString("assignee_emp_no"),
		assigneeName = rs.getString("assignee_name"),
		executorEmpNo = rs.getString("executor_emp_no"),
		executorName = rs.getString("executor_name"),
		sourceType = rs.getString("source_type") ?: "CARE_RULE",
		sourceRefId = rs.getString("source_ref_id"),
		sourceEvent = rs.getString("source_event"),
		sourceRecordId = rs.getString("source_record_id"),
		sourceSubCode = rs.getString("source_sub_code"),
		sheetCode = rs.getString("sheet_code"),
		payload = rs.getString("payload"),
		completeTime = rs.getTimestamp("complete_time")?.toInstant(),
		completeBy = rs.getString("complete_by"),
		completeName = rs.getString("complete_name"),
		createTime = AuditTimes.read(rs, rs.findColumn("create_time")),
		createBy = rs.getString("create_by"),
		createName = rs.getString("create_name"),
		updateTime = AuditTimes.read(rs, rs.findColumn("update_time")),
		updateBy = rs.getString("update_by"),
		updateName = rs.getString("update_name"),
	)
}