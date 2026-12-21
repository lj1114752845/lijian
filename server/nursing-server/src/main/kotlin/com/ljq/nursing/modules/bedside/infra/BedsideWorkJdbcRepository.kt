package com.ljq.nursing.modules.bedside.infra

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.visit.VisitChargeFilter
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class BedsideWorkJdbcRepository(
	private val jdbc: JdbcTemplate,
	private val mapper: ObjectMapper = ObjectMapper(),
) {
	companion object {
		/**
		 * 01-H3：护理过程键——HIS 重推开放作业时保留旧值，不被入站重建的 payload 冲掉。
		 * 输液进度/起止时间/滴速/操作人、皮试阶段与文书码、本地回显。
		 */
		private val NURSING_PROGRESS_KEYS = setOf(
			"infusionPhase", "skinPhase",
			"startedAt", "endedAt", "dripRate", "pumpRate",
			"startEmpNo", "startEmpName", "endEmpNo", "endEmpName",
			"sheetCode", "rejectReason",
			// 01-H3：护理侧衍生进度键，HIS 重推须保留（CareRuleEngine 写 parentTaskId，
			// NurseTaskService 写 evidenceForms，高危任务带 measureId）
			"parentTaskId", "evidenceForms", "measureId",
		)
	}
	data class WorkInsert(
		val category: String,
		val flowVersion: Int = 1,
		val status: Int = BedsideWorkStatuses.PENDING,
		val currentAction: String? = null,
		val groupId: String? = null,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val title: String,
		val barcode: String?,
		val sourceType: String,
		val sourceRefId: String,
		val payload: String?,
		val planTime: Instant?,
		val dueTime: Instant?,
	)

	enum class UpsertResult { CREATED, UPDATED, SKIPPED }

	/** 时间轴只读行：带病床/姓名，直接供病区时间轴渲染。 */
	data class TimelineRow(
		val id: String,
		val category: String,
		val status: Int,
		val title: String,
		val cureNo: String,
		val bedNo: String?,
		val patientName: String?,
		val planTime: Instant?,
		val dueTime: Instant?,
	)

	private val selectCols = """
		id, category, flow_version, status, current_action, group_id,
		cure_no, patient_id, visit_id, ward_code, title, barcode,
		source_type, source_ref_id, payload, plan_time, due_time, started_at, ended_at,
		create_time, create_by, create_name, update_time, update_by, update_name
	""".trimIndent()

	fun findById(id: String): BedsideWorkRow? =
		jdbc.query(
			"SELECT $selectCols FROM lmn_bedside_work WHERE id = ?",
			{ rs, _ -> mapRow(rs) },
			id.trim(),
		).firstOrNull()

	fun findBySource(sourceType: String, sourceRefId: String): BedsideWorkRow? =
		jdbc.query(
			"""
			SELECT $selectCols FROM lmn_bedside_work
			WHERE source_type = ? AND source_ref_id = ?
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			sourceType.trim(),
			sourceRefId.trim(),
		).firstOrNull()

	fun listOpenComboByCureNo(cureNo: String?, category: String, limit: Int = 200): List<BedsideWorkRow> {
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val args = mutableListOf<Any>(category.trim(), BedsideWorkStatuses.PENDING)
		val sql = StringBuilder(
			"SELECT $selectCols FROM lmn_bedside_work WHERE category = ? AND status = ?" +
				" AND source_ref_id LIKE 'COMBO:%'",
		)
		if (cure != null) {
			sql.append(" AND cure_no = ?")
			args.add(cure)
		}
		sql.append(" ORDER BY create_time DESC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun listByCureNo(
		cureNo: String,
		status: String? = null,
		kinds: Collection<String>? = null,
		limit: Int = 100,
	): List<BedsideWorkRow> {
		val args = mutableListOf<Any>(cureNo.trim())
		val sql = StringBuilder("SELECT $selectCols FROM lmn_bedside_work WHERE cure_no = ?")
		appendStatusKind(sql, args, status, kinds)
		// 未完成（status=-1）置顶（对齐护理任务 list_open）
		sql.append(
			" ORDER BY CASE WHEN status = -1 THEN 0 ELSE 1 END," +
				" plan_time IS NULL, plan_time ASC, create_time ASC LIMIT ?",
		)
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	fun listOpenByCureNoAndBarcode(cureNo: String, barcode: String): List<BedsideWorkRow> {
		val c = cureNo.trim()
		val b = barcode.trim()
		if (c.isEmpty() || b.isEmpty()) return emptyList()
		return jdbc.query(
			"""
			SELECT $selectCols FROM lmn_bedside_work
			WHERE cure_no = ? AND barcode = ? AND status = -1
			ORDER BY plan_time IS NULL, plan_time ASC, create_time ASC
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			c, b,
		)
	}

	/** 成组输液：同 cure + group_id(=comboId) 的开放作业。 */
	fun findOpenByCureNoAndGroupId(cureNo: String, groupId: String, kind: String): BedsideWorkRow? {
		val c = cureNo.trim()
		val g = groupId.trim()
		val k = kind.trim()
		if (c.isEmpty() || g.isEmpty() || k.isEmpty()) return null
		return jdbc.query(
			"""
			SELECT $selectCols FROM lmn_bedside_work
			WHERE cure_no = ? AND group_id = ? AND category = ? AND status = -1
			ORDER BY create_time ASC
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			c, g, k,
		).firstOrNull()
	}

	fun listByWard(
		wardKeys: Collection<String>,
		status: String? = null,
		kinds: Collection<String>? = null,
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int = 100,
	): List<BedsideWorkRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val ph = keys.joinToString(",") { "?" }
		val args = mutableListOf<Any>()
		args.addAll(keys)
		// 转科改造（方案B）：病区按病人当前就诊病区过滤，不用落单快照 ward_code；
		// 病区+在院合并进同一 EXISTS。
		val sql = StringBuilder(
			"SELECT $selectCols FROM lmn_bedside_work w WHERE EXISTS (" +
				" SELECT 1 FROM lmn_visit v" +
				" WHERE v.cure_no = w.cure_no COLLATE utf8mb4_unicode_ci" +
				" AND v.ward_code IN ($ph)" +
				" AND v.status IN (${VisitStatuses.ON_BED_SQL_IN})",
		)
		// 「我的管辖」：责护=本人或病人暂无责护（兜底）；关闭时不加条件
		if (myPatients) VisitChargeFilter.appendDutyNurse(sql, args, "v", viewerEmpNo)
		sql.append(")")
		appendStatusKind(sql, args, status, kinds)
		sql.append(
			" ORDER BY CASE WHEN status = -1 THEN 0 ELSE 1 END," +
				" plan_time IS NULL, plan_time ASC, create_time ASC LIMIT ?",
		)
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	/**
	 * 逾期未执行：未完成（status=-1）且 due_time 已过。
	 * [wardKeys] 传 null 表示不限病区（定时扫描用），否则只查这些病区编码。
	 * 逾期不改状态：状态只有「未完成 + 终态」，逾期是读路径算出来的展示态。
	 */
	fun listOverdue(
		wardKeys: Collection<String>?,
		now: Instant = Instant.now(),
		limit: Int = 200,
	): List<BedsideWorkRow> {
		val args = mutableListOf<Any>()
		val sql = StringBuilder("SELECT $selectCols FROM lmn_bedside_work WHERE status = -1")
		if (wardKeys != null) {
			val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
			if (keys.isEmpty()) return emptyList()
			// 转科改造（方案B）：只换病区口径为当前就诊病区，不追加在院条件（逾期口径不变）。
			sql.append(
				" AND EXISTS (SELECT 1 FROM lmn_visit v" +
					" WHERE v.cure_no = lmn_bedside_work.cure_no COLLATE utf8mb4_unicode_ci" +
					" AND v.ward_code IN (${keys.joinToString(",") { "?" }}))",
			)
			args.addAll(keys)
		}
		sql.append(" AND due_time IS NOT NULL AND due_time < ? ORDER BY due_time ASC, create_time ASC LIMIT ?")
		args.add(Timestamp.from(now))
		args.add(limit.coerceIn(1, 1000))
		return jdbc.query(sql.toString(), { rs, _ -> mapRow(rs) }, *args.toTypedArray())
	}

	/**
	 * 时间轴：病区已生成的床旁作业；`cureNos` 为空即整个病区。
	 * 不设未来上限，凡 [historyFloor]（当天 00:00）之后的计划时间全部返回；
	 * 早于当天只保留未完成作业（逾期不丢），终态不追溯历史；
	 * 计划时间为空且未完成的也返回，由前端落「未排期」列。
	 * 行=病人，故只取能关联到在院就诊的作业。
	 */
	fun listTimelineByWard(
		wardKeys: Collection<String>,
		historyFloor: Instant,
		cureNos: Collection<String> = emptyList(),
		kinds: Collection<String>? = null,
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int = 2000,
	): List<TimelineRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val cureKeys = cureNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		val ph = keys.joinToString(",") { "?" }
		val args = mutableListOf<Any>()
		args.addAll(keys)
		val sql = StringBuilder(
			"SELECT w.id, w.category, w.status, w.title, w.cure_no, w.plan_time, w.due_time," +
				" v.bed_no, p.name AS patient_name" +
				" FROM lmn_bedside_work w" +
				" INNER JOIN lmn_visit v ON v.cure_no = w.cure_no COLLATE utf8mb4_unicode_ci" +
				" INNER JOIN lmn_patient p ON p.patient_id = v.patient_id" +
				" WHERE v.ward_code IN ($ph)" +
				" AND v.status IN (${VisitStatuses.ON_BED_SQL_IN})",
		)
		if (myPatients) VisitChargeFilter.appendDutyNurse(sql, args, "v", viewerEmpNo)
		if (cureKeys.isNotEmpty()) {
			sql.append(" AND w.cure_no IN (${cureKeys.joinToString(",") { "?" }})")
			args.addAll(cureKeys)
		}
		sql.append(
			" AND (w.plan_time >= ?" +
				" OR (w.plan_time < ? AND w.status = ${BedsideWorkStatuses.PENDING})" +
				" OR (w.plan_time IS NULL AND w.status = ${BedsideWorkStatuses.PENDING}))",
		)
		args.add(Timestamp.from(historyFloor))
		args.add(Timestamp.from(historyFloor))
		val kindList = kinds?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()
		if (kindList.isNotEmpty()) {
			sql.append(" AND w.category IN (${kindList.joinToString(",") { "?" }})")
			args.addAll(kindList)
		}
		sql.append(" ORDER BY w.plan_time IS NULL, w.plan_time ASC, w.id")
		args.add(limit.coerceIn(1, 5000))
		sql.append(" LIMIT ?")
		return jdbc.query(sql.toString(), { rs, _ ->
			TimelineRow(
				id = rs.getString("id"),
				category = rs.getString("category"),
				status = rs.getInt("status"),
				title = rs.getString("title").orEmpty(),
				cureNo = rs.getString("cure_no").orEmpty(),
				bedNo = rs.getString("bed_no"),
				patientName = rs.getString("patient_name"),
				planTime = rs.getTimestamp("plan_time")?.toInstant(),
				dueTime = rs.getTimestamp("due_time")?.toInstant(),
			)
		}, *args.toTypedArray())
	}

	/**
	 * 按 source_type + source_ref_id 插入或更新未完成作业。
	 * 终态（已完成/作废）不覆盖 → SKIPPED。
	 * 更新时不覆盖 category / flow_version / current_action（建单冻结流程，进度不被 HIS 重推重置）；
	 * payload 字段级合并：护理过程键（infusionPhase/skinPhase/startedAt/dripRate 等）保留旧值，
	 * 仅 HIS 来源键覆盖（01-H3）。
	 */
	fun upsert(work: WorkInsert, actor: AuditActor): UpsertResult {
		val ref = work.sourceRefId.trim()
		if (ref.isEmpty()) return UpsertResult.SKIPPED
		var existing = findBySource(work.sourceType, ref)
		if (existing == null) {
			try {
				insert(work, actor)
				return UpsertResult.CREATED
			} catch (_: DuplicateKeyException) {
				// 并发重推撞 uk_bedside_work_source：回读后按开放/终态分流，不冒 500
				existing = findBySource(work.sourceType, ref) ?: return UpsertResult.SKIPPED
			}
		}
		if (!BedsideWorkStatuses.isPending(existing.status)) {
			return UpsertResult.SKIPPED
		}
		val now = Timestamp.from(actor.at)
		val mergedPayload = mergeProgressPayload(existing.payload, work.payload)
		jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				title = ?, barcode = ?,
				patient_id = ?, visit_id = ?, cure_no = ?, ward_code = ?,
				group_id = COALESCE(?, group_id),
				payload = ?, plan_time = ?, due_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1
			""".trimIndent(),
			work.title.take(200),
			work.barcode,
			work.patientId,
			work.visitId,
			work.cureNo,
			work.wardCode,
			work.groupId,
			mergedPayload,
			work.planTime?.let { Timestamp.from(it) },
			work.dueTime?.let { Timestamp.from(it) },
			now,
			actor.empNo,
			actor.name,
			existing.id,
		)
		return UpsertResult.UPDATED
	}

	/**
	 * 01-H3：入站 payload 字段级合并——HIS 来源键以入站为准覆盖，
	 * 护理在途进度键（infusionPhase/skinPhase 等）**旧值优先**：即使 HIS 重推携带
	 * 初始态（如 PENDING_START）也不得冲回临床在途进度（INFUSING），故无条件保留旧值。
	 * 入站缺 payload 时整体保留旧载荷。
	 *
	 * 注：与 NurseTaskJdbcRepository.mergeExternalPayload「仅入站缺失才补旧值」口径不同，
	 * 系有意设计——床旁在途进度一旦被 HIS 初始态覆盖即临床数据回退，风险高于护理任务
	 * 证据键（evidenceForms/measureId 由护理 CAS 写入、HIS 正常不携带），二者不作机械统一。
	 */
	private fun mergeProgressPayload(oldRaw: String?, incomingRaw: String?): String? {
		if (incomingRaw.isNullOrBlank()) return oldRaw
		val oldNode = parseObject(oldRaw) ?: return incomingRaw
		val incomingNode = parseObject(incomingRaw) ?: return incomingRaw
		for (key in NURSING_PROGRESS_KEYS) {
			val oldVal = oldNode.get(key)
			if (oldVal != null && !oldVal.isNull) {
				incomingNode.set<com.fasterxml.jackson.databind.JsonNode>(key, oldVal)
			}
		}
		return mapper.writeValueAsString(incomingNode)
	}

	private fun parseObject(raw: String?): ObjectNode? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readTree(raw) as? ObjectNode
		} catch (_: Exception) {
			null
		}
	}

	fun cancelBySourceExact(sourceType: String, sourceRefId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				ended_at = CASE WHEN status = -1 AND started_at IS NOT NULL THEN COALESCE(ended_at, ?) ELSE ended_at END,
				current_action = NULL,
				status = CASE
					WHEN status = 1 THEN 4
					WHEN status = -1 AND started_at IS NOT NULL THEN 3
					ELSE 2
				END,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ? AND source_ref_id = ?
				AND status IN (-1, 1)
			""".trimIndent(),
			at, at, actor.empNo, actor.name,
			sourceType.trim(), sourceRefId.trim(),
		)
	}

	/**
	 * 停嘱：按 payload 根 hisOrderId 取消开放 HIS_EXEC 床旁作业。
	 * 排除 `COMBO:…` 成组作业（成员停嘱走剥成员，避免误整袋取消）。
	 */
	fun cancelOpenHisExecByHisOrderId(hisOrderId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		val oid = hisOrderId.trim()
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				ended_at = CASE WHEN status = -1 AND started_at IS NOT NULL THEN COALESCE(ended_at, ?) ELSE ended_at END,
				current_action = NULL,
				status = CASE
					WHEN status = 1 THEN 4
					WHEN status = -1 AND started_at IS NOT NULL THEN 3
					ELSE 2
				END,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ?
				AND status IN (-1, 1)
				AND source_ref_id NOT LIKE 'COMBO:%'
				AND (
					JSON_UNQUOTE(JSON_EXTRACT(payload, '$.hisOrderId')) = ?
					OR JSON_EXTRACT(payload, '$.hisOrderId') = ?
				)
			""".trimIndent(),
			at, at, actor.empNo, actor.name,
			BedsideSourceTypes.HIS_EXEC,
			oid, oid,
		)
	}

	fun markDone(id: String, expectedAction: String?, actor: AuditActor, endedAt: Instant? = null): Int {
		val at = Timestamp.from(actor.at)
		val end = Timestamp.from(endedAt ?: actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				status = 1, current_action = NULL, ended_at = COALESCE(?, ended_at),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1 AND current_action <=> ?
			""".trimIndent(),
			end, at, actor.empNo, actor.name, id.trim(), expectedAction,
		)
	}

	/**
	 * 推进进度：指针 + 输注阶段载荷 + 起止时间，**不改 status**（仍是未完成 -1）。
	 * 输液 START 只写 started_at、END 只写 ended_at，是否在途看 payload.infusionPhase。
	 */
	fun updateProgress(
		id: String,
		expectedAction: String?,
		actor: AuditActor,
		payload: String?,
		currentAction: String?,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
	): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				started_at = COALESCE(started_at, ?),
				ended_at = COALESCE(?, ended_at),
				payload = COALESCE(?, payload),
				current_action = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1 AND current_action <=> ?
			""".trimIndent(),
			startedAt?.let { Timestamp.from(it) },
			endedAt?.let { Timestamp.from(it) },
			payload,
			currentAction,
			at,
			actor.empNo,
			actor.name,
			id.trim(),
			expectedAction,
		)
	}

	/**
	 * 推进指针的 CAS：仅当库里指针仍是本次校验时的 [expectedAction] 才写入。
	 * 建单时指针为空，[expectedAction] 传 null 同样命中。
	 */
	fun advanceStep(id: String, expectedAction: String?, nextStep: String?, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				current_action = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1 AND current_action <=> ?
			""".trimIndent(),
			nextStep, at, actor.empNo, actor.name, id.trim(), expectedAction,
		)
	}

	fun updatePayload(id: String, payload: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				payload = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1
			""".trimIndent(),
			payload, at, actor.empNo, actor.name, id.trim(),
		)
	}

	fun updateComboSummary(
		id: String,
		barcode: String?,
		payload: String,
		title: String,
		actor: AuditActor,
	): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				barcode = ?, payload = ?, title = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ?
			""".trimIndent(),
			barcode?.trim()?.takeIf { it.isNotEmpty() },
			payload,
			title.take(200),
			at,
			actor.empNo,
			actor.name,
			id.trim(),
			BedsideWorkStatuses.PENDING,
		)
	}

	/** 标本登记：补条码到开放作业（列 + payload）。 */
	fun updateBarcodeAndPayload(id: String, barcode: String?, payload: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_bedside_work SET
				barcode = ?, payload = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = -1
			""".trimIndent(),
			barcode?.trim()?.takeIf { it.isNotEmpty() },
			payload,
			at,
			actor.empNo,
			actor.name,
			id.trim(),
		)
	}

	private fun insert(work: WorkInsert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_bedside_work (
				id, category, flow_version, status, current_action, group_id,
				cure_no, patient_id, visit_id, ward_code, title, barcode,
				source_type, source_ref_id, payload, plan_time, due_time,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id,
			work.category,
			work.flowVersion,
			work.status,
			work.currentAction,
			work.groupId,
			work.cureNo,
			work.patientId,
			work.visitId,
			work.wardCode,
			work.title.take(200),
			work.barcode,
			work.sourceType,
			work.sourceRefId.trim(),
			work.payload,
			work.planTime?.let { Timestamp.from(it) },
			work.dueTime?.let { Timestamp.from(it) },
			now,
			actor.empNo,
			actor.name,
		)
		return id
	}

	private fun appendStatusKind(
		sql: StringBuilder,
		args: MutableList<Any>,
		status: String?,
		kinds: Collection<String>?,
	) {
		val raw = status?.trim()?.takeIf { it.isNotEmpty() }
		if (raw != null) {
			val bucket = WorkStatus.bucketStatuses(raw)
			when {
				// ALL 不限制；桶名展开成码集合（PENDING=-1 / DONE=1 / CANCELLED=2,3,4）
				raw.equals(WorkStatus.BUCKET_ALL, ignoreCase = true) -> Unit
				bucket.isNotEmpty() -> appendStatusIn(sql, bucket)
				else -> {
					val code = WorkStatus.parse(raw)
					// 未知筛选值按空结果返回，不放大成全量
					if (code == null) sql.append(" AND 1 = 0") else {
						sql.append(" AND status = ?")
						args.add(code)
					}
				}
			}
		}
		val kindList = kinds?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()
		if (kindList.isNotEmpty()) {
			val ph = kindList.joinToString(",") { "?" }
			sql.append(" AND category IN ($ph)")
			args.addAll(kindList)
		}
	}

	/** 状态码是编译期常量，直接内联可读性更好，也便于排查日志里的 SQL。 */
	private fun appendStatusIn(sql: StringBuilder, statuses: Collection<Int>) {
		if (statuses.isEmpty()) return
		sql.append(" AND status IN (${statuses.sorted().joinToString(",")})")
	}

	private fun mapRow(rs: ResultSet): BedsideWorkRow =
		BedsideWorkRow(
			id = rs.getString("id"),
			category = rs.getString("category"),
			flowVersion = rs.getInt("flow_version"),
			status = rs.getInt("status"),
			currentAction = rs.getString("current_action"),
			groupId = rs.getString("group_id"),
			cureNo = rs.getString("cure_no"),
			patientId = rs.getString("patient_id"),
			visitId = rs.getString("visit_id"),
			wardCode = rs.getString("ward_code"),
			title = rs.getString("title"),
			barcode = rs.getString("barcode"),
			sourceType = rs.getString("source_type"),
			sourceRefId = rs.getString("source_ref_id"),
			payload = rs.getString("payload"),
			planTime = rs.getTimestamp("plan_time")?.toInstant(),
			dueTime = rs.getTimestamp("due_time")?.toInstant(),
			startedAt = rs.getTimestamp("started_at")?.toInstant(),
			endedAt = rs.getTimestamp("ended_at")?.toInstant(),
			createTime = rs.getTimestamp("create_time")?.toInstant(),
			createBy = rs.getString("create_by"),
			createName = rs.getString("create_name"),
			updateTime = rs.getTimestamp("update_time")?.toInstant(),
			updateBy = rs.getString("update_by"),
			updateName = rs.getString("update_name"),
		)
}
