package com.ljq.nursing.modules.vital.application.write

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.vital.api.dto.CreateVitalRequest
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.api.dto.VitalDayValueDto
import com.ljq.nursing.modules.vital.api.dto.VitalEntryModeVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.vital.application.VitalBoundSupport
import com.ljq.nursing.modules.vital.application.VitalDayItemService
import com.ljq.nursing.modules.vital.application.VitalPolicyMeta
import com.ljq.nursing.modules.vital.application.VitalService
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 体征写入规则：编辑窗、未来时间、必填项与配置数值范围。 */
object VitalWritePolicy {
	fun assertSlotEditable(recordTime: Instant, sysConfig: SysConfigService) {
		val hours = VitalPolicyMeta.editWindowHours(sysConfig)
		val now = Instant.now()
		if (recordTime.isAfter(now)) {
			throw BizException.badRequest("体征时间不能晚于当前时间")
		}
		if (!VitalPolicyMeta.isSlotEditable(recordTime, now, hours)) {
			throw BizException.badRequest("超出修改时限（近${hours}小时）")
		}
	}

	fun assertDayEditable(recordDate: LocalDate, sysConfig: SysConfigService) {
		val hours = VitalPolicyMeta.editWindowHours(sysConfig)
		val nowLocal = Instant.now().atZone(VitalService.ZONE).toLocalDate()
		if (recordDate.isAfter(nowLocal)) {
			throw BizException.badRequest("日项目日期不能晚于今天")
		}
		val notBeforeLocal = Instant.now().minus(hours.toLong(), ChronoUnit.HOURS)
			.atZone(VitalService.ZONE).toLocalDate()
		if (!VitalPolicyMeta.isDayEditable(recordDate, notBeforeLocal, nowLocal)) {
			throw BizException.badRequest("超出修改时限（近${hours}小时）")
		}
	}

	fun assertSlotEntryPresent(hasData: Boolean, remark: String?) {
		if (!hasData && remark == null) {
			throw BizException.badRequest("请至少录入一项体征后再保存")
		}
	}

	fun assertDayEntryPresent(hasAny: Boolean) {
		if (!hasAny) {
			throw BizException.badRequest("请至少录入一项日项目后再保存")
		}
	}

	fun assertChartBounds(req: CreateVitalRequest, chartBy: Map<String, VitalSignItemVo>) {
		fun bound(code: String, label: String, value: BigDecimal?) {
			val cfg = chartBy[code] ?: return
			VitalBoundSupport.assertInRange(label, value, cfg.valueMin, cfg.valueMax)
		}
		fun boundInt(code: String, label: String, value: Int?) {
			val cfg = chartBy[code] ?: return
			VitalBoundSupport.assertInRange(label, value, cfg.valueMin, cfg.valueMax)
		}
		bound(VitalService.CODE_TEMP, "体温", req.temperature)
		bound(VitalService.CODE_TEMP, "体温2", req.temperature2)
		boundInt(VitalService.CODE_PULSE, "脉搏", req.pulse)
		boundInt(VitalService.CODE_RESP, "呼吸", req.respiration)
		boundInt(VitalService.CODE_HR, "心率", req.heartRate)
		bound(VitalService.CODE_PAIN, "疼痛", req.painScore)
		bound(VitalService.CODE_PAIN, "疼痛(后)", req.painScoreAfter)
		boundInt(VitalService.CODE_BP, "收缩压", req.sbp)
		boundInt(VitalService.CODE_BP, "舒张压", req.dbp)
	}

	fun assertExtraBounds(
		extras: Map<String, VitalDayValueDto>,
		extraBy: Map<String, VitalSignItemVo>,
	) {
		for ((code, row) in extras) {
			val cfg = extraBy[code] ?: continue
			if (!row.value.isNullOrBlank()) {
				VitalBoundSupport.assertInRange(
					cfg.name,
					VitalBoundSupport.parseNumber(row.value),
					cfg.valueMin,
					cfg.valueMax,
				)
			}
		}
	}

	fun assertDayBounds(
		byCode: Map<String, VitalDayValueDto>,
		catalog: Map<String, VitalDayItemVo>,
	) {
		for ((code, row) in byCode) {
			val cfg = catalog[code] ?: continue
			if (cfg.widget != VitalDayItemService.WIDGET_NUMBER) continue
			if (row.value.isNullOrBlank()) continue
			VitalBoundSupport.assertInRange(
				cfg.name,
				VitalBoundSupport.parseNumber(row.value),
				cfg.valueMin,
				cfg.valueMax,
			)
		}
	}

	/** 校验并规范化录入模式；未知/停用则回落默认（第一个）。 */
	fun resolveEntryMode(raw: String?, metadata: MetadataJdbcRepository): String {
		val modes = metadata.findEnabled(VitalService.META_ENTRY_MODE)
			.map { VitalEntryModeVo(code = it.code.trim().uppercase(), name = it.name.trim()) }
			.filter { it.code.isNotEmpty() }
			.ifEmpty { VitalService.DEFAULT_ENTRY_MODES }
		val code = raw?.trim()?.uppercase().orEmpty()
		return modes.firstOrNull { it.code == code }?.code ?: modes.first().code
	}
}
