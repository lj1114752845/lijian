package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.orderexec.application.OrderExecService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.api.dto.BloodCheckCompleteRequest
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodEventJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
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
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant

/** ISSUE 核收先取得 HIS ACK：非 ACK 时事件与血袋指针零推进，仅 SUCCESS/DUPLICATE 放行。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransfusionCheckServiceTest {
	@Mock lateinit var checks: BloodCheckJdbcRepository
	@Mock lateinit var bags: BloodBagJdbcRepository
	@Mock lateinit var transfusions: TransfusionJdbcRepository
	@Mock lateinit var flow: BloodFlowConfigService
	@Mock lateinit var eventRepo: BloodEventJdbcRepository
	@Mock lateinit var orderExec: OrderExecService
	@Mock lateinit var scope: BedsideWorkScope
	@Mock lateinit var users: UserJdbcRepository
	@Mock lateinit var realtime: RealtimePublisher
	@Mock lateinit var guard: PcTaskCompleteGuard
	@Mock lateinit var txManager: PlatformTransactionManager

	private val mapper = jacksonObjectMapper()
	private val events by lazy {
		whenever(flow.outboundEnabled(any())).thenAnswer { inv ->
			inv.getArgument<com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository.StepRow>(0)
				.hisWriteback
		}
		BloodEventService(eventRepo, orderExec, mapper, flow)
	}

	private fun service() = TransfusionCheckService(
		checks, bags, transfusions, flow, events, scope, users, realtime, guard, mapper, txManager,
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
		whenever(checks.findById("CK1")).thenReturn(checkRow())
		whenever(bags.findById("B1")).thenReturn(bag())
		whenever(flow.stepByAction(any(), any(), eq("RECEIVE"))).thenReturn(step("RECEIVE"))
		whenever(flow.parseList(anyOrNull())).thenReturn(emptyList())
		whenever(eventRepo.findBySubjectKey(any())).thenReturn(null)
		whenever(eventRepo.insert(any(), any())).thenReturn("E1")
	}

	@ParameterizedTest
	@ValueSource(strings = [HisOutboundStatus.FAILED, HisOutboundStatus.UNSUPPORTED, HisOutboundStatus.PENDING])
	fun `issue receive non-ack leaves event and pointer untouched`(status: String) {
		stubPushStatus(status)

		val ex = assertThrows(BizException::class.java) {
			service().complete("CK1", operator, BloodCheckCompleteRequest())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(eventRepo, never()).insert(any(), any())
		verify(checks, never()).upsertIssue(any(), any())
		verify(checks, never()).markDone(any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), anyOrNull())
		verify(bags, never()).markReceived(any(), any(), anyOrNull(), any())
		verify(transfusions, never()).markReceived(any(), any())
	}

	@ParameterizedTest
	@ValueSource(strings = [HisOutboundStatus.SUCCESS, HisOutboundStatus.DUPLICATE])
	fun `issue receive acknowledged result completes check and advances pointer`(status: String) {
		stubPushStatus(status)
		whenever(eventRepo.findById("E1")).thenReturn(event(BloodEventStatuses.SUCCESS))
		whenever(checks.markDone(any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), anyOrNull())).thenReturn(1)
		whenever(bags.markReceived(any(), any(), anyOrNull(), any())).thenReturn(1)

		service().complete("CK1", operator, BloodCheckCompleteRequest())

		val cap = argumentCaptor<BloodEventJdbcRepository.Insert>()
		verify(eventRepo).insert(cap.capture(), any())
		assertEquals(BloodEventStatuses.SUCCESS, cap.firstValue.outboundStatus)
		assertEquals("BE-BAG:B1:RECEIVE", cap.firstValue.requestId)
		verify(checks).markDone(eq("CK1"), any(), eq("N001"), eq("护士甲"), anyOrNull(), anyOrNull(), any(), eq("PASS"), anyOrNull())
		verify(bags).markReceived(eq("B1"), any(), anyOrNull(), any())
	}

	@Test
	fun `start dual-check with verifier proof passes scan verification`() {
		whenever(flow.phaseStep("BLOOD", 1, "START")).thenReturn(startStep())
		whenever(flow.parseList(anyOrNull())).thenReturn(startScanItems())
		whenever(scope.findPatientValues("C1")).thenReturn(mapOf("bedNo" to "01", "cureNo" to "C1"))
		whenever(users.findByEmpNo("N002")).thenReturn(verifierRow())
		whenever(users.empIntersectsWardCode("N002", "W1")).thenReturn(true)

		// 缺陷存在时此处抛 BizException（血袋未校验无法执行）→ 测试失败(RED)；修复后返回复核人姓名(GREEN)。
		val name = service().verifyStartProofs(bag(), operator, startProofs(withVerifier = true))
		assertEquals("护士乙", name)
	}

	@Test
	fun `start dual-check without verifier proof still rejected`() {
		whenever(flow.phaseStep("BLOOD", 1, "START")).thenReturn(startStep())
		whenever(flow.parseList(anyOrNull())).thenReturn(startScanItems())
		whenever(scope.findPatientValues("C1")).thenReturn(mapOf("bedNo" to "01", "cureNo" to "C1"))

		val ex = assertThrows(BizException::class.java) {
			service().verifyStartProofs(bag(), operator, startProofs(withVerifier = false))
		}
		assertEquals(true, ex.message?.contains("复核人"))
	}

	private fun startStep() = step("START").copy(
		scanJson = """[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"},{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"},{"op":"scan","label":"血袋","expect":"plan.barcode","scope":"task"}]""",
	)

	private fun startScanItems(): List<Map<String, Any?>> = listOf(
		mapOf("op" to "scan", "label" to "床号", "expect" to "pat.bedNo", "scope" to "patient"),
		mapOf("op" to "scan", "label" to "腕带", "expect" to "pat.cureNo", "scope" to "patient"),
		mapOf("op" to "scan", "label" to "血袋", "expect" to "plan.barcode", "scope" to "task"),
	)

	private fun startProofs(withVerifier: Boolean): List<BedsideProof> = buildList {
		add(BedsideProof(expect = "pat.bedNo", value = "01"))
		add(BedsideProof(expect = "pat.cureNo", value = "C1"))
		add(BedsideProof(expect = "plan.barcode", value = "BAG001"))
		if (withVerifier) add(BedsideProof(expect = "staff.empNo", value = "N002"))
	}

	private fun verifierRow() = UserJdbcRepository.UserRow(
		id = 2,
		empNo = "N002",
		name = "护士乙",
		status = 1,
		reserved = 0,
		accountRealm = "CLINICAL",
		defaultDeptId = null,
		defaultDeptName = null,
		lastLoginTime = null,
		createTime = null,
		createName = null,
		updateTime = null,
		updateName = null,
	)

	private fun checkRow() = BloodCheckJdbcRepository.CheckRow(
		id = "CK1",
		transfusionId = "T1",
		bagId = "B1",
		checkType = BloodCheckTypes.ISSUE,
		status = BloodCheckStatuses.PENDING,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "发血核对",
		barcode = "BAG001",
		issueNo = "I001",
		checkBy = null,
		checkName = null,
		otherBy = null,
		otherName = null,
		checkTime = null,
		result = null,
		remark = null,
		proofJson = null,
		planTime = null,
		dueTime = null,
		endedAt = null,
	)

	private fun stubPushStatus(status: String) {
		whenever(orderExec.pushBloodEvent(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull()))
			.thenAnswer { inv ->
				HisOutboundPushResult(
					status = status,
					requestId = BloodEventCodes.bagSubjectKey(inv.getArgument(1), inv.getArgument(9)),
				)
			}
	}

	private fun event(status: String) = BloodEventJdbcRepository.EventRow(
		id = "E1",
		transfusionId = "T1",
		bagId = "B1",
		subjectKey = "BE-BAG:B1:RECEIVE",
		category = BloodFlowConfigService.CATEGORY,
		action = "RECEIVE",
		actionName = "核收",
		eventAt = Instant.parse("2026-01-01T00:00:00Z"),
		operEmpNo = "N001",
		operName = "护士甲",
		otherEmpNo = null,
		otherName = null,
		payloadJson = null,
		outboundStatus = status,
		requestId = "BE-BAG:B1:RECEIVE",
		hisAck = null,
	)

	private fun step(code: String) = BloodFlowStepJdbcRepository.StepRow(
		id = "S-$code",
		category = BloodFlowConfigService.CATEGORY,
		flowVersion = 1,
		action = code,
		actionName = code,
		stepType = "EXEC",
		isEntry = false,
		sortNo = 10,
		required = true,
		enabled = true,
		hisWriteback = true,
		scanJson = "[]",
		uiOptions = null,
	)

	private fun bag() = BloodBagJdbcRepository.BagRow(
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
		transfusionStatus = "ISSUED",
		productSummary = "悬浮红细胞 2U",
		totalVolume = "400ml",
		transfusionStartedAt = null,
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
		status = BloodBagStatuses.PENDING,
		currentAction = "RECEIVE",
		planTime = null,
		issueTime = null,
		receivedAt = null,
		startedAt = null,
		endedAt = null,
		returnedAt = null,
		extJson = null,
	)
}