package com.ljq.nursing.modules.sheetassessment.application

import com.ljq.nursing.modules.bedside.api.BedsideStepController
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.sheetassessment.api.dto.SaveSheetAssessmentDraftRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentChildRecordRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SubmitSheetAssessmentRequest
import com.ljq.nursing.modules.transfusion.api.BloodBagController
import com.ljq.nursing.modules.transfusion.api.dto.BloodExecRequest
import jakarta.validation.ConstraintViolation
import jakarta.validation.Valid
import jakarta.validation.Validation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SheetAssessmentRequestValidationTest {

	@Test
	fun `execution controllers validate optional request bodies`() {
		assertValidRequestBody(BedsideStepController::class.java, "complete", BedsideStepRequest::class.java)
		listOf("start", "observe", "end", "postObserve", "recycle", "completeStep").forEach { method ->
			assertValidRequestBody(BloodBagController::class.java, method, BloodExecRequest::class.java)
		}
	}

	@Test
	fun `table sheet validation cascades through map values and lists`() {
		val child = SheetAssessmentChildRecordRequest(id = "A".repeat(32), sheetCode = "CHILD")
		val draft = SaveSheetAssessmentDraftRequest(
			sheetCode = "PARENT",
			cureNo = "C1",
			subSheets = mapOf("TABLE" to listOf(child)),
		)
		assertTrue(validate(draft).isEmpty())

		val invalidDraft = draft.copy(
			subSheets = mapOf("TABLE" to listOf(child.copy(id = " ", sheetCode = "x".repeat(65)))),
		)
		assertEquals(
			setOf("subSheets.TABLE.[0].id", "subSheets.TABLE.[0].sheetCode"),
			paths(invalidDraft),
		)

		val submit = SubmitSheetAssessmentRequest(cureNo = "C1", subSheets = draft.subSheets)
		assertTrue(validate(submit).isEmpty())
		assertEquals(
			setOf("subSheets.TABLE.[0].id", "subSheets.TABLE.[0].sheetCode"),
			paths(submit.copy(subSheets = invalidDraft.subSheets)),
		)
	}

	@Test
	fun `proof validation rejects blank fields and oversized collections`() {
		val proof = BedsideProof(expect = "PATIENT", value = "P1")
		assertTrue(validate(BedsideStepRequest(proofs = listOf(proof))).isEmpty())
		assertTrue(validate(BloodExecRequest(proofs = listOf(proof))).isEmpty())

		val blank = BedsideStepRequest(proofs = listOf(proof.copy(expect = " ", value = "")))
		assertEquals(setOf("proofs[0].expect", "proofs[0].value"), paths(blank))

		val oversized = BloodExecRequest(proofs = List(51) { proof })
		assertEquals(setOf("proofs"), paths(oversized))
	}

	private fun assertValidRequestBody(controller: Class<*>, methodName: String, requestType: Class<*>) {
		val method = controller.declaredMethods.single { it.name == methodName && requestType in it.parameterTypes }
		val parameter = method.parameters.single { it.type == requestType }
		assertTrue(parameter.isAnnotationPresent(Valid::class.java), "${controller.simpleName}#$methodName")
	}

	private fun <T> paths(value: T): Set<String> = validate(value).map { it.propertyPath.toString() }.toSet()

	private fun <T> validate(value: T): Set<ConstraintViolation<T>> =
		Validation.buildDefaultValidatorFactory().use { it.validator.validate(value) }
}
