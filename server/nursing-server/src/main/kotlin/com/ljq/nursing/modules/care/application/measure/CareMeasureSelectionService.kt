package com.ljq.nursing.modules.care.application.measure

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareFlowActionTypes
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareMeasureExecution
import com.ljq.nursing.modules.care.application.CareMeasurePrompt
import com.ljq.nursing.modules.care.application.CareMeasureSelection
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.CareThenAction
import com.ljq.nursing.modules.care.application.action.CareTaskAction
import com.ljq.nursing.modules.care.application.action.CareTplAction
import com.ljq.nursing.modules.care.application.context.CareEventContextFactory
import com.ljq.nursing.modules.care.application.context.CareQcContext
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** 护理措施勾选完整用例：命中提示、频次归一、开停计划与非巡视措施执行。 */
@Service
class CareMeasureSelectionService(
    private val engine: CareRuleEngine,
    private val templates: CareRuleTemplateJdbcRepository,
    private val triggerContext: TriggerContextBuilder,
    private val contexts: CareEventContextFactory,
    private val riskRepo: PatVisitRiskJdbcRepository,
    private val realtime: RealtimePublisher,
    private val tplAction: CareTplAction,
    private val taskAction: CareTaskAction,
    private val careRules: CareRuleJdbcRepository,
    private val openEvents: CareOpenEventJdbcRepository,
    private val assessments: SheetAssessmentJdbcRepository,
    private val replacementHooks: List<CareMeasureReplacementHook> = emptyList(),
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 同步窥探归档后是否需要弹措施勾选；不执行任何 then 动作。 */
    fun peekMeasurePrompt(
        recordId: String,
        sheetCode: String,
        patientId: String,
        visitId: String?,
        cureNo: String,
        score: BigDecimal,
        details: Map<String, Map<String, Any?>>,
        operator: LoginUser,
        sheetName: String? = null,
        sheetCategory: String? = null,
    ): CareMeasurePrompt? {
        val ctx = contexts.enrich(
            CareEventContext(
                source = TriggerSource.Sheet(
                    sheetCode = sheetCode.trim(),
                    sheetName = sheetName?.trim()?.ifBlank { null },
                    sheetCategory = sheetCategory?.trim()?.ifBlank { null },
                    recordId = recordId.trim(),
                    score = score,
                    recordTime = null,
                    submitTime = null,
                    signTime = null,
                    status = null,
                    signerId = null,
                    signerName = null,
                    details = details,
                    qc = CareQcContext.forSheet(sheetCode, recordId),
                    at = Instant.now(),
                ),
                patientId = patientId,
                visitId = visitId,
                cureNo = cureNo,
                operatorEmpNo = operator.empNo,
                operatorName = operator.name,
            ),
        )
        val evalInput = triggerContext.build(ctx)
        for (matched in engine.selectMatched(ctx, evalInput).rules) {
            val rule = matched.rule
            val apply = matched.actions.firstOrNull { it.type == CareFlowActionTypes.APPLY_TPL } ?: continue
            val tpl = apply.raw["tpl"]?.toString()?.trim()?.ifBlank { null }
            if (tpl.isNullOrBlank()) {
                log.warn("applyTpl 缺少 tpl rule={}", rule.code)
                continue
            }
            val tplName = templates.findTplName(tpl) ?: run {
                log.warn("applyTpl 模板不存在或未启用 tpl={} rule={}", tpl, rule.code)
                continue
            }
            val scoped = tplAction.selectItems(templates.listTplItems(tpl), apply.raw["items"])
            val promptItems = scoped.filter { !it.autoExec }
            if (promptItems.isEmpty()) continue
            val states = careRules.listMeasureStatesByCure(cureNo, listOf(tpl))
            val executions = promptItems.associate { item ->
                val code = item.itemCode.trim().uppercase()
                val state = states["${tpl.trim().uppercase()}::$code"]
                code to CareMeasureExecution(
                    exists = state?.exists == true,
                    executed = state?.executed == true,
                    active = state?.active == true,
                    activeFreq = state?.activeFreq,
                    activeExecLimit = state?.activeExecLimit,
                )
            }
            return CareMeasurePrompt(
                ruleCode = rule.code,
                tplCode = tpl,
                tplName = tplName,
                reason = apply.raw["reason"]?.toString()?.trim()?.ifBlank { null },
                items = promptItems,
                executions = executions,
            )
        }
        return null
    }

    /**
     * 护士勾选措施后执行（可不选任何措施）。
     * [selections]：itemCode → 本次新开实例频次与生成次数快照（仅 patrol 生效）。
     * 复评勾选已有措施时取消旧未执行实例并新开；未勾选不动，旧评估晚确认不替换较新批次。
     */
    @Transactional
    fun applySelectedMeasures(
        tplCode: String,
        selections: Map<String, CareMeasureSelection>,
        patientId: String,
        visitId: String?,
        cureNo: String,
        ruleCode: String?,
        reason: String?,
        recordId: String?,
        sheetCode: String?,
        operator: LoginUser,
    ): String? {
        val tpl = tplCode.trim()
        val pid = patientId.trim()
        val cure = cureNo.trim()
        if (pid.isEmpty()) throw BizException.badRequest("patientId 不能为空")
        if (cure.isEmpty()) throw BizException.badRequest("cureNo 不能为空")
        val visitStatus = careRules.lockVisitStatus(cure)
        if (visitStatus.equals(VisitStatuses.OUT, ignoreCase = true) ||
            visitStatus.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
        ) {
            throw BizException.conflict("就诊已出院，不能开立护理措施")
        }
        val visitPatientId = riskRepo.findPatientIdByCureNo(cure)
        if (visitPatientId != null && !visitPatientId.equals(pid, ignoreCase = true)) {
            throw BizException.badRequest("患者与诊疗号不一致，已拒绝开护理措施")
        }
        val sourceRecordId = recordId?.trim()?.ifBlank { null }
        val assessment = sourceRecordId?.let {
            assessments.findById(it) ?: throw BizException.badRequest("评估记录不存在")
        }
        if (assessment != null) {
            if (assessment.status != 2) {
                throw BizException.conflict("评估记录尚未归档，不能开立护理措施")
            }
            if (!assessment.cureNo.equals(cure, ignoreCase = true) || !assessment.patientId.equals(pid, ignoreCase = true)) {
                throw BizException.badRequest("评估记录不属于当前患者")
            }
            if (!sheetCode.isNullOrBlank() && !assessment.sheetCode.equals(sheetCode.trim(), ignoreCase = true)) {
                throw BizException.badRequest("评估记录与文书类型不一致")
            }
            if (!visitId.isNullOrBlank() &&
                (assessment.visitId.isNullOrBlank() || !assessment.visitId.equals(visitId.trim(), ignoreCase = true))
            ) {
                throw BizException.badRequest("评估记录与就诊不一致")
            }
        }
        val tplItems = templates.listTplItems(tpl)
        val requestedCodes = selections.keys.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
        val selectedItems = if (requestedCodes.isEmpty()) {
            emptyList()
        } else {
            tplAction.selectItems(tplItems, requestedCodes)
        }
        val selectedCodes = selectedItems.map { it.itemCode.trim().uppercase() }.toSet()
        val invalidCodes = requestedCodes - selectedCodes
        if (invalidCodes.isNotEmpty()) {
            throw BizException.badRequest("所选措施不存在或已停用：${invalidCodes.joinToString("、")}")
        }
        val activeBefore = careRules.listActiveItemsForTpl(cure, tpl)
            .filter { it.itemCode.trim().uppercase() in selectedCodes }
        val activeBeforeByCode = activeBefore.groupBy { it.itemCode.trim().uppercase() }
        val staleActiveCodes = if (assessment == null || selectedItems.isEmpty()) {
            emptySet()
        } else {
            activeBefore
                .filter { active ->
                    !active.sourceRecordId.isNullOrBlank() && isOlderAssessment(assessment, active)
                }
                .map { it.itemCode.trim().uppercase() }
                .toSet()
        }
        val normalized = CareMeasureSelectionSupport.normalize(selections)
        val actor = AuditActor.of(operator)
        val rule = CareMeasureSelectionSupport.manualRule(ruleCode, sheetCode)
        val eventId = sourceRecordId?.let {
            UUID.nameUUIDFromBytes("SELECT:$it:$tpl".toByteArray()).toString().replace("-", "")
        } ?: TimeOrderedUuid.next()
        val chosen = if (normalized.codes.isEmpty()) {
            emptyList()
        } else {
            CareMeasureSelectionSupport.applyOverrides(
                selectedItems.filter { it.itemCode.trim().uppercase() !in staleActiveCodes },
                normalized.freqOverrides,
                normalized.limitOverrides,
            )
        }
        val claim = openEvents.claim(
            eventId,
            CareOpenEventJdbcRepository.Kind.SELECT,
            cure,
            tpl,
            actor.at,
        )
        if (!claim.created) return claim.row.planId
        val ctx = contexts.enrich(
            CareEventContext(
                source = TriggerSource.Sheet(
                    sheetCode = sheetCode.orEmpty(),
                    sheetName = null,
                    sheetCategory = null,
                    recordId = sourceRecordId.orEmpty(),
                    eventId = eventId,
                    score = null,
                    recordTime = assessment?.recordTime,
                    submitTime = assessment?.submitTime,
                    signTime = assessment?.signTime,
                    status = assessment?.status,
                    signerId = assessment?.signerId,
                    signerName = assessment?.signerName,
                    details = emptyMap(),
                    qc = CareQcContext.forSheet(sheetCode.orEmpty(), recordId.orEmpty()),
                    at = Instant.now(),
                ),
                patientId = pid,
                visitId = visitId,
                cureNo = cure,
                operatorEmpNo = operator.empNo,
                operatorName = operator.name,
            ),
        )
        if (normalized.codes.isEmpty()) return null
        var planId: String? = null
        val patrols = chosen.filter { it.execType == CareMeasureExecTypes.PATROL }
        if (patrols.isNotEmpty()) {
            planId = tplAction.openTpl(
                tplCode = tpl,
                then = CareThenAction(
                    addTpl = tpl,
                    items = patrols.map { it.itemCode },
                    reason = reason,
                ),
                rule = rule,
                ctx = ctx,
                actor = actor,
                freqOverrides = normalized.freqOverrides,
                limitOverrides = normalized.limitOverrides,
                preserveActive = false,
            )
            if (sourceRecordId != null && replacementHooks.isNotEmpty()) {
                val activeAfter = careRules.listActiveItemsForTpl(cure, tpl)
                    .filter { it.sourceRecordId == sourceRecordId }
                    .groupBy { it.itemCode.trim().uppercase() }
                val replacements = patrols.mapNotNull { item ->
                    val code = item.itemCode.trim().uppercase()
                    val previousIds = activeBeforeByCode[code].orEmpty().map { it.itemId }
                    val newRef = activeAfter[code].orEmpty().firstOrNull() ?: return@mapNotNull null
                    if (previousIds.isEmpty()) return@mapNotNull null
                    CareMeasureReplacement(
                        previousItemIds = previousIds,
                        newItemId = newRef.itemId,
                        itemCode = item.itemCode,
                        itemName = item.itemName,
                        freq = item.freq,
                        execLimit = item.execLimit,
                    )
                }
                if (replacements.isNotEmpty()) {
                    replacementHooks.forEach {
                        it.afterReplaced(cure, tpl, sourceRecordId, replacements, actor)
                    }
                }
            }
        }
        var taskNotify = patrols.isNotEmpty()
        for (item in chosen.filter { it.execType != CareMeasureExecTypes.PATROL }) {
            if (taskAction.executeNonPatrolMeasure(item, ctx, actor)) taskNotify = true
        }
        if (taskNotify) realtime.taskChanged(cure, op = "CREATE")
        return planId
    }

    private fun isOlderAssessment(
        current: SheetAssessmentJdbcRepository.RecordRow,
        active: CareRuleJdbcRepository.ActiveItemRef,
    ): Boolean {
        val activeRecordId = active.sourceRecordId ?: return false
        val currentAt = current.recordTime ?: current.submitTime ?: return true
        val activeAt = active.sourceRecordTime ?: active.sourceSubmitTime ?: return true
        val atOrder = currentAt.compareTo(activeAt)
        if (atOrder != 0) return atOrder < 0
        val currentSubmittedAt = current.submitTime
        val activeSubmittedAt = active.sourceSubmitTime
        if (currentSubmittedAt != null && activeSubmittedAt != null) {
            val submittedOrder = currentSubmittedAt.compareTo(activeSubmittedAt)
            if (submittedOrder != 0) return submittedOrder < 0
        }
        return current.id <= activeRecordId
    }
}
