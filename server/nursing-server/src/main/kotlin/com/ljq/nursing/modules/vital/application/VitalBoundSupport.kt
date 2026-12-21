package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.exception.BizException
import java.math.BigDecimal

/** 体征/日项目数值上下限：仅当配置了 min/max 时校验。 */
object VitalBoundSupport {
	fun assertInRange(
		label: String,
		value: BigDecimal?,
		min: BigDecimal?,
		max: BigDecimal?,
	) {
		if (value == null) return
		if (min != null && value < min) {
			throw BizException.badRequest("$label 不能小于 $min")
		}
		if (max != null && value > max) {
			throw BizException.badRequest("$label 不能大于 $max")
		}
	}

	fun assertInRange(
		label: String,
		value: Int?,
		min: BigDecimal?,
		max: BigDecimal?,
	) {
		if (value == null) return
		assertInRange(label, BigDecimal.valueOf(value.toLong()), min, max)
	}

	fun parseNumber(raw: String?): BigDecimal? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return null
		return text.toBigDecimalOrNull()
			?: throw BizException.badRequest("数值格式不正确：$text")
	}

	fun normalizeBoundPair(min: BigDecimal?, max: BigDecimal?, label: String) {
		if (min != null && max != null && min > max) {
			throw BizException.badRequest("$label 最小值不能大于最大值")
		}
	}
}
