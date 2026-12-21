package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EvidenceFormsTest {
	private val mapper = ObjectMapper()

	@Test
	fun `markDraft keeps details and forces record status to draft`() {
		val data =
			"""
			{"record":{"sheetCode":"QC_ADVERSE_EVIDENCE","status":2},"details":{"NOTE":{"value":"说明","text":"说明"}}}
			""".trimIndent()
		val forms =
			listOf(
				EvidenceForms.Form(
					key = "1",
					name = "证据",
					config = """{"code":"QC_ADVERSE_EVIDENCE","items":[]}""",
					data = data,
					status = EvidenceForms.STATUS_DONE,
				),
			)
		val out = EvidenceForms.markDraft(forms, mapper)
		assertEquals(1, out.size)
		assertEquals(EvidenceForms.STATUS_DRAFT, out[0].status)
		val root = mapper.readTree(out[0].data)
		assertEquals(1, root.path("record").path("status").asInt())
		assertEquals("说明", root.path("details").path("NOTE").path("value").asText())
	}

	@Test
	fun `forceRecordDraftStatus leaves blank alone`() {
		assertEquals(null, EvidenceForms.forceRecordDraftStatus(null, mapper))
		assertTrue(EvidenceForms.forceRecordDraftStatus("  ", mapper)?.isBlank() != false)
	}
}
