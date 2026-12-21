package com.ljq.nursing.modules.allergy.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.api.dto.CreateAllergyRequest
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AllergyServiceTest {

	@Mock lateinit var allergies: AllergyJdbcRepository
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var metadata: MetadataJdbcRepository

	lateinit var service: AllergyService

	@BeforeEach
	fun setUp() {
		service = AllergyService(allergies, WardDataScope(beds), metadata)
		whenever(metadata.findEnabled("ALLERGY_TYPE")).thenReturn(
			listOf(meta("ALLERGY_TYPE", "DRUG", "药物"), meta("ALLERGY_TYPE", "FOOD", "食物", id = 2)),
		)
	}

	@Test
	fun `createAllergy rejects blank allergen`() {
		whenever(allergies.findVisitByCureNo("C1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "C1", "W1"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.createAllergy(admin(), CreateAllergyRequest(cureNo = "C1", allergenCode = " ", allergenName = "青霉素"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `createAllergy rejects unknown type`() {
		whenever(allergies.findVisitByCureNo("C1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "C1", "W1"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.createAllergy(
				admin(),
				CreateAllergyRequest(cureNo = "C1", allergenCode = "PEN", allergenName = "青霉素", allergyType = "XXX"),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `listAllergies by medical record`() {
		whenever(allergies.findVisitByCureNo("C1")).thenReturn(
			AllergyJdbcRepository.VisitContext(1, "P1", "MR1", "C1", "W1"),
		)
		whenever(allergies.listByMedicalRecordNo("MR1")).thenReturn(
			listOf(
				AllergyJdbcRepository.AllergyRow(
					id = 9,
					patientId = "P1",
					medicalRecordNo = "MR1",
					cureNo = "C1",
					allergenCode = "PEN",
					allergenName = "青霉素",
					allergyType = "DRUG",
					reaction = null,
					severityCode = null,
					severityName = null,
					recordedTime = Instant.now(),
					source = "MANUAL",
					status = 1,
				),
			),
		)
		val list = service.listAllergies(admin(), "C1")
		assertEquals(1, list.size)
		assertEquals("青霉素", list[0].allergenName)
		verify(allergies).listByMedicalRecordNo("MR1")
	}

	private fun meta(category: String, code: String, name: String, id: Long = 1) =
		MetadataJdbcRepository.MetadataRow(
			id = id,
			enabled = 1,
			category = category,
			code = code,
			name = name,
			unit = null,
			sortOrder = 0,
			reserved1 = null,
			reserved2 = null,
			remark = null,
			createTime = Instant.parse("2026-01-01T00:00:00Z"),
			createBy = "SYSTEM",
			createName = "系统初始化",
			updateTime = null,
			updateBy = null,
			updateName = null,
		)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
