package com.ljq.nursing.modules.medteam.api

import com.ljq.nursing.modules.medteam.api.dto.ReplaceMedTeamMembersRequest
import com.ljq.nursing.modules.medteam.api.dto.UpdateMedTeamStatusRequest
import jakarta.validation.Valid
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MedTeamControllerValidationTest {

	@Test
	fun `status and member request bodies declare validation`() {
		assertValidRequestBody(MedTeamController::class.java, "updateStatus", UpdateMedTeamStatusRequest::class.java)
		assertValidRequestBody(MedTeamController::class.java, "replaceMembers", ReplaceMedTeamMembersRequest::class.java)
	}

	private fun assertValidRequestBody(controller: Class<*>, methodName: String, requestType: Class<*>) {
		val method = controller.declaredMethods.single { it.name == methodName && requestType in it.parameterTypes }
		val parameter = method.parameters.single { it.type == requestType }
		assertTrue(
			parameter.isAnnotationPresent(Valid::class.java),
			"${controller.simpleName}#$methodName request body must declare @Valid",
		)
	}
}
