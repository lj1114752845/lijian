package com.ljq.nursing.modules.sheetassessment.api.dto

import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.care.api.dto.CareMeasurePromptVo
import com.ljq.nursing.modules.care.api.dto.CareRuleRunFailVo
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.Instant

/** 列表行；仅 includeDetails=true 时附带签名与明细快照。 */
data class SheetAssessmentSummaryVo(
	val id: String,
	val sheetCode: String,
	val sheetName: String? = null,
	val patientId: String,
	val visitId: String? = null,
	val cureNo: String,
	val recordTime: Instant? = null,
	val submitTime: Instant? = null,
	val score: BigDecimal = BigDecimal.ZERO,
	val status: Int,
	val signerId: String? = null,
	val signerName: String? = null,
	val signTime: Instant? = null,
	val details: Map<String, SheetAssessmentDetailCellVo>? = null,
	val createTime: Instant? = null,
	val createName: String? = null,
	val updateTime: Instant? = null,
	val updateName: String? = null,
)

data class SheetAssessmentDetailCellVo(
	val value: String? = null,
	val text: String? = null,
	val additionalText: String? = null,
	val score: BigDecimal? = null,
	val mappingCode: String? = null,
)

/** 打开时的主表 + 明细 map */
data class SheetAssessmentVo(
	val id: String,
	val sheetCode: String,
	val sheetName: String? = null,
	val patientId: String,
	val visitId: String? = null,
	val cureNo: String,
	val recordTime: Instant? = null,
	val submitTime: Instant? = null,
	val score: BigDecimal = BigDecimal.ZERO,
	val status: Int,
	val signerId: String? = null,
	val signerName: String? = null,
	val signTime: Instant? = null,
	val createTime: Instant? = null,
	val createBy: String? = null,
	val createName: String? = null,
	val updateTime: Instant? = null,
	val updateBy: String? = null,
	val updateName: String? = null,
	val details: Map<String, SheetAssessmentDetailCellVo> = emptyMap(),
)

/**
 * TableSheet 子行（与单张评估同表）。
 * [id] 为前端预发 32 hex；库中不存在则首插，存在则按草稿/归档更新。
 */
data class SheetAssessmentChildRecordRequest(
	@field:NotBlank
	@field:Size(max = 32)
	val id: String,
	@field:NotBlank
	@field:Size(max = 64)
	val sheetCode: String,
	val score: BigDecimal? = null,
	val recordTime: Instant? = null,
	val details: Map<String, SheetAssessmentDetailCellVo> = emptyMap(),
	/** 子行默认整包替换；true 时对已有草稿做增量合并 */
	val detailsMerge: Boolean = false,
)

@SheetAssessmentSubSheetsValid
data class SaveSheetAssessmentDraftRequest(
	val id: String? = null,
	val sheetCode: String,
	/** 可省略；新建时服务端按 cureNo 派生，显式值必须与就诊一致。 */
	val patientId: String? = null,
	val cureNo: String,
	val visitId: String? = null,
	val score: BigDecimal? = null,
	val recordTime: Instant? = null,
	val details: Map<String, SheetAssessmentDetailCellVo> = emptyMap(),
	/**
	 * true（默认）：把 [details] 当作增量补丁合并进已有快照（含清空删除键）；
	 * false：整包替换 details。
	 * 仅更新已有草稿时有意义；新建插入始终以请求 details 为准。
	 */
	val detailsMerge: Boolean = true,
	/**
	 * TableSheet：父项 code → 子记录列表。与父单同事务写入；失败全滚。
	 * 打开父单不回带本字段。
	 */
	override val subSheets: Map<String, List<SheetAssessmentChildRecordRequest>>? = null,
) : SheetAssessmentSubSheetsRequest

@SheetAssessmentSubSheetsValid
data class SubmitSheetAssessmentRequest(
	val id: String? = null,
	val sheetCode: String? = null,
	val patientId: String? = null,
	val cureNo: String? = null,
	val visitId: String? = null,
	val score: BigDecimal? = null,
	val recordTime: Instant? = null,
	val details: Map<String, SheetAssessmentDetailCellVo>? = null,
	/** 同草稿：默认增量合并；仅当 details != null 时生效；false=整包替换 */
	val detailsMerge: Boolean = true,
	val signerId: String? = null,
	val signerName: String? = null,
	/** 来自 SHEET 任务入口时传入；归档成功后完成该任务 */
	val nurseTaskId: String? = null,
	/** 输血文书联动：血袋与动作必须同时传入，归档和推进共用同一短事务 */
	val bloodBagId: String? = null,
	val bloodAction: String? = null,
	@field:Size(max = 50)
	val bloodProofs: List<@Valid BedsideProof>? = null,
	val bloodRemark: String? = null,
	/** 同草稿 [SaveSheetAssessmentDraftRequest.subSheets] */
	override val subSheets: Map<String, List<SheetAssessmentChildRecordRequest>>? = null,
) : SheetAssessmentSubSheetsRequest

data class SheetAssessmentIdVo(
	val id: String,
	/** 归档命中 applyTpl 且存在非默认措施时：请护士勾选（可不选） */
	val measurePrompt: CareMeasurePromptVo? = null,
	/**
	 * 归档后规则 afterCommit 失败项（文书已归档，规则部分未生效）。
	 * 空或不返回 = 无失败或未跑规则。
	 */
	val ruleRunFailures: List<CareRuleRunFailVo>? = null,
)
