package com.ljq.nursing.modules.transfusion.application

import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant

/** HIS 停止/作废输血医嘱或执行单 → 自动取消未开始输注的血袋。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransfusionInboundServiceTest {
	@Mock lateinit var transfusions: TransfusionJdbcRepository
	@Mock lateinit var bags: BloodBagJdbcRepository
	@Mock lateinit var checks: BloodCheckJdbcRepository
	@Mock lateinit var flow: BloodFlowConfigService
	@Mock lateinit var events: BloodEventService
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var realtime: RealtimePublisher
	@Mock lateinit var txManager: PlatformTransactionManager

	private val endStep = step("END")

	private fun service() = TransfusionInboundService(
		transfusions, bags, checks, flow, events, scope, realtime, txManager,
	)

	@BeforeEach
	fun setUp() {
		whenever(txManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		whenever(flow.stepByAction(any(), any(), eq(BloodEventCodes.END))).thenReturn(endStep)
		whenever(events.pushConfigured(any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any()))
			.thenAnswer { inv ->
				val bag = inv.getArgument<BloodBagJdbcRepository.BagRow>(0)
				HisOutboundPushResult(
					status = HisOutboundStatus.SUCCESS,
					requestId = BloodEventCodes.bagSubjectKey(bag.id, BloodEventCodes.END),
				)
			}
		whenever(bags.cancelOpen(any(), any())).thenReturn(1)
		whenever(bags.markVoided(any(), any(), any())).thenReturn(1)
		whenever(transfusions.markVoided(any(), any(), any())).thenReturn(1)
	}

	@Test
	fun `his cancel cancels unstarted and voids in-progress bags`() {
		whenever(transfusions.findActiveByCure("C1", "A1")).thenReturn(case())
		val issued = bag("B1")
		val started = bag("B2", startedAt = Instant.parse("2026-01-01T00:00:00Z"))
		whenever(bags.listByTransfusion("T1")).thenReturn(listOf(issued, started))
		whenever(checks.listByBag("B1")).thenReturn(emptyList())
		whenever(checks.listByBag("B2")).thenReturn(emptyList())

		val n = service().cancelByHisOrder("C1", "A1", "HIS停止/作废输血医嘱")

		assertEquals(2, n)
		verifyLocalCancel(issued)
		verifyLocalCancel(started)
		verifyEndWriteback(started)
		verify(bags).cancelOpen(eq("B1"), any())
		verify(bags).markVoided(eq("B2"), any(), any())
		verify(transfusions).markVoided(eq("T1"), any(), any())
	}

	@Test
	fun `his cancel voids started bag and writes end event`() {
		whenever(transfusions.findActiveByCure("C1", "A1")).thenReturn(case())
		val started = bag("B1", startedAt = Instant.parse("2026-01-01T00:00:00Z"))
		whenever(bags.listByTransfusion("T1")).thenReturn(listOf(started))
		whenever(checks.listByBag("B1")).thenReturn(emptyList())

		val n = service().cancelByHisOrder("C1", "A1", "HIS停止/作废输血医嘱")

		assertEquals(1, n)
		verifyLocalCancel(started)
		verifyEndWriteback(started)
		verify(bags).markVoided(eq("B1"), any(), any())
		verify(bags, never()).cancelOpen(any(), any())
		verify(transfusions).markVoided(eq("T1"), any(), any())
	}

	@Test
	fun `his cancel without active case is noop`() {
		whenever(transfusions.findActiveByCure("C1", "A1")).thenReturn(null)

		val n = service().cancelByHisOrder("C1", "A1", "HIS停止/作废输血医嘱")

		assertEquals(0, n)
		verify(bags, never()).listByTransfusion(any())
	}

	private fun verifyLocalCancel(bag: BloodBagJdbcRepository.BagRow) {
		verify(events).recordLocal(
			bag = eq(bag),
			action = eq(BloodEventCodes.CANCEL),
			actor = any(),
			actionName = eq(BloodEventCodes.name(BloodEventCodes.CANCEL)),
			payload = any(),
			otherEmpNo = anyOrNull(),
			otherName = anyOrNull(),
			remark = anyOrNull(),
			eventAt = any(),
		)
	}

	private fun verifyEndWriteback(bag: BloodBagJdbcRepository.BagRow) {
		verify(events).pushConfigured(
			bag = eq(bag),
			step = eq(endStep),
			actor = any(),
			otherEmpNo = anyOrNull(),
			otherName = anyOrNull(),
			payload = any(),
			remark = any(),
			eventAt = any(),
		)
		verify(events).recordConfigured(
			bag = eq(bag),
			step = eq(endStep),
			actor = any(),
			pushed = argThat {
				status == HisOutboundStatus.SUCCESS &&
					requestId == BloodEventCodes.bagSubjectKey(bag.id, BloodEventCodes.END)
			},
			otherEmpNo = anyOrNull(),
			otherName = anyOrNull(),
			payload = any(),
			remark = any(),
			eventAt = any(),
		)
	}

	private fun step(action: String) = BloodFlowStepJdbcRepository.StepRow(
		id = "S-$action",
		category = BloodFlowConfigService.CATEGORY,
		flowVersion = 1,
		action = action,
		actionName = action,
		stepType = "EXEC",
		isEntry = false,
		sortNo = 40,
		required = true,
		enabled = true,
		hisWriteback = true,
		scanJson = "[]",
		uiOptions = null,
	)

	private fun case() = TransfusionJdbcRepository.TransfusionRow(
		id = "T1",
		transfusionNo = "TF1",
		requestNo = "A1",
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		bedNo = "01",
		patientName = "张三",
		sex = "男",
		ageText = "50岁",
		productSummary = "悬浮红细胞 2U",
		totalVolume = "2U",
		status = TransfusionStatuses.ISSUED,
		category = BloodFlowConfigService.CATEGORY,
		flowVersion = 1,
		startedAt = null,
		endedAt = null,
		reactionFlag = 0,
		source = "HIS",
		extJson = null,
	)

	private fun bag(
		id: String,
		status: Int = BloodBagStatuses.PENDING,
		receivedAt: Instant? = null,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
		returnedAt: Instant? = null,
	) = BloodBagJdbcRepository.BagRow(
		id = id,
		transfusionId = "T1",
		transfusionNo = "TF1",
		category = BloodFlowConfigService.CATEGORY,
		requestNo = "A1",
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		bedNo = "01",
		patientName = "张三",
		sex = "男",
		ageText = "50岁",
		transfusionStatus = TransfusionStatuses.ISSUED,
		productSummary = "悬浮红细胞 2U",
		totalVolume = "2U",
		transfusionStartedAt = null,
		transfusionEndedAt = null,
		transfusionReactionFlag = 0,
		flowVersion = 1,
		bagNo = id,
		donationCode = "D1",
		issueNo = "I1",
		outStoreNo = "O1",
		productCode = "RBC",
		productName = "悬浮红细胞",
		abo = "A",
		rh = "阳性",
		volumeText = "2U",
		expireAt = null,
		crossmatchResult = "相合",
		receptorAbo = "A",
		receptorRh = "阳性",
		status = status,
		currentAction = "RECEIVE",
		planTime = null,
		issueTime = null,
		receivedAt = receivedAt,
		startedAt = startedAt,
		endedAt = endedAt,
		returnedAt = returnedAt,
		extJson = null,
	)
}
