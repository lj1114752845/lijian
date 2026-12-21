package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import java.time.Instant

/**
 * 患者主索引快照，用于 PATIENT 类别的登记与更新。
 *
 * @param patientId 患者唯一号。
 * @param medicalRecordNo 病案号，可为空。
 * @param name 姓名。
 * @param genderCode 性别编码，可为空。
 * @param genderName 性别名称，可为空。
 * @param birthDate 出生日期文本，可为空。
 * @param ageText 年龄展示文本，可为空。
 * @param phone 联系电话，可为空。
 * @param idCardNo 身份证号，可为空。
 * @param allergyText 过敏文字描述，可为空。
 */
data class PatientSnapshot(
	val patientId: String = "",
	val medicalRecordNo: String? = null,
	val name: String = "",
	val genderCode: String? = null,
	val genderName: String? = null,
	val birthDate: String? = null,
	val ageText: String? = null,
	val phone: String? = null,
	val idCardNo: String? = null,
	val allergyText: String? = null,
) : IntegrationPayload

/**
 * 位置快照：科室 / 病区 / 床 / 房间，用于转科前后对比或就诊位置描述。
 *
 * 不实现 IntegrationPayload，仅作为其他载荷的嵌套结构。
 */
data class LocationSnapshot(
	val deptCode: String? = null,
	val deptName: String? = null,
	val wardCode: String? = null,
	val wardName: String? = null,
	val bedNo: String? = null,
	val roomNo: String? = null,
)

/**
 * 就诊快照：就诊标识、位置、时间轴、诊断与护理等级等。
 *
 * 不实现 IntegrationPayload，供入院、转科等载荷嵌套引用。
 */
data class VisitSnapshot(
	val visitId: String? = null,
	val visitNo: String = "",
	val status: String? = null,
	val location: LocationSnapshot = LocationSnapshot(),
	val patientId: String? = null,
	val deptCode: String? = null,
	val deptName: String? = null,
	val wardCode: String? = null,
	val wardName: String? = null,
	val bedNo: String? = null,
	val roomNo: String? = null,
	val admitTime: Instant? = null,
	val wardInTime: Instant? = null,
	val dischargeTime: Instant? = null,
	val clearOutTime: Boolean = false,
	val diagnosis: String? = null,
	val diagnosisCode: String? = null,
	val insuranceType: String? = null,
	val admitSource: String? = null,
	val visitTimes: Int? = null,
	val visitSqNo: String? = null,
	val visitTypeCode: String? = null,
	val visitTypeName: String? = null,
	val nurseLevel: String? = null,
	val dangerLevel: String? = null,
	val dietCode: String? = null,
	val dietName: String? = null,
)

/** 人员指派：把某员工以某角色关联到科室/病区，用于入院事件携带的责任护士等信息。 */
data class StaffAssignment(
	val staffId: String,
	val staffName: String? = null,
	val role: String,
	val deptCode: String? = null,
	val wardCode: String? = null,
)

/** 操作人：工号与姓名，用于出站载荷标识执行者或审核者。 */
data class Actor(
	val empNo: String,
	val name: String,
)

/** 通用编码-名称对。 */
data class CodeName(
	val code: String,
	val name: String? = null,
)

/** 字段变更集：记录变更字段集合及变更前（from）、变更后（to）的值。 */
data class ChangeSet(
	val changedFields: Set<String> = emptySet(),
	val from: Map<String, String?> = emptyMap(),
	val to: Map<String, String?> = emptyMap(),
)

/** 扫码凭证：期望值与扫描值，可携带扫描时间；用于执行步骤的核对证据。 */
data class ScanProof(
	val expect: String,
	val value: String,
	val scannedAt: Instant? = null,
)

/** 一次测量结果：项目编码、值、单位与记录时间。 */
data class Measurement(
	val itemCode: String,
	val value: String,
	val unit: String? = null,
	val recordedAt: Instant,
)

/** 入院事件载荷：患者 + 就诊 + 人员指派，对应 VISIT_ADMITTED。 */
data class VisitAdmittedData(
	val patient: PatientSnapshot,
	val visit: VisitSnapshot,
	val staff: List<StaffAssignment> = emptyList(),
) : IntegrationPayload

/** 转科事件载荷：转出/转入位置及就诊上下文，对应 VISIT_TRANSFERRED。 */
data class VisitTransferData(
	val from: LocationSnapshot = LocationSnapshot(),
	val to: LocationSnapshot = LocationSnapshot(),
	val transferredAt: Instant? = null,
	val visitNo: String = "",
	val patientId: String? = null,
	val visitId: String? = null,
	val status: String? = null,
	val wardCode: String? = null,
	val wardName: String? = null,
	val bedNo: String? = null,
	val deptCode: String? = null,
	val deptName: String? = null,
	val patient: PatientSnapshot? = null,
	val visit: VisitSnapshot? = null,
) : IntegrationPayload

/**
 * 医嘱全量快照载荷，用于 ORDER 类别的创建、更新、停止、取消、作废等入站动作。
 *
 * 同一医嘱不同动作复用本类型，由护理侧按 orderId 幂等落库。
 */
data class OrderData(
	val orderId: String = "",
	val visitNo: String = "",
	val patientId: String = "",
	val visitId: String? = null,
	val orderClass: String = "",
	val orderStatus: String = "NEW",
	val itemCode: String? = null,
	val itemName: String? = null,
	val dose: String? = null,
	val doseUnit: String? = null,
	val freqCode: String? = null,
	val freqName: String? = null,
	val routeCode: String? = null,
	val routeName: String? = null,
	val longTempFlag: String? = null,
	val skinTestRequired: Boolean = false,
	val orderTime: Instant? = null,
	val startTime: Instant? = null,
	val comboId: String? = null,
	val comboSeq: String? = null,
	val recipeId: String? = null,
	val recipeSeq: String? = null,
	val orderControl: String? = null,
	val stopTime: Instant? = null,
	val verifyTime: Instant? = null,
	val doctorId: String? = null,
	val doctorName: String? = null,
	val verifyNurseId: String? = null,
	val verifyNurseName: String? = null,
	val applyNo: String? = null,
	val specimenType: String? = null,
	val bloodComponent: String? = null,
	val skinTestResult: String? = null,
	val qty: String? = null,
	val qtyUnit: String? = null,
	val remark: String? = null,
	val pharmReviewStatus: String? = null,
) : IntegrationPayload

/** 医嘱临床信息变更载荷：医嘱快照 + 变更集，对应 ORDER_CLINICAL_UPDATED。 */
data class OrderClinicalUpdateData(
	val order: OrderData = OrderData(),
	val change: ChangeSet = ChangeSet(),
) : IntegrationPayload

/** 执行计划载荷：单条医嘱的排程与药品/标本信息，供执行计划批量动作复用。 */
data class ExecPlanData(
	val execPlanId: String = "",
	val orderId: String = "",
	val visitNo: String = "",
	val patientId: String = "",
	val orderClass: String = "",
	val plannedExecTime: Instant? = null,
	val execStatus: String = "PENDING",
	val barcode: String? = null,
	val itemName: String? = null,
	val routeCode: String? = null,
	val routeName: String? = null,
	val longTempFlag: String? = null,
	val comboId: String? = null,
	val priorityCode: String? = null,
	val skinTestRequired: Boolean = false,
	val specimenType: String? = null,
	val usageText: String? = null,
	val dose: String? = null,
	val doseUnit: String? = null,
	val freqCode: String? = null,
) : IntegrationPayload

/** 手术改期载荷：原排程时间与新排程时间。 */
data class SurgeryRescheduleData(
	val oldScheduledTime: Instant? = null,
	val newScheduledTime: Instant? = null,
) : IntegrationPayload

/** 审嘱审核结果：APPROVED 表示通过，REJECTED 表示退回。 */
enum class ReviewResult { APPROVED, REJECTED }

/**
 * 审嘱提交载荷，对应唯一固定出站动作 ORDER / REVIEW_SUBMITTED。
 *
 * messageId 幂等号须为 OR-{hisOrderId}-{result}-g{generation}；
 * reviewGeneration 用于区分同一医嘱的多次审核。
 */
data class OrderReviewSubmitData(
	val orderId: String,
	val reviewGeneration: Long,
	val result: ReviewResult,
	val reviewer: Actor,
	val submittedAt: Instant,
	val reason: String? = null,
	val comboId: String? = null,
	val recipeId: String? = null,
) : IntegrationPayload

/** 审嘱业务回执：回带医嘱号、审核代次及 HIS 接受的结果。 */
data class OrderReviewReceipt(
	val orderId: String,
	val reviewGeneration: Long,
	val acceptedResult: ReviewResult? = null,
) : IntegrationReceipt

/** 输液完成载荷：执行计划、医嘱、袋码、执行人与结束时间。 */
data class InfusionCompleteData(
	val execPlanId: String,
	val orderId: String,
	val bagCode: String? = null,
	val executor: Actor,
	val endedAt: Instant,
) : IntegrationPayload

/** 执行类出站回执：回带执行计划号与 HIS 接受时间。 */
data class ExecutionReceipt(
	val execPlanId: String,
	val acceptedAt: Instant? = null,
) : IntegrationReceipt

/**
 * 自定义事实载荷。
 *
 * @param sourceRefId 厂家业务唯一号，用于跨帧幂等。
 * @param facts 事实字段集合，由护理规则按 source_type=HIS、source_code=action 消费。
 */
data class CustomFactData(
	val sourceRefId: String,
	val facts: Map<String, Any?>,
) : IntegrationPayload
