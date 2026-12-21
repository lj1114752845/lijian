package com.ljq.nursing.modules.bedside.api.dto

import java.time.Instant

/**
 * 扫码匹配结果。
 * 唯一命中时 [id] 有值、[candidates] 为空；同一病人同一条码命中多条的开放作业且无法自动收敛时，
 * [id] 为空、[candidates] 列出全部候选项，由前台选择后再按 id 取详情（不再直接报冲突）。
 */
data class BedsideMatchVo(
	val id: String,
	val category: String,
	val status: Int,
	val currentAction: String?,
	val cureNo: String,
	val title: String,
	val barcode: String?,
	val groupId: String?,
	val currentActionName: String? = null,
	val planTime: Instant? = null,
	val candidates: List<BedsideMatchCandidateVo> = emptyList(),
) {
	/** 是否「匹配到多条、需人工选择」：调用方据此弹候选列表。 */
	val ambiguous: Boolean get() = id.isBlank() && candidates.size > 1
}

/** 候选作业：只带选择所需的辨识信息（类型 / 计划时间 / 当前步骤）。 */
data class BedsideMatchCandidateVo(
	val id: String,
	val category: String,
	val title: String,
	val status: Int,
	val currentAction: String?,
	val currentActionName: String?,
	val planTime: Instant?,
)
