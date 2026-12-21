package com.ljq.nursing.modules.lookup.api.dto

/** 文书 CE 纸张参数（登录即可读；值来自系统配置）。 */
data class SheetCePageVo(
	/** [上, 右, 下, 左] px */
	val margins: List<Int>,
)
