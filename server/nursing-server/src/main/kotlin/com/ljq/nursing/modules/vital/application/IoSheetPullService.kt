package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.vital.api.dto.VitalIoLineVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoListVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoPullVo
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 出入量文书 → 体温单：按时间项 field_code 筛窗，字段由 EXTRACT.IO_LINE 抽取。
 */
@Service
class IoSheetPullService(
	private val sheets: SheetAssessmentJdbcRepository,
	private val sysConfig: SysConfigService,
	private val sheetExtract: com.ljq.nursing.modules.sheet.application.extract.SheetExtractService,
) {
	private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

	fun listInRange(cureNo: String, fromInclusive: Instant, toExclusive: Instant): VitalIoListVo {
		if (!fromInclusive.isBefore(toExclusive)) {
			throw BizException.badRequest("时间区间无效：开始须早于结束")
		}
		val maxDays = 31L
		if (ChronoUnit.DAYS.between(fromInclusive, toExclusive) > maxDays) {
			throw BizException.badRequest("时间区间最长 $maxDays 天")
		}
		val cfg = VitalIoPullConfig.load(sysConfig)
		// 未配置表达式 = 整体不可用；单行抽取空/失败则跳过该行
		if (sheetExtract.expressionOrNull(
				com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys.EXTRACT_IO_LINE,
			) == null
		) {
			throw BizException.badRequest("未配置 EXTRACT.IO_LINE")
		}
		val records = sheets.findByCureNoBizTimeWindow(
			cureNo = cureNo.trim(),
			sheetCode = cfg.sheetCode,
			fromInclusive = fromInclusive,
			toExclusive = toExclusive,
			timeFieldCode = cfg.timeFieldCode,
		)
		val details = sheets.findDetailsForRecords(records.map { it.id }).groupBy { it.recordId }
		val lines = records.mapNotNull { rec ->
			val ctxCells = linkedMapOf<String, Map<String, Any?>>()
			for (d in details[rec.id].orEmpty()) {
				val code = d.fieldCode.trim()
				if (code.isEmpty()) continue
				ctxCells[code] = linkedMapOf(
					"value" to d.value?.trim()?.ifBlank { null },
					"text" to d.text?.trim()?.ifBlank { null },
					"mappingCode" to d.mappingCode,
				)
			}
			val extractCtx = com.ljq.nursing.modules.sheet.application.extract.SheetExtractContext.build(
				sheetCode = rec.sheetCode,
				recordId = rec.id,
				cureNo = cureNo,
				score = null,
				cells = ctxCells,
			)
			val ex = sheetExtract.extractIoLine(extractCtx) ?: return@mapNotNull null
			toLine(rec, ex)
		}
		return VitalIoListVo(
			sheetCode = cfg.sheetCode,
			from = fromInclusive.toString(),
			to = toExclusive.toString(),
			lines = lines,
			intakeMl = sum(lines.map { it.intakeMl }),
			outputMl = sum(lines.map { it.outputMl }),
			urineVolumeMl = sum(lines.map { it.urineMl }),
			stool = lastText(lines.map { it.stool }),
			drainageMl = sum(lines.map { it.drainageMl }),
		)
	}

	/** 周视图底栏：自然日 [D, D+1) 窗内有合计字段的行加总。 */
	fun summarizeDays(cureNo: String, dates: List<LocalDate>): Map<LocalDate, VitalIoPullVo> {
		if (dates.isEmpty()) return emptyMap()
		return dates.associateWith { date ->
			val from = date.atStartOfDay(zone).toInstant()
			val to = date.plusDays(1).atStartOfDay(zone).toInstant()
			val list = listInRange(cureNo, from, to)
			val selected = list.lines.filter { it.defaultSelected }
			val intake = sum(selected.map { it.intakeMl })
			val output = sum(selected.map { it.outputMl })
			val urine = sum(selected.map { it.urineMl })
			val stool = lastText(selected.map { it.stool })
			val drainage = sum(selected.map { it.drainageMl })
			VitalIoPullVo(
				sheetCode = list.sheetCode,
				date = date.toString(),
				source = if (selected.isEmpty()) SOURCE_EMPTY else SOURCE_LIST,
				intakeMl = intake,
				outputMl = output,
				urineVolumeMl = urine,
				stool = stool,
				drainageMl = drainage,
				hint = if (selected.isEmpty()) "该日无出入量合计" else "主表时间窗内合计行",
			)
		}
	}

	fun preview(cureNo: String, date: LocalDate): VitalIoPullVo =
		summarizeDays(cureNo, listOf(date)).getValue(date)

	private fun toLine(
		rec: SheetAssessmentJdbcRepository.RecordRow,
		ex: Map<String, String?>,
	): VitalIoLineVo? {
		fun f(key: String): String? = ex[key]?.trim()?.ifBlank { null }
		val intake = decimal(f("totalIn"))
		val output = decimal(f("totalOut"))
		val urine = decimal(f("urine"))
		val stool = f("stool")
		val drainage = decimal(f("drainage"))
		if (intake == null && output == null && urine == null && stool == null && drainage == null) return null
		val biz = innerBizTime(f("recTime"), rec.submitTime)
		return VitalIoLineVo(
			recordId = rec.id,
			sheetCode = rec.sheetCode,
			status = rec.status,
			bizTime = biz,
			createName = rec.createName,
			intakeMl = intake,
			outputMl = output,
			urineMl = urine,
			stool = stool,
			drainageMl = drainage,
			defaultSelected = true,
		)
	}

	private fun innerBizTime(timeRaw: String?, submitTime: Instant?): Instant? {
		val raw = timeRaw?.trim().orEmpty()
		if (raw.isNotEmpty()) {
			val local =
				runCatching { java.time.LocalDateTime.parse(raw, FMT_DT_SEC) }.getOrNull()
					?: runCatching { java.time.LocalDateTime.parse(raw, FMT_DT_MIN) }.getOrNull()
					?: runCatching { java.time.LocalDateTime.parse(raw) }.getOrNull()
					?: runCatching { LocalDate.parse(raw).atStartOfDay() }.getOrNull()
			if (local != null) return local.atZone(zone).toInstant()
		}
		return submitTime
	}

	companion object {
		const val SOURCE_EMPTY = "EMPTY"
		const val SOURCE_LIST = "LIST"
		private val FMT_DT_SEC = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
		private val FMT_DT_MIN = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

		private fun decimal(raw: String?): BigDecimal? {
			val s = raw?.trim().orEmpty().replace(",", "")
			if (s.isEmpty()) return null
			return s.toBigDecimalOrNull()
		}

		private fun sum(values: List<BigDecimal?>): BigDecimal? {
			val nums = values.filterNotNull()
			if (nums.isEmpty()) return null
			return nums.reduce { a, b -> a.add(b) }
		}

		private fun lastText(values: List<String?>): String? =
			values.mapNotNull { it?.trim()?.ifBlank { null } }.lastOrNull()
	}
}
