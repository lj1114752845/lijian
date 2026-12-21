package com.ljq.nursing.modules.qc.api.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper

/**
 * HTTP 层用 Jackson3：缺省非空 List 会传 null，不走 Kotlin emptyList()。
 * 提交体常省略 scores[].evidenceReqs，须可反序列化。
 */
class SaveQcCheckRecordRequestJacksonTest {
	private val mapper = JsonMapper.builder().build()

	@Test
	fun `submit payload without score evidenceReqs deserializes`() {
		val json =
			"""
			{
			  "summary": null,
			  "scores": [
			    {"itemId": 16, "result": "FAIL", "remark": null, "evidenceDataByKey": null},
			    {"itemId": 17, "result": "FAIL", "remark": null, "evidenceDataByKey": null}
			  ],
			  "issues": [
			    {
			      "id": null,
			      "itemId": 16,
			      "description": "流程错误",
			      "severity": "MINOR",
			      "ownerEmpNo": "N01",
			      "ownerName": "朱建华U65",
			      "dueDate": "2026-10-22",
			      "cureNo": null,
			      "evidenceReqs": [
			        {"name": "", "requireNote": true, "requirePhoto": false, "requireVideo": false, "requireFile": false}
			      ]
			    }
			  ]
			}
			""".trimIndent()

		val req = mapper.readValue(json, SaveQcCheckRecordRequest::class.java)
		assertEquals(2, req.scores?.size)
		assertEquals(16L, req.scores!![0].itemId)
		assertEquals("FAIL", req.scores!![0].result)
		assertNull(req.scores!![0].evidenceReqs)
		assertEquals(1, req.issues?.size)
		assertEquals("流程错误", req.issues!![0].description)
		assertEquals(1, req.issues!![0].evidenceReqs?.size)
	}

	@Test
	fun `empty object deserializes with null lists`() {
		val req = mapper.readValue("{}", SaveQcCheckRecordRequest::class.java)
		assertNull(req.scores)
		assertNull(req.issues)
		assertNull(req.summary)
	}
}
