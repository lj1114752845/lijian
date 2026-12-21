package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class CareWhenEvaluatorTest {
	private val mapper = jacksonObjectMapper()
	private val builder = TriggerContextBuilder(mapper)
	private val eval = CareWhenEvaluator(mapper, JsonataEval(mapper), builder)

	private fun input(ctx: CareEventContext): JsonNode = builder.build(ctx)

	private fun sheetCtx(
		level: String? = "H",
		score: String? = "45",
		extra: Map<String, Map<String, Any?>> = emptyMap(),
	): CareEventContext {
		val details = LinkedHashMap<String, Map<String, Any?>>()
		if (level != null) {
			details["LEVEL"] = mapOf(
				"value" to level,
				"text" to level,
			)
		}
		details.putAll(extra)
		return CareEventContext(
			source = TriggerSource.Sheet(
				sheetCode = "RISK_FALL",
				sheetName = "跌倒风险评估",
				sheetCategory = "RISK",
				recordId = "R1",
				score = score?.let { java.math.BigDecimal(it) },
				recordTime = Instant.parse("2026-11-20T01:00:00Z"),
				submitTime = Instant.parse("2026-11-20T02:00:00Z"),
				signTime = Instant.parse("2026-11-20T02:00:00Z"),
				status = 2,
				signerId = "N1",
				signerName = "护士",
				details = details,
				qc = emptyMap(),
				at = Instant.parse("2026-11-20T02:00:00Z"),
			),
			patientId = "P1",
			visitId = "1",
			cureNo = "C1",
			operatorEmpNo = "N1",
			operatorName = "护士",
		)
	}

	@Test
	fun `LEVEL in M H matches high`() {
		val whenJson = """Item.LEVEL.Value in ["M", "H"]"""
		assertTrue(eval.matches(whenJson, input(sheetCtx("H"))))
		assertTrue(eval.matches(whenJson, input(sheetCtx("M"))))
		assertFalse(eval.matches(whenJson, input(sheetCtx("L"))))
	}

	@Test
	fun `LEVEL text alias 高危 matches high`() {
		val whenJson = """Item.LEVEL.Value in ["M", "H"]"""
		val c = sheetCtx(
			level = null,
			extra = mapOf(
				"LEVEL" to mapOf(
					"value" to null,
					"text" to "高危",
				),
			),
		)
		assertTrue(eval.matches(whenJson, input(c)))
		assertTrue(eval.matches(whenJson, input(sheetCtx("中危"))))
	}

	@Test
	fun `blank LEVEL does not match low branch`() {
		val whenJson = """${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in ["M", "H"])"""
		assertFalse(eval.matches(whenJson, input(sheetCtx(level = null))))
		assertFalse(eval.matches(whenJson, input(sheetCtx(""))))
	}

	@Test
	fun `low branch matches L`() {
		val whenJson = """${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in ["M", "H"])"""
		assertTrue(eval.matches(whenJson, input(sheetCtx("L"))))
		assertFalse(eval.matches(whenJson, input(sheetCtx("H"))))
	}

	@Test
	fun `rejectItemMap when branches contain ItemMap`() {
		val ex = assertThrows(IllegalArgumentException::class.java) {
			eval.validateBranchesConfig(
				"""[{"when":"ItemMap.risk_level.Value in [\"M\", \"H\"]","then":[{"type":"applyTpl","tpl":"FALL_CARE"}]}]""",
			)
		}
		assertTrue(ex.message?.contains("ItemMap") == true)
	}

	@Test
	fun `LEVEL item uses field code not mapping`() {
		val whenJson = """Item.LEVEL.Value in ["M", "H"]"""
		assertTrue(eval.matches(whenJson, input(sheetCtx("H"))))
		// 非 LEVEL 项码不参与该条件
		assertFalse(
			eval.matches(
				whenJson,
				input(sheetCtx(level = null, extra = mapOf("BAND" to mapOf("value" to "H", "text" to "高危")))),
			),
		)
	}

	@Test
	fun `sheet total score read via Data score`() {
		val whenJson = """${'$'}number(Data.score) >= 45"""
		assertTrue(eval.matches(whenJson, input(sheetCtx(score = "45"))))
		assertFalse(eval.matches(whenJson, input(sheetCtx(score = "44"))))
	}

	@Test
	fun `details text via quoted field path`() {
		// jsonata4java：数字开头项码用单引号字段名，勿用 Item["017"]（会当数组下标）
		val whenJson = """Item.'017'.Text = "高危""""
		val c = sheetCtx(
			level = null,
			extra = mapOf("017" to mapOf("value" to "1", "text" to "高危")),
		)
		assertTrue(eval.matches(whenJson, input(c)))
	}

	@Test
	fun `array when is invalid`() {
		assertThrows(IllegalArgumentException::class.java) {
			eval.parseWhen("""[{"field":"LEVEL","op":"in","value":["M","H"]}]""")
		}
		// 数组不是 boolean：运行期求值报错可见（由引擎记失败），不再静默当不命中
		assertThrows(IllegalArgumentException::class.java) {
			eval.matches("""[{"field":"LEVEL","op":"in","value":["M","H"]}]""", input(sheetCtx("H")))
		}
	}

	@Test
	fun `parseWhen rejects non boolean number expression`() {
		// 用常量表达式：空上下文里 Data.score 缺失会得 null（字段缺失放行），测不出「非布尔」
		val ex = assertThrows(IllegalArgumentException::class.java) {
			eval.parseWhen("1 + 1")
		}
		assertTrue(ex.message?.contains("boolean") == true)
	}

	@Test
	fun `parseWhen rejects non boolean string expression`() {
		assertThrows(IllegalArgumentException::class.java) {
			eval.parseWhen(""" "x" """)
		}
	}

	@Test
	fun `matches throws on evaluation error instead of silent false`() {
		// 未闭合括号：语法错误必须可见，不能吞成「不命中」
		assertThrows(Exception::class.java) {
			eval.matches("""${'$'}number(Data.score >= 45""", input(sheetCtx()))
		}
	}

	@Test
	fun `normalize plan object reads addTpl and riskTag`() {
		val actions = eval.normalizeThenActions(
			"""{"addTpl":"FALL_CARE","items":"*","riskTag":{"code":"FALL","name":"跌","action":"set"},"reason":"高危"}""",
			input(sheetCtx()),
		)
		assertEquals(listOf(CareFlowActionTypes.APPLY_TPL, CareFlowActionTypes.RISK_TAG), actions.map { it.type })
		assertEquals("FALL_CARE", actions[0].raw["tpl"])
		assertEquals("FALL", actions[1].raw["code"])
	}

	@Test
	fun `task when reads Data payload and source fields`() {
		val whenJson = """Data.sourceType = "HIS_EXEC" and Data.payload.skinTestRequired = true"""
		val row = NurseTaskJdbcRepository.TaskRow(
			id = "T1",
			careItemId = null,
			taskType = "PATROL",
			title = "任务",
			content = null,
			usageText = null,
			freq = null,
			status = 2,
			patientId = "P1",
			visitId = "1",
			cureNo = "C1",
			planTime = null,
			dueTime = null,
			executorEmpNo = "N1",
			executorName = "护士",
			sourceType = "HIS_EXEC",
			sourceRefId = "EP1",
			sourceEvent = null,
			sourceRecordId = null,
			sourceSubCode = null,
			sheetCode = null,
			payload = """{"skinTestRequired":true,"hisOrderId":"O1"}""",
			completeTime = Instant.now(),
			completeBy = "N1",
			completeName = "护士",
			createTime = null,
			createBy = null,
			createName = null,
			updateTime = null,
			updateBy = null,
			updateName = null,
		)
		val hit = CareEventContext(
			source = TriggerSource.Task(
				row = row,
				completeAt = Instant.now(),
				completeBy = "N1",
				completeName = "护士",
				overdue = false,
				proofs = listOf(mapOf("expect" to "P1", "value" to "P1")),
				evidenceKey = null,
				evidence = emptyMap(),
			),
			patientId = "P1",
			visitId = "1",
			cureNo = "C1",
			operatorEmpNo = "N1",
			operatorName = "护士",
		)
		val miss = hit.copy(source = (hit.source as TriggerSource.Task).copy(row = row.copy(payload = """{"skinTestRequired":false}""")))
		assertTrue(eval.matches(whenJson, input(hit)))
		assertFalse(eval.matches(whenJson, input(miss)))
	}

	@Test
	fun `Patient and Visit snapshot fields match`() {
		val whenJson = """Patient.name = "张三" and Visit.bedNo = "03" and Visit.nurseLevel = "I""""
		val hit = sheetCtx().copy(
			patient = mapOf("patientId" to "P1", "name" to "张三"),
			visit = mapOf("cureNo" to "C1", "bedNo" to "03", "nurseLevel" to "I"),
		)
		val miss = hit.copy(visit = mapOf("cureNo" to "C1", "bedNo" to "04", "nurseLevel" to "I"))
		assertTrue(eval.matches(whenJson, input(hit)))
		assertFalse(eval.matches(whenJson, input(miss)))
	}

	@Test
	fun `HIS outbound body and response are both under Data`() {
		val whenJson = """action = "START" and Data.outcome.statusCode = "10" """
		val outCtx = CareEventContext(
			source = TriggerSource.HisOutbound(
				action = "START",
				requestId = "R1",
				category = "BLOOD",
				body = mapOf("outcome" to mapOf("statusCode" to "10")),
				response = com.ljq.nursing.modules.care.application.trigger.OutboundResponse(
					status = "SUCCESS",
					httpStatus = 200,
					body = mapOf("data" to mapOf("bagNo" to "B09")),
					raw = """{"data":{"bagNo":"B09"}}""",
					vendorPath = "/api/blood",
					errorMsg = null,
				),
				at = Instant.now(),
			),
			patientId = "P1",
			visitId = "1",
			cureNo = "C1",
			operatorEmpNo = "HIS",
			operatorName = "HIS出站",
		)
		assertTrue(eval.matches(whenJson, input(outCtx)))
		// HIS 应答在 Data.response 下，规则可读回写单号
		assertTrue(eval.matches("""Data.response.body.data.bagNo = "B09"""", input(outCtx)))
		assertTrue(eval.matches("""Data.response.status = "SUCCESS"""", input(outCtx)))
	}

	@Test
	fun `normalizeThenActions parses applyTpl`() {
		val actions = eval.normalizeThenActions(
			"""[{"type":"applyTpl","tpl":"ADMIT_CARE","reason":"入院必评"}]""",
			input(sheetCtx()),
		)
		assertEquals(1, actions.size)
		assertEquals(CareFlowActionTypes.APPLY_TPL, actions[0].type)
		assertEquals("ADMIT_CARE", actions[0].raw["tpl"])
	}

	@Test
	fun `isPlanThenNode detects addTpl object`() {
		assertTrue(eval.isPlanThenNode(eval.resolveThenNode("""{"addTpl":"FALL_CARE"}""", null)))
		assertFalse(eval.isPlanThenNode(eval.resolveThenNode("""[{"type":"applyTpl","tpl":"FALL_CARE"}]""", null)))
	}

	@Test
	fun `plan object sugar expands addTpl to applyTpl`() {
		val actions = eval.normalizeThenActions(
			"""{"stopTpl":"FALL_CARE","addTpl":"FALL_CARE","items":"*","riskTag":{"code":"FALL","name":"跌","action":"set"},"reason":"高危"}""",
			input(sheetCtx()),
		)
		assertEquals(
			listOf(
				CareFlowActionTypes.STOP_TPL,
				CareFlowActionTypes.APPLY_TPL,
				CareFlowActionTypes.RISK_TAG,
			),
			actions.map { it.type },
		)
		assertEquals("FALL_CARE", actions[1].raw["tpl"])
		assertEquals("FALL", actions[2].raw["code"])
	}

	@Test
	fun `selectBranch short-circuits to first matching branch`() {
		val branches = """
			[
			  {"when":"Item.LEVEL.Value in [\"M\", \"H\"]","then":[{"type":"applyTpl","tpl":"FALL_CARE"}]},
			  {"when":"${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in [\"M\", \"H\"])","then":[{"type":"stopTpl","tpl":"FALL_CARE"}]}
			]
		""".trimIndent()
		val high = eval.selectBranch(branches, input(sheetCtx("H")))
		assertEquals(0, high!!.first)
		assertEquals(CareFlowActionTypes.APPLY_TPL, high.second.single().type)
		val low = eval.selectBranch(branches, input(sheetCtx("L")))
		assertEquals(1, low!!.first)
		assertEquals(CareFlowActionTypes.STOP_TPL, low.second.single().type)
	}

	@Test
	fun `selectBranch returns null when no branch matches`() {
		val branches = """
			[
			  {"when":"Item.LEVEL.Value in [\"M\", \"H\"]","then":[{"type":"applyTpl","tpl":"FALL_CARE"}]},
			  {"when":"${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in [\"M\", \"H\"])","then":[{"type":"stopTpl","tpl":"FALL_CARE"}]}
			]
		""".trimIndent()
		assertEquals(null, eval.selectBranch(branches, input(sheetCtx(level = null))))
	}

	@Test
	fun `HIS inbound exposes Data fields and routing keys`() {
		val hisCtx = CareEventContext(
			source = TriggerSource.HisInbound(
				eventCode = "PATIENT_ADMIT",
				eventId = "E9",
				category = "PATIENT",
				fields = mapOf("visit" to mapOf("status" to "IN"), "orderClass" to "DRUG"),
				payloadJson = null,
				at = Instant.now(),
			),
			patientId = "P1",
			visitId = "1",
			cureNo = "C1",
			operatorEmpNo = "HIS",
			operatorName = "HIS同步",
		)
		val node = input(hisCtx)
		assertEquals("PATIENT", node.get("category").asText())
		assertEquals("PATIENT_ADMIT", node.get("action").asText())
		assertEquals("DRUG", node.get("Data").get("orderClass").asText())

		// 规则可直接按域+动作+报文字段判断
		assertTrue(
			eval.matches(
				"""category = 'PATIENT' and action = 'PATIENT_ADMIT' and Data.orderClass = 'DRUG'""",
				node,
			),
		)
		assertFalse(eval.matches("""category = 'ORDER'""", node))
		assertEquals("HIS_INBOUND", node.get("eventType").asText())
	}

	@Test
	fun `sheet context exposes Data and keeps Item sugar`() {
		val node = input(sheetCtx("H"))
		assertEquals("", node.get("action").asText())
		val data = node.get("Data")
		assertEquals("RISK_FALL", data.get("sheetCode").asText())
		assertEquals("跌倒风险评估", data.get("sheetName").asText())
		assertEquals("R1", data.get("recordId").asText())
		// 事件原始时间在 Data.at（归档时刻），与 record.recordTime 分开
		assertTrue(data.get("at").asText().startsWith("2026-11-20"))
		assertTrue(data.get("record").get("recordTime").asText().startsWith("2026-11-20"))
		// 明细原始键（小写）与 Item 语法糖（大写）并存
		assertEquals("H", data.get("details").get("LEVEL").get("value").asText())
		assertEquals("H", node.get("Item").get("LEVEL").get("Value").asText())
		// 总分只有 Data.score 一个出口；顶层不再有 Score（非 SHEET 源曾是 null，$exists 恒 true）
		assertEquals(45.0, data.get("score").asDouble())
		assertFalse(node.has("Score"))
	}
}
