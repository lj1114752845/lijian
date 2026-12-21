package com.ljq.nursing.modules.bedside.infra

import java.time.Instant

/** 床旁流程步骤：category + action 直接对应标准出站契约。 */
data class BedsideFlowStepRow(
	val id: String,
	val category: String,
	val flowVersion: Int,
	val action: String,
	val actionName: String,
	val stepType: String,
	val isEntry: Boolean,
	val sortNo: Int,
	val required: Boolean,
	val enabled: Boolean,
	val scanJson: String?,
	val uiOptions: String?,
	val hisWriteback: Boolean,
	val name: String?,
	val remark: String?,
	val createTime: Instant?,
	val updateTime: Instant?,
)
