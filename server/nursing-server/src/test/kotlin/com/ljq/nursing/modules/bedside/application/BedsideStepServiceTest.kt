package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.infra.BedsideEventJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.application.extract.SheetExtractService
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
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
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/**
 * 统一步骤执行器：指针闸门、ENTRY 不推进、出站失败阻断、双人核对。
 * 事件台账用真实 [BedsideEventService] + 打桩仓储，顺带覆盖出站幂等键与 ACK-first 零写入。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideStepServiceTest {
	@Mock lateinit var works: BedsideWorkJdbcRepository
	@Mock lateinit var flow: BedsideFlowConfigService
	@Mock lateinit var sheetExtract: SheetExtractService
	@Mock lateinit var scans: BedsideScanSupport
	@Mock lateinit var secondCheck: BedsideSecondCheckGuard
	@Mock lateinit var eventRepo: BedsideEventJdbcRepository
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var realtime: RealtimePublisher
	@Mock lateinit var guard: com.ljq.nursing.common.exec.PcTaskCompleteGuard
	@Mock lateinit var txManager: PlatformTransactionManager

	private val handler = FakeHandler()
	private val mapper = jacksonObjectMapper()
	// Mockito 注入后才可用，故延迟构造
	private val events by lazy { BedsideEventService(eventRepo, mapper) }

	private fun service(
		extract: SheetExtractService = sheetExtract,
		scanSupport: BedsideScanSupport = scans,
	) = BedsideStepService(
		works, flow, extract, scanSupport, secondCheck, events, scope, realtime, guard,
		listOf(handler), txManager,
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
		handler.reset()
		whenever(txManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		whenever(works.findById("W1")).thenReturn(work(currentAction = "START"))
		whenever(flow.stepByAction(any(), any(), any())).thenAnswer { inv ->
			step(inv.getArgument(2))
		}
		// 首次=执行前当前步，第二次=推进后的下一步
		whenever(flow.resolveCurrent(any())).thenReturn(step("START"), step("END"))
		whenever(flow.nextAfter(any(), any(), any())).thenReturn(step("END"))
		whenever(flow.secondCheck(any(), any())).thenReturn(false)
		whenever(eventRepo.findBySubjectKey(any())).thenReturn(null)
		whenever(eventRepo.insert(any(), any())).thenReturn("E1")
		whenever(eventRepo.findById("E1")).thenReturn(event(BedsideEventStatuses.SUCCESS))
	}

	@Test
	fun `success advances pointer and returns next step`() {
		val vo = service().complete("W1", "START", operator, BedsideStepRequest())

		assertEquals("START", vo.currentAction)
		assertEquals("END", vo.nextAction)
		assertEquals("END", vo.nextActionName)
		assertEquals(BedsideEventStatuses.SUCCESS, vo.outboundStatus)
		assertTrue(handler.applied)
		// 推进指针由 handler 在事务内负责，执行器只负责算出下一步并交给它
		assertEquals("END", handler.appliedNextAction)
		// 非末步不附加终态
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `last step appends done even if handler forgets terminal write`() {
		whenever(works.findById("W1")).thenReturn(
			work(currentAction = "START"),
			work(currentAction = null, status = BedsideWorkStatuses.DONE),
		)
		whenever(flow.nextAfter(any(), any(), any())).thenReturn(null)
		whenever(works.markDone(eq("W1"), eq("START"), any(), anyOrNull())).thenReturn(1)

		val vo = service().complete("W1", "START", operator, BedsideStepRequest())

		// handler 只管域内落库（返回 false），终态由执行器统一补写
		verify(works).markDone(eq("W1"), eq("START"), any(), anyOrNull())
		assertEquals(BedsideWorkStatuses.DONE, vo.status)
		assertTrue(vo.completed)
	}

	@Test
	fun `non-ack outbound statuses block all local writes`() {
		handler.outboundAllowed = true
		whenever(flow.resolveCurrent(any())).thenReturn(step("START"))
		for (status in listOf(HisOutboundStatus.PENDING, HisOutboundStatus.FAILED, HisOutboundStatus.UNSUPPORTED)) {
			handler.outboundStatus = status

			val ex = assertThrows(BizException::class.java) {
				service().complete("W1", "START", operator, BedsideStepRequest())
			}
			assertEquals(ApiCodes.BAD_REQUEST, ex.code)
			assertTrue(ex.message!!.contains("HIS 超时"))
			assertFalse(handler.applied)
		}
		verify(works, never()).advanceStep(any(), anyOrNull(), anyOrNull(), any())
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
		// 强确认：非 ACK 本地零痕迹——不落事件、不推进、不完成，重新提交原步骤即可
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `strong-confirm exec pushes outbound before any local write`() {
		handler.outboundAllowed = true
		handler.onPush = { verify(eventRepo, never()).insert(any(), any()) }

		service().complete("W1", "START", operator, BedsideStepRequest())

		assertTrue(handler.applied)
		verify(eventRepo).insert(any(), any())
	}

	@Test
	fun `duplicate ACK is accepted and event keeps actual request id`() {
		handler.outboundAllowed = true
		handler.outboundStatus = HisOutboundStatus.DUPLICATE

		val vo = service().complete("W1", "START", operator, BedsideStepRequest())

		assertTrue(handler.applied)
		assertEquals(BedsideEventStatuses.SUCCESS, vo.outboundStatus)
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals(BedsideWorkKinds.INFUSION, cap.firstValue.category)
		assertEquals("START", cap.firstValue.action)
		assertEquals("START", cap.firstValue.actionName)
		assertEquals("BE-WORK:W1:START", cap.firstValue.requestId)
		assertEquals(HisOutboundStatus.DUPLICATE, cap.firstValue.hisAck)
	}

	@Test
	fun `linked sheet prepare pushes outbound and defers local writes to caller tx`() {
		handler.outboundAllowed = true
		whenever(flow.sheetCode(any())).thenReturn("SKIN_RECORD")
		// 联动路径会二次解析当前步（匹配守卫 + prepare 校验），固定返回 START
		whenever(flow.resolveCurrent(any())).thenReturn(step("START"))

		val prepared = service().prepareLinkedSheetWork("W1", operator, "R1", emptyMap(), BigDecimal.ZERO, "SKIN_RECORD")!!

		// 出站 ACK 已完成，本地零写入：事件行 + 推进由调用方并入归档短事务
		assertEquals(1, handler.outboundCalls)
		verify(eventRepo, never()).insert(any(), any())
		assertFalse(handler.applied)

		prepared.applyInTx()
		assertTrue(handler.applied)
		verify(eventRepo).insert(any(), any())

		prepared.publishChanged()
		verify(realtime).taskChanged(eq("C1"), eq("BEDSIDE_START"), eq("W1"), anyOrNull(), eq("W1"), anyOrNull())
	}

	@Test
	fun `linked sheet prepare returns null when sheet code mismatches`() {
		whenever(flow.sheetCode(any())).thenReturn("OTHER_SHEET")

		assertNull(service().prepareLinkedSheetWork("W1", operator, "R1", emptyMap(), BigDecimal.ZERO, "SKIN_RECORD"))
		assertEquals(0, handler.outboundCalls)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `linked sheet prepare rejects archive of another cure`() {
		whenever(flow.sheetCode(any())).thenReturn("SKIN_RECORD")

		val ex = assertThrows(BizException::class.java) {
			service().prepareLinkedSheetWork("W1", operator, "R1", emptyMap(), BigDecimal.ZERO, "SKIN_RECORD", "C-OTHER")
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("就诊"))
		assertEquals(0, handler.outboundCalls)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `linked sheet prepare keeps record link on event payload`() {
		whenever(flow.sheetCode(any())).thenReturn("SKIN_RECORD")
		whenever(flow.resolveCurrent(any())).thenReturn(step("START"))

		val prepared = service().prepareLinkedSheetWork("W1", operator, "R1", emptyMap(), BigDecimal.ZERO, "SKIN_RECORD")!!
		prepared.applyInTx()

		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		val payload = mapper.readTree(cap.firstValue.payloadJson)
		assertEquals("R1", payload.path("recordId").asText())
		assertEquals("SKIN_RECORD", payload.path("sheetCode").asText())
	}

	@Test
	fun `linked record evaluates authoritative baseline extract before outbound and keeps it on event`() {
		val expression = baselineSkinResultExpression()
		val extract = SheetExtractService(mock<SysConfigService>(), JsonataEval(mapper))
		val details = mapOf("RESULT" to SheetFillCell(value = "NEG", text = "阴性"))
		handler.outboundAllowed = true
		whenever(flow.sheetCode(any())).thenReturn("SKIN_TEST")
		whenever(flow.extractJsonata(any())).thenReturn(expression)
		whenever(flow.resolveCurrent(any())).thenReturn(step("START", type = BedsideStepTypes.RECORD))
		whenever(flow.stepByAction(any(), any(), any())).thenReturn(step("START", type = BedsideStepTypes.RECORD))

		val prepared = service(extract).prepareLinkedSheetWork(
			"W1", operator, "R1", details, BigDecimal("12.5"), "SKIN_TEST",
		)!!

		val extractPayload = handler.lastRequest?.payload?.get("extract") as? Map<*, *>
		assertEquals("NEG", extractPayload?.get("result"))
		assertEquals("阴性", extractPayload?.get("resultText"))
		prepared.applyInTx()
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		val payload = mapper.readTree(cap.firstValue.payloadJson)
		assertEquals("NEG", payload.path("extract").path("result").asText())
		assertEquals("阴性", payload.path("extract").path("resultText").asText())
	}

	@Test
	fun `linked record extraction failure blocks outbound and local writes`() {
		handler.outboundAllowed = true
		whenever(flow.sheetCode(any())).thenReturn("SKIN_TEST")
		whenever(flow.extractJsonata(any())).thenReturn("{ not valid")
		whenever(flow.resolveCurrent(any())).thenReturn(step("START", type = BedsideStepTypes.RECORD))
		whenever(sheetExtract.extractByExpression(any(), any(), any()))
			.thenThrow(BizException.badRequest("抽数脚本求值失败"))

		assertThrows(BizException::class.java) {
			service().prepareLinkedSheetWork(
				"W1", operator, "R1", emptyMap(), BigDecimal.ZERO, "SKIN_TEST",
			)
		}

		assertEquals(0, handler.outboundCalls)
		verify(eventRepo, never()).insert(any(), any())
		verify(works, never()).advanceStep(any(), anyOrNull(), anyOrNull(), any())
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `entry step honors outbound switch and keeps pointer`() {
		handler.outboundAllowed = true
		whenever(flow.stepByAction(any(), any(), any()))
			.thenReturn(step("REACTION", isEntry = true))
		whenever(eventRepo.findById("E1")).thenReturn(event(BedsideEventStatuses.SUCCESS))

		val vo = service().complete("W1", "REACTION", operator, BedsideStepRequest())

		assertEquals(BedsideEventStatuses.SUCCESS, vo.outboundStatus)
		assertEquals(1, handler.outboundCalls)
		assertFalse(vo.completed)
		verify(works, never()).advanceStep(any(), anyOrNull(), anyOrNull(), any())
		verify(works, never()).markDone(any(), anyOrNull(), any(), anyOrNull())
	}

	@Test
	fun `entry step with outbound disabled stays local`() {
		whenever(flow.stepByAction(any(), any(), any()))
			.thenReturn(step("REACTION", isEntry = true))
		whenever(eventRepo.findById("E1")).thenReturn(event(BedsideEventStatuses.LOCAL))

		val vo = service().complete("W1", "REACTION", operator, BedsideStepRequest())

		assertEquals(BedsideEventStatuses.LOCAL, vo.outboundStatus)
		assertEquals(0, handler.outboundCalls)
	}

	@Test
	fun `entry step records LOCAL event without touching pointer`() {
		whenever(flow.stepByAction(any(), any(), any()))
			.thenReturn(step("REACTION", isEntry = true))
		whenever(eventRepo.findById("E1")).thenReturn(event(BedsideEventStatuses.LOCAL))

		val vo = service().complete("W1", "REACTION", operator, BedsideStepRequest())

		assertFalse(vo.completed)
		assertFalse(handler.applied)
		assertEquals(0, handler.outboundCalls)
		assertEquals(BedsideEventStatuses.LOCAL, vo.outboundStatus)
		verify(works, never()).advanceStep(any(), anyOrNull(), anyOrNull(), any())
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals(BedsideEventStatuses.LOCAL, cap.firstValue.outboundStatus)
		assertEquals("BE-WORK:W1:REACTION", cap.firstValue.requestId)
		assertNull(cap.firstValue.hisAck)
	}

	@Test
	fun `completing non-current step conflicts`() {
		whenever(flow.resolveCurrent(any())).thenReturn(step("END"))

		val ex = assertThrows(BizException::class.java) {
			service().complete("W1", "START", operator, BedsideStepRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertFalse(handler.applied)
	}

	@Test
	fun `second check gate rejects same operator as verifier`() {
		whenever(flow.secondCheck(any(), any())).thenReturn(true)
		doThrow(BizException.badRequest("复核人须与操作人不同账号"))
			.whenever(secondCheck).assertDualVerifier(any(), anyOrNull(), anyOrNull())

		val ex = assertThrows(BizException::class.java) {
			service().complete(
				"W1",
				"START",
				operator,
				BedsideStepRequest(proofs = listOf(BedsideProof(expect = "staff.empNo", value = "N001"))),
			)
		}
		assertTrue(ex.message!!.contains("复核人"))
		assertFalse(handler.applied)
	}

	@Test
	fun `second check passes verifier onto event`() {
		whenever(flow.secondCheck(any(), any())).thenReturn(true)
		whenever(secondCheck.nameOf("N002")).thenReturn("护士乙")

		service().complete(
			"W1",
			"START",
			operator,
			BedsideStepRequest(
				proofs = listOf(
					BedsideProof(expect = "pat.cureNo", value = "C1"),
					BedsideProof(expect = "staff.empNo", value = "N002"),
				),
			),
		)
		verify(secondCheck).assertDualVerifier(operator, "W1", "N002")
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals("N002", cap.firstValue.otherEmpNo)
		assertEquals("护士乙", cap.firstValue.otherName)
		assertEquals("BE-WORK:W1:START", cap.firstValue.requestId)
		assertEquals("BE-WORK:W1:START", cap.firstValue.subjectKey)
	}

	@Test
	fun `second check verifier is excluded from scan proof count`() {
		stubDualScanStart()

		service(scanSupport = BedsideScanSupport(scope, flow, mapper)).complete(
			"W1",
			"START",
			operator,
			BedsideStepRequest(proofs = dualScanProofs() + dualScanVerifierProof()),
		)

		assertTrue(handler.applied)
		verify(secondCheck).assertDualVerifier(operator, "W1", "N002")
		val cap = argumentCaptor<BedsideEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals("N002", cap.firstValue.otherEmpNo)
	}

	@Test
	fun `second check still requires every configured scan proof`() {
		stubDualScanStart()
		val proofs = dualScanProofs().dropLast(1) + dualScanVerifierProof()

		val ex = assertThrows(BizException::class.java) {
			service(scanSupport = BedsideScanSupport(scope, flow, mapper)).complete(
				"W1",
				"START",
				operator,
				BedsideStepRequest(proofs = proofs),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("药品未校验无法执行"))
		assertFalse(handler.applied)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `second check does not allow unrelated extra scan proofs`() {
		stubDualScanStart()
		val proofs = dualScanProofs() + dualScanVerifierProof() + BedsideProof("unexpected", "x")

		val ex = assertThrows(BizException::class.java) {
			service(scanSupport = BedsideScanSupport(scope, flow, mapper)).complete(
				"W1",
				"START",
				operator,
				BedsideStepRequest(proofs = proofs),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("药品未校验无法执行"))
		assertFalse(handler.applied)
		verify(eventRepo, never()).insert(any(), any())
	}

	@Test
	fun `tour step before interval elapses conflicts`() {
		val tour = step("TOUR", type = BedsideStepTypes.TOUR)
		whenever(works.findById("W1")).thenReturn(work(currentAction = "TOUR", startedAt = Instant.now()))
		whenever(flow.stepByAction(any(), any(), any())).thenReturn(tour)
		whenever(flow.resolveCurrent(any())).thenReturn(tour)
		whenever(flow.enforceInterval(any())).thenReturn(true)
		whenever(flow.intervalMinutes(any(), any())).thenReturn(15)

		val ex = assertThrows(BizException::class.java) {
			service().complete("W1", "TOUR", operator, BedsideStepRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("须满 15 分钟"))
		assertFalse(handler.applied)
	}

	@Test
	fun `tour step after interval advances`() {
		val tour = step("TOUR", type = BedsideStepTypes.TOUR)
		whenever(works.findById("W1"))
			.thenReturn(work(currentAction = "TOUR", startedAt = Instant.now().minusSeconds(3600)))
		whenever(flow.stepByAction(any(), any(), any())).thenReturn(tour)
		whenever(flow.resolveCurrent(any())).thenReturn(tour)
		whenever(flow.enforceInterval(any())).thenReturn(true)
		whenever(flow.intervalMinutes(any(), any())).thenReturn(15)

		service().complete("W1", "TOUR", operator, BedsideStepRequest())

		assertTrue(handler.applied)
	}

	private fun stubDualScanStart() {
		val start = step("START")
		whenever(flow.stepByAction(any(), any(), any())).thenReturn(start)
		whenever(flow.resolveCurrent(any())).thenReturn(start, step("END"))
		whenever(flow.scanSteps(start)).thenReturn(
			listOf(
				mapOf("op" to "scan", "label" to "床号", "expect" to "pat.bedNo", "scope" to "patient"),
				mapOf("op" to "scan", "label" to "腕带", "expect" to "pat.cureNo", "scope" to "patient"),
				mapOf("op" to "scan", "label" to "药品", "expect" to "plan.barcode", "scope" to "task"),
			),
		)
		whenever(flow.secondCheck(any(), any())).thenReturn(true)
		whenever(scope.findPatientValues("C1")).thenReturn(mapOf("bedNo" to "01", "cureNo" to "C1"))
		whenever(secondCheck.nameOf("N002")).thenReturn("护士乙")
	}

	private fun dualScanProofs() = listOf(
		BedsideProof(expect = "pat.bedNo", value = "01"),
		BedsideProof(expect = "pat.cureNo", value = "C1"),
		BedsideProof(expect = "plan.barcode", value = "B1"),
	)

	private fun dualScanVerifierProof() = BedsideProof(expect = "staff.empNo", value = "N002")

	private class FakeHandler : BedsideStepHandler {
		var applied = false
		var appliedNextAction: String? = null
		var outboundCalls = 0
		var outboundStatus = HisOutboundStatus.SUCCESS
		var outboundAllowed = false
		var onPush: (() -> Unit)? = null
		var lastRequest: BedsideStepRequest? = null

		fun reset() {
			applied = false
			appliedNextAction = null
			outboundCalls = 0
			outboundStatus = HisOutboundStatus.SUCCESS
			outboundAllowed = false
			onPush = null
			lastRequest = null
		}

		override val categories: Set<String> = setOf(BedsideWorkKinds.INFUSION)

		override fun assertCanComplete(work: BedsideWorkRow, step: BedsideFlowStepRow, operator: LoginUser) = Unit

		override fun outbound(
			work: BedsideWorkRow,
			step: BedsideFlowStepRow,
			actor: AuditActor,
			req: BedsideStepRequest,
			nextAction: String?,
		): BedsideOutbound? {
			lastRequest = req
			if (!outboundAllowed) return null
			outboundCalls++
			return BedsideOutbound {
				onPush?.invoke()
				HisOutboundPushResult(
					status = outboundStatus,
					category = work.category,
					action = step.action,
					requestId = "BE-WORK:${work.id}:${step.action}",
					errorMsg = if (outboundStatus == HisOutboundStatus.SUCCESS ||
						outboundStatus == HisOutboundStatus.DUPLICATE
					) null else "HIS 超时",
				)
			}
		}

		override fun apply(
			work: BedsideWorkRow,
			step: BedsideFlowStepRow,
			operator: LoginUser,
			req: BedsideStepRequest,
			actor: AuditActor,
			nextAction: String?,
			outboundResult: Any?,
		): Boolean {
			applied = true
			appliedNextAction = nextAction
			return false
		}
	}

	private fun baselineSkinResultExpression(): String {
		val sql = Files.readString(Path.of("restore", "lmn_bedside_flow_step.sql"))
		val row = sql.lineSequence().single { it.contains("'bft_skin_result'") }
		val raw = Regex("""extractJsonata":"(.*?)"[},]""").find(row)
			?: error("皮试结果基线缺少 extractJsonata")
		return raw.groupValues[1].replace(Regex("\\\\{3}\""), "\"")
	}

	private fun event(status: String) = BedsideEventJdbcRepository.EventRow(
		id = "E1",
		workId = "W1",
		category = BedsideWorkKinds.INFUSION,
		action = "START",
		actionName = "START",
		subjectKey = "BE-WORK:W1:START",
		eventAt = Instant.parse("2026-01-01T00:00:00Z"),
		operEmpNo = "N001",
		operName = "护士甲",
		otherEmpNo = null,
		otherName = null,
		payloadJson = null,
		outboundStatus = status,
		requestId = "BE-WORK:W1:START",
		hisAck = if (status == BedsideEventStatuses.LOCAL) null else HisOutboundStatus.SUCCESS,
	)

	private fun step(
		code: String,
		type: String = BedsideStepTypes.EXEC,
		isEntry: Boolean = false,
	) = BedsideFlowStepRow(
		id = "S-$code",
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		action = code,
		actionName = code,
		stepType = type,
		isEntry = isEntry,
		sortNo = if (code == "START") 10 else 20,
		required = code == "START",
		enabled = true,
		scanJson = "[]",
		uiOptions = null,
		hisWriteback = !isEntry,
		name = null,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		updateTime = null,
	)

	private fun work(
		currentAction: String?,
		startedAt: Instant? = null,
		status: Int = BedsideWorkStatuses.PENDING,
	) = BedsideWorkRow(
		id = "W1",
		category = BedsideWorkKinds.INFUSION,
		flowVersion = 1,
		status = status,
		currentAction = currentAction,
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "输液",
		barcode = "B1",
		sourceType = BedsideSourceTypes.HIS_EXEC,
		sourceRefId = "EP1",
		payload = null,
		planTime = null,
		dueTime = null,
		startedAt = startedAt,
		endedAt = null,
		createTime = null,
		createBy = null,
		createName = null,
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
