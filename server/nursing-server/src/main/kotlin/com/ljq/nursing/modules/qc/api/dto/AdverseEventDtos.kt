package com.ljq.nursing.modules.qc.api.dto

import com.ljq.nursing.modules.sheet.api.dto.SheetConfigVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentVo
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.LocalDate

/** 鱼骨分类（系统配置分组 QC_CATEGORY，程序不内置）。 */
data class AdverseFishboneCategoryVo(
	val code: String,
	val name: String,
	val sortNo: Int = 0,
	val color: String? = null,
)

/** 分类清单 + 常见因素（presets 键为分类码）+ 整改措施快捷项 + 责任人角色编码。 */
data class AdverseFishboneConfigVo(
	val categories: List<AdverseFishboneCategoryVo> = emptyList(),
	val presets: Map<String, List<String>> = emptyMap(),
	val actionPresets: List<String> = emptyList(),
	/** 整改责任人可见角色编码（配置顺序）；空=不限制。 */
	val assigneeRoles: List<String> = emptyList(),
)

data class AdverseRcaVo(
	val id: Long,
	val eventId: Long,
	val reviewSummary: String?,
	val directCause: String?,
	val rootCause: String?,
	/** 分类码 → 因素文案；形状与 fishbone_json 一致 */
	val fishbone: Map<String, List<String>>?,
	val responsibility: String?,
	val responsibilityLabel: String?,
	val finalized: Boolean,
	val analystEmpNo: String?,
	val analystName: String?,
	val analyzedAt: Instant?,
)

data class AdverseEvidenceFormVo(
	val key: String,
	val name: String,
	/** SheetConfig JSON */
	val config: String,
	/** RecordData JSON；未填为空 */
	val data: String? = null,
	val labels: List<String> = emptyList(),
	val hasMedia: Boolean = false,
	/** 1 草稿 / 2 已完成；未填为 0 */
	val status: Int = 0,
	val statusLabel: String = "未填",
	val done: Boolean = false,
)

data class AdverseActionVo(
	val id: Long,
	val eventId: Long,
	val content: String,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val dueDate: LocalDate?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 未完成 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val doneAt: Instant?,
	val followupResult: String?,
	val followupResultLabel: String?,
	val followupNote: String?,
	val followupEmpNo: String?,
	val followupName: String?,
	val followupAt: Instant?,
	val sortOrder: Int,
)

/** 整改待办（护理「我的」与质控工作台同源）。 */
data class AdverseActionTodoVo(
	val id: Long,
	val eventId: Long,
	val eventNo: String,
	val eventTitle: String,
	val eventStatus: String,
	val eventStatusLabel: String,
	val eventType: String,
	val eventTypeLabel: String,
	val content: String,
	val ownerEmpNo: String?,
	val ownerName: String?,
	val dueDate: LocalDate?,
	val evidenceForms: List<AdverseEvidenceFormVo> = emptyList(),
	/** 结论码：-1 未完成 / 1 已完成 / 2 已取消。 */
	val status: Int,
	val statusLabel: String,
	val followupResult: String? = null,
	val followupNote: String? = null,
	val wardCode: String?,
	val deptCode: String?,
	val cureNo: String? = null,
	val patientName: String?,
	val bedNo: String?,
	val sortOrder: Int,
)

data class AdverseEventVo(
	val id: Long,
	val eventNo: String,
	val eventType: String,
	val eventTypeLabel: String,
	val severity: String,
	val severityLabel: String,
	val occurrenceKind: String,
	val occurrenceKindLabel: String,
	val status: String,
	val statusLabel: String,
	val occurredAt: Instant,
	val wardCode: String?,
	val wardName: String?,
	val deptCode: String?,
	val deptName: String?,
	val cureNo: String?,
	val patientName: String?,
	val bedNo: String?,
	val patientSex: String?,
	val patientAge: String?,
	val title: String,
	val description: String,
	val immediateAction: String?,
	val reviewComment: String?,
	val sourceSheetCode: String?,
	val sourceRecordId: String?,
	val reporterEmpNo: String,
	val reporterName: String,
	val reviewerEmpNo: String?,
	val reviewerName: String?,
	val submittedAt: Instant?,
	val closedAt: Instant?,
	val createTime: Instant?,
	val updateTime: Instant?,
	val rca: AdverseRcaVo? = null,
	val actions: List<AdverseActionVo> = emptyList(),
)

/** 质控只读：关联发生报告文书全量明细（方案 A：台账摘要 + 源文书补看） */
data class AdverseSourceSheetItemVo(
	val itemCode: String,
	val caption: String,
	val displayValue: String,
	val value: String? = null,
	val text: String? = null,
	val additionalText: String? = null,
)

data class AdverseSourceSheetVo(
	val available: Boolean,
	val message: String? = null,
	val recordId: String? = null,
	val sheetCode: String? = null,
	val sheetName: String? = null,
	val status: Int? = null,
	val recordTime: Instant? = null,
	val submitTime: Instant? = null,
	val items: List<AdverseSourceSheetItemVo> = emptyList(),
)

/**
 * 质控原版文书预览：记录快照 + 当前模板（含 ceDocument）。
 * 供 nurqctl 挂载 CeSheetForm 只读展示。
 */
data class AdverseSourceSheetPreviewVo(
	val available: Boolean,
	val message: String? = null,
	val record: SheetAssessmentVo? = null,
	val config: SheetConfigVo? = null,
)

data class CreateAdverseEventRequest(
	@field:NotBlank(message = "请选择事件类型")
	val eventType: String = "",
	@field:NotBlank(message = "请选择事件等级")
	val severity: String = "",
	/** 可选；不传则按等级默认（IV→隐患） */
	val occurrenceKind: String? = null,
	@field:NotBlank(message = "请填写发生时间")
	val occurredAt: String = "",
	val wardCode: String? = null,
	val deptCode: String? = null,
	val cureNo: String? = null,
	val patientName: String? = null,
	val bedNo: String? = null,
	@field:NotBlank(message = "请填写标题")
	@field:Size(max = 200, message = "标题过长")
	val title: String = "",
	@field:NotBlank(message = "请填写经过描述")
	@field:Size(max = 2000, message = "描述过长")
	val description: String = "",
	@field:Size(max = 1000, message = "即时处置过长")
	val immediateAction: String? = null,
	val submit: Boolean = true,
)

data class UpdateAdverseEventRequest(
	@field:NotBlank(message = "请选择事件类型")
	val eventType: String = "",
	@field:NotBlank(message = "请选择事件等级")
	val severity: String = "",
	val occurrenceKind: String? = null,
	@field:NotBlank(message = "请填写发生时间")
	val occurredAt: String = "",
	val wardCode: String? = null,
	val deptCode: String? = null,
	val cureNo: String? = null,
	val patientName: String? = null,
	val bedNo: String? = null,
	@field:NotBlank(message = "请填写标题")
	@field:Size(max = 200, message = "标题过长")
	val title: String = "",
	@field:NotBlank(message = "请填写经过描述")
	@field:Size(max = 2000, message = "描述过长")
	val description: String = "",
	@field:Size(max = 1000, message = "即时处置过长")
	val immediateAction: String? = null,
)

data class AdverseEventReviewRequest(
	@field:Size(max = 1000, message = "意见过长")
	val comment: String? = null,
)

data class SaveAdverseRcaRequest(
	@field:Size(max = 2000, message = "复核说明过长")
	val reviewSummary: String? = null,
	@field:Size(max = 2000, message = "直接原因过长")
	val directCause: String? = null,
	@field:Size(max = 2000, message = "根本原因过长")
	val rootCause: String? = null,
	val fishbone: Map<String, List<String>>? = null,
	val responsibility: String? = null,
	/** true：定稿并进入整改 */
	val finalize: Boolean = false,
)

data class AdverseEvidenceReqItem(
	val name: String = "",
	val requireNote: Boolean = false,
	val requirePhoto: Boolean = false,
	val requireVideo: Boolean = false,
	val requireFile: Boolean = false,
)

data class SaveAdverseActionRequest(
	@field:NotBlank(message = "请填写措施内容")
	@field:Size(max = 1000, message = "措施内容过长")
	val content: String = "",
	val ownerEmpNo: String? = null,
	val ownerName: String? = null,
	val dueDate: String? = null,
	/** 证据子措施，可多份；每份有名称，并勾选说明/拍照/视频/附件 */
	val evidenceReqs: List<AdverseEvidenceReqItem> = emptyList(),
	/** 缺省/null 按 0；Jackson3 对缺省 int 构造参数会当 null，勿用原始 Int 默认值 */
	val sortOrder: Int? = null,
)

/**
 * 完成措施的一份证据：提交 SheetForm.exportJSON。
 * 无证据、仅确认完成时可不传 evidenceKey / evidenceData。
 */
data class CompleteAdverseActionRequest(
	val evidenceKey: String? = null,
	val evidenceData: Map<String, Any?>? = null,
)

data class FollowupAdverseActionRequest(
	@field:NotBlank(message = "请选择追踪结论")
	val result: String = "",
	@field:Size(max = 1000, message = "追踪意见过长")
	val note: String? = null,
)
