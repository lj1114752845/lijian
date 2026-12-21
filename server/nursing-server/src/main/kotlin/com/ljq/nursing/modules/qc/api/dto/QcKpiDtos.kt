package com.ljq.nursing.modules.qc.api.dto

import java.math.BigDecimal

data class EnsureQcKpiPeriodRequest(
	/** WEEK / MONTH / QUARTER / YEAR */
	val periodType: String = "MONTH",
	/** 周 YYYY-Www / 月 YYYY-MM / 季 YYYY-Qn / 年 YYYY */
	val periodKey: String = "",
	val wardCode: String = "",
	/** 空 = 全部启用指标；非空 = 仅核算这些启用码 */
	val indicatorCodes: List<String> = emptyList(),
)

data class AdjustQcKpiValueRequest(
	val numerator: BigDecimal? = null,
	val denominator: BigDecimal? = null,
	val note: String? = null,
)

data class UpsertQcKpiTargetRequest(
	val indicatorCode: String = "",
	val wardCode: String? = null,
	val targetValue: BigDecimal = BigDecimal.ZERO,
	val remark: String? = null,
)

data class UpsertQcKpiIndicatorRequest(
	val code: String = "",
	val name: String = "",
	val unitCode: String = "PER_MILL",
	val unitLabel: String? = null,
	val multiplier: BigDecimal? = null,
	val rateScale: Int = 6,
	val direction: String = "DOWN",
	val enabled: Boolean = true,
	val sortOrder: Int = 100,
	val description: String? = null,
	/** 核算存储过程（输出 indicator_code/numerator/denominator） */
	val calcProc: String = "usp_qc_kpi_calc",
)

data class QcKpiIndicatorVo(
	val code: String,
	val label: String,
	val unit: String,
	val unitLabel: String,
	val formulaNote: String,
	val multiplier: BigDecimal? = null,
	val rateScale: Int? = null,
	val direction: String? = null,
	val enabled: Boolean = true,
	val sortOrder: Int? = null,
	val calcProc: String? = null,
	val formulaRev: Int? = null,
)

data class QcKpiValueVo(
	val id: Long,
	val periodId: Long,
	val indicatorCode: String,
	val indicatorName: String,
	val numerator: BigDecimal,
	val denominator: BigDecimal,
	val rate: BigDecimal?,
	val unit: String,
	val unitLabel: String,
	val source: String,
	val sourceLabel: String,
	val autoNumerator: BigDecimal?,
	val autoDenominator: BigDecimal?,
	val targetValue: BigDecimal?,
	val alert: Boolean,
	val calcStatus: String = "OK",
	val errorMessage: String? = null,
	val note: String?,
)

data class QcKpiPeriodVo(
	val id: Long,
	val periodType: String,
	val periodTypeLabel: String,
	val periodKey: String,
	val rangeFrom: String,
	val rangeTo: String,
	val wardCode: String,
	val wardName: String?,
	val status: String,
	val statusLabel: String,
	val indicatorCodes: List<String> = emptyList(),
	val remark: String?,
	val confirmedAt: String?,
	val confirmedBy: String?,
	val confirmedName: String?,
	val createTime: String?,
	val alertCount: Int = 0,
	/** 本周期指标行数；列表接口不带 values 时仍返回，供卡片「指标 N」展示。 */
	val valueCount: Int = 0,
	val values: List<QcKpiValueVo> = emptyList(),
)

data class QcKpiTargetVo(
	val id: Long,
	val indicatorCode: String,
	val indicatorName: String?,
	val wardCode: String?,
	val targetValue: BigDecimal,
	val enabled: Boolean,
	val remark: String?,
)

data class QcKpiAlertVo(
	val valueId: Long,
	val periodId: Long,
	val periodType: String,
	val periodTypeLabel: String,
	val periodKey: String,
	val wardCode: String,
	val wardName: String?,
	val indicatorCode: String,
	val indicatorName: String,
	val rate: BigDecimal?,
	val unit: String,
	val unitLabel: String,
	val targetValue: BigDecimal?,
	val numerator: BigDecimal,
	val denominator: BigDecimal,
)
