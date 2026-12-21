package com.ljq.nursing.modules.integration.application

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.AllergySnapshotData
import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.BloodIssueData
import com.ljq.his.api.integration.BloodTaskData
import com.ljq.his.api.integration.CriticalActions
import com.ljq.his.api.integration.CriticalData
import com.ljq.his.api.integration.DiagnosisActions
import com.ljq.his.api.integration.DiagnosisData
import com.ljq.his.api.integration.ExamActions
import com.ljq.his.api.integration.ExamReportData
import com.ljq.his.api.integration.ExamRequestData
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.his.api.integration.ExecPlanBatchData
import com.ljq.his.api.integration.ExecPlanStateChangeData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.IsolationActions
import com.ljq.his.api.integration.IsolationData
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.LabReportData
import com.ljq.his.api.integration.LabRequestData
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.his.api.integration.ExternalNursingTaskData
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderData
import com.ljq.his.api.integration.OrgActions
import com.ljq.his.api.integration.OrgUnitData
import com.ljq.his.api.integration.DictSnapshotData
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.his.api.integration.SpecimenData
import com.ljq.his.api.integration.StaffData
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.his.api.integration.SurgeryData
import com.ljq.his.api.integration.VisitActions
import com.ljq.his.api.integration.VisitEventData
import com.ljq.his.api.integration.VisitTransferData
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisClinicalSyncService
import com.ljq.nursing.modules.his.application.HisMasterDataSyncService
import com.ljq.nursing.modules.his.application.HisPatientVisitSyncService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import kotlin.reflect.KClass

data class IntegrationBindingResult(val summary: HisApplySummary)

/** 标准载荷的类型安全入口；转换只发生在标准 data → 现有 JsonNode 业务实现之间。 */
abstract class IntegrationInboundHandler<P : IntegrationPayload> {
	abstract val category: String
	abstract val action: String
	abstract val payloadType: KClass<P>

	protected abstract fun handleTyped(message: IntegrationMessage<P>, data: JsonNode): HisApplySummary

	@Suppress("UNCHECKED_CAST")
	fun handle(message: IntegrationMessage<IntegrationPayload>, mapper: ObjectMapper): HisApplySummary {
		require(category == message.category && action == message.action) {
			"入站 Binding 分派不一致: ${message.category}/${message.action} -> $category/$action"
		}
		require(payloadType.isInstance(message.data)) {
			"action $category/$action 需要 ${payloadType.qualifiedName}，实际为 ${message.data::class.qualifiedName}"
		}
		return handleTyped(message as IntegrationMessage<P>, mapper.valueToTree(message.data))
	}
}

private data class BindingKey(val category: String, val action: String)

private class JsonNodeInboundHandler<P : IntegrationPayload>(
	override val category: String,
	override val action: String,
	override val payloadType: KClass<P>,
	private val apply: (String, String, JsonNode) -> HisApplySummary?,
) : IntegrationInboundHandler<P>() {
	override fun handleTyped(message: IntegrationMessage<P>, data: JsonNode): HisApplySummary =
		apply(category, action, data) ?: throw IllegalStateException("护理 Handler 未接收 ${message.category}/${message.action}")
}

@Component
class IntegrationInboundBindingRegistry(
	handlers: List<IntegrationInboundHandler<*>>,
	masterData: HisMasterDataSyncService,
	visits: HisPatientVisitSyncService,
	clinical: HisClinicalSyncService,
	private val mapper: ObjectMapper,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val payloadMapper = mapper.copy().setDefaultPropertyInclusion(
		JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_NULL),
	)
	private val boundHandlers: Map<BindingKey, IntegrationInboundHandler<*>>

	init {
		val registered = LinkedHashMap<BindingKey, IntegrationInboundHandler<*>>()
		fun <P : IntegrationPayload> add(
			category: String,
			payloadType: KClass<P>,
			apply: (String, String, JsonNode) -> HisApplySummary?,
			vararg actions: String,
		) {
			for (action in actions) {
				val key = BindingKey(category, action)
				require(registered.putIfAbsent(key, JsonNodeInboundHandler(category, action, payloadType, apply)) == null) {
					"重复注册入站 Binding: $category/$action"
				}
			}
		}

		add(IntegrationCategories.ORG, OrgUnitData::class, masterData::apply, OrgActions.UNIT_REGISTERED, OrgActions.UNIT_UPDATED)
		add(IntegrationCategories.ORG, StaffData::class, masterData::apply, OrgActions.STAFF_REGISTERED, OrgActions.STAFF_UPDATED)
		add(IntegrationCategories.ORG, DictSnapshotData::class, masterData::apply, OrgActions.DICT_SNAPSHOT_SYNCED)

		val visitActions = arrayOf(
			VisitActions.ADMITTED, VisitActions.INFO_UPDATED, VisitActions.TRANSFER_OUT_NOTIFIED,
			VisitActions.TRANSFER_CANCELLED, VisitActions.BED_CHANGED, VisitActions.DISCHARGED,
			VisitActions.NO_FEE_DISCHARGED, VisitActions.DISCHARGE_CANCELLED, VisitActions.ADMISSION_CANCELLED,
			VisitActions.DANGER_LEVEL_CHANGED, VisitActions.NURSE_LEVEL_CHANGED, VisitActions.DIET_CHANGED,
			VisitActions.DUTY_STAFF_CHANGED,
		)
		add(IntegrationCategories.VISIT, VisitEventData::class, visits::apply, *visitActions)

		add(IntegrationCategories.DIAGNOSIS, DiagnosisData::class, clinical::apply, DiagnosisActions.RECORDED, DiagnosisActions.UPDATED)
		add(
			IntegrationCategories.ALLERGY, AllergySnapshotData::class, clinical::apply,
			AllergyActions.RECORDED, AllergyActions.CORRECTED, AllergyActions.SNAPSHOT_REPLACED,
		)
		add(IntegrationCategories.ISOLATION, IsolationData::class, clinical::apply, IsolationActions.STARTED, IsolationActions.UPDATED, IsolationActions.ENDED)
		add(
			IntegrationCategories.ORDER, OrderData::class, clinical::apply,
			OrderActions.CREATED, OrderActions.INFO_UPDATED, OrderActions.CLINICAL_UPDATED, OrderActions.VERIFIED,
			OrderActions.STOPPED, OrderActions.CANCELLED, OrderActions.VOIDED,
		)
		add(
			IntegrationCategories.EXECUTION, ExecPlanBatchData::class, clinical::apply,
			ExecutionActions.PLAN_CREATED, ExecutionActions.PLAN_UPDATED, ExecutionActions.PLAN_RESCHEDULED,
		)
		add(
			IntegrationCategories.EXECUTION, ExecPlanStateChangeData::class, clinical::apply,
			ExecutionActions.PLAN_CANCELLED, ExecutionActions.PLAN_VOIDED,
		)
		add(
			IntegrationCategories.LAB, LabRequestData::class, clinical::apply,
			LabActions.REQUESTED, LabActions.REQUEST_UPDATED, LabActions.REQUEST_STATUS_CHANGED, LabActions.REQUEST_CANCELLED,
		)
		add(
			IntegrationCategories.LAB, LabReportData::class, clinical::apply,
			LabActions.REPORT_RELEASED, LabActions.REPORT_UPDATED, LabActions.RESULT, LabActions.RESULT_UPSERT,
		)
		add(
			IntegrationCategories.SPECIMEN, SpecimenData::class, clinical::apply,
			SpecimenActions.REGISTERED, SpecimenActions.UPDATED, SpecimenActions.BARCODE_UPDATED, SpecimenActions.CANCELLED,
		)
		add(
			IntegrationCategories.EXAM, ExamRequestData::class, clinical::apply,
			ExamActions.REQUESTED, ExamActions.REQUEST_UPDATED, ExamActions.REQUEST_STATUS_CHANGED, ExamActions.REQUEST_CANCELLED,
		)
		add(
			IntegrationCategories.EXAM, ExamReportData::class, clinical::apply,
			ExamActions.REPORT_RELEASED, ExamActions.REPORT_UPDATED, ExamActions.RESULT, ExamActions.RESULT_UPSERT,
		)
		add(IntegrationCategories.CRITICAL, CriticalData::class, clinical::apply, CriticalActions.RAISED, CriticalActions.UPDATED, CriticalActions.CANCELLED)
		add(
			IntegrationCategories.BLOOD, BloodIssueData::class, clinical::apply,
			BloodActions.ISSUED, BloodActions.ISSUE_UPDATED, BloodActions.ISSUE_CANCELLED,
		)
		add(
			IntegrationCategories.BLOOD, BloodTaskData::class, clinical::apply,
			BloodActions.TASK_ASSIGNED, BloodActions.TASK_UPDATED, BloodActions.TASK_CANCELLED,
		)
		add(
			IntegrationCategories.SURGERY, SurgeryData::class, clinical::apply,
			SurgeryActions.SCHEDULED, SurgeryActions.RESCHEDULED, SurgeryActions.INFO_UPDATED, SurgeryActions.STARTED,
			SurgeryActions.COMPLETED, SurgeryActions.CANCELLED, SurgeryActions.REOPENED,
		)
		add(
			IntegrationCategories.NURSING_TASK, ExternalNursingTaskData::class, clinical::apply,
			NursingTaskActions.ASSIGNED, NursingTaskActions.UPDATED, NursingTaskActions.CANCELLED,
		)
		for (handler in handlers) {
			require(registered.putIfAbsent(BindingKey(handler.category, handler.action), handler) == null) {
				"重复注册入站 Binding: ${handler.category}/${handler.action}"
			}
		}
		boundHandlers = registered
	}

	fun dispatch(message: IntegrationMessage<IntegrationPayload>): IntegrationBindingResult? {
		IntegrationRegistry.validate(message)
		if (message.category == IntegrationCategories.CUSTOM) return null
		val handler = boundHandlers[BindingKey(message.category, message.action)]
			?: return IntegrationBindingResult(HisApplySummary(skipped = 1)).also {
				log.warn(
					"入站标准 action 已注册但护理侧无业务绑定，跳过落库 category={} action={} messageId={}",
					message.category, message.action, message.messageId,
				)
			}
		return IntegrationBindingResult(handler.handle(message, payloadMapper))
	}
}

/** 转科确认：直接进入标准 VISIT_TRANSFERRED 就诊入口。 */
@Component
class VisitTransferIntegrationHandler(
	private val visits: HisPatientVisitSyncService,
) : IntegrationInboundHandler<VisitTransferData>() {
	override val category: String = IntegrationCategories.VISIT
	override val action: String = VisitActions.TRANSFERRED
	override val payloadType: KClass<VisitTransferData> = VisitTransferData::class

	override fun handleTyped(message: IntegrationMessage<VisitTransferData>, data: JsonNode): HisApplySummary {
		require(message.data.to.wardCode?.isNotBlank() == true) { "转科报文必须携带新病区 wardCode" }
		return requireNotNull(visits.apply(category, action, data)) { "转科 Handler 未接收 ${message.category}/${message.action}" }
	}
}
