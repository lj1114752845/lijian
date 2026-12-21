package com.ljq.nursing.modules.handover.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.modules.handover.api.dto.HandFocusItemVo
import com.ljq.nursing.modules.handover.application.validation.HandShiftValidator
import com.ljq.nursing.modules.handover.infra.HandFocusJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * 交班「系统关注项」聚合。
 *
 * 班次窗口只在建单时算一次并写入 ext_properties（windowStart/windowEnd/windowSource），
 * 之后模板怎么改都不影响历史单；匹配继续用 lmn_hand_shift 现有 ward_code/shift_date/shift_type。
 */
@Service
class HandFocusAggregator(
	private val focusRepo: HandFocusJdbcRepository,
	private val hands: HandJdbcRepository,
	private val adverseEvents: AdverseEventJdbcRepository,
) {
	private val mapper = jacksonObjectMapper()

	data class Window(
		val start: LocalDateTime,
		val end: LocalDateTime,
		/** SNAPSHOT / DERIVED */
		val source: String,
	)

	data class AggregateResult(
		val items: List<HandFocusItemVo>,
		val skipped: Int,
	)

	data class SnapshotResult(
		val window: Window,
		val generatedAt: String?,
		val generatedBy: String?,
		val skipped: Int,
		val items: List<HandFocusItemVo>,
	)

	companion object {
		const val SOURCE_SNAPSHOT = "SNAPSHOT"
		const val SOURCE_DERIVED = "DERIVED"
		const val MAX_PER_KIND = 20

		/** 体温 ≥ 38.5 或 ≤ 35.0；脉搏/心率 ≥ 130 或 ≤ 50 */
		private val TEMP_HIGH = BigDecimal("38.5")
		private val TEMP_LOW = BigDecimal("35.0")
		private val PULSE_HIGH = BigDecimal("130")
		private val PULSE_LOW = BigDecimal("50")

		private val KIND_LABEL = mapOf(
			"CRITICAL" to "危急值",
			"ADVERSE" to "不良事件",
			"SURGERY" to "手术",
			"ADMIT" to "新入院",
			"TRANSFER_IN" to "转入",
			"TRANSFER_OUT" to "转出",
			"DISCHARGE" to "出院",
			"ORDER_PENDING" to "未审医嘱",
			"TASK_OVERDUE" to "超时任务",
			"VITAL" to "异常体征",
			"RISK" to "高危风险",
			"IO_NEGATIVE" to "出入量负平衡",
		)

		private val KIND_PRIORITY = mapOf(
			"CRITICAL" to 10,
			"ADVERSE" to 10,
			"SURGERY" to 10,
			"ADMIT" to 20,
			"TRANSFER_IN" to 20,
			"TRANSFER_OUT" to 20,
			"DISCHARGE" to 20,
			"ORDER_PENDING" to 30,
			"TASK_OVERDUE" to 30,
			"VITAL" to 40,
			"RISK" to 45,
			"IO_NEGATIVE" to 50,
		)

		private val LEVEL_OF_KIND = mapOf(
			"CRITICAL" to "ERROR",
			"ADVERSE" to "ERROR",
			"SURGERY" to "WARN",
			"ADMIT" to "INFO",
			"TRANSFER_IN" to "INFO",
			"TRANSFER_OUT" to "INFO",
			"DISCHARGE" to "INFO",
			"ORDER_PENDING" to "WARN",
			"TASK_OVERDUE" to "WARN",
			"VITAL" to "WARN",
			"RISK" to "WARN",
			"IO_NEGATIVE" to "WARN",
		)

		private val FLEX_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]")

		fun labelOf(kind: String): String = KIND_LABEL[kind] ?: kind

		fun levelOf(kind: String): String = LEVEL_OF_KIND[kind] ?: "INFO"

		fun priorityOf(kind: String): Int = KIND_PRIORITY[kind] ?: 99
	}

	/** 半开区间；结束时刻不晚于开始时刻视为跨午夜，+1 天 */
	fun windowOf(date: LocalDate, startText: String, endText: String): Window {
		val start = HandShiftValidator.parseClock(startText) ?: LocalTime.MIDNIGHT
		val end = HandShiftValidator.parseClock(endText) ?: LocalTime.MIDNIGHT
		val startAt = date.atTime(start)
		var endAt = date.atTime(end)
		if (!endAt.isAfter(startAt)) endAt = endAt.plusDays(1)
		return Window(startAt, endAt, SOURCE_SNAPSHOT)
	}

	/** 优先读 ext_properties 快照；缺失才按当前模板推导 */
	fun windowOfShift(
		shift: HandJdbcRepository.ShiftRow,
		startText: String?,
		endText: String?,
	): Window {
		val root = parseExt(shift.extProperties)
		if (root != null) {
			for (node in listOf(root.path("focus"), root)) {
				val s = node.path("windowStart").asText("").trim()
				val e = node.path("windowEnd").asText("").trim()
				if (s.isEmpty() || e.isEmpty()) continue
				val start = parseTime(s) ?: continue
				val end = parseTime(e) ?: continue
				if (end.isAfter(start)) return Window(start, end, SOURCE_SNAPSHOT)
			}
		}
		if (!startText.isNullOrBlank() && !endText.isNullOrBlank()) {
			return windowOf(shift.shiftDate, startText, endText).copy(source = SOURCE_DERIVED)
		}
		val dayStart = shift.shiftDate.atStartOfDay()
		return Window(dayStart, dayStart.plusDays(1), SOURCE_DERIVED)
	}

	/** 建单时写窗口快照（此时无其它键） */
	fun initWindow(
		shiftId: Long,
		shiftDate: LocalDate,
		startText: String,
		endText: String,
	) {
		val w = windowOf(shiftDate, startText, endText)
		val root = mapper.createObjectNode()
		root.put("windowStart", w.start.toString())
		root.put("windowEnd", w.end.toString())
		root.put("windowSource", SOURCE_SNAPSHOT)
		hands.updateExtProperties(shiftId, mapper.writeValueAsString(root))
	}

	fun aggregate(wardCodes: List<String>, window: Window): AggregateResult {
		if (wardCodes.isEmpty()) return AggregateResult(emptyList(), 0)
		var skipped = 0
		val rows = ArrayList<HandFocusJdbcRepository.FocusRow>()

		fun addAll(list: List<HandFocusJdbcRepository.FocusRow>) {
			for (row in list) {
				if (row.occurredAt == null) {
					skipped++
					continue
				}
				rows += row
			}
		}

		addAll(focusRepo.findVisitEvents(wardCodes, window.start, window.end))
		addAll(focusRepo.findSurgeries(wardCodes, window.start, window.end))
		addAll(focusRepo.findCriticalTasks(wardCodes, window.start, window.end))
		addAll(
			adverseEvents.findFocusEvents(wardCodes, window.start, window.end).map {
				HandFocusJdbcRepository.FocusRow(
					kind = "ADVERSE",
					occurredAt = it.occurredAt,
					title = "不良事件",
					detail = if (it.severity.isNotEmpty()) "${it.title}（${it.severity} 级）" else it.title,
					bedNo = it.bedNo,
					patientName = it.patientName,
					cureNo = it.cureNo,
					visitId = it.visitId,
					sourceRef = it.eventNo,
				)
			},
		)
		addAll(focusRepo.findRiskChanges(wardCodes, window.start, window.end))

		for (v in focusRepo.findVitalRecords(wardCodes, window.start, window.end)) {
			val at = v.recordTime
			if (at == null) {
				skipped++
				continue
			}
			val temp = v.tempValue
			if (temp != null && (temp >= TEMP_HIGH || temp <= TEMP_LOW)) {
				rows += HandFocusJdbcRepository.FocusRow(
					kind = "VITAL",
					occurredAt = at,
					title = "体温异常",
					detail = "体温 ${trimNumber(temp)} ℃",
					bedNo = v.bedNo,
					patientName = v.patientName,
					cureNo = v.cureNo,
					visitId = v.visitId,
					sourceRef = v.recordId,
				)
			}
			val pulse = v.pulseValue
			if (pulse != null && (pulse >= PULSE_HIGH || pulse <= PULSE_LOW)) {
				rows += HandFocusJdbcRepository.FocusRow(
					kind = "VITAL",
					occurredAt = at,
					title = "脉搏异常",
					detail = "脉搏 ${trimNumber(pulse)} 次/分",
					bedNo = v.bedNo,
					patientName = v.patientName,
					cureNo = v.cureNo,
					visitId = v.visitId,
					sourceRef = v.recordId,
				)
			}
		}

		addAll(focusRepo.findPendingOrders(wardCodes, window.end))
		val overdueTo = minOf(window.end, LocalDateTime.now())
		if (overdueTo.isAfter(window.start)) {
			addAll(focusRepo.findOverdueTasks(wardCodes, window.start, overdueTo))
		}

		for (io in focusRepo.findIoDays(wardCodes, window.start.toLocalDate())) {
			val at = io.recordTime
			val intake = io.intakeValue
			val output = io.outputValue
			if (at == null || intake == null || output == null) {
				skipped++
				continue
			}
			if (output > intake) {
				rows += HandFocusJdbcRepository.FocusRow(
					kind = "IO_NEGATIVE",
					occurredAt = at,
					title = "出入量负平衡",
					detail = "入 ${trimNumber(intake)} / 出 ${trimNumber(output)} ml",
					bedNo = io.bedNo,
					patientName = io.patientName,
					cureNo = io.cureNo,
					visitId = io.visitId,
					sourceRef = io.recordId,
				)
			}
		}

		return AggregateResult(orderAndCap(rows.map { it.toVo() }), skipped)
	}

	/** 写快照：根键保留，覆盖 window* 与 focus */
	fun writeSnapshot(
		shift: HandJdbcRepository.ShiftRow,
		user: LoginUser,
		window: Window,
		result: AggregateResult,
		now: LocalDateTime = LocalDateTime.now(),
	) {
		val root = parseExt(shift.extProperties) ?: mapper.createObjectNode()
		root.put("windowStart", window.start.toString())
		root.put("windowEnd", window.end.toString())
		root.put("windowSource", SOURCE_SNAPSHOT)
		val focus = root.putObject("focus")
		focus.put("generatedAt", now.toString())
		focus.put("generatedBy", user.name)
		focus.put("windowStart", window.start.toString())
		focus.put("windowEnd", window.end.toString())
		focus.put("skipped", result.skipped)
		val arr = focus.putArray("items")
		for (item in result.items) {
			val obj = arr.addObject()
			obj.put("kind", item.kind)
			obj.put("level", item.level)
			obj.put("occurredAt", item.occurredAt)
			obj.put("title", item.title)
			obj.put("detail", item.detail)
			obj.put("bedNo", item.bedNo)
			obj.put("patientName", item.patientName)
			obj.put("cureNo", item.cureNo)
			obj.put("visitId", item.visitId)
			obj.put("sourceRef", item.sourceRef)
		}
		hands.updateExtProperties(shift.id, mapper.writeValueAsString(root))
	}

	/** 是否已有定格快照（供交班确认时判断是否需补写） */
	fun hasSnapshot(shift: HandJdbcRepository.ShiftRow): Boolean =
		(parseExt(shift.extProperties)?.path("focus")?.isObject == true)

	/** 读快照；无 focus 节点返回 null（老单据或未生成） */
	fun readSnapshot(shift: HandJdbcRepository.ShiftRow, fallback: Window): SnapshotResult? {
		val root = parseExt(shift.extProperties) ?: return null
		val focus = root.path("focus")
		if (!focus.isObject) return null
		val start = parseTime(focus.path("windowStart").asText("")) ?: fallback.start
		val end = parseTime(focus.path("windowEnd").asText("")) ?: fallback.end
		val window = Window(start, end, SOURCE_SNAPSHOT)
		val items = ArrayList<HandFocusItemVo>()
		val arr = focus.path("items")
		if (arr.isArray) {
			for (node in arr) {
				val kind = node.path("kind").asText("").trim()
				if (kind.isEmpty()) continue
				items += HandFocusItemVo(
					kind = kind,
					kindLabel = labelOf(kind),
					level = node.path("level").asText(levelOf(kind)),
					occurredAt = textOrNull(node.path("occurredAt")),
					title = node.path("title").asText(""),
					detail = node.path("detail").asText(""),
					bedNo = node.path("bedNo").asText(""),
					patientName = node.path("patientName").asText(""),
					cureNo = node.path("cureNo").asText(""),
					visitId = node.path("visitId").asLong().takeIf { it > 0 },
					sourceRef = textOrNull(node.path("sourceRef")),
				)
			}
		}
		return SnapshotResult(
			window = window,
			generatedAt = textOrNull(focus.path("generatedAt")),
			generatedBy = textOrNull(focus.path("generatedBy")),
			skipped = focus.path("skipped").asInt(0),
			items = items,
		)
	}

	private fun orderAndCap(items: List<HandFocusItemVo>): List<HandFocusItemVo> {
		return items
			.groupBy { it.kind }
			.flatMap { (_, list) ->
				list.sortedWith(
					compareByDescending<HandFocusItemVo> { it.occurredAt ?: "" },
				).take(MAX_PER_KIND)
			}
			.sortedWith(
				compareBy<HandFocusItemVo> { priorityOf(it.kind) }
					.thenByDescending { it.occurredAt ?: "" }
					.thenBy { it.title },
			)
	}

	private fun HandFocusJdbcRepository.FocusRow.toVo(): HandFocusItemVo {
		return HandFocusItemVo(
			kind = kind,
			kindLabel = labelOf(kind),
			level = levelOf(kind),
			occurredAt = occurredAt?.toString(),
			title = title,
			detail = detail,
			bedNo = bedNo.orEmpty(),
			patientName = patientName.orEmpty(),
			cureNo = cureNo.orEmpty(),
			visitId = visitId,
			sourceRef = sourceRef,
		)
	}

	private fun textOrNull(node: JsonNode): String? {
		if (node.isMissingNode || node.isNull) return null
		val text = node.asText("").trim()
		return text.ifEmpty { null }
	}

	private fun parseExt(raw: String?): ObjectNode? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		return try {
			val node: JsonNode = mapper.readTree(text)
			node as? ObjectNode
		} catch (_: Exception) {
			null
		}
	}

	private fun parseTime(text: String): LocalDateTime? {
		val raw = text.trim()
		if (raw.isEmpty()) return null
		return try {
			LocalDateTime.parse(raw)
		} catch (_: DateTimeParseException) {
			try {
				LocalDateTime.parse(raw, FLEX_TIME_FMT)
			} catch (_: Exception) {
				null
			}
		}
	}

	private fun trimNumber(v: BigDecimal): String =
		v.stripTrailingZeros().toPlainString()
}
