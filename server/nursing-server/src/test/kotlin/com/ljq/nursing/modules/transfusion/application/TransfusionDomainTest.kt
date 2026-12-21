package com.ljq.nursing.modules.transfusion.application

import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository.BagRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class TransfusionDomainTest {

	private fun bag(
		status: Int = BloodBagStatuses.PENDING,
		receivedAt: Instant? = null,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
		returnedAt: Instant? = null,
	): BagRow = BagRow(
		id = "B1",
		transfusionId = "T1",
		transfusionNo = "BT1",
		category = BloodFlowConfigService.CATEGORY,
		requestNo = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = null,
		wardCode = "W1",
		bedNo = null,
		patientName = null,
		sex = null,
		ageText = null,
		transfusionStatus = TransfusionStatuses.ISSUED,
		productSummary = null,
		totalVolume = null,
		transfusionStartedAt = null,
		transfusionEndedAt = null,
		transfusionReactionFlag = 0,
		flowVersion = 1,
		bagNo = "BAG1",
		donationCode = null,
		issueNo = null,
		outStoreNo = null,
		productCode = null,
		productName = "红细胞",
		abo = null,
		rh = null,
		volumeText = null,
		expireAt = null,
		crossmatchResult = null,
		receptorAbo = null,
		receptorRh = null,
		status = status,
		currentAction = null,
		planTime = null,
		issueTime = null,
		receivedAt = receivedAt,
		startedAt = startedAt,
		endedAt = endedAt,
		returnedAt = returnedAt,
		extJson = null,
	)

	@Test
	fun `transfusion status normalizes and active set`() {
		assertEquals(TransfusionStatuses.RECEIVED, TransfusionStatuses.normalize("received"))
		assertTrue(TransfusionStatuses.isActive("INFUSING"))
		assertFalse(TransfusionStatuses.isActive("COMPLETED"))
	}

	@Test
	fun `bag stage derives from timestamps`() {
		assertEquals(BloodBagStatuses.STAGE_ISSUED, bag().stage)
		assertEquals(BloodBagStatuses.STAGE_RECEIVED, bag(receivedAt = Instant.now()).stage)
		assertEquals(BloodBagStatuses.STAGE_STARTED, bag(receivedAt = Instant.now(), startedAt = Instant.now()).stage)
		assertEquals(
			BloodBagStatuses.STAGE_ENDED,
			bag(startedAt = Instant.now(), endedAt = Instant.now()).stage,
		)
		assertEquals(
			BloodBagStatuses.STAGE_RETURNED,
			bag(startedAt = Instant.now(), endedAt = Instant.now(), returnedAt = Instant.now()).stage,
		)
	}

	@Test
	fun `bag gates follow stage not status`() {
		// 发血核对不阻断开始：HIS 直推任务时已发血也可开始。
		assertTrue(BloodBagStatuses.canStart(bag()))
		assertTrue(BloodBagStatuses.canStart(bag(receivedAt = Instant.now())))
		assertFalse(BloodBagStatuses.canStart(bag(startedAt = Instant.now())))

		assertTrue(BloodBagStatuses.canObserve(bag(startedAt = Instant.now())))
		assertTrue(BloodBagStatuses.canEnd(bag(startedAt = Instant.now())))
		assertFalse(BloodBagStatuses.canEnd(bag(startedAt = Instant.now(), endedAt = Instant.now())))

		// 未开始（发血/核收）与已结束都可以回收；输注中不行。
		assertTrue(BloodBagStatuses.canRecycle(bag()))
		assertTrue(BloodBagStatuses.canRecycle(bag(startedAt = Instant.now(), endedAt = Instant.now())))
		assertFalse(BloodBagStatuses.canRecycle(bag(startedAt = Instant.now())))

		assertTrue(BloodBagStatuses.canRecord(bag(startedAt = Instant.now(), endedAt = Instant.now())))
		assertFalse(BloodBagStatuses.canRecord(bag(startedAt = Instant.now())))
	}

	@Test
	fun `terminal bag blocks every step`() {
		val cancelled = bag(status = WorkStatus.CANCELLED)
		assertTrue(BloodBagStatuses.isTerminal(cancelled))
		assertFalse(BloodBagStatuses.canStart(cancelled))
		// 作废但时间戳在：环节照常推导，界面仍能显示停在哪一步。
		val voided = bag(status = WorkStatus.VOIDED, startedAt = Instant.now())
		assertEquals(BloodBagStatuses.STAGE_STARTED, voided.stage)
		assertEquals("执行中作废", BloodBagStatuses.stateText(voided.status, voided.stage))
	}

	@Test
	fun `blood flow internal event names`() {
		assertEquals("血袋核收", BloodEventCodes.name(BloodEventCodes.RECEIVE))
		assertEquals("床旁输注", BloodEventCodes.name(BloodEventCodes.START))
		assertEquals("开始后观察", BloodEventCodes.name(BloodEventCodes.OBSERVE))
		assertEquals("输血结束", BloodEventCodes.name(BloodEventCodes.END))
		assertEquals("结束后观察", BloodEventCodes.name(BloodEventCodes.POST_OBSERVE))
	}

	@Test
	fun `check types include bedside`() {
		assertEquals(BloodCheckTypes.BEDSIDE, BloodCheckTypes.normalize("bedside"))
		assertTrue(BloodCheckStatuses.isDone(WorkStatus.DONE))
		// 未通过不是终态：可以重做。
		assertTrue(BloodCheckStatuses.canComplete(WorkStatus.SKIPPED))
		assertFalse(BloodCheckStatuses.canComplete(WorkStatus.CANCELLED))
	}
}
