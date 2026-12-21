package com.ljq.nursing.modules.allergy.api.dto

import java.time.Instant

data class AllergyVo(
	val id: Long,
	val patientId: String? = null,
	val medicalRecordNo: String,
	val cureNo: String,
	val allergenCode: String,
	val allergenName: String,
	val allergyType: String? = null,
	val reaction: String? = null,
	val severityCode: String? = null,
	val severityName: String? = null,
	val recordedTime: Instant? = null,
	val source: String? = null,
)

data class CreateAllergyRequest(
	val cureNo: String = "",
	val allergenCode: String = "",
	val allergenName: String = "",
	val allergyType: String? = null,
	val reaction: String? = null,
	val severityCode: String? = null,
	val severityName: String? = null,
)
