package com.ljq.nursing.modules.care.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.care.application.CareRuleDef
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.infra.clinical.CareClinicalMeasureJdbcRepository
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.care.infra.rule.CareRuleDefinitionJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import org.springframework.stereotype.Repository
import java.time.Instant

/** 护理规则域仓储门面；SQL 按规则、模板、计划、措施与临床查询分包维护。 */
@Repository
class CareRuleJdbcRepository(
    private val definitions: CareRuleDefinitionJdbcRepository,
    private val templates: CareRuleTemplateJdbcRepository,
    private val plans: CarePlanJdbcRepository,
    private val items: CarePlanItemJdbcRepository,
    private val clinical: CareClinicalMeasureJdbcRepository,
) {
    fun findEnabledBySource(sourceType: String, sourceCode: String): List<CareRuleDef> =
        definitions.findEnabledBySource(sourceType, sourceCode)

    fun listAll(sourceType: String? = null): List<CareRuleDef> = definitions.listAll(sourceType)

    fun findByCode(code: String): CareRuleDef? = definitions.findByCode(code)

    fun insert(row: CareRuleDef, actor: AuditActor) = definitions.insert(row, actor)

    fun update(row: CareRuleDef, actor: AuditActor) = definitions.update(row, actor)

    fun updateStatus(code: String, enabled: Int, actor: AuditActor) = definitions.updateStatus(code, enabled, actor)

    fun delete(code: String) = definitions.delete(code)

    fun findTplName(tplCode: String): String? = templates.findTplName(tplCode)

    fun findTplNames(tplCodes: Collection<String>): Map<String, String> = templates.findTplNames(tplCodes)

    fun listTplItems(tplCode: String): List<CareTplItemDef> = templates.listTplItems(tplCode)

    fun listTplItemsByCodes(tplCodes: Collection<String>): Map<String, List<CareTplItemDef>> =
        templates.listTplItemsByCodes(tplCodes)

    fun listTplLookups(): List<Pair<String, String>> = templates.listTplLookups()

    fun findActivePlanId(cureNo: String, tplCode: String): String? = plans.findActivePlanId(cureNo, tplCode)

    fun lockVisitStatus(cureNo: String): String? = plans.lockVisitStatus(cureNo)

    fun reactivatePlan(planId: String, actor: AuditActor): Boolean = plans.reactivatePlan(planId, actor)

    fun insertPlanIfAbsent(
        id: String,
        patientId: String,
        visitId: String?,
        cureNo: String,
        wardCode: String?,
        tplCode: String,
        tplName: String,
        ruleCode: String,
        reason: String?,
        recordId: String?,
        sheetCode: String?,
        actor: AuditActor,
    ) = plans.insertPlanIfAbsent(
        id, patientId, visitId, cureNo, wardCode, tplCode, tplName,
        ruleCode, reason, recordId, sheetCode, actor,
    )

    fun touchPlan(planId: String, ruleCode: String, reason: String?, recordId: String?, actor: AuditActor) =
        plans.touchPlan(planId, ruleCode, reason, recordId, actor)

    fun stopPlan(planId: String, actor: AuditActor) = plans.stopPlan(planId, actor)

    fun countActiveItems(planId: String): Int = plans.countActiveItems(planId)

    fun stopItemsByPlan(planId: String, actor: AuditActor) = items.stopItemsByPlan(planId, actor)

    fun listActiveItemIds(planId: String): List<String> = items.listActiveItemIds(planId)

    data class ActiveItemRef(
        val itemId: String,
        val itemCode: String,
        val sourceRecordId: String?,
        val sourceRecordTime: Instant?,
        val sourceSubmitTime: Instant?,
    )

    fun listActiveItemsForTpl(cureNo: String, tplCode: String): List<ActiveItemRef> =
        items.listActiveItemsForTpl(cureNo, tplCode).map {
            ActiveItemRef(it.itemId, it.itemCode, it.sourceRecordId, it.sourceRecordTime, it.sourceSubmitTime)
        }

    fun findActiveItemId(planId: String, itemCode: String): String? = items.findActiveItemId(planId, itemCode)

    data class CareItemRef(val itemId: String, val planId: String, val status: Int)

    fun findLatestItem(cureNo: String, tplCode: String, itemCode: String): CareItemRef? =
        items.findLatestItem(cureNo, tplCode, itemCode)?.let { CareItemRef(it.itemId, it.planId, it.status) }

    fun listStoppedItemCodes(cureNo: String, tplCode: String): Set<String> =
        items.listStoppedItemCodes(cureNo, tplCode)

    fun countDoneTasks(itemId: String): Int = items.countDoneTasks(itemId)

    fun countGeneratedTasks(cureNo: String, tplCode: String, itemCode: String): Int =
        items.countGeneratedTasks(cureNo, tplCode, itemCode)

    fun findByOpenEvent(openEventId: String, tplCode: String, itemCode: String): CareItemRef? =
        items.findByOpenEvent(openEventId, tplCode, itemCode)?.let { CareItemRef(it.itemId, it.planId, it.status) }

    fun listActiveItemCodesByTpl(cureNo: String, tplCodes: List<String>): Map<String, Set<String>> =
        items.listActiveItemCodesByTpl(cureNo, tplCodes)

    fun insertItem(
        id: String,
        planId: String,
        item: CareTplItemDef,
        ruleCode: String,
        nextPlanTime: Instant?,
        openEventId: String,
        sourceRecordId: String?,
        sourceRecordTime: Instant?,
        sourceSubmitTime: Instant?,
        actor: AuditActor,
    ) = items.insertItem(
        id,
        planId,
        item,
        ruleCode,
        nextPlanTime,
        openEventId,
        sourceRecordId,
        sourceRecordTime,
        sourceSubmitTime,
        actor,
    )

    fun stopItem(itemId: String, actor: AuditActor): Boolean = items.stopItem(itemId, actor)

    data class CareItemWithDone(
        val itemId: String,
        val planId: String,
        val status: Int,
        val doneCount: Int,
        val pendingCount: Int = 0,
    )

    fun listLatestItemsWithDoneByCure(
        cureNo: String,
        tplCodes: List<String>,
    ): Map<String, CareItemWithDone> = clinical.listLatestItemsWithDoneByCure(cureNo, tplCodes).mapValues { (_, row) ->
        CareItemWithDone(row.itemId, row.planId, row.status, row.doneCount, row.pendingCount)
    }

    data class CareMeasureState(
        val exists: Boolean,
        val executed: Boolean,
        val active: Boolean,
        val activeFreq: String?,
        val activeExecLimit: Int?,
    )

    fun listMeasureStatesByCure(cureNo: String, tplCodes: List<String>): Map<String, CareMeasureState> =
        clinical.listMeasureStatesByCure(cureNo, tplCodes).mapValues { (_, row) ->
            CareMeasureState(row.exists, row.executed, row.active, row.activeFreq, row.activeExecLimit)
        }

    data class ClinicalPlanItemRow(
        val itemId: String,
        val planId: String,
        val cureNo: String,
        val tplCode: String,
        val tplName: String,
        val itemCode: String,
        val itemName: String,
        val freq: String?,
        val itemStatus: Int,
        val autoExec: Boolean,
        val execType: String?,
        val sourceRuleCode: String?,
        val sourceRecordId: String?,
        val startTime: Instant,
        val stopTime: Instant?,
        val doneTaskCount: Int,
    )

    fun listClinicalPlanItems(cureNo: String, tplCodes: List<String>): List<ClinicalPlanItemRow> =
        clinical.listClinicalPlanItems(cureNo, tplCodes).map(::toClinicalRow)

    fun findClinicalPlanItem(itemId: String): ClinicalPlanItemRow? =
        clinical.findClinicalPlanItem(itemId)?.let(::toClinicalRow)

    private fun toClinicalRow(row: CareClinicalMeasureJdbcRepository.ClinicalPlanItemRow) = ClinicalPlanItemRow(
        itemId = row.itemId,
        planId = row.planId,
        cureNo = row.cureNo,
        tplCode = row.tplCode,
        tplName = row.tplName,
        itemCode = row.itemCode,
        itemName = row.itemName,
        freq = row.freq,
        itemStatus = row.itemStatus,
        autoExec = row.autoExec,
        execType = row.execType,
        sourceRuleCode = row.sourceRuleCode,
        sourceRecordId = row.sourceRecordId,
        startTime = row.startTime,
        stopTime = row.stopTime,
        doneTaskCount = row.doneTaskCount,
    )
}
