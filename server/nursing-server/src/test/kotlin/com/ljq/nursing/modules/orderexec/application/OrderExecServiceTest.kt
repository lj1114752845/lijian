package com.ljq.nursing.modules.orderexec.application

import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.integration.BloodEventReportData
import com.ljq.his.api.integration.ExecutionReportData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderReviewSubmitData
import com.ljq.his.api.integration.SkinActions
import com.ljq.his.api.integration.SkinTestResultData
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.bedside.application.BedsideOrderKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.his.application.outbound.HisOutboundGateway
import com.ljq.nursing.modules.his.domain.HisOutboundPushResult
import com.ljq.nursing.modules.his.domain.HisOutboundStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.orderexec.domain.OrderReviewStatuses
import com.ljq.nursing.modules.orderexec.api.dto.ReviewOrderRequest
import com.ljq.nursing.modules.orderexec.infra.HisOrderJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.anyString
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.SimpleTransactionStatus
import java.sql.ResultSet
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderExecServiceTest {

	@Mock lateinit var orders: HisOrderJdbcRepository
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var jdbc: JdbcTemplate
	@Mock lateinit var outbound: HisOutboundGateway
	@Mock lateinit var transactionManager: PlatformTransactionManager

	lateinit var service: OrderExecService

	@BeforeEach
	fun setUp() {
		whenever(transactionManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		val mapper = jacksonObjectMapper()
		val visitSupport = OrderExecVisitSupport(CoreVisitJdbcRepository(jdbc), mapper)
		service = OrderExecService(
			orders,
			WardDataScope(beds),
			outbound,
			mapper,
			visitSupport,
			com.ljq.nursing.modules.orderexec.application.outbound.SkinTestOutbound(orders, outbound, visitSupport),
			com.ljq.nursing.modules.orderexec.application.outbound.BloodEventOutbound(outbound, visitSupport),
			transactionManager,
		)
	}

	@Test
	fun `listOrders hides diet and nurse-level attribute orders`() {
		val t = Instant.parse("2026-03-21T08:00:00Z")
		whenever(orders.findByCureNo("C1")).thenReturn(
			listOf(
				orderRow("O-DIET", "DIET", "低盐饮食", t),
				orderRow("O-DRUG", "DRUG", "氯化钠", t),
			),
		)
		stubVisitQuery()

		val list = service.listOrders(admin(), "C1")
		assertEquals(1, list.size)
		assertEquals("O-DRUG", list[0].hisOrderId)
		assertEquals(OrderReviewStatuses.PENDING, list[0].reviewStatus)
	}

	@Test
	fun `listOrders newest first and exposes longTempFlag`() {
		val older = Instant.parse("2026-03-21T08:00:00Z")
		val newer = Instant.parse("2026-03-22T08:00:00Z")
		whenever(orders.findByCureNo("C1")).thenReturn(
			listOf(
				orderRow("O-OLD", "DRUG", "旧药", older).copy(orderTime = older, longTempFlag = "LONG"),
				orderRow("O-NEW", "DRUG", "新药", newer).copy(orderTime = newer, longTempFlag = "TEMP"),
			),
		)
		stubVisitQuery()
		val list = service.listOrders(admin(), "C1")
		assertEquals(listOf("O-NEW", "O-OLD"), list.map { it.hisOrderId })
		assertEquals("TEMP", list[0].longTempFlag)
		assertEquals("LONG", list[1].longTempFlag)
	}

	@Test
	fun `listOrders surfaces content change after review`() {
		val t = Instant.parse("2026-03-21T08:00:00Z")
		whenever(orders.findByCureNo("C1")).thenReturn(
			listOf(
				orderRow("O-DRUG", "DRUG", "0.9%氯化钠注射液", t).copy(
					reviewChanged = true,
					reviewPriorItem = "青霉素皮试",
				),
			),
		)
		stubVisitQuery()
		val list = service.listOrders(admin(), "C1")
		assertTrue(list[0].reviewChanged)
		assertEquals("青霉素皮试", list[0].reviewPriorItem)
	}

	@Test
	fun `reviewOrder approves and pushes ORDER_REVIEW`() {
		val row = orderRow("O1", "DRUG", "氯化钠", Instant.now()).copy(
			patientId = "P1",
		)
		whenever(orders.findById("O1")).thenReturn(row)
		whenever(orders.markReviewed(eq("O1"), eq(OrderReviewStatuses.APPROVED), eq(null), any(), any())).thenReturn(1)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "r"),
		)
		stubVisitQuery()

		val r = service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "APPROVED"))
		assertEquals(OrderReviewStatuses.APPROVED, r.reviewStatus)
		assertEquals(HisOutboundStatus.SUCCESS, r.outboundStatus)

		val cap = argumentCaptor<IntegrationMessage<OrderReviewSubmitData>>()
		verify(outbound).push(cap.capture())
		assertEquals(IntegrationCategories.ORDER, cap.firstValue.category)
		assertEquals(OrderActions.REVIEW_SUBMITTED, cap.firstValue.action)
		assertEquals("O1", cap.firstValue.data.orderId)
		assertEquals("OR-O1-APPROVED-g1", cap.firstValue.messageId)
		verify(orders).markReviewed(eq("O1"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O1-APPROVED-g1"), any())
	}

	@Test
	fun `listOrders keeps combo members together by comboSeq`() {
		val t = Instant.parse("2026-03-21T08:00:00Z")
		whenever(orders.findByCureNo("C1")).thenReturn(
			listOf(
				orderRow("O-SOLO", "DRUG", "口服药", t.plusSeconds(3600)).copy(orderTime = t.plusSeconds(3600)),
				orderRow("O-B", "DRUG", "头孢", t).copy(comboId = "CB1", comboSeq = 2, recipeId = "RX1", orderTime = t),
				orderRow("O-A", "DRUG", "氯化钠", t).copy(comboId = "CB1", comboSeq = 1, recipeId = "RX1", orderTime = t),
			),
		)
		stubVisitQuery()
		val list = service.listOrders(admin(), "C1")
		assertEquals(listOf("O-SOLO", "O-A", "O-B"), list.map { it.hisOrderId })
		assertEquals("CB1", list[1].comboId)
		assertEquals("RX1", list[1].recipeId)
		assertEquals(1, list[1].comboSeq)
	}

	@Test
	fun `reviewOrder approves whole combo after every HIS ACK`() {
		val a = orderRow("O-A", "DRUG", "氯化钠", Instant.now()).copy(comboId = "CB1", comboSeq = 1)
		val b = orderRow("O-B", "DRUG", "头孢", Instant.now()).copy(comboId = "CB1", comboSeq = 2)
		val c = orderRow("O-C", "DRUG", "氯化钾", Instant.now()).copy(comboId = "CB1", comboSeq = 3)
		whenever(orders.findById("O-A")).thenReturn(a)
		whenever(orders.findByCureNoAndComboId("C1", "CB1")).thenReturn(listOf(a, b, c))
		whenever(orders.markReviewed(any(), eq(OrderReviewStatuses.APPROVED), eq(null), any(), any())).thenReturn(1)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "r"),
		)
		stubVisitQuery()
		val r = service.reviewOrder(admin(), "O-A", ReviewOrderRequest(result = "APPROVED"))
		assertEquals("CB1", r.comboId)
		assertEquals(listOf("O-A", "O-B", "O-C"), r.hisOrderIds)
		verify(outbound, org.mockito.kotlin.times(3)).push(any())
		verify(orders).markReviewed(eq("O-A"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-A-APPROVED-g1"), any())
		verify(orders).markReviewed(eq("O-B"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-B-APPROVED-g1"), any())
		verify(orders).markReviewed(eq("O-C"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-C-APPROVED-g1"), any())
	}

	@Test
	fun `reviewOrder combo second HIS fail does not mark any line`() {
		val a = orderRow("O-A", "DRUG", "氯化钠", Instant.now()).copy(comboId = "CB1", comboSeq = 1)
		val b = orderRow("O-B", "DRUG", "头孢", Instant.now()).copy(comboId = "CB1", comboSeq = 2)
		val c = orderRow("O-C", "DRUG", "氯化钾", Instant.now()).copy(comboId = "CB1", comboSeq = 3)
		whenever(orders.findById("O-A")).thenReturn(a)
		whenever(orders.findByCureNoAndComboId("C1", "CB1")).thenReturn(listOf(a, b, c))
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "r"),
			HisOutboundPushResult(
				status = HisOutboundStatus.FAILED,
				requestId = "OR-O-B-APPROVED",
				errorMsg = "HTTP 500",
			),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O-A", ReviewOrderRequest(result = "APPROVED"))
		}
		assertTrue(ex.message!!.contains("组内第 2 条") && ex.message!!.contains("审核未生效"))
		verify(outbound, org.mockito.kotlin.times(2)).push(any())
		verify(orders, never()).markReviewed(any(), any(), anyOrNull(), any(), any())
	}

	@Test
	fun `reviewOrder rejects combo with stopped line`() {
		val a = orderRow("O-A", "DRUG", "氯化钠", Instant.now()).copy(comboId = "CB1", comboSeq = 1)
		val b = orderRow("O-B", "DRUG", "头孢", Instant.now()).copy(comboId = "CB1", comboSeq = 2, orderStatus = "STOPPED")
		whenever(orders.findById("O-A")).thenReturn(a)
		whenever(orders.findByCureNoAndComboId("C1", "CB1")).thenReturn(listOf(a, b))
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O-A", ReviewOrderRequest(result = "APPROVED"))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("停止或作废"))
		verify(outbound, never()).push(any())
		verify(orders, never()).markReviewed(any(), any(), anyOrNull(), any(), any())
	}

	@Test
	fun `reviewOrder rejects mixed combo review status`() {
		val a = orderRow("O-A", "DRUG", "氯化钠", Instant.now()).copy(comboId = "CB1")
		val b = orderRow("O-B", "DRUG", "头孢", Instant.now()).copy(comboId = "CB1", reviewStatus = OrderReviewStatuses.APPROVED)
		whenever(orders.findById("O-A")).thenReturn(a)
		whenever(orders.findByCureNoAndComboId("C1", "CB1")).thenReturn(listOf(a, b))
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O-A", ReviewOrderRequest(result = "APPROVED"))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("整组"))
		verify(outbound, never()).push(any())
	}

	@Test
	fun `reviewOrder does not keep review when HIS outbound fails`() {
		whenever(orders.findById("O1")).thenReturn(orderRow("O1", "DRUG", "氯化钠", Instant.now()))
		whenever(orders.markReviewed(eq("O1"), eq(OrderReviewStatuses.APPROVED), eq(null), any(), any())).thenReturn(1)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(
				status = HisOutboundStatus.FAILED,
				requestId = "OR-O1-APPROVED",
				errorMsg = "HTTP 404",
			),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "APPROVED"))
		}
		assertTrue(ex.message!!.contains("审核未生效") || ex.message!!.contains("审核提交失败"))
		verify(orders, never()).markReviewed(any(), any(), anyOrNull(), any(), any())
	}

	@Test
	fun `reviewOrder reject requires remark`() {
		whenever(orders.findById("O1")).thenReturn(orderRow("O1", "DRUG", "药", Instant.now()))
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "REJECTED"))
		}
		assertTrue(ex.message!!.contains("原因"))
		verify(outbound, never()).push(any())
	}

	@Test
	fun `reviewOrder rejects already reviewed`() {
		whenever(orders.findById("O1")).thenReturn(
			orderRow("O1", "DRUG", "药", Instant.now()).copy(reviewStatus = OrderReviewStatuses.APPROVED),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "APPROVED"))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("医嘱审核状态已变化，当前为：已通过", ex.message)
		verify(outbound, never()).push(any())
	}

	@Test
	fun `reviewOrder rejects cancelled his status`() {
		whenever(orders.findById("O1")).thenReturn(
			orderRow("O1", "DRUG", "药", Instant.now()).copy(orderStatus = "CANCELLED"),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "APPROVED"))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("医嘱状态已变化，当前为：作废", ex.message)
		verify(outbound, never()).push(any())
	}

	@Test
	fun `reviewOrder lost race after HIS ACK does not keep review`() {
		val pending = orderRow("O1", "DRUG", "药", Instant.now())
		whenever(orders.findById("O1")).thenReturn(
			pending,
			pending.copy(reviewStatus = OrderReviewStatuses.APPROVED),
		)
		whenever(orders.markReviewed(eq("O1"), eq(OrderReviewStatuses.APPROVED), eq(null), any(), any())).thenReturn(0)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "r"),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.reviewOrder(admin(), "O1", ReviewOrderRequest(result = "APPROVED"))
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("医嘱审核状态已变化，当前为：已通过", ex.message)
		verify(outbound).push(any())
	}

	@Test
	fun `reviewOrder combo resubmits original actions when second line is already ACK`() {
		val a = orderRow("O-A", "DRUG", "氯化钠", Instant.now()).copy(comboId = "CB1", comboSeq = 1)
		val b = orderRow("O-B", "DRUG", "头孢", Instant.now()).copy(comboId = "CB1", comboSeq = 2)
		val c = orderRow("O-C", "DRUG", "氯化钾", Instant.now()).copy(comboId = "CB1", comboSeq = 3)
		whenever(orders.findById("O-A")).thenReturn(a)
		whenever(orders.findByCureNoAndComboId("C1", "CB1")).thenReturn(listOf(a, b, c))
		whenever(orders.markReviewed(any(), eq(OrderReviewStatuses.APPROVED), eq(null), any(), any())).thenReturn(1)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(
				status = HisOutboundStatus.SUCCESS,
				requestId = "OR-O-A-APPROVED",
			),
			HisOutboundPushResult(
				status = HisOutboundStatus.DUPLICATE,
				requestId = "OR-O-B-APPROVED",
			),
			HisOutboundPushResult(
				status = HisOutboundStatus.SUCCESS,
				requestId = "OR-O-C-APPROVED",
			),
		)
		stubVisitQuery()
		val r = service.reviewOrder(admin(), "O-A", ReviewOrderRequest(result = "APPROVED"))
		assertEquals("CB1", r.comboId)
		assertEquals(listOf("O-A", "O-B", "O-C"), r.hisOrderIds)
		assertEquals(OrderReviewStatuses.APPROVED, r.reviewStatus)
		val cap = argumentCaptor<IntegrationMessage<OrderReviewSubmitData>>()
		verify(outbound, org.mockito.kotlin.times(3)).push(cap.capture())
		assertEquals(
			listOf("OR-O-A-APPROVED-g1", "OR-O-B-APPROVED-g1", "OR-O-C-APPROVED-g1"),
			cap.allValues.map { it.messageId },
		)
		assertTrue(cap.allValues.all { it.category == IntegrationCategories.ORDER })
		assertTrue(cap.allValues.all { it.action == OrderActions.REVIEW_SUBMITTED })
		verify(orders).markReviewed(eq("O-A"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-A-APPROVED-g1"), any())
		verify(orders).markReviewed(eq("O-B"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-B-APPROVED-g1"), any())
		verify(orders).markReviewed(eq("O-C"), eq(OrderReviewStatuses.APPROVED), eq(null), eq("OR-O-C-APPROVED-g1"), any())
	}

	@Test
	fun `pushBedsideStep specimen EXEC sends standard execution message`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:EXEC"),
		)
		stubVisitQuery()
		service.pushBedsideStep(
			bedsideHisExec("EP1").copy(category = BedsideWorkKinds.SPECIMEN),
			action = "EXEC",
			actionName = "标本采集",
			execTimes = 1,
			actor = AuditActor.of(admin()),
		)
		val cap = argumentCaptor<IntegrationMessage<ExecutionReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(BedsideWorkKinds.SPECIMEN, cap.firstValue.category)
		assertEquals("EXEC", cap.firstValue.action)
		assertEquals("BE-WORK:BW1:EXEC", cap.firstValue.messageId)
		assertEquals("EP1", cap.firstValue.data.execPlanId)
		assertEquals(1, cap.firstValue.data.execTimes)
	}

	@Test
	fun `pushBedsideStep oral medication EXEC sends standard execution message`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:EXEC"),
		)
		stubVisitQuery()
		service.pushBedsideStep(
			bedsideHisExec("EP1").copy(category = BedsideWorkKinds.MED_ORAL),
			action = "EXEC",
			actionName = "口服执行",
			execTimes = 1,
			actor = AuditActor.of(admin()),
		)
		val cap = argumentCaptor<IntegrationMessage<ExecutionReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(BedsideWorkKinds.MED_ORAL, cap.firstValue.category)
		assertEquals("EXEC", cap.firstValue.action)
		assertEquals("BE-WORK:BW1:EXEC", cap.firstValue.messageId)
		assertEquals("口服执行", cap.firstValue.data.actionName)
		assertEquals(1, cap.firstValue.data.execTimes)
	}

	@Test
	fun `pushBedsideStep forwards extracted record fields in standard message details`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:RECORD"),
		)
		stubVisitQuery()
		val extracted = mapOf<String, Any?>("temperature" to "37.2", "remark" to null)
		service.pushBedsideStep(
			bedsideHisExec("EP1"),
			action = "RECORD",
			actionName = "护理记录",
			execTimes = 1,
			actor = AuditActor.of(admin()),
			details = extracted,
		)
		val cap = argumentCaptor<IntegrationMessage<ExecutionReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(extracted, cap.firstValue.data.details)
	}

	@Test
	fun `pushBedsideStep infusion START sends execTimes 1`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:START"),
		)
		stubVisitQuery()
		service.pushBedsideStep(
			bedsideHisExec("EP1"),
			action = "START",
			actionName = "输液开始",
			execTimes = 1,
			actor = AuditActor.of(admin()),
		)
		val cap = argumentCaptor<IntegrationMessage<ExecutionReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(BedsideWorkKinds.INFUSION, cap.firstValue.category)
		assertEquals("START", cap.firstValue.action)
		assertEquals("BE-WORK:BW1:START", cap.firstValue.messageId)
		assertEquals(1, cap.firstValue.data.execTimes)
	}

	@Test
	fun `pushBedsideStep infusion END sends execTimes 2`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:END"),
		)
		stubVisitQuery()
		service.pushBedsideStep(
			bedsideHisExec("EP1"),
			action = "END",
			actionName = "输液结束",
			execTimes = 2,
			actor = AuditActor.of(admin()),
		)
		val cap = argumentCaptor<IntegrationMessage<ExecutionReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(BedsideWorkKinds.INFUSION, cap.firstValue.category)
		assertEquals("END", cap.firstValue.action)
		assertEquals("BE-WORK:BW1:END", cap.firstValue.messageId)
		assertEquals(2, cap.firstValue.data.execTimes)
	}

	@Test
	fun `pushBedsideStep combo member missing execPlanId counted as failure`() {
		// 02-H2：缺 execPlanId 的成员不得静默跳过；有号成员照常回写，缺号计入失败聚合抛出
		stubVisitQuery()
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "BE-WORK:BW1:START:EP2"),
		)
		val work = bedsideHisExec("COMBO:CB1:2026-03-21").copy(
			payload = """{"comboMembers":[{"hisOrderId":"O1","itemName":"氯化钠"},{"execPlanId":"EP2","hisOrderId":"O2","itemName":"头孢"}]}""",
		)

		val ex = assertThrows(BizException::class.java) {
			service.pushBedsideStep(work, "START", "输液开始", 1, AuditActor.of(admin()))
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertTrue(ex.message!!.contains("execPlanId"), ex.message)
		assertTrue(ex.message!!.contains("氯化钠"), ex.message)
		verify(outbound, org.mockito.kotlin.times(1)).push(any())
	}

	@Test
	fun `pushBedsideStep combo all members missing execPlanId never silent success`() {
		// 02-H2：全部成员缺号时一次出站都不发生，绝不能返回成功
		stubVisitQuery()
		val work = bedsideHisExec("COMBO:CB1:2026-03-21").copy(
			payload = """{"comboMembers":[{"hisOrderId":"O1","itemName":"氯化钠"}]}""",
		)

		val ex = assertThrows(BizException::class.java) {
			service.pushBedsideStep(work, "START", "输液开始", 1, AuditActor.of(admin()))
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(outbound, never()).push(any())
	}

	@Test
	fun `bedside skin result sends extracted contract without local mirror`() {
		val work = bedsideHisExec("EP1").copy(
			category = BedsideWorkKinds.SKIN,
			payload = """{"hisOrderId":"O1","execPlanId":"EP1"}""",
		)
		val extracted = mapOf(
			"result" to "NEG",
			"resultText" to "阴性",
			"hisOrderId" to "O1",
			"execPlanId" to "EP1",
		)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(status = HisOutboundStatus.SUCCESS, requestId = "ST-EP1-O1-RESULT"),
		)
		stubVisitQuery()

		val outcome = service.pushSkinTestResultForBedside(
			work, AuditActor.of(admin()), extracted, "R1", SkinActions.RESULT,
		)

		val cap = argumentCaptor<IntegrationMessage<SkinTestResultData>>()
		verify(outbound).push(cap.capture())
		assertEquals(IntegrationCategories.SKIN, cap.firstValue.category)
		assertEquals(SkinActions.RESULT, cap.firstValue.action)
		assertEquals("ST-EP1-O1-RESULT", cap.firstValue.messageId)
		assertEquals("NEG", cap.firstValue.data.result)
		assertEquals("O1", cap.firstValue.data.orderId)
		assertEquals("R1", cap.firstValue.data.recordId)
		assertEquals("O1", outcome.outcome.hisOrderId)
		assertEquals("NEG", outcome.outcome.resultCode)
		verify(orders, never()).markSkinTestResult(any(), any(), any())
	}

	@Test
	fun `applySkinTestMirror writes order result`() {
		whenever(orders.markSkinTestResult(eq("O1"), eq("NEG"), any())).thenReturn(1)
		service.applySkinTestMirror(
			SkinTestOutcome.Parsed(
				resultCode = "NEG",
				resultName = "阴性",
				hisOrderId = "O1",
				execPlanId = "EP1",
				testTime = null,
				readTime = null,
				site = null,
				siteName = null,
				observeMin = null,
				reaction = null,
				remark = null,
				method = null,
				drugName = null,
			),
			AuditActor.of(admin()),
		)
		verify(orders).markSkinTestResult(eq("O1"), eq("NEG"), any())
	}

	@Test
	fun `bedside skin result HIS fail does not mirror`() {
		val work = bedsideHisExec("EP1").copy(
			category = BedsideWorkKinds.SKIN,
			payload = """{"hisOrderId":"O1","execPlanId":"EP1"}""",
		)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(
				status = HisOutboundStatus.FAILED,
				requestId = "ST-EP1-O1-RESULT",
				errorMsg = "HTTP 500",
			),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.pushSkinTestResultForBedside(
				work,
				AuditActor.of(admin()),
				mapOf("result" to "POS", "hisOrderId" to "O1", "execPlanId" to "EP1"),
				"R1",
				SkinActions.RESULT,
			)
		}
		assertTrue(ex.message!!.contains("皮试结果提交失败") || ex.message!!.contains("提交失败"))
		verify(orders, never()).markSkinTestResult(any(), any(), any())
	}

	@Test
	fun `bedside skin result non ACK is not success`() {
		val work = bedsideHisExec("EP1").copy(
			category = BedsideWorkKinds.SKIN,
			payload = """{"hisOrderId":"O1","execPlanId":"EP1"}""",
		)
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(
				status = HisOutboundStatus.FAILED,
				requestId = "ST-EP1-O1-RESULT",
			),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.pushSkinTestResultForBedside(
				work,
				AuditActor.of(admin()),
				mapOf("result" to "NEG", "hisOrderId" to "O1", "execPlanId" to "EP1"),
				"R1",
				SkinActions.RESULT,
			)
		}
		assertTrue(ex.message!!.contains("皮试结果提交失败"))
	}

	@Test
	fun `pushBedsideStep non ACK is not success`() {
		whenever(outbound.push(any())).thenReturn(
			HisOutboundPushResult(
				status = HisOutboundStatus.FAILED,
				requestId = "BE-WORK:BW1:EXEC",
			),
		)
		stubVisitQuery()
		val ex = assertThrows(BizException::class.java) {
			service.pushBedsideStep(
				bedsideHisExec("EP1").copy(category = BedsideWorkKinds.CARE_OP),
				action = "EXEC",
				actionName = "护理治疗执行",
				execTimes = 1,
				actor = AuditActor.of(admin()),
			)
		}
		assertTrue(
			ex.message!!.contains("暂时无法完成") ||
				ex.message!!.contains("操作未完成") ||
				ex.message!!.contains("执行提交失败"),
		)
	}

	@Test
	fun `bedside skin result rejects missing extraction`() {
		val work = bedsideHisExec("EP1").copy(
			category = BedsideWorkKinds.SKIN,
			payload = """{"hisOrderId":"O1"}""",
		)
		val ex = assertThrows(BizException::class.java) {
			service.pushSkinTestResultForBedside(work, AuditActor.of(admin()), null, "R1", SkinActions.RESULT)
		}
		assertTrue(ex.message!!.contains("抽数 JSONata") || ex.message!!.contains("皮试结果"))
		verify(outbound, never()).push(any())
	}

	@Test
	fun `pushBloodEvent preserves custom ABORT action`() {
		stubVisitQuery()
		whenever(outbound.push(any())).thenReturn(HisOutboundPushResult(status = HisOutboundStatus.SUCCESS))

		service.pushBloodEvent(
			transfusionId = "T1",
			bagId = "B1",
			cureNo = "C1",
			patientId = "P1",
			bagNo = null,
			requestNo = null,
			donationCode = null,
			issueNo = null,
			outStoreNo = null,
			action = "ABORT",
			actionName = "中止输血",
			eventAt = Instant.parse("2026-03-21T08:00:00Z"),
			actor = AuditActor.of(admin()),
		)

		val cap = argumentCaptor<IntegrationMessage<BloodEventReportData>>()
		verify(outbound).push(cap.capture())
		assertEquals(IntegrationCategories.BLOOD, cap.firstValue.category)
		assertEquals("ABORT", cap.firstValue.action)
		assertEquals("BE-BAG:B1:ABORT", cap.firstValue.messageId)
		assertEquals("中止输血", cap.firstValue.data.actionName)
	}

	private fun orderRow(id: String, cls: String, name: String, t: Instant) =
		HisOrderJdbcRepository.OrderRow(
			hisOrderId = id,
			comboId = null,
			cureNo = "C1",
			orderClass = cls,
			orderStatus = "NEW",
			itemCode = "X",
			itemName = name,
			dose = null,
			doseUnit = null,
			freqCode = null,
			freqName = null,
			routeCode = null,
			routeName = null,
			startTime = t,
			skinTestRequired = false,
			skinTestResult = null,
		)

	private fun stubVisitQuery() {
		whenever(jdbc.query(anyString(), any<RowMapper<*>>(), any())).thenAnswer { inv ->
			val mapper = inv.getArgument<RowMapper<Any>>(1)
			val rs = org.mockito.Mockito.mock(ResultSet::class.java)
			whenever(rs.getString("patient_id")).thenReturn("P1")
			whenever(rs.getObject("id")).thenReturn(101L)
			whenever(rs.getString("ward_code")).thenReturn("W1")
			whenever(rs.getString("ward_name")).thenReturn("一病区")
			whenever(rs.getString("dept_code")).thenReturn("D1")
			whenever(rs.getString("dept_name")).thenReturn("内科")
			whenever(rs.getString("bed_no")).thenReturn("01")
			whenever(rs.getString("visit_sq_no")).thenReturn("VS1")
			whenever(rs.getString("visit_type_code")).thenReturn("03")
			whenever(rs.getString("visit_type_name")).thenReturn("住院")
			listOf(mapper.mapRow(rs, 0))
		}
	}

	private fun bedsideHisExec(ref: String) = com.ljq.nursing.modules.bedside.infra.BedsideWorkRow(
		id = "BW1",
		category = "INFUSION",
		flowVersion = 1,
		status = BedsideWorkStatuses.PENDING,
		currentAction = "START",
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "101",
		wardCode = "W1",
		title = "输液",
		barcode = "BC1",
		sourceType = NurseTaskSourceTypes.HIS_EXEC,
		sourceRefId = ref,
		payload = """{"hisOrderId":"O1"}""",
		planTime = Instant.now(),
		dueTime = null,
		startedAt = null,
		endedAt = null,
		createTime = null,
		createBy = null,
		createName = null,
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
