package com.ljq.nursing.modules.handover.api.dto

data class HandShiftSummaryVo(
	val id: Long,
	val wardCode: String,
	val wardName: String,
	val shiftDate: String,
	val shiftType: String,
	val shiftTypeName: String = "",
	val status: String,
	val fromEmpNo: String,
	val fromName: String,
	val toEmpNo: String,
	val toName: String,
	val submitTime: String?,
	val acceptTime: String?,
	val summary: String,
	val inCount: Int,
	val outCount: Int,
	val criticalCount: Int,
	/** 最近一次内容保存时间（开班未改过综述时为空） */
	val updateTime: String? = null,
	val updateName: String? = null,
)

data class HandPatientVo(
	val id: Long,
	/** 诊疗号；业务主关联，对齐 lmn_visit.cure_no */
	val cureNo: String,
	val bedNo: String,
	val patientName: String,
	val sex: String,
	val ageText: String,
	val nurseLevel: String,
	val dangerLevel: String,
	val diagnosis: String,
	val category: String,
	val modelCode: String = "",
	/** 该病人所用模型配置的填写字段（来自 fields_json，按配置顺序） */
	val modelFields: List<HandModelFieldVo> = emptyList(),
	val sortOrder: Int,
	val included: Boolean,
	val focusNote: String,
	val situation: String,
	val background: String,
	val assessment: String,
	val recommendation: String,
	val todoText: String,
	val riskTags: String,
	/** 最近一次病人内容保存时间（从未点过保存时为空） */
	val updateTime: String? = null,
	val updateName: String? = null,
)

data class HandShiftDetailVo(
	val shift: HandShiftSummaryVo,
	val patients: List<HandPatientVo>,
)

/** 交班病人填写字段定义（维护页「填写模型」→ fields_json） */
data class HandModelFieldVo(
	val code: String,
	val label: String,
	val required: Boolean,
)

/** 系统关注项：只读，按病区 + 班次窗口聚合 */
data class HandFocusItemVo(
	val kind: String,
	val kindLabel: String,
	/** ERROR / WARN / INFO */
	val level: String,
	val occurredAt: String?,
	val title: String,
	val detail: String,
	val bedNo: String,
	val patientName: String,
	val cureNo: String,
	val visitId: Long?,
	val sourceRef: String?,
)

data class HandFocusVo(
	val shiftId: Long,
	val windowStart: String,
	val windowEnd: String,
	/** SNAPSHOT 快照区间 / DERIVED 按当前模板推导 / NONE 无模板 */
	val windowSource: String,
	val generatedAt: String?,
	val generatedBy: String?,
	/** true=内容来自 ext_properties 快照 */
	val snapshot: Boolean,
	/** true=已交班/已接班，关注项定格 */
	val readonly: Boolean,
	val skipped: Int,
	val items: List<HandFocusItemVo>,
)

/** 保存综述 / 病人内容的回执 */
data class HandSaveResultVo(
	val savedAt: String,
	val updateName: String,
	/** true=首次保存（此前 update_time 为空），false=再次修改 */
	val created: Boolean,
)

/** 保存本班：综述 + 改动过的病人行，一次提交 */
data class SaveHandPatientItem(
	val id: Long,
	val included: Boolean? = null,
	val focusNote: String? = null,
	val situation: String? = null,
	val background: String? = null,
	val assessment: String? = null,
	val recommendation: String? = null,
	val todoText: String? = null,
)

data class SaveHandShiftRequest(
	val summary: String? = null,
	val patients: List<SaveHandPatientItem> = emptyList(),
)

data class HandSaveAllResultVo(
	val savedAt: String,
	val updateName: String,
	/** true=综述首次保存（同时会写系统关注项快照） */
	val created: Boolean,
	val patientCount: Int,
)

data class CreateHandShiftRequest(
	val wardCode: String,
	val shiftDate: String,
	val shiftType: String = "DAY",
)

data class UpdateHandPatientRequest(
	val included: Boolean?,
	val focusNote: String?,
	val situation: String?,
	val background: String?,
	val assessment: String?,
	val recommendation: String?,
	val todoText: String?,
)

data class UpdateHandShiftRequest(
	val summary: String?,
)

data class HandShiftTplVo(
	val id: Long,
	val scope: String,
	val wardCode: String,
	val code: String,
	val name: String,
	val sortOrder: Int,
	val startTime: String,
	val endTime: String,
	val enabled: Int,
)

data class UpsertHandShiftTplRequest(
	val scope: String,
	val wardCode: String? = null,
	val code: String,
	val name: String,
	val sortOrder: Int = 0,
	val startTime: String,
	val endTime: String,
	val enabled: Int = 1,
)

data class ResolvedHandShiftTplVo(
	/** GLOBAL | WARD：实际生效来源 */
	val source: String,
	val templates: List<HandShiftTplVo>,
	val suggestedCode: String?,
	val suggestedShiftDate: String?,
)

data class HandPatientModelVo(
	val id: Long,
	val code: String,
	val name: String,
	val fieldsJson: String,
	val defaultJson: String?,
	val sortOrder: Int,
	val enabled: Int,
)

data class UpsertHandPatientModelRequest(
	val code: String? = null,
	val name: String,
	val fieldsJson: String,
	val defaultJson: String? = null,
	val sortOrder: Int = 0,
	val enabled: Int = 1,
)

data class HandPatientModelRuleVo(
	val id: Long,
	val modelCode: String,
	val priority: Int,
	val matchJson: String,
	val wardCode: String,
	val enabled: Int,
)

data class UpsertHandPatientModelRuleRequest(
	val modelCode: String,
	val priority: Int = 100,
	/** JSONata 布尔表达式；空 → true（兜底） */
	val matchJson: String,
	/** 空串 = 全院 */
	val wardCode: String? = "",
	val enabled: Int = 1,
)
