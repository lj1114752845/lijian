package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import kotlin.reflect.KClass

/** 当前生产入站 action 的完整注册目录；扩展 action 只能在完成 Payload 注册后加入。 */
fun integrationInboundDefinitions(): List<IntegrationActionDefinition<*, *>> = listOf(
	inboundDef(OrgActions.UNIT_REGISTERED, IntegrationCategories.ORG, OrgUnitData::class),
	inboundDef(OrgActions.UNIT_UPDATED, IntegrationCategories.ORG, OrgUnitData::class),
	inboundDef(OrgActions.STAFF_REGISTERED, IntegrationCategories.ORG, StaffData::class),
	inboundDef(OrgActions.STAFF_UPDATED, IntegrationCategories.ORG, StaffData::class),
	inboundDef(OrgActions.DICT_SNAPSHOT_SYNCED, IntegrationCategories.ORG, DictSnapshotData::class),
	inboundDef(PatientActions.REGISTERED, IntegrationCategories.PATIENT, PatientSnapshot::class),
	inboundDef(PatientActions.UPDATED, IntegrationCategories.PATIENT, PatientSnapshot::class),
	inboundDef(VisitActions.ADMITTED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.INFO_UPDATED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.TRANSFER_OUT_NOTIFIED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.TRANSFERRED, IntegrationCategories.VISIT, VisitTransferData::class),
	inboundDef(VisitActions.TRANSFER_CANCELLED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.BED_CHANGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.DISCHARGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.NO_FEE_DISCHARGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.DISCHARGE_CANCELLED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.ADMISSION_CANCELLED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.DANGER_LEVEL_CHANGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.NURSE_LEVEL_CHANGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.DIET_CHANGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(VisitActions.DUTY_STAFF_CHANGED, IntegrationCategories.VISIT, VisitEventData::class),
	inboundDef(DiagnosisActions.RECORDED, IntegrationCategories.DIAGNOSIS, DiagnosisData::class),
	inboundDef(DiagnosisActions.UPDATED, IntegrationCategories.DIAGNOSIS, DiagnosisData::class),
	inboundDef(AllergyActions.RECORDED, IntegrationCategories.ALLERGY, AllergySnapshotData::class),
	inboundDef(AllergyActions.CORRECTED, IntegrationCategories.ALLERGY, AllergySnapshotData::class),
	inboundDef(AllergyActions.SNAPSHOT_REPLACED, IntegrationCategories.ALLERGY, AllergySnapshotData::class),
	inboundDef(IsolationActions.STARTED, IntegrationCategories.ISOLATION, IsolationData::class),
	inboundDef(IsolationActions.UPDATED, IntegrationCategories.ISOLATION, IsolationData::class),
	inboundDef(IsolationActions.ENDED, IntegrationCategories.ISOLATION, IsolationData::class),
	inboundDef(OrderActions.CREATED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.INFO_UPDATED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.CLINICAL_UPDATED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.VERIFIED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.STOPPED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.CANCELLED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(OrderActions.VOIDED, IntegrationCategories.ORDER, OrderData::class),
	inboundDef(ExecutionActions.PLAN_CREATED, IntegrationCategories.EXECUTION, ExecPlanBatchData::class),
	inboundDef(ExecutionActions.PLAN_UPDATED, IntegrationCategories.EXECUTION, ExecPlanBatchData::class),
	inboundDef(ExecutionActions.PLAN_RESCHEDULED, IntegrationCategories.EXECUTION, ExecPlanBatchData::class),
	inboundDef(ExecutionActions.PLAN_CANCELLED, IntegrationCategories.EXECUTION, ExecPlanStateChangeData::class),
	inboundDef(ExecutionActions.PLAN_VOIDED, IntegrationCategories.EXECUTION, ExecPlanStateChangeData::class),
	inboundDef(LabActions.REQUESTED, IntegrationCategories.LAB, LabRequestData::class),
	inboundDef(LabActions.REQUEST_UPDATED, IntegrationCategories.LAB, LabRequestData::class),
	inboundDef(LabActions.REQUEST_STATUS_CHANGED, IntegrationCategories.LAB, LabRequestData::class),
	inboundDef(LabActions.REQUEST_CANCELLED, IntegrationCategories.LAB, LabRequestData::class),
	inboundDef(LabActions.REPORT_RELEASED, IntegrationCategories.LAB, LabReportData::class),
	inboundDef(LabActions.REPORT_UPDATED, IntegrationCategories.LAB, LabReportData::class),
	inboundDef(LabActions.RESULT, IntegrationCategories.LAB, LabReportData::class),
	inboundDef(LabActions.RESULT_UPSERT, IntegrationCategories.LAB, LabReportData::class),
	inboundDef(SpecimenActions.REGISTERED, IntegrationCategories.SPECIMEN, SpecimenData::class),
	inboundDef(SpecimenActions.UPDATED, IntegrationCategories.SPECIMEN, SpecimenData::class),
	inboundDef(SpecimenActions.BARCODE_UPDATED, IntegrationCategories.SPECIMEN, SpecimenData::class),
	inboundDef(SpecimenActions.CANCELLED, IntegrationCategories.SPECIMEN, SpecimenData::class),
	inboundDef(ExamActions.REQUESTED, IntegrationCategories.EXAM, ExamRequestData::class),
	inboundDef(ExamActions.REQUEST_UPDATED, IntegrationCategories.EXAM, ExamRequestData::class),
	inboundDef(ExamActions.REQUEST_STATUS_CHANGED, IntegrationCategories.EXAM, ExamRequestData::class),
	inboundDef(ExamActions.REQUEST_CANCELLED, IntegrationCategories.EXAM, ExamRequestData::class),
	inboundDef(ExamActions.REPORT_RELEASED, IntegrationCategories.EXAM, ExamReportData::class),
	inboundDef(ExamActions.REPORT_UPDATED, IntegrationCategories.EXAM, ExamReportData::class),
	inboundDef(ExamActions.RESULT, IntegrationCategories.EXAM, ExamReportData::class),
	inboundDef(ExamActions.RESULT_UPSERT, IntegrationCategories.EXAM, ExamReportData::class),
	inboundDef(CriticalActions.RAISED, IntegrationCategories.CRITICAL, CriticalData::class),
	inboundDef(CriticalActions.UPDATED, IntegrationCategories.CRITICAL, CriticalData::class),
	inboundDef(CriticalActions.CANCELLED, IntegrationCategories.CRITICAL, CriticalData::class),
	inboundDef(BloodActions.ISSUED, IntegrationCategories.BLOOD, BloodIssueData::class),
	inboundDef(BloodActions.ISSUE_UPDATED, IntegrationCategories.BLOOD, BloodIssueData::class),
	inboundDef(BloodActions.ISSUE_CANCELLED, IntegrationCategories.BLOOD, BloodIssueData::class),
	inboundDef(BloodActions.TASK_ASSIGNED, IntegrationCategories.BLOOD, BloodTaskData::class),
	inboundDef(BloodActions.TASK_UPDATED, IntegrationCategories.BLOOD, BloodTaskData::class),
	inboundDef(BloodActions.TASK_CANCELLED, IntegrationCategories.BLOOD, BloodTaskData::class),
	inboundDef(SurgeryActions.SCHEDULED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.RESCHEDULED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.INFO_UPDATED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.STARTED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.COMPLETED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.CANCELLED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(SurgeryActions.REOPENED, IntegrationCategories.SURGERY, SurgeryData::class),
	inboundDef(NursingTaskActions.ASSIGNED, IntegrationCategories.NURSING_TASK, ExternalNursingTaskData::class),
	inboundDef(NursingTaskActions.UPDATED, IntegrationCategories.NURSING_TASK, ExternalNursingTaskData::class),
	inboundDef(NursingTaskActions.CANCELLED, IntegrationCategories.NURSING_TASK, ExternalNursingTaskData::class),
	inboundDef(NoticeActions.PUBLISHED, IntegrationCategories.NOTICE, NoticeData::class),
	inboundDef(NoticeActions.WITHDRAWN, IntegrationCategories.NOTICE, NoticeData::class),
	openInboundCategory(IntegrationCategories.CUSTOM, CustomEventData::class),
)

/**
 * 构造一个固定入站动作定义：direction = IN、messageKind = EVENT、contractVersion = 1、
 * receiptType = ProcessingReceipt，description 取动作码本身。
 *
 * @param code 固定动作码，取自各 *Actions 常量。
 * @param category 业务类别，取自 IntegrationCategories。
 * @param payloadType 该动作的强类型载荷。
 */
private fun <P : IntegrationPayload> inboundDef(
	code: String,
	category: String,
	payloadType: KClass<P>,
): IntegrationActionDefinition<P, ProcessingReceipt> = IntegrationActionDefinition(
	category = category,
	code = code,
	direction = Direction.IN,
	messageKind = MessageKind.EVENT,
	contractVersion = 1,
	payloadType = payloadType,
	receiptType = ProcessingReceipt::class,
	description = code,
)

/**
 * 构造开放入站类别定义：code = *、openAction = true，其余与 [inboundDef] 一致。
 *
 * 当前仅 CUSTOM 类别使用；Registry 命中后会把 code 回填为实际的 CUSTOM_xxx action。
 *
 * @param category 开放入站类别，当前为 CUSTOM。
 * @param payloadType 该类别的强类型载荷。
 */
private fun <P : IntegrationPayload> openInboundCategory(
	category: String,
	payloadType: KClass<P>,
): IntegrationActionDefinition<P, ProcessingReceipt> = IntegrationActionDefinition(
	category = category,
	code = "*",
	direction = Direction.IN,
	messageKind = MessageKind.EVENT,
	contractVersion = 1,
	payloadType = payloadType,
	receiptType = ProcessingReceipt::class,
	openAction = true,
	description = "$category 开放入站动作",
)
