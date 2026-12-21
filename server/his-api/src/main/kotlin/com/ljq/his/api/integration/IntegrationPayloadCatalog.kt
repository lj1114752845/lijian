package com.ljq.his.api.integration

import java.time.Instant

/**
 * 当前生产入站业务使用的资源级 Payload；同一资源的不同动作复用对应类型。
 *
 * @param orgUnitId 机构单元唯一号。
 * @param orgUnitType 单元类型，默认 DEPT。
 * @param code 编码。
 * @param name 名称。
 * @param parentCode 上级编码，可为空。
 * @param enabled 是否启用。
 * @param status 状态，可为空。
 * @param sortNo 排序号，可为空。
 * @param syncMode 同步模式，可为空。
 */
data class OrgUnitData(
	val orgUnitId: String = "",
	val orgUnitType: String = "DEPT",
	val code: String = "",
	val name: String = "",
	val parentCode: String? = null,
	val enabled: Boolean = true,
	val status: String? = null,
	val sortNo: Int? = null,
	val syncMode: String? = null,
) : IntegrationPayload

/** 员工数据：对应 STAFF_REGISTERED / STAFF_UPDATED 入站动作。 */
data class StaffData(
	val staffId: String = "",
	val staffName: String = "",
	val staffType: String = "",
	val deptCode: String? = null,
	val wardCode: String? = null,
	val roles: List<String> = emptyList(),
	val enabled: Boolean = true,
	val phone: String? = null,
	val titleName: String? = null,
	val status: String? = null,
	val sortNo: Int? = null,
	val syncMode: String? = null,
) : IntegrationPayload

/** 字典快照：按 dictType + version 整批同步，条目复用 OrgUnitData。 */
data class DictSnapshotData(
	val dictType: String = "",
	val version: Long? = null,
	val syncMode: String? = null,
	val items: List<OrgUnitData> = emptyList(),
) : IntegrationPayload

/**
 * 就诊事件通用载荷：除 VISIT_TRANSFERRED 外的 VISIT 类别入站动作均使用本类型。
 *
 * 既支持扁平字段（wardCode / bedNo 等），也支持嵌套的 patient / visit / staff 快照。
 */
data class VisitEventData(
	val visitNo: String = "",
	val patientId: String? = null,
	val visitId: String? = null,
	val status: String? = null,
	val wardCode: String? = null,
	val wardName: String? = null,
	val bedNo: String? = null,
	val deptCode: String? = null,
	val deptName: String? = null,
	val nurseLevel: String? = null,
	val dangerLevel: String? = null,
	val dietCode: String? = null,
	val dietName: String? = null,
	val dischargeTime: Instant? = null,
	val clearOutTime: Boolean = false,
	val diagnosis: String? = null,
	val diagnosisCode: String? = null,
	val admitTime: Instant? = null,
	val wardInTime: Instant? = null,
	val insuranceType: String? = null,
	val admitSource: String? = null,
	val visitTimes: Int? = null,
	val visitSqNo: String? = null,
	val visitTypeCode: String? = null,
	val visitTypeName: String? = null,
	val from: LocationSnapshot? = null,
	val to: LocationSnapshot? = null,
	val patient: PatientSnapshot? = null,
	val visit: VisitSnapshot? = null,
	val staff: List<StaffAssignment> = emptyList(),
) : IntegrationPayload

/** 诊断数据：对应 DIAGNOSIS_RECORDED / DIAGNOSIS_UPDATED。 */
data class DiagnosisData(
	val diagnosisId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val diagnosisCode: String? = null,
	val diagnosis: String? = null,
	val diagnosisType: String? = null,
) : IntegrationPayload

/** 单条过敏记录，供 AllergySnapshotData 整批携带。 */
data class AllergyData(
	val allergyId: String = "",
	val patientId: String = "",
	val visitNo: String? = null,
	val medicalRecordNo: String? = null,
	val allergenCode: String? = null,
	val allergenName: String? = null,
	val reaction: String? = null,
	val allergyType: String? = null,
	val severityCode: String? = null,
	val severityName: String? = null,
	val recordedTime: Instant? = null,
	val op: String? = null,
	val active: Boolean = true,
) : IntegrationPayload

/**
 * 过敏整批快照载荷。
 *
 * replaceAll 为 true（默认）时护理侧按 patientId 整体替换过敏列表。
 */
data class AllergySnapshotData(
	val patientId: String = "",
	val visitNo: String? = null,
	val medicalRecordNo: String? = null,
	val replaceAll: Boolean = true,
	val op: String? = null,
	val allergies: List<AllergyData> = emptyList(),
) : IntegrationPayload

/** 隔离标识载荷：对应 ISOLATION_STARTED / UPDATED / ENDED。 */
data class IsolationData(
	val visitNo: String = "",
	val patientId: String? = null,
	val isolationFlag: Boolean = false,
	val isolationCode: String? = null,
	val isolationName: String? = null,
) : IntegrationPayload

/** 医嘱状态变更载荷：医嘱快照 + 变更原因。 */
data class OrderStateChangeData(
	val order: OrderData = OrderData(),
	val reason: String? = null,
) : IntegrationPayload

/** 医嘱校验载荷：医嘱号、校验后状态与校验时间。 */
data class OrderVerifyData(
	val orderId: String = "",
	val orderStatus: String = "VERIFIED",
	val verifiedAt: Instant? = null,
) : IntegrationPayload

/** 药房审核载荷：审核结果、审核人与药房审核状态。 */
data class PharmacyReviewData(
	val orderId: String = "",
	val reviewResult: String? = null,
	val reviewer: Actor? = null,
	val pharmReviewStatus: String? = null,
) : IntegrationPayload

/** 执行计划批量载荷：一次携带多条 ExecPlanData。 */
data class ExecPlanBatchData(
	val plans: List<ExecPlanData> = emptyList(),
) : IntegrationPayload

/** 执行计划状态变更载荷：计划列表 + 变更原因。 */
data class ExecPlanStateChangeData(
	val plans: List<ExecPlanData> = emptyList(),
	val reason: String? = null,
) : IntegrationPayload

/** 检验申请载荷：申请号、项目、条码与状态（含厂家原始状态码与名称）。 */
data class LabRequestData(
	val requestId: String = "",
	val orderId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val itemCode: String? = null,
	val itemName: String? = null,
	val barcode: String? = null,
	val status: String? = null,
	val plannedExecTime: Instant? = null,
	val applyStatus: String? = null,
	val applyStatusRaw: String? = null,
	val applyStatusName: String? = null,
	val eventTime: Instant? = null,
	val specimenType: String? = null,
) : IntegrationPayload

/** 标本载荷：标本号、关联申请/医嘱、条码与状态。 */
data class SpecimenData(
	val specimenId: String = "",
	val requestId: String? = null,
	val orderId: String? = null,
	val visitNo: String = "",
	val patientId: String? = null,
	val itemName: String? = null,
	val barcode: String? = null,
	val status: String? = null,
	val plannedExecTime: Instant? = null,
	val specimenType: String? = null,
) : IntegrationPayload

/** 检验报告载荷：报告头信息 + 明细项列表。 */
data class LabReportData(
	val reportId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val applyNo: String? = null,
	val orderId: String? = null,
	val reportTime: Instant? = null,
	val labDoctorId: String? = null,
	val labDoctorName: String? = null,
	val sourceSystem: String? = null,
	val sourceUrl: String? = null,
	val items: List<LabReportItemData>? = null,
) : IntegrationPayload

/** 检验报告明细项：项目、结果值、单位、参考范围与异常标志；不实现 IntegrationPayload。 */
data class LabReportItemData(
	val itemCode: String? = null,
	val itemName: String? = null,
	val resultValue: String? = null,
	val resultUnit: String? = null,
	val refRange: String? = null,
	val abnormalFlag: String? = null,
)

/** 检查申请载荷：申请号、项目、状态与厂家原始状态码。 */
data class ExamRequestData(
	val requestId: String = "",
	val orderId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val itemCode: String? = null,
	val itemName: String? = null,
	val status: String? = null,
	val plannedExecTime: Instant? = null,
	val applyStatus: String? = null,
	val applyStatusRaw: String? = null,
	val applyStatusName: String? = null,
	val eventTime: Instant? = null,
) : IntegrationPayload

/** 检查报告载荷：报告结论、所见、报告医生与影像地址。 */
data class ExamReportData(
	val reportId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val applyNo: String? = null,
	val examCode: String? = null,
	val examName: String? = null,
	val findings: String? = null,
	val conclusion: String? = null,
	val reportTime: Instant? = null,
	val reportDoctorId: String? = null,
	val reportDoctorName: String? = null,
	val sourceSystem: String? = null,
	val reportImageUrl: String? = null,
	val imageNo: String? = null,
) : IntegrationPayload

/** 危急值载荷：危急值编号、种类、结果值、等级与通知备注。 */
data class CriticalData(
	val criticalId: String = "",
	val criticalKind: String = "LAB",
	val visitNo: String = "",
	val patientId: String? = null,
	val itemName: String? = null,
	val itemCode: String? = null,
	val resultValue: String? = null,
	val resultUnit: String? = null,
	val criticalLevel: String? = null,
	val applyNo: String? = null,
	val reportTime: Instant? = null,
	val notifyRemark: String? = null,
) : IntegrationPayload

/** 发血载荷：血袋号、血型、成分、效期与交叉配血结果等，对应 BLOOD_ISSUED 等动作。 */
data class BloodIssueData(
	val issueId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val wardCode: String? = null,
	val bagNo: String = "",
	val productName: String? = null,
	val productCode: String? = null,
	val bloodType: String? = null,
	val rh: String? = null,
	val volumeText: String? = null,
	val applyNo: String? = null,
	val bloodBankName: String? = null,
	val issueTime: Instant? = null,
	val sex: String? = null,
	val ageText: String? = null,
	val donationCode: String? = null,
	val outStoreNo: String? = null,
	val expireAt: Instant? = null,
	val crossmatchResult: String? = null,
	val receptorBloodType: String? = null,
	val receptorRh: String? = null,
) : IntegrationPayload

/** 输血任务载荷：任务号、就诊号、血袋号与计划输血时间。 */
data class BloodTaskData(
	val taskNo: String = "",
	val visitNo: String = "",
	val bagNo: String = "",
	val transfusionTime: Instant? = null,
) : IntegrationPayload

/** 手术载荷：手术号、名称、排程时间、手术室、术者与状态。 */
data class SurgeryData(
	val surgeryId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val visitId: String? = null,
	val surgeryName: String = "",
	val scheduledTime: Instant? = null,
	val orName: String? = null,
	val surgeonName: String? = null,
	val preOpPrep: String? = null,
	val status: String? = null,
	val statusReason: String? = null,
) : IntegrationPayload

/**
 * 外部护理任务（HIS 下发任务/通知）。
 * [sourceRefId] 必须是厂家任务唯一号，护理侧据此幂等（重复推送=更新同一任务，取消=按此定位）；
 * 命名与 adapter 归一后的键一致，勿改成领域别名，否则 convertValue 静默落默认值。
 *
 * [execMode] 任务性质：EXECUTE=需执行（默认，落待办）；NOTICE=纯告知（落「无需执行」6，无需扫码、不参与逾期）。
 * 同一 sourceRefId 重推时允许性质翻转（HIS 即数据源，护理不二次判断）；仅终态（已完成/已作废）不回退。
 * [beforeComplete] 任务级前置扫码（adapter 依据厂家任务性质决定，非厂家报文直传）：
 * 传了即写进任务 payload 快照，完成时优先于系统配置 `TASK.his_task`；NOTICE 模式下忽略。
 * 不传或传空数组 → 仍按系统配置，行为与改造前一致。步骤格式见护理侧 TaskExecSpec。
 */
data class ExternalNursingTaskData(
	val sourceRefId: String = "",
	val visitNo: String = "",
	val title: String = "",
	val content: String? = null,
	val planTime: Instant? = null,
	val category: String? = null,
	val execMode: String? = null,
	val beforeComplete: List<ScanStepData>? = null,
) : IntegrationPayload

/** 任务性质取值（[ExternalNursingTaskData.execMode]）。 */
object NursingTaskExecModes {
	/** 需执行：落待办，按扫码配置核对后完成。 */
	const val EXECUTE = "EXECUTE"

	/** 纯告知：落「无需执行」6，只展示，不能完成、不参与逾期。 */
	const val NOTICE = "NOTICE"
}

/**
 * 前置扫码步骤（adapter → 护理任务 payload.beforeComplete 的元素）。
 * 护理侧按 op=scan / label 必填 / expect 限 pat.* | plan.barcode | staff.empNo / scope 限 patient|task 校验。
 */
data class ScanStepData(
	val op: String = "scan",
	val label: String = "",
	val expect: String = "",
	val scope: String? = null,
)

/** 通知公告载荷：通知号、标题、内容与范围，对应 NOTICE_PUBLISHED / WITHDRAWN。 */
data class NoticeData(
	val noticeId: String = "",
	val title: String = "",
	val content: String? = null,
	val scope: String? = null,
) : IntegrationPayload

/**
 * CUSTOM 开放入站类别载荷：只报事实，是否生效由护理规则决定。
 *
 * sourceRefId 是厂家业务唯一号，用于跨帧补发的幂等；facts 为规则消费的事实字段。
 */
data class CustomEventData(
	val sourceRefId: String = "",
	val visitNo: String = "",
	val patientId: String? = null,
	val planName: String? = null,
	val content: String? = null,
	val facts: Map<String, Any?> = emptyMap(),
) : IntegrationPayload
