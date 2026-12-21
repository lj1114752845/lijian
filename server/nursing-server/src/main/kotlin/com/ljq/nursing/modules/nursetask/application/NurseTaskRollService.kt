package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.modules.care.application.CareExecLimit
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository.RollItem
import com.ljq.nursing.modules.nursetask.infra.NurseTaskRollWriter
import com.ljq.nursing.modules.nursetask.infra.NurseTaskRollWriter.RollTaskInsert
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

/** 每批扫描的到点措施数；每条措施独立短事务。 */
internal const val NURSE_TASK_ROLL_BATCH = 200

/**
 * 滚动续生成任务的来源事件。真正来源是"到点滚动"而非文书归档，
 * 与 source_type='CARE_RULE' 配套；不能用 SHEET_ARCHIVED（会被规则/前端误判为文书来源）。
 */
internal const val NURSE_TASK_SOURCE_EVENT_ROLL = "TASK_ROLL"

/**
 * 计算本次应生成的计划点与新水位。
 * - 仅包含 plan_time ≤ now（到点）；不预滚未来。
 * - 停机追赶：水位落后多个间隔时**只保留最后一个已到点**，中间历史点跳过（水位仍推到该点之后）。
 * - 停滚由 stop_time / 规则取消措施负责。
 */
internal fun nurseTaskPlanTimesToGenerate(
    nextPlanTime: Instant,
    intervalMin: Int,
    now: Instant,
    stopTime: Instant?,
): Pair<List<Instant>, Instant> {
    var next = nextPlanTime
    var lastDue: Instant? = null
    while (
        !next.isAfter(now) &&
        (stopTime == null || !next.isAfter(stopTime))
    ) {
        lastDue = next
        next = next.plus(intervalMin.toLong(), ChronoUnit.MINUTES)
    }
    val due = lastDue?.let { listOf(it) }.orEmpty()
    return due to next
}

/**
 * 本就诊同模板同措施还可再生成几条（上限 − 累计未取消任务数）。
 * 无上限时返回 [Int.MAX_VALUE]；已达上限返回 0。
 */
internal fun nurseTaskRollRemaining(item: CareTplItemDef, generatedCount: Int): Int {
    val limit = CareExecLimit.effective(item) ?: return Int.MAX_VALUE
    return (limit - generatedCount).coerceAtLeast(0)
}

/** 追赶槽按剩余次数截断，避免一次超发。 */
internal fun nurseTaskRollSlotsToInsert(dueTimes: List<Instant>, remaining: Int): List<Instant> {
    if (remaining <= 0 || dueTimes.isEmpty()) return emptyList()
    if (remaining == Int.MAX_VALUE) return dueTimes
    return dueTimes.take(remaining)
}

/**
 * 滚动后水位：达上限则清空；截断追赶则推到末槽下一间隔；否则用完整追赶的 newNext。
 */
internal fun nurseTaskRollNextWatermark(
    limit: Int?,
    generatedCount: Int,
    inserted: Int,
    slots: List<Instant>,
    dueTimes: List<Instant>,
    newNext: Instant,
    intervalMin: Int,
): Instant? {
    if (limit != null && generatedCount + inserted >= limit) return null
    if (slots.isEmpty()) return newNext
    if (slots.size < dueTimes.size) {
        return slots.last().plus(intervalMin.toLong(), ChronoUnit.MINUTES)
    }
    return newNext
}

/**
 * 护理任务滚动：
 * 1) 扫生效间隔措施：仅当 next_plan_time ≤ now（到点）才按频次生成；不预滚未来。
 *    停机追赶每措施只补「当前最后一档」已到点，跳过中间历史点。
 * 2) **不再落库「已超时」**：逾期由读路径按 `status = -1 AND due_time < now` 实时算，
 *    本服务只负责生成任务，状态一律从 [NurseTaskStatus.PENDING] 起步。
 *
 * 分批扫描、逐措施短事务。生产单实例部署；同进程 fixedDelay 不会叠跑，措施处理前锁计划行，
 * 与复评开立、停用和出院关闭串行，避免基于旧额度计数生成任务；一次只持有一个计划锁，
 * 避免与出院批量锁计划形成跨计划死锁。
 *
 * 与 [com.ljq.nursing.modules.care.application.CareRuleEngine] 分工：规则开计划/首条任务/按条件停滚；
 * 本服务只按频次到点续滚。ST 不滚并清空水位；无法识别的间隔码只告警跳过，不清水位。
 */
@Service
class NurseTaskRollService(
    private val careRoll: CareRollJdbcRepository,
    private val taskWriter: NurseTaskRollWriter,
    private val realtime: RealtimePublisher,
    transactionManager: PlatformTransactionManager,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    // 锁计划后的额度计数必须看到最新已提交任务，不能沿用 MySQL RR 的旧快照。
    private val tx = TransactionTemplate(transactionManager).apply {
        isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
    }

    /** 单测可替换；生产用系统默认时区时钟。 */
    @Volatile
    internal var clock: Clock = Clock.systemDefaultZone()

    fun roll(): Boolean {
        return try {
            val now = Instant.now(clock)
            var changed = false
            var afterId: String? = null
            do {
                val batch = rollBatch(now, afterId, NURSE_TASK_ROLL_BATCH)
                changed = changed || batch.changed
                afterId = batch.nextAfterId
            } while (afterId != null)

            if (changed) {
                realtime.taskChangedBroadcast(op = "ROLL")
                log.debug("护理任务滚动有变更")
            }
            true
        } catch (ex: Exception) {
            log.warn("护理任务滚动失败: {}", ex.message)
            false
        }
    }

    private data class RollBatchResult(val nextAfterId: String?, val changed: Boolean)

    private fun rollBatch(now: Instant, afterId: String?, limit: Int): RollBatchResult {
        val items = careRoll.findDueItems(now, afterId, limit)
        if (items.isEmpty()) return RollBatchResult(nextAfterId = null, changed = false)
        var changed = false
        for (candidate in items) {
            val inserted = tx.execute { rollOne(candidate, now) }
            changed = changed || inserted > 0
        }
        val next = if (items.size < limit) null else items.last().id
        return RollBatchResult(nextAfterId = next, changed = changed)
    }

    private fun rollOne(candidate: RollItem, now: Instant): Int {
        val item = careRoll.lockDueItemById(candidate.id, now) ?: return 0
        val generatedCount = taskWriter.countGeneratedByItems(listOf(item))[item.id] ?: 0
        val originPayload = taskWriter.findOriginPayloads(listOf(item.id))[item.id]
        val kind = CareFreq.kind(item.freq)
        val intervalMin = CareFreq.intervalMinutes(item.freq)
        if (intervalMin == null || intervalMin < 1) {
            if (kind == CareFreq.Kind.ONCE) {
                careRoll.updateNextPlanTime(item.id, null, now)
            } else {
                log.warn(
                    "护理任务滚动跳过无法识别的频次 itemId={} freq={}（不清水位；请改为 q2h/q12h/q24h 等）",
                    item.id,
                    item.freq,
                )
            }
            return 0
        }
        val tplDef = CareTplItemDef(
            itemCode = item.itemCode,
            itemName = item.title,
            freq = item.freq,
            sortNo = 0,
            execLimit = item.execLimit,
            evidenceReqs = item.evidenceReqs,
            beforeComplete = item.beforeComplete,
        )
        val remaining = nurseTaskRollRemaining(tplDef, generatedCount)
        if (remaining == 0) {
            careRoll.updateNextPlanTime(item.id, null, now)
            return 0
        }
        val (dueTimes, newNext) = nurseTaskPlanTimesToGenerate(
            nextPlanTime = item.nextPlanTime,
            intervalMin = intervalMin,
            now = now,
            stopTime = item.stopTime,
        )
        val slots = nurseTaskRollSlotsToInsert(dueTimes, remaining)
        if (slots.isEmpty()) {
            careRoll.updateNextPlanTime(item.id, newNext, now)
            return 0
        }
        val tasks = slots.map { planAt ->
            RollTaskInsert(
                careItemId = item.id,
                title = item.title,
                freq = item.freq,
                patientId = item.patientId,
                visitId = item.visitId,
                cureNo = item.cureNo,
                sourceRecordId = item.sourceRecordId,
                sourceRuleCode = item.sourceRuleCode,
                sourceSheetCode = item.sourceSheetCode,
                planTime = planAt,
                dueTime = planAt.plus(intervalMin.toLong(), ChronoUnit.MINUTES),
                evidenceReqs = item.evidenceReqs,
                beforeComplete = item.beforeComplete,
                originPayload = originPayload,
            )
        }
        val inserted = taskWriter.insertAll(tasks, now)
        val nextWatermark = nurseTaskRollNextWatermark(
            limit = CareExecLimit.effective(tplDef),
            generatedCount = generatedCount,
            inserted = inserted,
            slots = slots,
            dueTimes = dueTimes,
            newNext = newNext,
            intervalMin = intervalMin,
        )
        careRoll.updateNextPlanTime(item.id, nextWatermark, now)
        return inserted
    }
}
