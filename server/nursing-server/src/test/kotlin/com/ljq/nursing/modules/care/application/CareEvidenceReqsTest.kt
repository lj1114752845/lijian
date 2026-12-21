package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CareEvidenceReqsTest {

	private val mapper = jacksonObjectMapper()

	@Test
	fun `parse empty yields empty`() {
		assertTrue(CareEvidenceReqs.parse(null, mapper).isEmpty())
		assertTrue(CareEvidenceReqs.parse("[]", mapper).isEmpty())
		assertTrue(CareEvidenceReqs.parse("not-json", mapper).isEmpty())
	}

	@Test
	fun `parse and encode round trip keeps flags`() {
		val raw = """[{"name":"宣教记录","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]"""
		val parsed = CareEvidenceReqs.parse(raw, mapper)
		assertEquals(1, parsed.size)
		assertEquals("宣教记录", parsed[0].name)
		assertTrue(parsed[0].requireNote)
		assertFalse(parsed[0].requirePhoto)

		val encoded = CareEvidenceReqs.encodeJson(parsed, mapper)
		assertNotNull(encoded)
		val again = CareEvidenceReqs.parse(encoded, mapper)
		assertEquals(parsed, again)
	}

	@Test
	fun `encodeJson drops all-false reqs`() {
		assertNull(
			CareEvidenceReqs.encodeJson(
				listOf(AdverseEvidenceReqItem(name = "空", requireNote = false)),
				mapper,
			),
		)
	}

	@Test
	fun `encodeFormsPayload wraps evidenceForms for task payload`() {
		val reqs = """[{"name":"完成证据","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]"""
		val payload = CareEvidenceReqs.encodeFormsPayload(reqs, mapper)
		assertNotNull(payload)
		val root = mapper.readTree(payload)
		assertTrue(root.has(CareEvidenceReqs.PAYLOAD_FORMS_KEY))
		val forms = root.get(CareEvidenceReqs.PAYLOAD_FORMS_KEY)
		assertTrue(forms.isArray)
		assertEquals(1, forms.size())
		assertEquals("1", forms[0].path("key").asText())
		assertEquals("完成证据", forms[0].path("name").asText())
	}
}
