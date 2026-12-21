package com.ljq.nursing.modules.handover.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class HandPatientModelResolverTest {
	private lateinit var resolver: HandPatientModelResolver

	@BeforeEach
	fun setUp() {
		val mapper = jacksonObjectMapper()
		resolver = HandPatientModelResolver(JsonataEval(mapper))
	}

	@Test
	fun `concrete rule beats true fallback`() {
		val rules = listOf(
			rule(1, "NORMAL", "true"),
			rule(10, "SBAR", "hasDanger = true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", """{"focus_note":"1"}"""),
			"SBAR" to model("SBAR", """{"focus_note":"2"}"""),
		)
		val hit = resolver.resolve(
			rules,
			models,
			ctx(nurseLevel = "I", dangerLevel = "DANGER"),
		)
		assertEquals("SBAR", hit.modelCode)
		assertEquals("2", hit.defaults["focus_note"])
	}

	@Test
	fun `defaults script evaluates with patient context`() {
		val rules = listOf(rule(1, "NORMAL", "true"))
		val models = mapOf(
			"NORMAL" to model(
				"NORMAL",
				"""{"focus_note":"bedNo & \"床 \" & name & \"，\" & (diagnosis ? diagnosis : \"无特殊\")","todo_text":"固定待办"}""",
			),
		)
		val hit = resolver.resolve(
			rules,
			models,
			ctx(bedNo = "12", diagnosis = "肺炎"),
		)
		assertEquals("12床 测，肺炎", hit.defaults["focus_note"])
		assertEquals("固定待办", hit.defaults["todo_text"])
	}

	@Test
	fun `invalid field expression falls back to literal text`() {
		val rules = listOf(rule(1, "NORMAL", "true"))
		val models = mapOf("NORMAL" to model("NORMAL", """{"focus_note":"unknownFn()"}"""))
		val hit = resolver.resolve(rules, models, ctx())
		assertEquals("unknownFn()", hit.defaults["focus_note"])
	}

	@Test
	fun `plain text default stays literal`() {
		val rules = listOf(rule(1, "NORMAL", "true"))
		val models = mapOf("NORMAL" to model("NORMAL", """{"focus_note":"病情稳定，按级护理。"}"""))
		val hit = resolver.resolve(rules, models, ctx())
		assertEquals("病情稳定，按级护理。", hit.defaults["focus_note"])
	}

	@Test
	fun `invalid defaults json falls back to empty`() {
		val rules = listOf(rule(1, "NORMAL", "true"))
		val models = mapOf("NORMAL" to model("NORMAL", """{"focus_note": unknownFn()}"""))
		val hit = resolver.resolve(rules, models, ctx())
		assertTrue(hit.defaults.isEmpty())
	}

	@Test
	fun `validate defaults expr accepts object and rejects invalid shapes`() {
		resolver.validateDefaultsExpr("""{"focus_note":"稳定"}""")
		resolver.validateDefaultsExpr("""{"focus_note":"bedNo & \"床\""}""")
		resolver.validateDefaultsExpr("""{"focus_note":"${"x".repeat(2000)}"}""")

		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateDefaultsExpr("""1 + 1""")
		}
		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateDefaultsExpr("""{"unknown":"x"}""")
		}
		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateDefaultsExpr("""{"focus_note": 1}""")
		}
		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateDefaultsExpr("""{"focus_note": }""")
		}
		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateDefaultsExpr("""{"situation":"${"x".repeat(1001)}"}""")
		}
	}

	@Test
	fun `nurseLevel filter`() {
		val rules = listOf(
			rule(1, "SBAR", """nurseLevel = "SPECIAL""""),
			rule(0, "NORMAL", "true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", null),
			"SBAR" to model("SBAR", null),
		)
		assertEquals("NORMAL", resolver.resolve(rules, models, ctx(nurseLevel = "I")).modelCode)
		assertEquals("SBAR", resolver.resolve(rules, models, ctx(nurseLevel = "SPECIAL")).modelCode)
	}

	@Test
	fun `can match visit snapshot fields`() {
		val rules = listOf(
			rule(20, "SBAR", """bedNo = "12" and ${'$'}contains(diagnosis, "肺炎")"""),
			rule(0, "NORMAL", "true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", null),
			"SBAR" to model("SBAR", null),
		)
		assertEquals(
			"SBAR",
			resolver.resolve(
				rules,
				models,
				ctx(bedNo = "12", diagnosis = "社区获得性肺炎"),
			).modelCode,
		)
		assertEquals(
			"NORMAL",
			resolver.resolve(rules, models, ctx(bedNo = "1", diagnosis = "骨折")).modelCode,
		)
	}

	@Test
	fun `or expression`() {
		val rules = listOf(
			rule(10, "SBAR", """hasDanger = true or nurseLevel = "SPECIAL""""),
			rule(0, "NORMAL", "true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", null),
			"SBAR" to model("SBAR", null),
		)
		assertEquals("SBAR", resolver.resolve(rules, models, ctx(dangerLevel = "SERIOUS")).modelCode)
		assertEquals("NORMAL", resolver.resolve(rules, models, ctx(nurseLevel = "II")).modelCode)
	}

	@Test
	fun `danger level only accepts canonical codes`() {
		val rules = listOf(
			rule(100, "SBAR", "hasDanger = true"),
			rule(10, "NORMAL", "true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", null),
			"SBAR" to model("SBAR", null),
		)
		// 护理侧只认 DANGER/SERIOUS；中文/普通等别名由 HIS adapter 入站换算
		assertEquals("NORMAL", resolver.resolve(rules, models, ctx(dangerLevel = "普通")).modelCode)
		assertEquals("NORMAL", resolver.resolve(rules, models, ctx(dangerLevel = "病重")).modelCode)
		assertEquals("SBAR", resolver.resolve(rules, models, ctx(dangerLevel = "SERIOUS")).modelCode)
	}

	@Test
	fun `nurse level and risk tag expression handles null risk tags`() {
		val expr = """nurseLevel = "SPECIAL" or ${'$'}contains(riskTags, "危") or ${'$'}contains(riskTags, "重")"""
		val rules = listOf(
			rule(100, "SBAR", expr),
			rule(10, "NORMAL", "true"),
		)
		val models = mapOf(
			"NORMAL" to model("NORMAL", null),
			"SBAR" to model("SBAR", null),
		)
		assertEquals("SBAR", resolver.resolve(rules, models, ctx(nurseLevel = "SPECIAL", riskTags = null)).modelCode)
		assertEquals("NORMAL", resolver.resolve(rules, models, ctx(nurseLevel = "II", riskTags = null)).modelCode)
		assertEquals("SBAR", resolver.resolve(rules, models, ctx(nurseLevel = "II", riskTags = "重")).modelCode)
	}

	@Test
	fun `validate rejects object expression`() {
		assertThrows(IllegalArgumentException::class.java) {
			resolver.validateMatchExpr("""{"a":1}""")
		}
	}

	@Test
	fun `fallback detection`() {
		assertTrue(resolver.isFallbackMatch("true"))
		assertTrue(resolver.isFallbackMatch("TRUE"))
		assertTrue(resolver.isFallbackMatch("  "))
		assertFalse(resolver.isFallbackMatch("""category = "DISCHARGE""""))
	}

	private fun ctx(
		category: String = "IN_WARD",
		nurseLevel: String? = "I",
		dangerLevel: String? = null,
		bedNo: String? = "1",
		diagnosis: String? = null,
		riskTags: String? = null,
	) = HandPatientModelResolver.Context(
		category = category,
		visit = HandJdbcRepository.VisitSnap(
			visitId = 1L,
			patientId = "P1",
			hisVisitId = null,
			cureNo = "C1",
			bedNo = bedNo,
			name = "测",
			sex = "女",
			ageText = "40岁",
			nurseLevel = nurseLevel,
			dangerLevel = dangerLevel,
			diagnosis = diagnosis,
			riskTags = riskTags,
			status = "IN",
		),
	)

	private fun rule(priority: Int, modelCode: String, matchJson: String) =
		HandPatientModelJdbcRepository.RuleRow(
			modelCode = modelCode,
			priority = priority,
			matchJson = matchJson,
			wardCode = "",
		)

	private fun model(code: String, defaultJson: String?) =
		HandPatientModelJdbcRepository.ModelRow(
			code = code,
			name = code,
			fieldsJson = "[]",
			defaultJson = defaultJson,
		)
}
