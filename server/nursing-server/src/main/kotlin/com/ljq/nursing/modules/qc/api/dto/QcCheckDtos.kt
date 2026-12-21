package com.ljq.nursing.modules.qc.api.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class QcChecklistItemVo(
	val id: Long,
	val checklistId: Long,
	val content: String,
	val itemRole: String,
	val itemRoleLabel: String,
	val maxScore: Int,
	val required: Boolean,
	val evidenceReqs: List<AdverseEvidenceReqItem> = emptyList(),
	val sortOrder: Int,
)

data class QcChecklistVo(
	val id: Long,
	val code: String,
	val name: String,
	val mode: String,
	val modeLabel: String,
	val standardRef: String?,
	val description: String?,
	val enabled: Boolean,
	val itemCount: Int,
	val items: List<QcChecklistItemVo>? = null,
	val createTime: String?,
	val updateTime: String?,
)

data class SaveQcChecklistItemRequest(
	val id: Long? = null,
	@field:NotBlank @field:Size(max = 500) val content: String,
	/** INSPECT / SELF；纯检查/纯自查表由服务端按 mode 对齐 */
	val itemRole: String? = null,
	val maxScore: Int = 1,
	val required: Boolean = true,
	/** 可选；空表示本条无需交证 */
	val evidenceReqs: List<AdverseEvidenceReqItem> = emptyList(),
	val sortOrder: Int = 0,
)

data class SaveQcChecklistRequest(
	@field:NotBlank @field:Size(max = 32) val code: String,
	@field:NotBlank @field:Size(max = 200) val name: String,
	@field:NotBlank val mode: String,
	@field:Size(max = 200) val standardRef: String? = null,
	@field:Size(max = 1000) val description: String? = null,
	val enabled: Boolean = true,
	val items: List<@Valid SaveQcChecklistItemRequest> = emptyList(),
)

data class QcCheckScoreVo(
	val id: Long,
	val recordId: Long,
	val itemId: Long,
	val itemContent: String,
	val itemRole: String,
	val itemRoleLabel: String,
	val maxScore: Int,
	val required: Boolean,
	val sortOrder: Int,
	val result: String?,
	val resultLabel: String?,
	val score: Int,
	val remark: String?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
)

data class QcCheckIssueVo(
	val id: Long,
	val recordId: Long,
	val itemId: Long?,
	val itemContent: String?,
	val description: String,
	val severity: String,
	val severityLabel: String,
	val ownerEmpNo: String? = null,
	val ownerName: String? = null,
	val dueDate: LocalDate? = null,
	val cureNo: String? = null,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 待整改 / 1 已完成 / 2 已取消。 */
	val status: Int = -1,
	val statusLabel: String = "待整改",
	val doneNote: String? = null,
	val doneAt: String? = null,
	val followupResult: String? = null,
	val followupResultLabel: String? = null,
	val followupNote: String? = null,
	val followupEmpNo: String? = null,
	val followupName: String? = null,
	val followupAt: String? = null,
)

/** 护理端「我的检查整改」/ 质控待办。 */
data class QcCheckIssueTodoVo(
	val id: Long,
	val planId: Long,
	val planNo: String,
	val planTitle: String,
	val planStatus: String,
	val planStatusLabel: String,
	val recordId: Long,
	val description: String,
	val severity: String,
	val severityLabel: String,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val dueDate: LocalDate?,
	val cureNo: String?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 待整改 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val wardCode: String?,
	val wardName: String?,
	val doneNote: String?,
	val followupResult: String? = null,
	val followupResultLabel: String? = null,
	/** 质控打回原因（无效追踪后重开仍保留）。 */
	val followupNote: String? = null,
)

/**
 * 护理端自查条目待办（计划执行人）。
 * [status]：结论码 -1 证据未齐（待交证）/ 1 已交证（计划仍执行中时可回看）。
 */
data class QcCheckItemTodoVo(
	val id: Long,
	val planId: Long,
	val planNo: String,
	val planTitle: String,
	val planStatus: String,
	val planStatusLabel: String,
	val recordId: Long,
	val itemId: Long,
	val itemContent: String,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 待整改 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val wardCode: String?,
	val wardName: String?,
)

/**
 * 护理端检查整改详情：问题台账字段 + 同次检查打分摘要与条目（只读）。
 * 仅责任人本人（或 reserved）可取。
 */
data class QcCheckIssueDetailVo(
	val id: Long,
	val planId: Long,
	val planNo: String,
	val planTitle: String,
	val planStatus: String,
	val planStatusLabel: String,
	val recordId: Long,
	val itemId: Long?,
	val itemContent: String?,
	val description: String,
	val severity: String,
	val severityLabel: String,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val dueDate: LocalDate?,
	val cureNo: String?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 待整改 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val wardCode: String?,
	val wardName: String?,
	val doneNote: String?,
	val doneAt: String? = null,
	val followupResult: String? = null,
	val followupResultLabel: String? = null,
	val followupNote: String? = null,
	val followupEmpNo: String? = null,
	val followupName: String? = null,
	val followupAt: String? = null,
	val scoreGot: Int,
	val scoreMax: Int,
	val passRate: Double?,
	val scores: List<QcCheckScoreVo> = emptyList(),
)

data class QcCheckRecordVo(
	val id: Long,
	val planId: Long,
	val checklistId: Long,
	val status: String,
	val statusLabel: String,
	val scoreGot: Int,
	val scoreMax: Int,
	val passRate: Double?,
	val summary: String?,
	val checkerEmpNo: String?,
	val checkerName: String?,
	val checkedAt: String?,
	val scores: List<QcCheckScoreVo> = emptyList(),
	val issues: List<QcCheckIssueVo> = emptyList(),
)

data class QcCheckPlanVo(
	val id: Long,
	val planNo: String,
	val batchNo: String?,
	val checklistId: Long,
	val checklistCode: String?,
	val checklistName: String?,
	val title: String,
	val wardCode: String?,
	val wardName: String?,
	val deptCode: String?,
	val deptName: String?,
	val plannedDate: String,
	val assigneeEmpNo: String?,
	val assigneeName: String?,
	val status: String,
	val statusLabel: String,
	val remark: String?,
	val createTime: String?,
	val updateTime: String?,
	val record: QcCheckRecordVo? = null,
)

/** 创建时每个病区一条目标：病区 + 执行人（均必填）。 */
data class QcCheckPlanTargetRequest(
	@field:NotBlank @field:Size(max = 64) val wardCode: String,
	@field:NotBlank @field:Size(max = 64) val assigneeEmpNo: String,
	@field:NotBlank @field:Size(max = 100) val assigneeName: String,
)

/**
 * 创建：按 [targets] 拆成多条计划，共享 [CreateQcCheckPlanResult.batchNo]。
 */
data class CreateQcCheckPlanRequest(
	val checklistId: Long,
	@field:NotBlank @field:Size(max = 200) val title: String,
	@field:NotBlank val plannedDate: String,
	@field:NotEmpty val targets: List<@Valid QcCheckPlanTargetRequest>,
	@field:Size(max = 1000) val remark: String? = null,
)

/** 修改单条计划（仍单病区）。 */
data class SaveQcCheckPlanRequest(
	val checklistId: Long,
	@field:NotBlank @field:Size(max = 200) val title: String,
	@field:Size(max = 64) val wardCode: String? = null,
	@field:Size(max = 64) val deptCode: String? = null,
	@field:NotBlank val plannedDate: String,
	@field:Size(max = 64) val assigneeEmpNo: String? = null,
	@field:Size(max = 100) val assigneeName: String? = null,
	@field:Size(max = 1000) val remark: String? = null,
)

data class CreateQcCheckPlanResult(
	val batchNo: String,
	val planIds: List<Long>,
)

/** 开始单条/整组检查；[notifyAssignee]=true 时向计划执行人推送 CHECK_CHANGED(START)。 */
data class StartQcCheckPlanRequest(
	val notifyAssignee: Boolean = false,
)

/** 按批次（检查组）一并开始全部待执行病区计划。 */
data class StartQcCheckBatchRequest(
	@field:NotBlank @field:Size(max = 64) val batchNo: String,
	val notifyAssignee: Boolean = false,
)

data class StartQcCheckResult(
	val batchNo: String?,
	val startedPlanIds: List<Long>,
	val skippedPlanIds: List<Long> = emptyList(),
)

data class QcCheckAssigneeTplItemVo(
	val wardCode: String,
	val wardName: String?,
	val assigneeEmpNo: String,
	val assigneeName: String,
	val sortOrder: Int,
)

data class QcCheckAssigneeTplVo(
	val id: Long,
	val name: String,
	val remark: String?,
	val itemCount: Int,
	val items: List<QcCheckAssigneeTplItemVo> = emptyList(),
	val createTime: String?,
	val updateTime: String?,
)

data class SaveQcCheckAssigneeTplItemRequest(
	@field:NotBlank @field:Size(max = 64) val wardCode: String,
	@field:NotBlank @field:Size(max = 64) val assigneeEmpNo: String,
	@field:NotBlank @field:Size(max = 100) val assigneeName: String,
	val sortOrder: Int = 0,
)

data class SaveQcCheckAssigneeTplRequest(
	@field:NotBlank @field:Size(max = 100) val name: String,
	@field:Size(max = 500) val remark: String? = null,
	@field:NotEmpty val items: List<@Valid SaveQcCheckAssigneeTplItemRequest>,
)

data class SaveQcCheckScoreRequest(
	val itemId: Long,
	val result: String? = null,
	@field:Size(max = 500) val remark: String? = null,
	/**
	 * 检查项在质控端填写的证据模板；自查项由任务回写，此处可空。
	 * Jackson3 对缺省非空 List 会传 null（不走 Kotlin 默认 emptyList），故用可空。
	 */
	val evidenceReqs: List<AdverseEvidenceReqItem>? = null,
	/** key → RecordData（含 details）；值用 Any 以兼容嵌套结构。 */
	val evidenceDataByKey: Map<String, Any?>? = null,
)

data class SaveQcCheckIssueRequest(
	val id: Long? = null,
	val itemId: Long? = null,
	@field:NotBlank @field:Size(max = 1000) val description: String,
	val severity: String = "MINOR",
	@field:Size(max = 64) val ownerEmpNo: String? = null,
	@field:Size(max = 100) val ownerName: String? = null,
	val dueDate: String? = null,
	@field:Size(max = 64) val cureNo: String? = null,
	/** Jackson3：缺省 List 勿用 emptyList() 非空默认，见 SaveQcCheckScoreRequest。 */
	val evidenceReqs: List<AdverseEvidenceReqItem>? = null,
)

data class SaveQcCheckRecordRequest(
	@field:Size(max = 2000) val summary: String? = null,
	/** Jackson3：缺省 List 勿用 emptyList() 非空默认，见 SaveQcCheckScoreRequest。 */
	val scores: List<@Valid SaveQcCheckScoreRequest>? = null,
	val issues: List<@Valid SaveQcCheckIssueRequest>? = null,
)

/** 提交后指派/调整整改责任人；可同步下发证据子项。 */
data class AssignQcCheckIssueRequest(
	@field:NotBlank @field:Size(max = 64) val ownerEmpNo: String = "",
	@field:NotBlank @field:Size(max = 100) val ownerName: String = "",
	val dueDate: String? = null,
	@field:Size(max = 64) val cureNo: String? = null,
	/** Jackson3：缺省 List 勿用 emptyList() 非空默认，见 SaveQcCheckScoreRequest。 */
	val evidenceReqs: List<AdverseEvidenceReqItem>? = null,
)

/**
 * 完成检查整改：确认完成可只传 doneNote；证据行传 evidenceKey + evidenceData。
 */
data class CompleteQcCheckIssueRequest(
	@field:Size(max = 1000, message = "完成说明过长")
	val doneNote: String? = null,
	val evidenceKey: String? = null,
	val evidenceData: Map<String, Any?>? = null,
)

/** 整改效果追踪：有效可关；无效须填原因并打回责任人。 */
data class FollowupQcCheckIssueRequest(
	@field:NotBlank(message = "请选择追踪结论")
	val result: String = "",
	@field:Size(max = 1000, message = "追踪意见过长")
	val note: String? = null,
)

/** 护理端完成检查条目自查证据。 */
data class CompleteQcCheckItemRequest(
	@field:Size(max = 1000, message = "完成说明过长")
	val doneNote: String? = null,
	val evidenceKey: String? = null,
	val evidenceData: Map<String, Any?>? = null,
)
