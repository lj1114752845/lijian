package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.modules.care.api.dto.CareScanStepVo
import com.ljq.nursing.common.exec.TaskExecSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CareBeforeCompleteTest {
	private val mapper = jacksonObjectMapper()

	@Test
	fun `encodeJson null when empty`() {
		assertNull(CareBeforeComplete.encodeJson(emptyList(), mapper))
		assertNull(CareBeforeComplete.encodeJson(null, mapper))
	}

	@Test
	fun `encodeJson normalizes steps to array`() {
		val json = CareBeforeComplete.encodeJson(
			listOf(
				CareScanStepVo(label = "床号", expect = "pat.bedNo"),
				CareScanStepVo(label = "腕带", expect = "pat.cureNo", scope = "patient"),
			),
			mapper,
		)
		assertNotNull(json)
		val parsed = CareBeforeComplete.parse(json, mapper)
		assertEquals(2, parsed.size)
		assertEquals("pat.bedNo", parsed[0].expect)
		assertEquals("pat.cureNo", parsed[1].expect)
	}

	@Test
	fun `encodeTaskPayload always writes beforeComplete and merges evidence`() {
		val evidence =
			"""[{"name":"落实说明","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]"""
		val before =
			"""[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"}]"""
		val payload = CareBeforeComplete.encodeTaskPayload(evidence, before, mapper)
		val root = mapper.readTree(payload)
		assertTrue(root.has(CareEvidenceReqs.PAYLOAD_FORMS_KEY))
		assertTrue(root.has(CareBeforeComplete.PAYLOAD_KEY))
		assertEquals(1, root.get(CareBeforeComplete.PAYLOAD_KEY).size())
	}

	@Test
	fun `encodeTaskPayload writes empty beforeComplete when unset`() {
		val payload = CareBeforeComplete.encodeTaskPayload(null, null, mapper)
		val root = mapper.readTree(payload)
		assertTrue(root.has(CareBeforeComplete.PAYLOAD_KEY))
		assertEquals(0, root.get(CareBeforeComplete.PAYLOAD_KEY).size())
	}

	@Test
	fun `loadStepsFromPayload returns null when key missing`() {
		assertNull(CareBeforeComplete.loadStepsFromPayload(null, mapper))
		assertNull(CareBeforeComplete.loadStepsFromPayload("""{"evidenceForms":[]}""", mapper))
	}

	@Test
	fun `loadStepsFromPayload reads snapshot`() {
		val payload =
			"""{"beforeComplete":[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"}]}"""
		val steps = CareBeforeComplete.loadStepsFromPayload(payload, mapper)
		assertNotNull(steps)
		assertEquals(1, steps!!.size)
		assertEquals("pat.bedNo", steps[0].expect)
		assertEquals(TaskExecSpec.SCOPE_PATIENT, steps[0].scope)
	}
}
