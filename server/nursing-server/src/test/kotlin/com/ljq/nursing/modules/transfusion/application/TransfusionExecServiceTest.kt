package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepVo
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodEventJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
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
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.math.BigDecimal
import java.time.Instant

/**
 * 输血执行主链：步骤码闸门、出站失败阻断、RECORD 状态前置、ENTRY 不推进、观察时长。
 * 事件服务用真实 [BloodEventService] + 打桩仓储，顺带覆盖出站幂等键与失败留痕。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransfusionExecServiceTest {
	@Mock lateinit var transfusions: TransfusionJdbcRepository
	@Mock lateinit var bags: BloodBagJdbcRepository
	@Mock lateinit var checks: BloodCheckJdbcRepository
	@Mock lateinit var flow: BloodFlowConfigService
	@Mock lateinit var eventRepo: BloodEventJdbcRepository
	@Mock lateinit var orderExec: OrderExecService
	@Mock lateinit var checkService: TransfusionCheckService
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var realtime: RealtimePublisher
	@Mock lateinit var guard: com.ljq.nursing.common.exec.PcTaskCompleteGuard
	@Mock lateinit var sheetExtract: SheetExtractService
	@Mock lateinit var txManager: PlatformTransactionManager

	private val mapper = jacksonObjectMapper()

	// Mockito 注入后才可用，故延迟构造
	private val events by lazy {
		whenever(flow.outboundEnabled(any())).thenAnswer { inv ->
			inv.getArgument<com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository.StepRow>(0)
				.hisWriteback
		}
		BloodEventService(eventRepo, orderExec, mapper, flow)
	}

	private fun service() = TransfusionExecService(
		transfusions, bags, checks, flow, events, checkService, scope,
		realtime, guard, sheetExtract, mapper, txManager,
	)

	private val operator = LoginUser(
		id = 1,
		empNo = "N001",
		name = "护士甲",
		reserved = false,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	@BeforeEach
	fun setUp() {
		whenever(txManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		// 主链步骤：RECEIVE → START → OBSERVE → END → RECYCLE → RECORD
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(
				step("RECEIVE", "EXEC", 10),
				step("START", "EXEC", 20),
				step("OBSERVE", "TOUR", 30),
				step("END", "EXEC", 40),
				step("RECYCLE", "EXEC", 60),
				step("RECORD", "RECORD", 70),
			),
		)
		whenever(flow.stepByAction(any(), any(), any())).thenAnswer { inv ->
			step(inv.getArgument(2), typeOf(inv.getArgument(2)))
		}
		whenever(flow.phaseStep(any(), any(), any())).thenAnswer { inv ->
			step(inv.getArgument(2), typeOf(inv.getArgument(2)))
		}
		whenever(flow.nextPhase(any(), any(), anyOrNull())).thenAnswer { inv ->
			val category = inv.getArgument<String>(0)
			val version = inv.getArgument<Int>(1)
			val action = inv.getArgument<String?>(2)
			val phases = flow.allSteps(category, version)
				.filter { it.enabled && !it.isEntry }
				.sortedBy { it.sortNo }
			val current = phases.firstOrNull { action != null && it.action.equals(action, ignoreCase = true) }
			when {
				action.isNullOrBlank() -> phases.firstOrNull()
				current == null -> phases.firstOrNull()
				else -> phases.firstOrNull { it.sortNo > current.sortNo }
			}
		}
		// 双人核对默认关（专测闸门另有断言）
		whenever(flow.secondCheck(any(), any())).thenReturn(false)
		whenever(flow.intervalMinutes(any())).thenReturn(15)
		whenever(flow.enforceInterval(any())).thenReturn(true)
		whenever(flow.sheetCode(any())).thenReturn("TRANSFUSION_RECORD")
		whenever(flow.toVo(any())).thenAnswer { inv ->
			val row = inv.getArgument<BloodFlowStepJdbcRepository.StepRow>(0)
			BloodFlowStepVo(
				id = row.id,
				category = row.category,
				flowVersion = row.flowVersion,
				action = row.action,
				actionName = row.actionName,
				stepType = row.stepType,
				isEntry = row.isEntry,
				sortNo = row.sortNo,
				required = row.required,
				enabled = row.enabled,
				hisWriteback = row.hisWriteback,
			)
		}
		whenever(eventRepo.findBySubjectKey(any())).thenReturn(null)
		whenever(eventRepo.findByBagAndAction(any(), any())).thenReturn(null)
		whenever(eventRepo.insert(any(), any())).thenReturn("E1")
		// 状态推进默认命中 1 行（真实库更新成功语义）；并发冲突用例单独打桩 0
		whenever(bags.markStarted(any(), any(), anyOrNull(), any())).thenReturn(1)
		whenever(bags.advanceAction(any(), any(), anyOrNull(), any())).thenReturn(1)
		whenever(bags.markEnded(any(), any(), anyOrNull(), any())).thenReturn(1)
		whenever(bags.markReturned(any(), any(), anyOrNull(), any())).thenReturn(1)
		whenever(transfusions.markReaction(any(), any())).thenReturn(1)
		whenever(bags.countActiveByCase(any())).thenReturn(1)
		whenever(transfusions.markCompleted(any(), any())).thenReturn(1)
		stubPushStatus(HisOutboundStatus.SUCCESS)
	}

	@Test
	fun `detail keeps disabled steps and entries only when executed`() {
		whenever(transfusions.findById("T1")).thenReturn(transfusion())
		whenever(bags.listByTransfusion("T1")).thenReturn(listOf(bag(currentAction = "START")))
		whenever(checks.listByBag("B1")).thenReturn(emptyList())
		whenever(eventRepo.listByCase("T1")).thenReturn(
			listOf(event(BloodEventStatuses.LOCAL, "OBSERVE"), event(BloodEventStatuses.LOCAL, "REACTION")),
		)
		whenever(flow.allSteps(BloodFlowConfigService.CATEGORY, 1)).thenReturn(
			listOf(
				step("RECEIVE", "EXEC", 10),
				step("START", "EXEC", 20),
				step("OBSERVE", "TOUR", 30, enabled = false),
				step("END", "EXEC", 40, enabled = false),
				step("REACTION", "RECORD", 90, isEntry = true, enabled = false),
				step("VITAL", "RECORD", 80, isEntry = true, enabled = false),
			),
		)

		val vo = service().detail(operator, "T1")

		assertEquals(listOf("RECEIVE", "START", "OBSERVE"), vo.flowSteps.map { it.action })
		assertFalse(vo.flowSteps.last().enabled)
		assertEquals(listOf("REACTION"), vo.entries.map { it.action })
		assertFalse(vo.entries.single().enabled)
		assertEquals(listOf("OBSERVE", "REACTION"), vo.events.map { it.action })
	}

	@Test
	fun `disabled action remains rejected even when detail keeps its history`() {
		whenever(bags.findById("B1")).thenReturn(bag(currentAction = "OBSERVE"))
		whenever(flow.stepByAction(BloodFlowConfigService.CATEGORY, 1, "OBSERVE")).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "OBSERVE", operator, BloodExecRequest())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@ParameterizedTest
	@ValueSource(strings = [HisOutboundStatus.SUCCESS, HisOutboundStatus.DUPLICATE])
	fun `start advances pointer and marks bag started only for acknowledged results`(status: String) {
		whenever(bags.findById("B1")).thenReturn(bag(receivedAt = Instant.now(),  currentAction = "START"))
		stubPushStatus(status)
		stubEventStatus(BloodEventStatuses.SUCCESS)

		val vo = service().completeStep("B1", "START", operator, BloodExecRequest())

		assertEquals(WorkStatus.PENDING, vo.status)
		assertEquals(BloodBagStatuses.STAGE_STARTED, vo.stage)
		assertEquals("OBSERVE", vo.currentAction)
		assertFalse(vo.completed)
		verify(bags).markStarted(eq("B1"), any(), eq("OBSERVE"), any())
		verify(transfusions).markStarted(eq("T1"), any(), any())
		// 双人核对关闭时不再要求复核人工牌（复核人项恒不参与扫码计数，D-02）
		verify(checkService).verifyPhaseProofs(any(), eq("START"), any())
	}

	@Test
	fun `start sends exactly one START outbound and never RECEIVE`() {
		whenever(bags.findById("B1")).thenReturn(bag(receivedAt = Instant.now(),  currentAction = "START"))
		stubEventStatus(BloodEventStatuses.SUCCESS)

		service().completeStep("B1", "START", operator, BloodExecRequest())

		// 开始输注只回写 10（START）；核对 9（RECEIVE）只由发血核对完成时产生。
		verify(orderExec, times(1)).pushBloodEvent(
			any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			eq("START"), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(),
		)
		verify(eventRepo, times(1)).insert(any(), any())
	}

	@ParameterizedTest
	@ValueSource(strings = [HisOutboundStatus.FAILED, HisOutboundStatus.UNSUPPORTED, HisOutboundStatus.PENDING])
	fun `start non-ack leaves event and pointer untouched`(status: String) {
		whenever(bags.findById("B1")).thenReturn(bag(receivedAt = Instant.now(),  currentAction = "START"))
		stubPushStatus(status)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "START", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("回写失败"))
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).markStarted(any(), any(), anyOrNull(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
		verify(transfusions, never()).markStarted(any(), any(), any())
	}

	@Test
	fun `start pushes outbound before writing event row`() {
		whenever(bags.findById("B1")).thenReturn(bag(receivedAt = Instant.now(),  currentAction = "START"))
		stubEventStatus(BloodEventStatuses.SUCCESS)

		service().completeStep("B1", "START", operator, BloodExecRequest())

		// 先出站拿 ACK，再落事件行 + 推进（事件行与状态推进同一短事务）
		val order = inOrder(orderExec, eventRepo, bags)
		order.verify(orderExec).pushBloodEvent(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull())
		order.verify(eventRepo).insert(any(), any())
		order.verify(bags).markStarted(eq("B1"), any(), eq("OBSERVE"), any())
	}

	@Test
	fun `recycle unsupported response leaves no event and blocks return`() {
		whenever(bags.findById("B1")).thenReturn(
			bag(endedAt = Instant.now(), currentAction = "RECYCLE", startedAt = Instant.now().minusSeconds(3600)),
		)
		stubPushStatus(HisOutboundStatus.UNSUPPORTED)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "RECYCLE", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).markReturned(any(), any(), anyOrNull(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `completing non-current step conflicts`() {
		whenever(bags.findById("B1")).thenReturn(bag(startedAt = Instant.now(),  currentAction = "OBSERVE"))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "START", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("当前待完成动作为 OBSERVE"))
		verify(bags, never()).markStarted(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `record step requires ended bag`() {
		whenever(bags.findById("B1")).thenReturn(bag(startedAt = Instant.now(),  currentAction = "RECORD"))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "RECORD", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("仅结束后的血袋可填写输血记录"))
	}

	@Test
	fun `reaction entry direct completion is rejected before any local write`() {
		whenever(bags.findById("B1")).thenReturn(bag(startedAt = Instant.now(), currentAction = "OBSERVE"))
		whenever(flow.stepByAction(any(), any(), eq("REACTION")))
			.thenReturn(step("REACTION", "RECORD", 90, isEntry = true))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "REACTION", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(eventRepo, never()).insert(any(), any())
		verify(transfusions, never()).markReaction(any(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `reaction after voided bag direct completion is rejected`() {
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.VOIDED, currentAction = null))
		whenever(flow.stepByAction(any(), any(), eq("REACTION")))
			.thenReturn(step("REACTION", "RECORD", 90, isEntry = true))

		assertThrows(BizException::class.java) {
			service().completeStep("B1", "REACTION", operator, BloodExecRequest())
		}
		verify(eventRepo, never()).insert(any(), any())
		verify(orderExec, never()).pushBloodEvent(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `stop-mode abort voids bag and suppresses post-end actions`() {
		// 「中止 + 直接终止」落 VOIDED 终态（不再写 ABORT 哨兵指针）：终态闸门统一关闭后续步骤。
		// 即使历史数据残留 ABORT 指针，也按状态推导为空，不依赖步骤码哨兵。
		val row = bag(
			status = WorkStatus.VOIDED,
			currentAction = "ABORT",
			endedAt = Instant.now(),
			startedAt = Instant.now().minusSeconds(3600),
		)

		val vo = service().toBagVo(row)

		assertTrue(vo.nextAction == null)
	}

	@Test
	fun `observe before interval elapses conflicts`() {
		whenever(bags.findById("B1")).thenReturn(
			bag(currentAction = "OBSERVE", startedAt = Instant.now()),
		)
		whenever(flow.phaseStep(any(), any(), eq("OBSERVE"))).thenReturn(step("OBSERVE", "TOUR", 30))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "OBSERVE", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("须满 15 分钟"))
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `second check writes verifier name into event`() {
		whenever(bags.findById("B1")).thenReturn(
			bag(
				currentAction = "OBSERVE",
				startedAt = Instant.now().minusSeconds(3600),
			),
		)
		whenever(flow.secondCheck(any(), any())).thenReturn(true)
		whenever(checkService.assertStepSecondCheck(any(), anyOrNull(), any(), any())).thenReturn("护士乙")
		stubEventStatus(BloodEventStatuses.SUCCESS)

		service().completeStep("B1", "OBSERVE", operator, BloodExecRequest())

		val cap = argumentCaptor<BloodEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals("护士乙", cap.firstValue.otherName)
	}

	@Test
	fun `configured local tour step runs without builtin code`() {
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(
				step("RECEIVE", "EXEC", 10),
				step("START", "EXEC", 20),
				step("EXTRA_TOUR", "TOUR", 25, hisWriteback = false),
				step("END", "EXEC", 40),
			),
		)
		whenever(bags.findById("B1")).thenReturn(
			bag(
				currentAction = "EXTRA_TOUR",
				startedAt = Instant.now().minusSeconds(3600),
			),
		)
		whenever(flow.stepByAction(any(), any(), eq("EXTRA_TOUR")))
			.thenReturn(step("EXTRA_TOUR", "TOUR", 25, hisWriteback = false))
		stubEventStatus(BloodEventStatuses.LOCAL)

		val vo = service().completeStep("B1", "EXTRA_TOUR", operator, BloodExecRequest())

		assertEquals("B1", vo.bagId)
		// END 之前的巡视按开始时间卡点；LOCAL 动作不出站，只明确留痕后推进。
		val cap = argumentCaptor<BloodEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals(BloodEventStatuses.LOCAL, cap.firstValue.outboundStatus)
		assertEquals("BE-BAG:B1:EXTRA_TOUR", cap.firstValue.requestId)
		verify(orderExec, never()).pushBloodEvent(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull())
		verify(bags).advanceAction(eq("B1"), any(), anyOrNull(), any())
	}

	@Test
	fun `ended configured tour uses ended time and advances`() {
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(
				step("START", "EXEC", 20),
				step("END", "EXEC", 40),
				step("NEW_OBSERVE", "TOUR", 45),
				step("RECYCLE", "EXEC", 60),
			),
		)
		whenever(bags.findById("B1")).thenReturn(
			bag(
				endedAt = Instant.now().minusSeconds(3600),
				currentAction = "NEW_OBSERVE",
				startedAt = Instant.now().minusSeconds(7200),
			),
		)
		whenever(flow.stepByAction(any(), any(), eq("NEW_OBSERVE")))
			.thenReturn(step("NEW_OBSERVE", "TOUR", 45))
		stubEventStatus(BloodEventStatuses.SUCCESS)

		service().completeStep("B1", "NEW_OBSERVE", operator, BloodExecRequest())

		// 排在 END 之后的巡视用结束时间卡点，不因缺 endedAt 而误判
		verify(eventRepo).insert(any(), any())
		verify(bags).advanceAction(eq("B1"), any(), anyOrNull(), any())
	}

	@Test
	fun `custom exec step rejected for cancelled bag`() {
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.CANCELLED,  currentAction = null))
		whenever(flow.stepByAction(any(), any(), eq("SPECIAL"))).thenReturn(step("SPECIAL", "EXEC", 50))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "SPECIAL", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `custom exec step rejected for voided bag`() {
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.VOIDED,  currentAction = null))
		whenever(flow.stepByAction(any(), any(), eq("SPECIAL"))).thenReturn(step("SPECIAL", "EXEC", 50))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "SPECIAL", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `custom tour step rejected for cancelled bag`() {
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.CANCELLED,  currentAction = null))
		whenever(flow.stepByAction(any(), any(), eq("EXTRA_TOUR"))).thenReturn(step("EXTRA_TOUR", "TOUR", 25))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "EXTRA_TOUR", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `destroy step allowed after recycle returned bag`() {
		// 主链 RECYCLE→DESTROY：回收后血袋 RETURNED，启用销毁的医院须能继续执行 DESTROY（EXEC）
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(step("RECYCLE", "EXEC", 60), step("DESTROY", "EXEC", 65)),
		)
		whenever(bags.findById("B1")).thenReturn(bag(returnedAt = Instant.now(),  currentAction = "DESTROY"))
		whenever(flow.stepByAction(any(), any(), eq("DESTROY"))).thenReturn(step("DESTROY", "EXEC", 65))
		whenever(bags.countActiveByCase("T1")).thenReturn(0)
		stubEventStatus(BloodEventStatuses.SUCCESS)

		val vo = service().completeStep("B1", "DESTROY", operator, BloodExecRequest())

		assertEquals("B1", vo.bagId)
		assertTrue(vo.completed)
		assertTrue(vo.currentAction == null)
		verify(eventRepo).insert(any(), any())
		verify(transfusions).markCompleted(eq("T1"), any())
	}

	@Test
	fun `exec step conflicts when pointer advance hits zero rows`() {
		// advanceAction 须带结论码条件：并发作废后命中 0 行 → 冲突，不得假装推进
		whenever(flow.allSteps(any(), any())).thenReturn(listOf(step("SPECIAL", "EXEC", 62)))
		whenever(bags.findById("B1")).thenReturn(bag(endedAt = Instant.now(),  currentAction = "SPECIAL"))
		whenever(flow.stepByAction(any(), any(), eq("SPECIAL"))).thenReturn(step("SPECIAL", "EXEC", 62))
		stubEventStatus(BloodEventStatuses.SUCCESS)
		whenever(bags.advanceAction(any(), any(), anyOrNull(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "SPECIAL", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `observe conflicts when concurrent change makes pointer advance hit zero rows`() {
		// 并发下血袋已有结论（如被作废）→ advanceAction 命中 0 行 → 冲突，不得假装成功。
		// 注意：观察不改时间戳（END 前可多条巡视），冲突只来自并发把袋变成终态。
		whenever(bags.findById("B1")).thenReturn(
			bag(currentAction = "OBSERVE", startedAt = Instant.now().minusSeconds(3600)),
		)
		stubEventStatus(BloodEventStatuses.SUCCESS)
		whenever(bags.advanceAction(any(), any(), anyOrNull(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "OBSERVE", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `second end-pre tour allowed on started bag`() {
		// END 前配置两条巡视（15min+30min）：第一条走完只推进指针，第二条仍须可执行并推进
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(
				step("RECEIVE", "EXEC", 10),
				step("START", "EXEC", 20),
				step("OBSERVE", "TOUR", 30),
				step("OBSERVE2", "TOUR", 35),
				step("END", "EXEC", 40),
				step("RECYCLE", "EXEC", 60),
				step("RECORD", "RECORD", 70),
			),
		)
		whenever(bags.findById("B1")).thenReturn(
			bag(currentAction = "OBSERVE2", startedAt = Instant.now().minusSeconds(3600)),
		)
		whenever(flow.stepByAction(any(), any(), eq("OBSERVE2"))).thenReturn(step("OBSERVE2", "TOUR", 35))
		stubEventStatus(BloodEventStatuses.SUCCESS)
		whenever(bags.advanceAction(any(), any(), anyOrNull(), any())).thenReturn(1)

		val vo = service().completeStep("B1", "OBSERVE2", operator, BloodExecRequest())

		assertEquals("B1", vo.bagId)
		verify(bags).advanceAction(eq("B1"), any(), anyOrNull(), any())
		verify(eventRepo).insert(any(), any())
	}

	@Test
	fun `generic record step rejected for cancelled bag`() {
		// 终态闸门：CANCELLED 血袋不得完成通用 RECORD 或回写 HIS。
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.CANCELLED,  currentAction = null))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "PRE_ASSESS", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("当前待完成动作为 无"))
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `generic record step rejected for voided bag`() {
		// 02-H1：VOIDED 血袋 current_action 仍指向文书步骤时不得放行。
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.VOIDED,  currentAction = "PRE_ASSESS"))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "PRE_ASSESS", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `voided bag derives no next step`() {
		// 02-H1：deriveNextAction 须早退 VOIDED → 作废血袋不得显示待办动作。
		val row = bag(status = WorkStatus.VOIDED,  currentAction = "RECORD")

		val vo = service().toBagVo(row)

		assertTrue(vo.nextAction == null)
	}

	@Test
	fun `linked record extracts submitted cells and waits for ACK before local apply`() {
		whenever(bags.findById("B1")).thenReturn(bag(endedAt = Instant.now(), currentAction = "RECORD"))
		whenever(flow.extractJsonata(any())).thenReturn("$")
		whenever(sheetExtract.extractByExpression(eq("$"), any(), any())).thenReturn(mapOf("recordComplete" to "YES"))
		whenever(bags.updateExtJson(any(), any(), any())).thenReturn(1)
		whenever(bags.countActiveByCase("T1")).thenReturn(0)
		stubEventStatus(BloodEventStatuses.SUCCESS)
		val details = mapOf("RESULT" to SheetFillCell(value = "NEG", text = "阴性", mappingCode = null))

		val prepared = service().prepareLinkedSheetStep(
			bagId = "B1",
			action = "RECORD",
			operator = operator,
			recordId = "R1",
			sheetCode = "TRANSFUSION_RECORD",
			details = details,
			score = BigDecimal.ONE,
		)

		val context = argumentCaptor<Map<String, Any?>>()
		verify(sheetExtract).extractByExpression(eq("$"), context.capture(), any())
		val item = context.firstValue["Item"] as Map<*, *>
		assertEquals("NEG", (item["RESULT"] as Map<*, *>)["Value"])
		verify(orderExec).pushBloodEvent(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			eq("RECORD"), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(),
		)
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())

		prepared.applyInTx()

		verify(eventRepo).insert(any(), any())
		verify(bags).advanceAction(eq("B1"), eq("RECORD"), anyOrNull(), any())
		verify(realtime, never()).taskChanged(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		prepared.publishChanged()
		verify(realtime).taskChanged(
			eq("C1"), eq("BLOOD_RECORD"), eq("B1"), anyOrNull(), eq("W1"), anyOrNull(),
		)
	}

	@Test
	fun `linked record rejects archive of another cure before any outbound`() {
		whenever(bags.findById("B1")).thenReturn(bag(endedAt = Instant.now(), currentAction = "RECORD"))

		val ex = assertThrows(BizException::class.java) {
			service().prepareLinkedSheetStep(
				bagId = "B1",
				action = "RECORD",
				operator = operator,
				recordId = "R1",
				sheetCode = "TRANSFUSION_RECORD",
				details = emptyMap(),
				score = BigDecimal.ZERO,
				expectedCureNo = "C-OTHER",
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("就诊"))
		verify(orderExec, never()).pushBloodEvent(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(),
		)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `linked record non ACK returns no local apply`() {
		whenever(bags.findById("B1")).thenReturn(bag(endedAt = Instant.now(), currentAction = "RECORD"))
		stubPushStatus(HisOutboundStatus.FAILED)

		assertThrows(BizException::class.java) {
			service().prepareLinkedSheetStep(
				bagId = "B1",
				action = "RECORD",
				operator = operator,
				recordId = "R1",
				sheetCode = "TRANSFUSION_RECORD",
				details = emptyMap(),
				score = BigDecimal.ZERO,
			)
		}
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `linked reaction rejects existing event before HIS push or local archive linkage`() {
		whenever(bags.findById("B1")).thenReturn(bag(startedAt = Instant.now(), currentAction = "OBSERVE"))
		whenever(flow.stepByAction(any(), any(), eq("REACTION")))
			.thenReturn(step("REACTION", "RECORD", 90, isEntry = true))
		whenever(eventRepo.findByBagAndAction("B1", "REACTION")).thenReturn(event(BloodEventStatuses.SUCCESS))

		val ex = assertThrows(BizException::class.java) {
			service().prepareLinkedSheetStep(
				bagId = "B1",
				action = "REACTION",
				operator = operator,
				recordId = "R2",
				sheetCode = "TRANSFUSION_RECORD",
				details = emptyMap(),
				score = BigDecimal.ZERO,
			)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(orderExec, never()).pushBloodEvent(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(),
		)
		verify(eventRepo, never()).insert(any(), any())
		verify(transfusions, never()).markReaction(any(), any())
	}

	@Test
	fun `linked reaction on voided bag records local event without HIS or pointer advance`() {
		whenever(bags.findById("B1")).thenReturn(bag(status = WorkStatus.VOIDED, currentAction = "RECORD"))
		whenever(flow.stepByAction(any(), any(), eq("REACTION")))
			.thenReturn(step("REACTION", "RECORD", 90, isEntry = true))
		whenever(eventRepo.findById("E1")).thenReturn(event(BloodEventStatuses.LOCAL))

		val prepared = service().prepareLinkedSheetStep(
			bagId = "B1",
			action = "REACTION",
			operator = operator,
			recordId = "R2",
			sheetCode = "TRANSFUSION_RECORD",
			details = mapOf("REACTION" to SheetFillCell(value = "有", text = "皮疹")),
			score = BigDecimal.ZERO,
		)
		prepared.applyInTx()

		verify(orderExec, never()).pushBloodEvent(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(),
		)
		verify(transfusions).markReaction(eq("T1"), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `record step direct completion is rejected until linked archive submission`() {
		whenever(bags.findById("B1")).thenReturn(bag(endedAt = Instant.now(), currentAction = "RECORD"))

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "RECORD", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(eventRepo, never()).insert(any(), any())
		verify(bags, never()).advanceAction(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `post observe conflicts when pointer advance hits zero rows`() {
		// 02-H1：postObserve 推进 0 行同样必须 409
		whenever(flow.allSteps(any(), any())).thenReturn(
			listOf(
				step("START", "EXEC", 20),
				step("END", "EXEC", 40),
				step("POST_OBSERVE", "TOUR", 50),
				step("RECYCLE", "EXEC", 60),
				step("RECORD", "RECORD", 70),
			),
		)
		whenever(bags.findById("B1")).thenReturn(
			bag(
				currentAction = "POST_OBSERVE",
				endedAt = Instant.now().minusSeconds(3600),
			),
		)
		stubEventStatus(BloodEventStatuses.SUCCESS)
		whenever(bags.advanceAction(any(), any(), anyOrNull(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service().completeStep("B1", "POST_OBSERVE", operator, BloodExecRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	private fun stubEventStatus(status: String) {
		whenever(eventRepo.findById("E1")).thenReturn(event(status))
	}

	private fun stubPushStatus(status: String) {
		whenever(orderExec.pushBloodEvent(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull()))
			.thenAnswer { inv ->
				HisOutboundPushResult(
					status = status,
					requestId = BloodEventCodes.bagSubjectKey(inv.getArgument(1), inv.getArgument(9)),
				)
			}
	}

	private fun typeOf(code: String): String = when (code) {
		"OBSERVE" -> "TOUR"
		"RECORD" -> "RECORD"
		"REACTION" -> "RECORD"
		"PRE_ASSESS", "VITAL", "POST_ASSESS" -> "RECORD"
		else -> "EXEC"
	}

	private fun event(
		status: String,
		action: String = "START",
		bagId: String = "B1",
	) = BloodEventJdbcRepository.EventRow(
		id = if (action == "START" && bagId == "B1") "E1" else "E-$bagId-$action",
		transfusionId = "T1",
		bagId = bagId,
		subjectKey = "BE-BAG:$bagId:$action",
		category = BloodFlowConfigService.CATEGORY,
		action = action,
		actionName = "床旁输注",
		eventAt = Instant.parse("2026-01-01T00:00:00Z"),
		operEmpNo = "N001",
		operName = "护士甲",
		otherEmpNo = null,
		otherName = null,
		payloadJson = null,
		outboundStatus = status,
		requestId = "BE-BAG:$bagId:$action",
		hisAck = null,
	)

	private fun step(
		code: String,
		type: String = "EXEC",
		sortNo: Int = 10,
		isEntry: Boolean = false,
		hisWriteback: Boolean = true,
		enabled: Boolean = true,
	) = BloodFlowStepJdbcRepository.StepRow(
		id = "S-$code",
		category = BloodFlowConfigService.CATEGORY,
		flowVersion = 1,
		action = code,
		actionName = code,
		stepType = type,
		isEntry = isEntry,
		sortNo = sortNo,
		required = code == "START" || code == "END",
		enabled = enabled,
		hisWriteback = hisWriteback,
		scanJson = "[]",
		uiOptions = null,
	)

	private fun transfusion() = TransfusionJdbcRepository.TransfusionRow(
		id = "T1",
		transfusionNo = "TF001",
		requestNo = "RQ001",
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		bedNo = "01",
		patientName = "张三",
		sex = "男",
		ageText = "50岁",
		productSummary = "悬浮红细胞 2U",
		totalVolume = "400ml",
		status = "INFUSING",
		category = BloodFlowConfigService.CATEGORY,
		flowVersion = 1,
		startedAt = null,
		endedAt = null,
		reactionFlag = 0,
		source = "HIS",
		extJson = null,
	)

	private fun bag(
		currentAction: String?,
		status: Int = WorkStatus.PENDING,
		receivedAt: Instant? = null,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
		returnedAt: Instant? = null,
	) = BloodBagJdbcRepository.BagRow(
		id = "B1",
		transfusionId = "T1",
		transfusionNo = "TF001",
		category = BloodFlowConfigService.CATEGORY,
		requestNo = "RQ001",
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		bedNo = "01",
		patientName = "张三",
		sex = "男",
		ageText = "50岁",
		transfusionStatus = "INFUSING",
		productSummary = "悬浮红细胞 2U",
		totalVolume = "400ml",
		transfusionStartedAt = startedAt,
		transfusionEndedAt = null,
		transfusionReactionFlag = 0,
		flowVersion = 1,
		bagNo = "BAG001",
		donationCode = "D001",
		issueNo = "I001",
		outStoreNo = "O001",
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
		currentAction = currentAction,
		planTime = null,
		issueTime = null,
		receivedAt = receivedAt,
		startedAt = startedAt,
		endedAt = endedAt,
		returnedAt = returnedAt,
		extJson = null,
	)
}
