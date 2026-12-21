package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService

/**
 * 出入量拉数窗口配置。
 * - 文书码：`VITAL/IO_SHEET_CODE`
 * - 业务时点项码：默认 `REC_TIME`（按 **field_code** 关联明细，不读 mapping）
 * - 字段值一律由 `EXTRACT.IO_LINE` JSONata 抽取。
 */
data class VitalIoPullConfig(
	val sheetCode: String,
	val timeFieldCode: String,
) {
	companion object {
		const val DEFAULT_SHEET = "IO_RECORD"
		const val DEFAULT_TIME_FIELD = "REC_TIME"

		fun load(config: SysConfigService): VitalIoPullConfig {
			val g = SysConfigGroups.VITAL
			val sheet = config.getString(g, SysConfigKeys.IO_SHEET_CODE, DEFAULT_SHEET).trim()
			if (sheet.isEmpty()) {
				throw BizException.badRequest("未配置出入量文书码（VITAL/${SysConfigKeys.IO_SHEET_CODE}）")
			}
			// 现行键 IO_MAP_REC_TIME：值为时间项 field_code，默认 REC_TIME
			val timeField = config.getString(
				g,
				SysConfigKeys.IO_MAP_REC_TIME,
				DEFAULT_TIME_FIELD,
			).trim().ifEmpty { DEFAULT_TIME_FIELD }
			return VitalIoPullConfig(sheetCode = sheet, timeFieldCode = timeField)
		}
	}
}
