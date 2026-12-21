package com.ljq.nursing.modules.transfusion.api.dto

import com.ljq.nursing.modules.bedside.application.BedsideProof
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import java.time.Instant

data class TransfusionVo(
	val id: String,
	val transfusionNo: String,
	val requestNo: String? = null,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val bedNo: String? = null,
	val patientName: String? = null,
	val sex: String? = null,
	val ageText: String? = null,
	val productSummary: String? = null,
	val totalVolume: String? = null,
	val status: String,
	val category: String,
	val flowVersion: Int,
	val startedAt: Instant? = null,
	val endedAt: Instant? = null,
	val reactionFlag: Boolean = false,
)

data class BloodBagVo(
	val id: String,
	val transfusionId: String,
	val transfusionNo: String,
	val category: String,
	val requestNo: String? = null,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val bedNo: String? = null,
	val patientName: String? = null,
	val sex: String? = null,
	val ageText: String? = null,
	val transfusionStatus: String,
	/** 病例级摘要，供 UI 按「一次输血」分组展示。 */
	val productSummary: String? = null,
	val totalVolume: String? = null,
	val transfusionStartedAt: Instant? = null,
	val transfusionEndedAt: Instant? = null,
	val bagNo: String,
	val donationCode: String? = null,
	val issueNo: String? = null,
	val outStoreNo: String? = null,
	val productCode: String? = null,
	val productName: String,
	val abo: String? = null,
	val rh: String? = null,
	val volumeText: String? = null,
	val expireAt: Instant? = null,
	val crossmatchResult: String? = null,
	val receptorAbo: String? = null,
	val receptorRh: String? = null,
	/** 结论码(WorkStatus)：-1 未走完 / 1 已完成 / 2 未执行取消 / 3 执行中作废。 */
	val status: Int,
	/** 环节（时间戳推导，不落库）：ISSUED/RECEIVED/STARTED/ENDED/RETURNED，供界面显示走到哪一步。 */
	val stage: String,
	val currentAction: String? = null,
	val issueTime: Instant? = null,
	val receivedAt: Instant? = null,
	val startedAt: Instant? = null,
	val endedAt: Instant? = null,
	val returnedAt: Instant? = null,
	/** 下一步动态动作；空=无可执行动作。 */
	val nextAction: String? = null,
	/** 下一步动作类型：EXEC/TOUR/RECORD；RECORD 由前端打开 nextSheetCode 文书后完成。 */
	val nextActionType: String? = null,
	/** 下一步动作名称（配置名），用于按钮文案与文书标题。 */
	val nextActionName: String? = null,
	/** 本次输血病例是否已标记输血反应。 */
	val reactionFlag: Boolean = false,
	val beforeComplete: List<Map<String, Any?>> = emptyList(),
	/** 当前待办动作是否需要双人核对（START 由 START 步 requireSecondCheck 派生缺省 true；其余看当前步配置）。 */
	val requireSecondCheck: Boolean = false,
	/** 血袋核收动作是否启用；停用时不生成 ISSUE 核对、发血直接可开始。 */
	val receiveEnabled: Boolean = true,
	/** 观察类动作的配置时长（分钟），用于 UI 名称/到期提示。 */
	val nextIntervalMinutes: Int? = null,
	/** 文书动作关联的文书码（ui_options.sheetCode），任意 RECORD 类型节点都会返回。 */
	val nextSheetCode: String? = null,
	/** 当前血袋可用的独立入口（不推进主链），如输血反应。 */
	val entries: List<BloodFlowEntryVo> = emptyList(),
	/** HIS 下发输血任务携带的计划输血时间。 */
	val planTime: Instant? = null,
)

/** 独立入口（流程配置 is_entry=1）：只做单次操作，不占主链位置；可同时是文书步骤。 */
data class BloodFlowEntryVo(
	val action: String,
	val actionName: String,
	/** 需要打开的文书码；空=由前端跳转专用页面（如批量核对）。 */
	val sheetCode: String? = null,
	val sortNo: Int = 0,
)

data class BloodCheckVo(
	val id: String,
	val transfusionId: String,
	val bagId: String,
	val checkType: String,
	/** 结论码(WorkStatus)：-1 待核对 / 1 已核对 / 5 未通过（可重做）/ 2 已取消。 */
	val status: Int,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	val wardCode: String? = null,
	val title: String,
	val barcode: String? = null,
	val issueNo: String? = null,
	val checkBy: String? = null,
	val checkName: String? = null,
	val otherBy: String? = null,
	val otherName: String? = null,
	val checkTime: Instant? = null,
	val result: String? = null,
	val remark: String? = null,
	val beforeComplete: List<Map<String, Any?>> = emptyList(),
	val planTime: Instant? = null,
	val dueTime: Instant? = null,
	val endedAt: Instant? = null,
)

data class BloodEventVo(
	val id: String,
	val transfusionId: String,
	val bagId: String? = null,
	val category: String,
	val action: String,
	val actionName: String,
	val eventAt: Instant,
	val operEmpNo: String? = null,
	val operName: String? = null,
	val otherEmpNo: String? = null,
	val otherName: String? = null,
	val payload: Map<String, Any?>? = null,
	val outboundStatus: String,
	val requestId: String,
)

data class TransfusionDetailVo(
	val transfusion: TransfusionVo,
	val bags: List<BloodBagVo> = emptyList(),
	val checks: List<BloodCheckVo> = emptyList(),
	val events: List<BloodEventVo> = emptyList(),
	/** 启用或已执行但停用的主链候选；客户端按当前血袋事件过滤停用候选。 */
	val flowSteps: List<BloodFlowStepVo> = emptyList(),
	/** 启用或已执行但停用的独立入口候选；不参与主链，不代表可执行。 */
	val entries: List<BloodFlowStepVo> = emptyList(),
)

data class BloodFlowStepVo(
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
	val scan: List<Map<String, Any?>> = emptyList(),
	val uiOptions: Map<String, Any?>? = null,
	/** true=执行前必须取得 HIS 明确 ACK；false=只记 LOCAL。 */
	val hisWriteback: Boolean = false,
)

data class BloodCheckCompleteRequest(
	val proofs: List<BedsideProof>? = null,
	val remark: String? = null,
)

data class BloodBedsideCheckRequest(
	val proofs: List<BedsideProof>? = null,
	val remark: String? = null,
)

data class BloodExecRequest(
	@field:Size(max = 50)
	val proofs: List<@Valid BedsideProof>? = null,
	val remark: String? = null,
	val vitals: Map<String, Any?>? = null,
	val payload: Map<String, Any?>? = null,
)

data class BloodFlowStepUpsertRequest(
	/** 传 id 时按行更新（可改动作编码），否则按 category + flow_version + action 新增。 */
	val id: String? = null,
	val category: String = "BLOOD",
	val flowVersion: Int = 1,
	val action: String,
	val actionName: String,
	val stepType: String,
	/** 勾选后该步骤为独立入口，不参与主链推进。 */
	val isEntry: Boolean = false,
	val sortNo: Int,
	val required: Boolean = false,
	val enabled: Boolean = true,
	val scan: List<Map<String, Any?>>? = null,
	val uiOptions: Map<String, Any?>? = null,
	val hisWriteback: Boolean = false,
	val name: String? = null,
	val remark: String? = null,
)

data class BloodExecResultVo(
	val bagId: String,
	/** 结论码(WorkStatus)：末步执行成功即 1。 */
	val status: Int,
	/** 执行后的环节。 */
	val stage: String,
	val currentAction: String? = null,
	val completed: Boolean = false,
)

data class BloodVerifierCandidateVo(
	val empNo: String,
	val name: String,
)
