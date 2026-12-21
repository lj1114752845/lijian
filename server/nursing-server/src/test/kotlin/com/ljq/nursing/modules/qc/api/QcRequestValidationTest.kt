package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.modules.qc.api.dto.AdverseEventReviewRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcCheckItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckIssueRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckRecordRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckScoreRequest
import jakarta.validation.ConstraintViolation
import jakarta.validation.Valid
import jakarta.validation.Validation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QcRequestValidationTest {

	@Test
	fun `optional completion and review request bodies declare validation`() {
		assertValidRequestBody(QcCheckIssueController::class.java, "completeMine", CompleteQcCheckIssueRequest::class.java)
		assertValidRequestBody(QcCheckIssueController::class.java, "completeMyScore", CompleteQcCheckItemRequest::class.java)
		assertValidRequestBody(AdverseEventController::class.java, "startAnalysis", AdverseEventReviewRequest::class.java)
		assertValidRequestBody(AdverseEventController::class.java, "close", AdverseEventReviewRequest::class.java)
	}

	@Test
	fun `checklist validation cascades into items`() {
		val valid = SaveQcChecklistRequest(
			code = "C1",
			name = "检查表",
			mode = "MIXED",
			items = listOf(SaveQcChecklistItemRequest(content = "检查项")),
		)
		assertTrue(validate(valid).isEmpty())

		val invalid = valid.copy(items = listOf(SaveQcChecklistItemRequest(content = " ")))
		assertEquals(setOf("items[0].content"), paths(invalid))
	}

	@Test
	fun `record validation cascades into scores and issues`() {
		val valid = SaveQcCheckRecordRequest(
			scores = listOf(SaveQcCheckScoreRequest(itemId = 1, remark = "正常")),
			issues = listOf(SaveQcCheckIssueRequest(description = "需整改")),
		)
		assertTrue(validate(valid).isEmpty())

		val invalid = valid.copy(
			scores = listOf(SaveQcCheckScoreRequest(itemId = 1, remark = "x".repeat(501))),
			issues = listOf(SaveQcCheckIssueRequest(description = " ")),
		)
		assertEquals(setOf("scores[0].remark", "issues[0].description"), paths(invalid))
	}

	@Test
	fun `completion and review constraints reject oversized text`() {
		val tooLong = "x".repeat(1001)
		assertEquals(setOf("doneNote"), paths(CompleteQcCheckIssueRequest(doneNote = tooLong)))
		assertEquals(setOf("doneNote"), paths(CompleteQcCheckItemRequest(doneNote = tooLong)))
		assertEquals(setOf("comment"), paths(AdverseEventReviewRequest(comment = tooLong)))
	}

	private fun assertValidRequestBody(controller: Class<*>, methodName: String, requestType: Class<*>) {
		val method = controller.declaredMethods.single { it.name == methodName && requestType in it.parameterTypes }
		val parameter = method.parameters.single { it.type == requestType }
		assertTrue(
			parameter.isAnnotationPresent(Valid::class.java),
			"${controller.simpleName}#$methodName request body must declare @Valid",
		)
	}

	private fun <T> paths(value: T): Set<String> = validate(value).map { it.propertyPath.toString() }.toSet()

	private fun <T> validate(value: T): Set<ConstraintViolation<T>> =
		Validation.buildDefaultValidatorFactory().use { it.validator.validate(value) }
}
