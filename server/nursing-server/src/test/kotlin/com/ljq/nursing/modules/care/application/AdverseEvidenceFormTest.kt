package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdverseEvidenceFormTest {
	private val mapper = jacksonObjectMapper()

	@Test
	fun `buildConfig includes selected items only`() {
		val json = AdverseEvidenceForm.buildConfigJson(
			AdverseEvidenceForm.Reqs(note = true, photo = true, video = true),
			mapper,
		)
		val root = mapper.readTree(json)
		assertEquals(AdverseEvidenceForm.SHEET_CODE, root.path("code").asText())
		val codes = root.path("items").map { it.path("code").asText() }
		assertEquals(
			listOf(
				AdverseEvidenceForm.ITEM_NOTE,
				AdverseEvidenceForm.ITEM_PHOTOS,
				AdverseEvidenceForm.ITEM_VIDEOS,
			),
			codes,
		)
		assertTrue(AdverseEvidenceForm.hasMediaItems(json, mapper))
		assertEquals(listOf("完成说明", "照片", "视频"), AdverseEvidenceForm.reqLabels(json, mapper))
	}

	@Test
	fun `validate media urls and names`() {
		val cfg = AdverseEvidenceForm.buildConfigJson(
			AdverseEvidenceForm.Reqs(photo = true),
			mapper,
		)
		val data = mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(
			mapOf(
				"details" to mapOf(
					"PHOTOS" to mapOf(
						"value" to "/uploads/20261018/a.jpg|/uploads/20261018/b.png",
						"text" to "a.jpg|b.png",
					),
				),
			),
		)
		val out = AdverseEvidenceForm.validateAndNormalizeData(cfg, data, mapper)!!
		val details = mapper.readTree(out).path("details").path("PHOTOS")
		assertEquals(
			"/uploads/20261018/a.jpg|/uploads/20261018/b.png",
			details.path("value").asText(),
		)
		assertEquals("a.jpg|b.png", details.path("text").asText())
	}

	@Test
	fun `reject wrong url prefix`() {
		val cfg = AdverseEvidenceForm.buildConfigJson(
			AdverseEvidenceForm.Reqs(photo = true),
			mapper,
		)
		val data = mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(
			mapOf(
				"details" to mapOf(
					"PHOTOS" to mapOf("value" to "/uploads/other/x.jpg", "text" to "x.jpg"),
				),
			),
		)
		assertThrows(BizException::class.java) {
			AdverseEvidenceForm.validateAndNormalizeData(cfg, data, mapper)
		}
	}

	@Test
	fun `empty items allows null data`() {
		val cfg = AdverseEvidenceForm.buildConfigJson(AdverseEvidenceForm.Reqs(), mapper)
		assertFalse(AdverseEvidenceForm.hasMediaItems(cfg, mapper))
		assertEquals(null, AdverseEvidenceForm.validateAndNormalizeData(cfg, null, mapper))
	}

	@Test
	fun `media display name prefers resource table over url basename`() {
		val url = "/uploads/20261020/20261020120000abcdef.mp4"
		assertEquals(
			"交班录像.mp4",
			AdverseEvidenceForm.resolveMediaDisplayName(url, url.substringAfterLast('/')) { "交班录像.mp4" },
		)
		assertEquals(
			"交班录像.mp4",
			AdverseEvidenceForm.resolveMediaDisplayName(url, "交班录像.mp4") { "忽略" },
		)
		assertEquals(
			"20261020120000abcdef.mp4",
			AdverseEvidenceForm.resolveMediaDisplayName(url, null) { null },
		)
	}
}
