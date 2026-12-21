package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.CriticalActions
import com.ljq.his.api.integration.DiagnosisActions
import com.ljq.his.api.integration.ExamActions
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IsolationActions
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.SpecimenActions
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.nursing.modules.his.application.sync.ExamSync
import com.ljq.nursing.modules.his.application.sync.HisJson
import com.ljq.nursing.modules.his.application.sync.HisTaskSync
import com.ljq.nursing.modules.his.application.sync.LabSync
import com.ljq.nursing.modules.his.application.sync.OrderSync
import com.ljq.nursing.modules.his.application.sync.PatientInfoSync
import com.ljq.nursing.modules.his.application.sync.SurgerySync
import com.ljq.nursing.modules.his.application.sync.execution.ExecutionPlanSync
import com.ljq.nursing.modules.transfusion.application.TransfusionInboundService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 临床入站：过敏 / 隔离 / 医嘱 / 执行计划→床旁作业或任务 / 发药核对 / 手术→任务 / 检验检查 / 危急值→独立表 / 发血核对。
 * 用药/输液/皮试/抽血写 [lmn_bedside_work]；手术/护理写 lmn_nurse_task；危急值写 lmn_critical_value。
 *
 * 结构拆分后本类为门面：@Transactional 入口 [apply] 与各 apply* 保留，
 * 具体落库委托 [com.ljq.nursing.modules.his.application.sync] 子包协作者（跨 bean 代理，REQUIRED 加入）。
 */
@Service
class HisClinicalSyncService(
	orderSync: OrderSync,
	executionPlanSync: ExecutionPlanSync,
	labSync: LabSync,
	examSync: ExamSync,
	surgerySync: SurgerySync,
	patientInfoSync: PatientInfoSync,
	hisTaskSync: HisTaskSync,
	private val bloodInbound: TransfusionInboundService,
	private val mapper: ObjectMapper,
) {
	private val collaborators = Collaborators(
		orderSync, executionPlanSync, labSync, examSync, surgerySync, patientInfoSync, hisTaskSync,
	)

	/** 标准 category + action 入口；行为仍由现有 shape-driven JsonNode 实现承担。 */
	@Transactional
	fun apply(category: String, action: String, businessBody: Any?): HisApplySummary? {
		val node = HisJson.toObjectNode(mapper, businessBody) ?: return null
		val domain = category.trim().uppercase()
		val code = action.trim().uppercase()
		return when (domain) {
			IntegrationCategories.DIAGNOSIS -> when (code) {
				DiagnosisActions.RECORDED, DiagnosisActions.UPDATED -> collaborators.patientInfoSync.applyDiagnosis(node, code)
				else -> null
			}
			IntegrationCategories.ALLERGY -> when (code) {
				AllergyActions.RECORDED, AllergyActions.CORRECTED, AllergyActions.SNAPSHOT_REPLACED ->
					collaborators.patientInfoSync.applyAllergy(node, code)
				else -> null
			}
			IntegrationCategories.ISOLATION -> when (code) {
				IsolationActions.STARTED, IsolationActions.UPDATED, IsolationActions.ENDED ->
					collaborators.patientInfoSync.applyIsolation(node, code)
				else -> null
			}
			IntegrationCategories.ORDER -> when (code) {
				OrderActions.CREATED, OrderActions.INFO_UPDATED, OrderActions.CLINICAL_UPDATED, OrderActions.VERIFIED,
				OrderActions.STOPPED, OrderActions.CANCELLED, OrderActions.VOIDED,
				-> collaborators.orderSync.applyOrder(node, code)
				else -> null
			}
			IntegrationCategories.EXECUTION -> when (code) {
				ExecutionActions.PLAN_CREATED, ExecutionActions.PLAN_UPDATED, ExecutionActions.PLAN_RESCHEDULED,
				ExecutionActions.PLAN_CANCELLED, ExecutionActions.PLAN_VOIDED,
				-> collaborators.executionPlanSync.apply(node, code)
				else -> null
			}
			IntegrationCategories.LAB -> when (code) {
				LabActions.REQUESTED, LabActions.REQUEST_UPDATED, LabActions.REQUEST_CANCELLED ->
					collaborators.labSync.applyLabRequest(node, code)
				LabActions.REQUEST_STATUS_CHANGED -> collaborators.labSync.applyLabRequestStatus(node, code)
				LabActions.REPORT_RELEASED, LabActions.REPORT_UPDATED, LabActions.RESULT, LabActions.RESULT_UPSERT ->
					collaborators.labSync.applyLabResult(node, code)
				else -> null
			}
			IntegrationCategories.SPECIMEN -> when (code) {
				SpecimenActions.REGISTERED, SpecimenActions.UPDATED, SpecimenActions.BARCODE_UPDATED, SpecimenActions.CANCELLED ->
					collaborators.labSync.applySpecimen(node, code)
				else -> null
			}
			IntegrationCategories.EXAM -> when (code) {
				ExamActions.REQUESTED, ExamActions.REQUEST_UPDATED, ExamActions.REQUEST_CANCELLED ->
					collaborators.examSync.applyExamRequest(node, code)
				ExamActions.REQUEST_STATUS_CHANGED -> collaborators.examSync.applyExamRequestStatus(node, code)
				ExamActions.REPORT_RELEASED, ExamActions.REPORT_UPDATED, ExamActions.RESULT, ExamActions.RESULT_UPSERT ->
					collaborators.examSync.applyExamResult(node, code)
				else -> null
			}
			IntegrationCategories.CRITICAL -> when (code) {
				CriticalActions.RAISED, CriticalActions.UPDATED -> collaborators.labSync.applyLabCritical(node, code)
				CriticalActions.CANCELLED -> collaborators.labSync.applyLabCriticalCancel(node, code)
				else -> null
			}
			IntegrationCategories.BLOOD -> when (code) {
				BloodActions.ISSUED, BloodActions.ISSUE_UPDATED, BloodActions.ISSUE_CANCELLED ->
					bloodInbound.applyIssue(node, code)
				BloodActions.TASK_ASSIGNED, BloodActions.TASK_UPDATED, BloodActions.TASK_CANCELLED ->
					bloodInbound.applyTask(node, code)
				else -> null
			}
			IntegrationCategories.SURGERY -> when (code) {
				SurgeryActions.SCHEDULED, SurgeryActions.RESCHEDULED, SurgeryActions.INFO_UPDATED,
				SurgeryActions.STARTED, SurgeryActions.COMPLETED, SurgeryActions.CANCELLED, SurgeryActions.REOPENED,
				-> collaborators.surgerySync.applySurgery(node, code)
				else -> null
			}
			IntegrationCategories.NURSING_TASK -> when (code) {
				NursingTaskActions.ASSIGNED, NursingTaskActions.UPDATED -> collaborators.hisTaskSync.applyHisTask(node, code)
				NursingTaskActions.CANCELLED -> collaborators.hisTaskSync.cancelHisTask(node, code)
				else -> null
			}
			else -> null
		}
	}

	@Transactional
	fun applyAllergy(body: JsonNode): HisApplySummary = collaborators.patientInfoSync.applyAllergy(body)

	@Transactional
	fun applyIsolation(body: JsonNode): HisApplySummary = collaborators.patientInfoSync.applyIsolation(body)

	@Transactional
	fun applyOrder(body: JsonNode, action: String = OrderActions.CREATED): HisApplySummary =
		collaborators.orderSync.applyOrder(body, action)

	@Transactional
	fun applyExecPlan(body: JsonNode): HisApplySummary = collaborators.executionPlanSync.apply(body)

	@Transactional
	fun applySurgery(body: JsonNode): HisApplySummary = collaborators.surgerySync.applySurgery(body)

	@Transactional
	fun applyLabRequest(body: JsonNode): HisApplySummary = collaborators.labSync.applyLabRequest(body)

	@Transactional
	fun applySpecimen(body: JsonNode): HisApplySummary = collaborators.labSync.applySpecimen(body)

	@Transactional
	fun applyExamRequest(body: JsonNode): HisApplySummary = collaborators.examSync.applyExamRequest(body)

	@Transactional
	fun applyExamRequestStatus(body: JsonNode): HisApplySummary = collaborators.examSync.applyExamRequestStatus(body)

	@Transactional
	fun applyLabRequestStatus(body: JsonNode): HisApplySummary = collaborators.labSync.applyLabRequestStatus(body)

	@Transactional
	fun applyDiagnosis(body: JsonNode): HisApplySummary = collaborators.patientInfoSync.applyDiagnosis(body)

	@Transactional
	fun applyLabResult(body: JsonNode): HisApplySummary = collaborators.labSync.applyLabResult(body)

	@Transactional
	fun applyExamResult(body: JsonNode): HisApplySummary = collaborators.examSync.applyExamResult(body)

	@Transactional
	fun applyHisTask(body: JsonNode): HisApplySummary = collaborators.hisTaskSync.applyHisTask(body)

	@Transactional
	fun cancelHisTask(body: JsonNode): HisApplySummary = collaborators.hisTaskSync.cancelHisTask(body)

	@Transactional
	fun applyLabCritical(body: JsonNode, action: String = CriticalActions.RAISED): HisApplySummary =
		collaborators.labSync.applyLabCritical(body, action)

	@Transactional
	fun applyLabCriticalCancel(body: JsonNode): HisApplySummary = collaborators.labSync.applyLabCriticalCancel(body)

	private class Collaborators(
		val orderSync: OrderSync,
		val executionPlanSync: ExecutionPlanSync,
		val labSync: LabSync,
		val examSync: ExamSync,
		val surgerySync: SurgerySync,
		val patientInfoSync: PatientInfoSync,
		val hisTaskSync: HisTaskSync,
	)
}