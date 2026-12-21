package com.ljq.nursing.modules.nursetask.api.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper

/**
 * HTTP 层用 Jackson 3（tools.jackson）；勿用 jackson-module-kotlin(2.x) 测请求体绑定。
 */
class CompleteTaskRequestJacksonTest {

	private val mapper = JsonMapper.builder().build()

	@Test
	fun `jackson3 deserializes without proofs field`() {
		val json =
			"""
			{
			  "evidenceKey": "1",
			  "evidenceData": {
			    "record": {
			      "id": null,
			      "sheetCode": "QC_ADVERSE_EVIDENCE",
			      "status": 0,
			      "recordTime": "2026-10-23T03:35:33"
			    },
			    "details": {
			      "NOTE": { "value": "说明", "text": "说明", "additionalText": null, "score": 0 },
			      "PHOTOS": {
			        "value": "/uploads/20261023/a.jpg|/uploads/20261023/b.jpg",
			        "text": "a.jpg|b.jpg"
			      },
			      "VIDEOS": {
			        "value": "/uploads/20261023/a.mp4",
			        "text": "a.mp4"
			      },
			      "FILES": {
			        "value": "/uploads/20261023/a.doc",
			        "text": "测试.doc"
			      }
			    }
			  }
			}
			""".trimIndent()
		val req = mapper.readValue(json, CompleteTaskRequest::class.java)
		assertEquals("1", req.evidenceKey)
		assertNull(req.proofs)
		assertNotNull(req.evidenceData)
		@Suppress("UNCHECKED_CAST")
		val details = req.evidenceData!!["details"] as Map<String, Any?>
		@Suppress("UNCHECKED_CAST")
		val note = details["NOTE"] as Map<String, Any?>
		assertEquals("说明", note["value"])
		@Suppress("UNCHECKED_CAST")
		val files = details["FILES"] as Map<String, Any?>
		assertTrue(files["text"].toString().contains("测试"))
	}
}
