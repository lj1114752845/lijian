package com.ljq.nursing.common.exec

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TaskExecSpecTest {
	@Test
	fun `normalize keeps scan steps in order`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"SCAN","label":"床号","expect":"pat.bedNo"},{"op":"scan","label":"腕带号","expect":"pat.cureNo"}]}""",
		)
		val steps = TaskExecSpec.stepsOf(json)
		assertEquals(2, steps.size)
		assertEquals("床号", steps[0].label)
		assertEquals("pat.bedNo", steps[0].expect)
		assertEquals("腕带号", steps[1].label)
		assertEquals(TaskExecSpec.SCOPE_PATIENT, steps[0].scope)
		assertEquals(TaskExecSpec.SCOPE_PATIENT, steps[1].scope)
	}

	@Test
	fun `normalize infers task scope for plan barcode`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"scan","label":"管码","expect":"plan.barcode"}]}""",
		)
		val step = TaskExecSpec.stepsOf(json).single()
		assertEquals(TaskExecSpec.SCOPE_TASK, step.scope)
	}

	@Test
	fun `normalize keeps explicit scope`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"task"}]}""",
		)
		assertEquals(TaskExecSpec.SCOPE_TASK, TaskExecSpec.stepsOf(json).single().scope)
	}

	@Test
	fun `normalize accepts medical record number and rejects hospNo`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"scan","label":"病案号","expect":"pat.medicalRecordNo"}]}""",
		)
		assertEquals("pat.medicalRecordNo", TaskExecSpec.stepsOf(json).single().expect)
		val ex = assertThrows(BizException::class.java) {
			TaskExecSpec.normalize("""{"beforeComplete":[{"op":"scan","label":"住院号","expect":"pat.hospNo"}]}""")
		}
		assertTrue(ex.message!!.contains("pat"))
	}

	@Test
	fun `normalize accepts plan barcode`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"scan","label":"药品","expect":"plan.barcode"}]}""",
		)
		assertEquals("plan.barcode", TaskExecSpec.stepsOf(json).single().expect)
	}

	@Test
	fun `normalize accepts staff empNo`() {
		val json = TaskExecSpec.normalize(
			"""{"beforeComplete":[{"op":"scan","label":"复核人工牌","expect":"staff.empNo"}]}""",
		)
		val step = TaskExecSpec.stepsOf(json).single()
		assertEquals("staff.empNo", step.expect)
		assertEquals(TaskExecSpec.SCOPE_TASK, step.scope)
	}

	@Test
	fun `normalize rejects non pat path`() {
		val ex = assertThrows(BizException::class.java) {
			TaskExecSpec.normalize("""{"beforeComplete":[{"op":"scan","label":"药码","expect":"task.payload.drugCode"}]}""")
		}
		assertTrue(ex.message!!.contains("pat") || ex.message!!.contains("plan") || ex.message!!.contains("staff"))
	}

	@Test
	fun `verify requires ordered matching values`() {
		val steps = listOf(
			TaskExecSpec.Step("scan", "床号", "pat.bedNo"),
			TaskExecSpec.Step("scan", "腕带号", "pat.cureNo"),
		)
		val values = mapOf("bedNo" to "03", "cureNo" to "CN1")
		val ok = TaskExecSpec.verify(
			steps,
			listOf(
				TaskExecSpec.Proof("pat.bedNo", "03"),
				TaskExecSpec.Proof("pat.cureNo", "CN1"),
			),
		) { expect -> values[TaskExecSpec.patField(expect)!!] }
		assertNull(ok)

		val swapped = TaskExecSpec.verify(
			steps,
			listOf(
				TaskExecSpec.Proof("pat.cureNo", "CN1"),
				TaskExecSpec.Proof("pat.bedNo", "03"),
			),
		) { expect -> values[TaskExecSpec.patField(expect)!!] }
		assertEquals("床号未校验无法执行", swapped)

		val missing = TaskExecSpec.verify(
			steps,
			listOf(TaskExecSpec.Proof("pat.bedNo", "03")),
		) { expect -> values[TaskExecSpec.patField(expect)!!] }
		assertEquals("腕带号未校验无法执行", missing)
	}

	@Test
	fun `broken exec json is not treated as no check`() {
		assertEquals(null, TaskExecSpec.loadSteps("""{"beforeComplete":[{"op":"scan","label":"药码","expect":"task.drugCode"}]}"""))
		assertEquals(null, TaskExecSpec.loadSteps("{"))
		assertTrue(TaskExecSpec.loadSteps("""{"foo":1}""")!!.isEmpty())
		assertTrue(TaskExecSpec.loadSteps(null)!!.isEmpty())
		assertTrue(TaskExecSpec.loadSteps("""{"beforeComplete":[]}""")!!.isEmpty())
	}

	@Test
	fun `sheetCodeOf reads document code`() {
		assertEquals(
			"SKIN_TEST",
			TaskExecSpec.sheetCodeOf("""{"beforeComplete":[],"sheetCode":"SKIN_TEST"}"""),
		)
		assertEquals("SKIN_TEST", TaskExecSpec.sheetCodeOf("""{"sheetCode":"  "}""", "SKIN_TEST"))
		assertEquals("OTHER", TaskExecSpec.sheetCodeOf(null, "OTHER"))
	}

	@Test
	fun `empty expect value fails current step`() {
		val steps = listOf(TaskExecSpec.Step("scan", "床号", "pat.bedNo"))
		val msg = TaskExecSpec.verify(
			steps,
			listOf(TaskExecSpec.Proof("pat.bedNo", "03")),
		) { "" }
		assertEquals("床号未校验无法执行", msg)
	}
}
