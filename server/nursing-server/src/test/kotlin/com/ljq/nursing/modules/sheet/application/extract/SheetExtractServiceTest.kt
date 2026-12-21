package com.ljq.nursing.modules.sheet.application.extract
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.orderexec.application.SkinTestOutcome
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SheetExtractServiceTest {

	@Mock
	lateinit var sysConfig: SysConfigService

	private val mapper = ObjectMapper()
	private lateinit var eval: JsonataEval
	private lateinit var service: SheetExtractService

	@BeforeEach
	fun setUp() {
		eval = JsonataEval(mapper)
		service = SheetExtractService(sysConfig, eval)
	}

	private fun ctx(): Map<String, Any?> = SheetExtractContext.fromFillCells(
		sheetCode = "SKIN_TEST",
		recordId = "R1",
		cureNo = "C1",
		score = null,
		details = mapOf(
			"RESULT" to SheetFillCell(value = "阴性", text = "阴性", mappingCode = null),
			"HIS_ORDER_ID" to SheetFillCell(value = "O1", mappingCode = null),
			"EXEC_PLAN_ID" to SheetFillCell(value = "E1", mappingCode = null),
		),
	)

	@Test
	fun `default skin step jsonata extracts result and refs`() {
		val ex = service.extractByExpression(SheetExtractDefaults.SKIN_TEST, ctx(), "皮试结果")
		assertEquals("阴性", ex?.get("result"))
		assertEquals("O1", ex?.get("hisOrderId"))
		assertEquals("E1", ex?.get("execPlanId"))
	}

	@Test
	fun `missing step expression returns null`() {
		assertNull(service.extractByExpression("", ctx(), "皮试结果"))
	}

	@Test
	fun `invalid step expression fails loudly`() {
		val ex = assertThrows(BizException::class.java) {
			service.extractByExpression("{ not valid", ctx(), "皮试结果")
		}
		assertTrue(ex.message!!.contains("求值失败"))
	}

	@Test
	fun `skin parse uses extract then contract`() {
		val ex = mapOf(
			"result" to "POS",
			"hisOrderId" to "O9",
			"execPlanId" to "E9",
			"testTime" to "2026-10-17 08:00",
		)
		val p = SkinTestOutcome.parse(ex, emptyMap())
		assertEquals("POS", p.resultCode)
		assertEquals("O9", p.hisOrderId)
		assertEquals("E9", p.execPlanId)
		assertEquals("2026-10-17 08:00", p.testTime)
	}

	@Test
	fun `skin parse extract without result fails contract`() {
		val ex = mapOf("hisOrderId" to "O9", "execPlanId" to "E9")
		assertThrows(Exception::class.java) {
			SkinTestOutcome.parse(ex, emptyMap())
		}
	}

	// ---- 不良事件：按类型脚本，无全局回落 ----

	private fun adverseCtx(): Map<String, Any?> = SheetExtractContext.fromFillCells(
		sheetCode = "AE_FALL",
		recordId = "R2",
		cureNo = "C1",
		score = null,
		details = mapOf(
			"OCCUR_TIME" to SheetFillCell(value = "2026-10-10 08:00", text = "2026-10-10 08:00", mappingCode = null),
			"SEVERITY" to SheetFillCell(value = "III", text = "III级", mappingCode = null),
			"TITLE" to SheetFillCell(value = "跌倒发生报告", mappingCode = null),
			"DESC" to SheetFillCell(value = "患者如厕时跌倒", mappingCode = null),
			"ACTION" to SheetFillCell(value = "立即评估", mappingCode = null),
			"INJURY" to SheetFillCell(value = "1", text = "轻度", mappingCode = null),
		),
	)

	@Test
	fun `adverse per-type script folds specific field into description`() {
		val ex = service.extractAdverse(
			eventType = "FALL",
			script = SheetExtractDefaults.ADVERSE_BY_TYPE["FALL"],
			context = adverseCtx(),
		)
		assertEquals("2026-10-10 08:00", ex["occurredAt"])
		assertEquals("III", ex["severity"])
		assertEquals("患者如厕时跌倒；伤害程度：轻度", ex["description"])
	}

	@Test
	fun `adverse missing script fails loudly`() {
		val ex = assertThrows(BizException::class.java) {
			service.extractAdverse(eventType = "FALL", script = "  ", context = adverseCtx())
		}
		assertEquals(true, ex.message!!.contains("未配置不良事件类型 FALL"))
	}

	@Test
	fun `adverse broken script fails loudly`() {
		val ex = assertThrows(BizException::class.java) {
			service.extractAdverse(eventType = "FALL", script = "{ not valid", context = adverseCtx())
		}
		assertEquals(true, ex.message!!.contains("求值失败"))
	}

	@Test
	fun `adverse blank output fails loudly`() {
		val ex = assertThrows(BizException::class.java) {
			service.extractAdverse(
				eventType = "FALL",
				script = "{ \"occurredAt\": Item.NOT_EXIST.Value }",
				context = adverseCtx(),
			)
		}
		assertEquals(true, ex.message!!.contains("输出为空"))
	}
}
