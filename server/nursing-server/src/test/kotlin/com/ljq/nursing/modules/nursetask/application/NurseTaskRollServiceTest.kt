package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository
import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository.RollItem
import com.ljq.nursing.modules.nursetask.infra.NurseTaskRollWriter
import com.ljq.nursing.modules.nursetask.infra.NurseTaskRollWriter.RollTaskInsert
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NurseTaskRollServiceTest {

    @Mock
    lateinit var careRoll: CareRollJdbcRepository

    @Mock
    lateinit var taskWriter: NurseTaskRollWriter

    @Mock
    lateinit var realtime: RealtimePublisher

    @Mock
    lateinit var transactionManager: PlatformTransactionManager

    lateinit var service: NurseTaskRollService

    @BeforeEach
    fun setUp() {
        whenever(transactionManager.getTransaction(any())).thenAnswer { SimpleTransactionStatus() }
        service = NurseTaskRollService(careRoll, taskWriter, realtime, transactionManager)
    }

    @Test
    fun `roll with no due items skips writes and broadcast`() {
        whenever(careRoll.findDueItems(any(), anyOrNull(), any())).thenReturn(emptyList())

        assertTrue(service.roll())

        verifyNoInteractions(taskWriter)
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll skips candidate stopped or reassessed before lock recheck`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(nextPlanTime = now)
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(null)

        assertTrue(service.roll())

        verifyNoInteractions(taskWriter)
        verify(careRoll, never()).updateNextPlanTime(any(), anyOrNull(), any())
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll returns false without opening a transaction when due scan fails`() {
        whenever(careRoll.findDueItems(any(), anyOrNull(), any()))
            .thenThrow(RuntimeException("db down"))

        assertFalse(service.roll())

        verify(transactionManager, never()).getTransaction(any())
        verify(transactionManager, never()).commit(any())
        verify(transactionManager, never()).rollback(any())
        verifyNoInteractions(taskWriter, realtime)
    }

    @Test
    fun `roll catch-up inserts only latest due slot and advances watermark`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(nextPlanTime = now.minus(4, ChronoUnit.HOURS))
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id)))
            .thenReturn(mapOf(item.id to """{"qcOrigin":"QC1","surgeryName":"手术甲"}"""))
        whenever(taskWriter.insertAll(any(), eq(now))).thenReturn(1)

        assertTrue(service.roll())

        val tasks = argumentCaptor<List<RollTaskInsert>>()
        verify(taskWriter).insertAll(tasks.capture(), eq(now))
        val task = tasks.firstValue.single()
        assertEquals(now, task.planTime)
        assertEquals(now.plus(2, ChronoUnit.HOURS), task.dueTime)
        assertEquals(item.id, task.careItemId)
        assertEquals(item.patientId, task.patientId)
        assertEquals(item.visitId, task.visitId)
        assertEquals(item.cureNo, task.cureNo)
        assertEquals(item.sourceRecordId, task.sourceRecordId)
        assertEquals(item.sourceRuleCode, task.sourceRuleCode)
        assertEquals(item.sourceSheetCode, task.sourceSheetCode)
        assertEquals(item.evidenceReqs, task.evidenceReqs)
        assertEquals(item.beforeComplete, task.beforeComplete)
        assertEquals("""{"qcOrigin":"QC1","surgeryName":"手术甲"}""", task.originPayload)
        verify(careRoll).updateNextPlanTime(item.id, now.plus(2, ChronoUnit.HOURS), now)
        verify(realtime).taskChangedBroadcast(eq("ROLL"), anyOrNull())
    }

    @Test
    fun `roll clears watermark when exec limit already reached`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(execLimit = 2)
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item)))
            .thenReturn(mapOf(item.id to 2))
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())

        assertTrue(service.roll())

        verify(careRoll).updateNextPlanTime(item.id, null, now)
        verify(taskWriter, never()).insertAll(any(), any())
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll clears watermark when inserted task reaches exec limit`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(nextPlanTime = now, execLimit = 1)
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())
        whenever(taskWriter.insertAll(any(), eq(now))).thenReturn(1)

        assertTrue(service.roll())

        verify(careRoll).updateNextPlanTime(item.id, null, now)
        verify(realtime).taskChangedBroadcast(eq("ROLL"), anyOrNull())
    }

    @Test
    fun `roll clears ST watermark without inserting`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(freq = "ST")
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())

        assertTrue(service.roll())

        verify(careRoll).updateNextPlanTime(item.id, null, now)
        verify(taskWriter, never()).insertAll(any(), any())
    }

    @Test
    fun `roll unknown frequency leaves watermark untouched`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(freq = "unknown")
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())

        assertTrue(service.roll())

        verify(careRoll, never()).updateNextPlanTime(any(), anyOrNull(), any())
        verify(taskWriter, never()).insertAll(any(), any())
    }

    @Test
    fun `roll insert ignore still advances watermark without broadcast`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(nextPlanTime = now)
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())
        whenever(taskWriter.insertAll(any(), eq(now))).thenReturn(0)

        assertTrue(service.roll())

        verify(careRoll).updateNextPlanTime(item.id, now.plus(2, ChronoUnit.HOURS), now)
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll returns false when writer fails`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val item = rollItem(nextPlanTime = now)
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(item))
        whenever(careRoll.lockDueItemById(item.id, now)).thenReturn(item)
        whenever(taskWriter.countGeneratedByItems(listOf(item))).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(listOf(item.id))).thenReturn(emptyMap())
        whenever(taskWriter.insertAll(any(), eq(now))).thenThrow(RuntimeException("write failed"))

        assertFalse(service.roll())

        verify(transactionManager).rollback(any())
        verify(careRoll, never()).updateNextPlanTime(any(), anyOrNull(), any())
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll full batch uses next cursor and commits each item separately`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val first = List(NURSE_TASK_ROLL_BATCH) { rollItem(id = "I%03d".format(it), freq = "ST") }
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(first)
        whenever(careRoll.findDueItems(now, first.last().id, NURSE_TASK_ROLL_BATCH)).thenReturn(emptyList())
        whenever(careRoll.lockDueItemById(any(), eq(now))).thenAnswer { invocation ->
            first.firstOrNull { it.id == invocation.getArgument<String>(0) }
        }
        whenever(taskWriter.countGeneratedByItems(any())).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(any())).thenReturn(emptyMap())

        assertTrue(service.roll())

        verify(careRoll).findDueItems(now, first.last().id, NURSE_TASK_ROLL_BATCH)
        verify(transactionManager, times(NURSE_TASK_ROLL_BATCH)).getTransaction(any())
        verify(transactionManager, times(NURSE_TASK_ROLL_BATCH)).commit(any())
        verify(transactionManager, never()).rollback(any())
        verify(realtime, never()).taskChangedBroadcast(anyOrNull(), anyOrNull())
    }

    @Test
    fun `roll commits one due item before locking the next`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        service.clock = Clock.fixed(now, ZoneOffset.UTC)
        val first = rollItem(id = "I1", freq = "ST")
        val second = rollItem(id = "I2", freq = "ST")
        whenever(careRoll.findDueItems(now, null, NURSE_TASK_ROLL_BATCH)).thenReturn(listOf(first, second))
        whenever(careRoll.lockDueItemById("I1", now)).thenReturn(first)
        whenever(careRoll.lockDueItemById("I2", now)).thenReturn(second)
        whenever(taskWriter.countGeneratedByItems(any())).thenReturn(emptyMap())
        whenever(taskWriter.findOriginPayloads(any())).thenReturn(emptyMap())

        assertTrue(service.roll())

        val order = inOrder(transactionManager, careRoll)
        order.verify(transactionManager).getTransaction(any())
        order.verify(careRoll).lockDueItemById("I1", now)
        order.verify(transactionManager).commit(any())
        order.verify(transactionManager).getTransaction(any())
        order.verify(careRoll).lockDueItemById("I2", now)
        order.verify(transactionManager).commit(any())
    }

    @Test
    fun `q2h future watermark yields no due slots`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val next = now.plus(2, ChronoUnit.HOURS)
        val (due, newNext) = nurseTaskPlanTimesToGenerate(next, 120, now, null)
        assertTrue(due.isEmpty())
        assertEquals(next, newNext)
    }

    @Test
    fun `q2h catch-up 4h keeps only latest due slot`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val next = now.minus(4, ChronoUnit.HOURS)
        val (due, newNext) = nurseTaskPlanTimesToGenerate(next, 120, now, null)
        assertEquals(1, due.size)
        assertEquals(now, due.single())
        assertEquals(now.plus(2, ChronoUnit.HOURS), newNext)
    }

    @Test
    fun `q6h catch-up keeps only latest due slot`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val next = now.minus(12, ChronoUnit.HOURS)
        val (due, newNext) = nurseTaskPlanTimesToGenerate(next, 360, now, null)
        assertEquals(1, due.size)
        assertEquals(now, due.single())
        assertEquals(now.plus(6, ChronoUnit.HOURS), newNext)
    }

    @Test
    fun `stale watermark catch-up skips history and jumps watermark past latest due`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val next = now.minus(10 * 24, ChronoUnit.HOURS)
        val (due, newNext) = nurseTaskPlanTimesToGenerate(next, 120, now, null)
        assertEquals(1, due.size)
        assertEquals(now, due.single())
        assertEquals(now.plus(2, ChronoUnit.HOURS), newNext)
        assertTrue(newNext.isAfter(now))
    }

    @Test
    fun `stop_time keeps only latest due at or before stop`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val next = now.minus(6, ChronoUnit.HOURS)
        val stop = now.minus(2, ChronoUnit.HOURS)
        val (due, newNext) = nurseTaskPlanTimesToGenerate(next, 120, now, stop)
        assertEquals(1, due.size)
        assertEquals(stop, due.single())
        assertEquals(stop.plus(2, ChronoUnit.HOURS), newNext)
    }

    @Test
    fun `remaining subtracts cumulative generated tasks and ST ignores the limit`() {
        val item = CareTplItemDef("P", "巡视", "q2h", 10, execLimit = 3)
        assertEquals(2, nurseTaskRollRemaining(item, generatedCount = 1))
        assertEquals(0, nurseTaskRollRemaining(item, generatedCount = 3))
        assertEquals(0, nurseTaskRollRemaining(item, generatedCount = 4))
        assertEquals(Int.MAX_VALUE, nurseTaskRollRemaining(item.copy(execLimit = -1), 99))
        assertEquals(Int.MAX_VALUE, nurseTaskRollRemaining(item.copy(execLimit = 0, freq = "ST"), 99))
    }

    @Test
    fun `slots to insert capped by remaining`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val dues = listOf(
            now.minus(4, ChronoUnit.HOURS),
            now.minus(2, ChronoUnit.HOURS),
            now,
        )
        assertEquals(1, nurseTaskRollSlotsToInsert(dues, remaining = 1).size)
        assertEquals(3, nurseTaskRollSlotsToInsert(dues, remaining = Int.MAX_VALUE).size)
        assertTrue(nurseTaskRollSlotsToInsert(dues, remaining = 0).isEmpty())
    }

    @Test
    fun `watermark cleared when inserted reaches exec limit`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val dues = listOf(now.minus(2, ChronoUnit.HOURS), now)
        val slots = dues.take(1)
        val wm = nurseTaskRollNextWatermark(
            limit = 1,
            generatedCount = 0,
            inserted = 1,
            slots = slots,
            dueTimes = dues,
            newNext = now.plus(2, ChronoUnit.HOURS),
            intervalMin = 120,
        )
        assertNull(wm)
    }

    @Test
    fun `watermark advances past last slot when catch-up truncated without hitting limit via ignore`() {
        val now = Instant.parse("2026-10-02T14:28:00Z")
        val t0 = now.minus(4, ChronoUnit.HOURS)
        val t1 = now.minus(2, ChronoUnit.HOURS)
        val dues = listOf(t0, t1, now)
        val slots = listOf(t0)
        val wm = nurseTaskRollNextWatermark(
            limit = 5,
            generatedCount = 0,
            inserted = 0,
            slots = slots,
            dueTimes = dues,
            newNext = now.plus(2, ChronoUnit.HOURS),
            intervalMin = 120,
        )
        assertEquals(t0.plus(2, ChronoUnit.HOURS), wm)
    }

    private fun rollItem(
        id: String = "I1",
        freq: String? = "q2h",
        nextPlanTime: Instant = Instant.parse("2026-10-02T14:28:00Z"),
        execLimit: Int? = null,
    ) = RollItem(
        id = id,
        cureNo = "C1",
        tplCode = "FALL_CARE",
        patientId = "P1",
        visitId = "V1",
        itemCode = "PATROL",
        title = "巡视",
        freq = freq,
        nextPlanTime = nextPlanTime,
        stopTime = null,
        sourceRuleCode = "RULE1",
        sourceSheetCode = "SHEET1",
        sourceRecordId = "REC1",
        execLimit = execLimit,
        evidenceReqs = """[{"name":"观察","requirePhoto":true}]""",
        beforeComplete = """[{"op":"scan","label":"腕带","expect":"pat.patientId"}]""",
    )
}
