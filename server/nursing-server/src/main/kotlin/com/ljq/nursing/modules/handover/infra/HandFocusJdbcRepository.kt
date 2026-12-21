package com.ljq.nursing.modules.handover.infra

import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Date
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 交班「系统关注项」聚合查询。
 * 只读，按病区 + 半开时间窗 [from, to) 取候选；标题/级别/排序由 HandFocusAggregator 决定。
 */
@Repository
class HandFocusJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class FocusRow(
		val kind: String,
		val occurredAt: LocalDateTime?,
		val title: String,
		val detail: String,
		val bedNo: String?,
		val patientName: String?,
		val cureNo: String?,
		val visitId: Long?,
		val sourceRef: String?,
	)

	/** 新入 / 转入 / 转出 / 出院：按就诊时间字段落在窗口内的情形分类 */
	fun findVisitEvents(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT v.id, v.cure_no, v.bed_no, p.name, v.status, v.main_diag,
				v.in_time, v.ward_in_time, v.out_time
			FROM lmn_visit v
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND (
					(v.in_time >= ? AND v.in_time < ?)
					OR (v.ward_in_time >= ? AND v.ward_in_time < ?)
					OR (v.out_time >= ? AND v.out_time < ?)
				)
		""".trimIndent()
		val tsFrom = Timestamp.valueOf(from)
		val tsTo = Timestamp.valueOf(to)
		val args = wardCodes.toMutableList<Any>()
		repeat(3) { args += tsFrom; args += tsTo }
		return jdbc.query(sql, { rs, _ ->
			val visitId = rs.getLong("id")
			val cureNo = rs.getString("cure_no")
			val bedNo = rs.getString("bed_no")
			val name = rs.getString("name")
			val status = rs.getString("status")?.trim().orEmpty()
			val diag = rs.getString("main_diag")?.trim().orEmpty()
			val inTime = rs.getTimestamp("in_time")?.toLocalDateTime()
			val wardIn = rs.getTimestamp("ward_in_time")?.toLocalDateTime()
			val outTime = rs.getTimestamp("out_time")?.toLocalDateTime()
			val result = ArrayList<FocusRow>(2)
			val detail = if (diag.isNotEmpty()) diag else "—"
			if (outTime != null && inWindow(outTime, from, to)) {
				val kind = if (status.equals(VisitStatuses.OUT, ignoreCase = true)) {
					"DISCHARGE"
				} else {
					"TRANSFER_OUT"
				}
				result += FocusRow(
					kind = kind,
					occurredAt = outTime,
					title = if (kind == "DISCHARGE") "出院" else "转出",
					detail = detail,
					bedNo = bedNo,
					patientName = name,
					cureNo = cureNo,
					visitId = visitId,
					sourceRef = null,
				)
			}
			if (inTime != null && inWindow(inTime, from, to)) {
				result += FocusRow(
					kind = "ADMIT",
					occurredAt = inTime,
					title = "新入院",
					detail = detail,
					bedNo = bedNo,
					patientName = name,
					cureNo = cureNo,
					visitId = visitId,
					sourceRef = null,
				)
			} else if (
				wardIn != null && inWindow(wardIn, from, to) &&
				inTime == null
			) {
				result += FocusRow(
					kind = "ADMIT",
					occurredAt = wardIn,
					title = "新入院",
					detail = detail,
					bedNo = bedNo,
					patientName = name,
					cureNo = cureNo,
					visitId = visitId,
					sourceRef = null,
				)
			} else if (wardIn != null && inWindow(wardIn, from, to) && inTime != null) {
				result += FocusRow(
					kind = "TRANSFER_IN",
					occurredAt = wardIn,
					title = "转入",
					detail = detail,
					bedNo = bedNo,
					patientName = name,
					cureNo = cureNo,
					visitId = visitId,
					sourceRef = null,
				)
			}
			result
		}, *args.toTypedArray()).flatten()
	}

	/**
	 * 手术：读 lmn_surgery 台账（事实源），排期/首推时间落在窗口，排除已取消。
	 * 术前任务已退役（术前动作由规则 PRE_OP_CARE 护理包派生），交班不再依赖任务投影；
	 * 台账带术前准备要求/手术室/主刀，信息比任务更全。病区按病人当前病区（转科归属口径）。
	 */
	fun findSurgeries(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT s.id, s.his_surgery_id, s.surgery_name, s.pre_op_prep, s.or_name, s.surgeon_name, s.cure_no,
				COALESCE(s.scheduled_time, s.first_received_at) AS occurred,
				v.id AS visit_id, v.bed_no, p.name
			FROM lmn_surgery s
			INNER JOIN lmn_visit v ON v.cure_no = s.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND s.status <> ${WorkStatus.CANCELLED}
				AND COALESCE(s.scheduled_time, s.first_received_at) >= ?
				AND COALESCE(s.scheduled_time, s.first_received_at) < ?
			ORDER BY occurred DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				val detail = buildString {
					append(rs.getString("surgery_name")?.trim().orEmpty())
					rs.getString("or_name")?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
					rs.getString("surgeon_name")?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" · 主刀 ").append(it) }
					rs.getString("pre_op_prep")?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" · 术前：").append(it) }
				}
				FocusRow(
					kind = "SURGERY",
					occurredAt = rs.getTimestamp("occurred")?.toLocalDateTime(),
					title = "手术",
					detail = detail,
					bedNo = rs.getString("bed_no"),
					patientName = rs.getString("name"),
					cureNo = rs.getString("cure_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
					sourceRef = rs.getString("his_surgery_id"),
				)
			},
			*wardCodes.toTypedArray(), Timestamp.valueOf(from), Timestamp.valueOf(to),
		)
	}

	/** 危急值：lmn_critical_value，报告时间落在窗口 */
	fun findCriticalTasks(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT c.id, c.item_name, c.result_value, c.result_unit, c.critical_level,
				c.critical_id, c.cure_no, c.report_time AS occurred,
				v.id AS visit_id, v.bed_no, p.name
			FROM lmn_critical_value c
			INNER JOIN lmn_visit v ON v.cure_no = c.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND c.status IN (${WorkStatus.PENDING}, ${WorkStatus.DONE})
				AND c.report_time >= ? AND c.report_time < ?
			ORDER BY occurred DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				val detail = listOfNotNull(
					rs.getString("item_name")?.trim()?.takeIf { it.isNotEmpty() },
					listOfNotNull(
						rs.getString("result_value")?.trim()?.takeIf { it.isNotEmpty() },
						rs.getString("result_unit")?.trim()?.takeIf { it.isNotEmpty() },
					).joinToString(" ").takeIf { it.isNotEmpty() },
					rs.getString("critical_level")?.trim()?.takeIf { it.isNotEmpty() },
				).joinToString(" · ")
				FocusRow(
					kind = "CRITICAL",
					occurredAt = rs.getTimestamp("occurred")?.toLocalDateTime(),
					title = "危急值",
					detail = detail,
					bedNo = rs.getString("bed_no"),
					patientName = rs.getString("name"),
					cureNo = rs.getString("cure_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
					sourceRef = rs.getString("critical_id"),
				)
			},
			*wardCodes.toTypedArray(), Timestamp.valueOf(from), Timestamp.valueOf(to),
		)
	}

	/** 高危风险新增 / 变化：创建或更新时间落在窗口 */
	fun findRiskChanges(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT r.id, r.visit_id, r.tag_name, r.tag_code, r.create_time, r.update_time,
				v.cure_no, v.bed_no, p.name,
				COALESCE(r.update_time, r.create_time) AS occurred
			FROM lmn_visit_risk r
			INNER JOIN lmn_visit v ON v.id = r.visit_id
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND (
					(r.create_time >= ? AND r.create_time < ?)
					OR (r.update_time >= ? AND r.update_time < ?)
				)
			ORDER BY occurred DESC
		""".trimIndent()
		val tsFrom = Timestamp.valueOf(from)
		val tsTo = Timestamp.valueOf(to)
		val args = wardCodes.toMutableList<Any>()
		args += tsFrom; args += tsTo; args += tsFrom; args += tsTo
		return jdbc.query(sql, { rs, _ ->
			val occurred = rs.getTimestamp("occurred")?.toLocalDateTime()
			val createTime = rs.getTimestamp("create_time")?.toLocalDateTime()
			val label = rs.getString("tag_name")?.trim()
				?: rs.getString("tag_code")?.trim().orEmpty()
			val changed = createTime == null || !inWindow(createTime, from, to)
			FocusRow(
				kind = "RISK",
				occurredAt = occurred,
				title = if (changed) "风险变化" else "新增风险",
				detail = label,
				bedNo = rs.getString("bed_no"),
				patientName = rs.getString("name"),
				cureNo = rs.getString("cure_no"),
				visitId = rs.getLong("visit_id").takeIf { it > 0 },
				sourceRef = rs.getString("tag_code"),
			)
		}, *args.toTypedArray())
	}

	/** 异常体征：SLOT 记录，体温 / 脉搏阈值判定在调用方 */
	fun findVitalRecords(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<VitalRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT r.id, r.cure_no, r.record_time, v.id AS visit_id, v.bed_no, p.name,
				MAX(CASE WHEN LOWER(i.item_code) = 'temp' THEN CAST(i.value AS DECIMAL(12,4)) END) AS temp_value,
				MAX(CASE WHEN LOWER(i.item_code) = 'pulse' THEN CAST(i.value AS DECIMAL(12,4)) END) AS pulse_only,
				MAX(CASE WHEN LOWER(i.item_code) = 'hr' THEN CAST(i.value AS DECIMAL(12,4)) END) AS hr_only
			FROM lmn_vital_record r
			INNER JOIN lmn_vital_item i ON i.group_id = r.group_id
			INNER JOIN lmn_visit v ON v.cure_no = r.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND r.record_kind = 'SLOT'
				AND r.record_time >= ? AND r.record_time < ?
			GROUP BY r.id, r.cure_no, r.record_time, v.id, v.bed_no, p.name
			ORDER BY r.record_time DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				VitalRow(
					recordId = rs.getString("id"),
					cureNo = rs.getString("cure_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
					bedNo = rs.getString("bed_no"),
					patientName = rs.getString("name"),
					recordTime = rs.getTimestamp("record_time")?.toLocalDateTime(),
					tempValue = rs.getBigDecimal("temp_value"),
					pulseValue = rs.getBigDecimal("pulse_only") ?: rs.getBigDecimal("hr_only"),
				)
			},
			*wardCodes.toTypedArray(), Timestamp.valueOf(from), Timestamp.valueOf(to),
		)
	}

	data class VitalRow(
		val recordId: String?,
		val cureNo: String?,
		val visitId: Long?,
		val bedNo: String?,
		val patientName: String?,
		val recordTime: LocalDateTime?,
		val tempValue: java.math.BigDecimal?,
		val pulseValue: java.math.BigDecimal?,
	)

	/** 未审医嘱：review_status=PENDING，开立时间早于窗口结束 */
	fun findPendingOrders(
		wardCodes: List<String>,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT o.his_order_id, o.cure_no, o.item_name, o.order_time,
				v.id AS visit_id, v.bed_no, p.name
			FROM his_order o
			INNER JOIN lmn_visit v ON v.cure_no = o.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND o.review_status = 'PENDING'
				AND o.order_control = 'NW'
				AND o.order_time < ?
			ORDER BY o.order_time DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				FocusRow(
					kind = "ORDER_PENDING",
					occurredAt = rs.getTimestamp("order_time")?.toLocalDateTime(),
					title = "未审医嘱",
					detail = rs.getString("item_name")?.trim().orEmpty(),
					bedNo = rs.getString("bed_no"),
					patientName = rs.getString("name"),
					cureNo = rs.getString("cure_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
					sourceRef = rs.getString("his_order_id"),
				)
			},
			*wardCodes.toTypedArray(), Timestamp.valueOf(to),
		)
	}

	/** 超时任务：仍待办（status = -1）且 due_time 落在 [from, to) */
	fun findOverdueTasks(
		wardCodes: List<String>,
		from: LocalDateTime,
		to: LocalDateTime,
	): List<FocusRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT t.id, t.title, t.source_ref_id, t.cure_no, t.due_time, t.ward_code,
				v.id AS visit_id, v.bed_no, p.name
			FROM lmn_nurse_task t
			LEFT JOIN lmn_visit v ON v.cure_no = t.cure_no
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE (v.ward_code IN ($ph) OR t.ward_code IN ($ph))
				AND t.status = ${NurseTaskStatus.PENDING}
				AND t.due_time >= ? AND t.due_time < ?
			ORDER BY t.due_time DESC
		""".trimIndent()
		val args = (wardCodes + wardCodes).toMutableList<Any>()
		args += Timestamp.valueOf(from)
		args += Timestamp.valueOf(to)
		return jdbc.query(sql, { rs, _ ->
			FocusRow(
				kind = "TASK_OVERDUE",
				occurredAt = rs.getTimestamp("due_time")?.toLocalDateTime(),
				title = "超时任务",
				detail = rs.getString("title")?.trim().orEmpty(),
				bedNo = rs.getString("bed_no"),
				patientName = rs.getString("name"),
				cureNo = rs.getString("cure_no"),
				visitId = rs.getLong("visit_id").takeIf { it > 0 },
				sourceRef = rs.getString("id"),
			)
		}, *args.toTypedArray())
	}

	/** 出入量日汇总：DAY 记录按班次业务日取，按 chart_key 取 intake/output；负平衡判定在调用方 */
	fun findIoDays(
		wardCodes: List<String>,
		shiftDate: LocalDate,
	): List<IoRow> {
		if (wardCodes.isEmpty()) return emptyList()
		val ph = wardCodes.joinToString(",") { "?" }
		val sql = """
			SELECT r.id, r.cure_no, r.record_time, v.id AS visit_id, v.bed_no, p.name,
				MAX(CASE WHEN LOWER(COALESCE(NULLIF(TRIM(cfg.chart_key), ''), i.item_code)) = 'intake'
					THEN CAST(i.value AS DECIMAL(12,4)) END) AS intake_value,
				MAX(CASE WHEN LOWER(COALESCE(NULLIF(TRIM(cfg.chart_key), ''), i.item_code)) = 'output'
					THEN CAST(i.value AS DECIMAL(12,4)) END) AS output_value
			FROM lmn_vital_record r
			INNER JOIN lmn_vital_item i ON i.group_id = r.group_id
			INNER JOIN lmn_vital_day_item cfg ON LOWER(cfg.code) = LOWER(i.item_code) AND cfg.enabled = 1
			INNER JOIN lmn_visit v ON v.cure_no = r.cure_no
			INNER JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.ward_code IN ($ph)
				AND r.record_kind = 'DAY'
				AND r.record_date = ?
			GROUP BY r.id, r.cure_no, r.record_time, v.id, v.bed_no, p.name
			ORDER BY r.record_time DESC
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ ->
				IoRow(
					recordId = rs.getString("id"),
					cureNo = rs.getString("cure_no"),
					visitId = rs.getLong("visit_id").takeIf { it > 0 },
					bedNo = rs.getString("bed_no"),
					patientName = rs.getString("name"),
					recordTime = rs.getTimestamp("record_time")?.toLocalDateTime(),
					intakeValue = rs.getBigDecimal("intake_value"),
					outputValue = rs.getBigDecimal("output_value"),
				)
			},
			*wardCodes.toTypedArray(), Date.valueOf(shiftDate),
		)
	}

	data class IoRow(
		val recordId: String?,
		val cureNo: String?,
		val visitId: Long?,
		val bedNo: String?,
		val patientName: String?,
		val recordTime: LocalDateTime?,
		val intakeValue: java.math.BigDecimal?,
		val outputValue: java.math.BigDecimal?,
	)

	companion object {
		fun inWindow(t: LocalDateTime, from: LocalDateTime, to: LocalDateTime): Boolean =
			!t.isBefore(from) && t.isBefore(to)
	}
}
