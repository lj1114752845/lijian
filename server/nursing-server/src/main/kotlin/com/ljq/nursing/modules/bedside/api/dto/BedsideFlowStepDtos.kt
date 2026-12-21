package com.ljq.nursing.modules.bedside.api.dto

import java.time.Instant

/** 平台：床旁流程步骤行。 */
data class BedsideFlowStepVo(
	val id: String,
	val category: String,
	val flowVersion: Int,
	val action: String,
	val actionName: String,
	val stepType: String,
	/** 独立入口：不参与主链推进，由页面按钮单独触发（可与文书/执行类型组合）。 */
	val isEntry: Boolean = false,
	val sortNo: Int,
	val required: Boolean,
	val enabled: Boolean,
	/** 扫码步骤数组（与库 scan_json 一致）。 */
	val scan: List<Map<String, Any?>> = emptyList(),
	val uiOptions: Map<String, Any?> = emptyMap(),
	/** 执行前是否必须取得 HIS 明确 ACK。 */
	val hisWriteback: Boolean = false,
	val name: String? = null,
	val remark: String? = null,
	val updateTime: Instant? = null,
)

/** 平台：新增/更新流程步骤；传 id 时按行更新（可改动作编码），否则按 category + flow_version + action 新增。 */
data class BedsideFlowStepUpsertRequest(
	val id: String? = null,
	val category: String? = null,
	val flowVersion: Int = 1,
	val action: String,
	val actionName: String,
	val stepType: String = "EXEC",
	/** 勾选后该步骤为独立入口，不参与主链推进。 */
	val isEntry: Boolean = false,
	val sortNo: Int = 10,
	val required: Boolean = false,
	val enabled: Boolean = true,
	val scan: List<Map<String, Any?>>? = null,
	val uiOptions: Map<String, Any?>? = null,
	val hisWriteback: Boolean = false,
	val name: String? = null,
	val remark: String? = null,
)
