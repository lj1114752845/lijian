package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasureItemRequest
import com.ljq.nursing.modules.care.api.dto.ApplyCareMeasuresRequest
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.math.BigDecimal
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class CareMeasureServiceTest {
	@Mock
	lateinit var measures: CareMeasureSelectionService

	@Mock
	lateinit var records: SheetAssessmentJdbcRepository

	@Mock
	lateinit var visits: PatVisitRiskJdbcRepository

	lateinit var service: CareMeasureService

	@BeforeEach
	fun setUp() {
		service = CareMeasureService(measures, records, visits)
	}

	@Test
	fun `measure prompt exposes effective limits and historical execution state`() {
		val prompt = CareMeasurePrompt(
			ruleCode = "FALL",
			tplCode = "FALL_CARE",
			tplName = "跌倒防护",
			reason = "跌倒中高危",
			items = listOf(
				CareTplItemDef("ONCE", "单次措施", "ST", 10, execLimit = 5),
				CareTplItemDef("LIMITED", "限次措施", "q2h", 20, execLimit = 3),
				CareTplItemDef("UNLIMITED", "不限次措施", "q2h", 30, execLimit = -1),
			),
			executions = mapOf(
				"ONCE" to CareMeasureExecution(
					exists = true,
					executed = false,
					active = false,
					activeFreq = null,
					activeExecLimit = null,
				),
				"LIMITED" to CareMeasureExecution(
					exists = true,
					executed = true,
					active = true,
					activeFreq = "q2h",
					activeExecLimit = 3,
				),
			),
		)

		val vo = prompt.toVo()

		assertNull(vo.items[0].execLimit)
		assertTrue(vo.items[0].exists)
		assertFalse(vo.items[0].executed)
		assertEquals(3, vo.items[1].execLimit)
		assertTrue(vo.items[1].exists)
		assertTrue(vo.items[1].executed)
		assertTrue(vo.items[1].active)
		assertEquals("q2h", vo.items[1].activeFreq)
		assertEquals(3, vo.items[1].activeExecLimit)
		assertNull(vo.items[2].execLimit)
		assertFalse(vo.items[2].exists)
		assertFalse(vo.items[2].executed)
	}

	@Test
	fun `applySelected rejects blank ids`() {
		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = " ",
					cureNo = "C1",
					tplCode = "T1",
					items = emptyList(),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected rejects patient cure mismatch`() {
		whenever(visits.findPatientIdByCureNo("ZY55")).thenReturn("P55")

		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = "P51",
					cureNo = "ZY55",
					tplCode = "FALL_CARE",
					items = listOf(ApplyCareMeasureItemRequest(itemCode = "PATROL")),
					sourceRecordId = "R1",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("患者与诊疗号不一致，已拒绝开护理措施", ex.message)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected rejects source record belonging to another patient`() {
		whenever(visits.findPatientIdByCureNo("ZY55")).thenReturn("P55")
		whenever(visits.findVisitIdByCureNo("ZY55")).thenReturn(115L)
		whenever(records.findById("R_LT")).thenReturn(
			record(id = "R_LT", patientId = "P51", visitId = "111", cureNo = "ZY51"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = "P55",
					cureNo = "ZY55",
					visitId = "115",
					tplCode = "FALL_CARE",
					items = listOf(ApplyCareMeasureItemRequest(itemCode = "PATROL")),
					sourceRecordId = "R_LT",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("来源文书与所选病人不一致，已拒绝开护理措施", ex.message)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected rejects source record sheet mismatch`() {
		whenever(visits.findPatientIdByCureNo("ZY55")).thenReturn("P55")
		whenever(visits.findVisitIdByCureNo("ZY55")).thenReturn(115L)
		whenever(records.findById("R_ADM")).thenReturn(
			record(id = "R_ADM", patientId = "P55", visitId = "115", cureNo = "ZY55"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = "P55",
					cureNo = "ZY55",
					visitId = "115",
					tplCode = "FALL_CARE",
					items = listOf(ApplyCareMeasureItemRequest(itemCode = "PATROL")),
					sourceRecordId = "R_ADM",
					sourceSheetCode = "ADM",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("来源文书类型不一致，已拒绝开护理措施", ex.message)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected rejects request visit when cure has no resolvable visit`() {
		whenever(visits.findPatientIdByCureNo("ZY55")).thenReturn("P55")

		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = "P55",
					cureNo = "ZY55",
					visitId = "115",
					tplCode = "FALL_CARE",
					items = listOf(ApplyCareMeasureItemRequest(itemCode = "PATROL")),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("就诊与诊疗号不一致，已拒绝开护理措施", ex.message)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected rejects source record without visit when request visit is present`() {
		whenever(visits.findPatientIdByCureNo("ZY55")).thenReturn("P55")
		whenever(visits.findVisitIdByCureNo("ZY55")).thenReturn(115L)
		whenever(records.findById("R_NULL_VISIT")).thenReturn(
			record(id = "R_NULL_VISIT", patientId = "P55", visitId = null, cureNo = "ZY55"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.applySelected(
				ApplyCareMeasuresRequest(
					patientId = "P55",
					cureNo = "ZY55",
					visitId = "115",
					tplCode = "FALL_CARE",
					items = listOf(ApplyCareMeasureItemRequest(itemCode = "PATROL")),
					sourceRecordId = "R_NULL_VISIT",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("来源文书就诊与所选病人不一致，已拒绝开护理措施", ex.message)
		verify(measures, never()).applySelectedMeasures(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `applySelected forwards deduped selections to measure service`() {
		whenever(visits.findPatientIdByCureNo("C1")).thenReturn("P1")
		whenever(
			measures.applySelectedMeasures(
				any(),
				any(),
				any(),
				anyOrNull(),
				any(),
				anyOrNull(),
				anyOrNull(),
				anyOrNull(),
				anyOrNull(),
				any(),
			),
		).thenReturn("PLAN1")

		val vo = service.applySelected(
			ApplyCareMeasuresRequest(
				patientId = "P1",
				cureNo = "C1",
				tplCode = "TPL",
				items = listOf(
					ApplyCareMeasureItemRequest(itemCode = "A", freq = "qd", generateCount = 2),
					ApplyCareMeasureItemRequest(itemCode = "A", freq = "bid", generateCount = 9),
					ApplyCareMeasureItemRequest(itemCode = "B", freq = null),
				),
			),
			admin(),
		)
		assertEquals("PLAN1", vo.planId)
		assertEquals(listOf("A", "B"), vo.appliedItemCodes)

		val sel = argumentCaptor<Map<String, CareMeasureSelection>>()
		verify(measures).applySelectedMeasures(
			eq("TPL"),
			sel.capture(),
			eq("P1"),
			anyOrNull(),
			eq("C1"),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			any(),
		)
		assertEquals(
			linkedMapOf(
				"A" to CareMeasureSelection(freq = "qd", generateCount = 2),
				"B" to CareMeasureSelection(),
			),
			sel.firstValue,
		)
	}

	private fun record(
		id: String,
		patientId: String,
		visitId: String?,
		cureNo: String,
	) = SheetAssessmentJdbcRepository.RecordRow(
		id = id,
		sheetCode = "RISK_FALL",
		patientId = patientId,
		visitId = visitId,
		cureNo = cureNo,
		recordTime = Instant.parse("2026-11-02T08:33:48Z"),
		submitTime = Instant.parse("2026-11-02T08:33:48Z"),
		score = BigDecimal("100"),
		status = 2,
		signerId = null,
		signerName = null,
		signTime = null,
		detailsJson = null,
		createTime = Instant.parse("2026-11-02T08:33:48Z"),
		createBy = "N2051",
		createName = "陈护士",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "SuperAdmin",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
