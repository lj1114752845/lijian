package com.ljq.nursing.modules.handover.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.handover.api.dto.CreateHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.SaveHandPatientItem
import com.ljq.nursing.modules.handover.api.dto.SaveHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandPatientRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandShiftRequest
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandShiftTplJdbcRepository
import com.ljq.nursing.modules.handover.application.template.HandShiftTemplateService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 交班 HandService：权限病区、班次列表/模板解析、创建拟稿只纳入在院病人。
 * 直接测 Service，不启 HTTP/DB。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandServiceTest {

	@Mock
	lateinit var hands: HandJdbcRepository

	@Mock
	lateinit var tpls: HandShiftTplJdbcRepository

	@Mock
	lateinit var models: HandPatientModelJdbcRepository

	@Mock
	lateinit var beds: BedJdbcRepository

	@Mock
	lateinit var bedService: BedService

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var focus: HandFocusAggregator

	lateinit var service: HandService

	private val nk1 = ward(1, "NK1W", "NK0101", "内科一病区", "NK")
	private val nk2 = ward(2, "NK2W", "NK0102", "内科二病区", "NK")
	private val fck1 = ward(3, "FCK1W", "FCK0101", "妇产科病区", "FCK")

	@BeforeEach
	fun setUp() {
		val mapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
		val modelResolver = HandPatientModelResolver(
			com.ljq.nursing.common.jsonata.JsonataEval(mapper),
		)
		val wardScope = WardScope(beds)
		val templateService = HandShiftTemplateService(tpls, wardScope)
		val focusQuery = com.ljq.nursing.modules.handover.application.query.HandFocusQuerySupport(
			hands, templateService, wardScope, focus,
		)
		service = HandService(
			hands, models, modelResolver, templateService, wardScope, bedService, realtime, focus, focusQuery,
		)
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1, nk2, fck1))
		whenever(models.findEnabledModels()).thenReturn(emptyMap())
		whenever(models.findEnabledRules(any())).thenReturn(emptyList())
		whenever(tpls.findByWard(any(), any())).thenReturn(emptyList())
		whenever(tpls.findGlobal(any())).thenReturn(listOf(dayTpl()))
		whenever(focus.windowOfShift(any(), anyOrNull(), anyOrNull())).thenReturn(
			HandFocusAggregator.Window(
				LocalDateTime.of(2026, 9, 14, 8, 0),
				LocalDateTime.of(2026, 9, 14, 16, 0),
				HandFocusAggregator.SOURCE_SNAPSHOT,
			),
		)
		whenever(focus.aggregate(any(), any())).thenReturn(
			HandFocusAggregator.AggregateResult(emptyList(), 0),
		)
		whenever(hands.updateShiftSummary(any(), any(), any(), any(), any())).thenReturn(1)
		whenever(hands.updatePatientNotes(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any())).thenReturn(1)
		whenever(hands.updatePatientNotesBatch(any(), any(), any(), any())).thenAnswer { invocation ->
			val rows = invocation.getArgument<Collection<HandJdbcRepository.PatientNotesUpdate>>(0)
			IntArray(rows.size) { 1 }
		}
		whenever(hands.markSubmitted(any(), any(), any(), any())).thenReturn(1)
		whenever(hands.markAccepted(any(), any(), any(), any())).thenReturn(1)
		whenever(hands.markCancelled(any(), any(), any(), any())).thenReturn(1)
	}

	@Test
	fun `updateSummary first save returns created true`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(updateTime = null),
		)

		val res = service.updateSummary(
			nurseNk1(),
			10L,
			UpdateHandShiftRequest(summary = "病区平稳"),
		)

		assertTrue(res.created)
		assertEquals("护士", res.updateName)
		verify(hands).updateShiftSummary(eq(10L), eq("病区平稳"), eq("NNK1W1"), eq("护士"), any())
	}

	@Test
	fun `updateSummary subsequent save returns created false`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 10, 0),
				updateName = "护士",
			),
		)

		val res = service.updateSummary(
			nurseNk1(),
			10L,
			UpdateHandShiftRequest(summary = "补充综述"),
		)

		assertFalse(res.created)
	}

	@Test
	fun `getDetail returns model fields from config`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY"),
		)
		whenever(hands.findPatients(10L)).thenReturn(
			listOf(patientRow(3, 10).copy(modelCode = "SBAR")),
		)
		whenever(models.findAllModels()).thenReturn(
			listOf(
				HandPatientModelJdbcRepository.ModelManageRow(
					id = 2,
					code = "SBAR",
					name = "SBAR 重点交班",
					fieldsJson = """[{"code":"situation","required":true},{"code":"background","required":false}]""",
					defaultJson = null,
					sortOrder = 20,
					enabled = 1,
				),
			),
		)

		val detail = service.getDetail(nurseNk1(), 10L)

		assertEquals(listOf("situation", "background"), detail.patients[0].modelFields.map { it.code })
		assertTrue(detail.patients[0].modelFields[0].required)
		assertFalse(detail.patients[0].modelFields[1].required)
	}

	@Test
	fun `saveShift rejects blank required field`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 9, 0),
			),
		)
		whenever(hands.findPatients(10L)).thenReturn(
			listOf(patientRow(3, 10).copy(modelCode = "SBAR")),
		)
		whenever(models.findAllModels()).thenReturn(
			listOf(
				HandPatientModelJdbcRepository.ModelManageRow(
					id = 2,
					code = "SBAR",
					name = "SBAR 重点交班",
					fieldsJson = """[{"code":"situation","required":true}]""",
					defaultJson = null,
					sortOrder = 20,
					enabled = 1,
				),
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.saveShift(
				nurseNk1(),
				10L,
				SaveHandShiftRequest(
					summary = "病区平稳",
					patients = listOf(SaveHandPatientItem(id = 3)),
				),
			)
		}

		assertTrue(ex.message!!.contains("必填"))
	}

	@Test
	fun `saveShift rejects overlong field`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 9, 0),
			),
		)
		whenever(hands.findPatients(10L)).thenReturn(listOf(patientRow(3, 10)))

		val ex = assertThrows(BizException::class.java) {
			service.saveShift(
				nurseNk1(),
				10L,
				SaveHandShiftRequest(
					summary = "本班平稳",
					patients = listOf(
						SaveHandPatientItem(id = 3L, focusNote = "x".repeat(2001)),
					),
				),
			)
		}

		assertTrue(ex.message!!.contains("2000"))
		verify(hands, never()).updatePatientNotesBatch(any(), any(), any(), any())
	}

	@Test
	fun `updatePatient writes notes instead of leaving them null`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY"),
		)
		whenever(hands.findPatient(3L)).thenReturn(patientRow(3, 10))

		val res = service.updatePatient(
			nurseNk1(),
			10L,
			3L,
			UpdateHandPatientRequest(
				included = true,
				focusNote = "夜间观察血压",
				situation = null,
				background = null,
				assessment = null,
				recommendation = null,
				todoText = "晨间复测",
			),
		)

		assertTrue(res.created)
		verify(hands).updatePatientNotes(
			eq(3L),
			eq(1),
			eq("夜间观察血压"),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			eq("晨间复测"),
			eq("NNK1W1"),
			eq("护士"),
			any(),
		)
	}

	@Test
	fun `listShifts ward outside scope is forbidden`() {
		val ex = assertThrows(BizException::class.java) {
			service.listShifts(nurseNk1(), "FCK0101", "2026-09-14")
		}
		assertTrue(ex.message!!.contains("无权"))
		verify(hands, never()).findShifts(any(), any())
	}

	@Test
	fun `createDraft ward outside scope is forbidden`() {
		val ex = assertThrows(BizException::class.java) {
			service.createDraft(
				nurseNk1(),
				CreateHandShiftRequest(wardCode = "FCK0101", shiftDate = "2026-09-14", shiftType = "DAY"),
			)
		}
		assertTrue(ex.message!!.contains("无权"))
		verify(hands, never()).insertShift(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `listShifts allowed ward queries only that ward codes`() {
		val date = LocalDate.of(2026, 9, 14)
		val shift = shiftRow(id = 10, wardCode = "NK0101", shiftDate = date, shiftType = "DAY")
		whenever(hands.findShifts(eq("NK1W"), eq(date))).thenReturn(listOf(shift))
		whenever(hands.findShifts(eq("NK0101"), eq(date))).thenReturn(listOf(shift))

		val result = service.listShifts(nurseNk1(), "NK0101", "2026-09-14")

		assertEquals(1, result.size)
		assertEquals(10L, result[0].id)
		assertEquals("NK0101", result[0].wardCode)
		assertEquals("白班", result[0].shiftTypeName)
		verify(hands).findShifts(eq("NK1W"), eq(date))
		verify(hands).findShifts(eq("NK0101"), eq(date))
		verify(hands, never()).findShifts(eq("NK2W"), any())
		verify(hands, never()).findShifts(eq("FCK0101"), any())
	}

	@Test
	fun `createDraft only includes on-bed visits of this ward`() {
		val date = LocalDate.of(2026, 9, 14)
		val onBed = visitSnap(101, "陈勇", VisitStatuses.IN, nurseLevel = "II", dangerLevel = null)
		val discharged = visitSnap(102, "已出院", VisitStatuses.OUT, nurseLevel = "I", dangerLevel = null)
		val wardOut = visitSnap(103, "出病区", VisitStatuses.WARD_OUT, nurseLevel = "II", dangerLevel = null)
		whenever(hands.findActiveShift(any(), eq(date), eq("DAY"))).thenReturn(null)
		whenever(hands.findVisitsForWard(any())).thenReturn(listOf(onBed, discharged, wardOut))
		whenever(hands.insertShift(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
			.thenReturn(88L)
		whenever(hands.findShift(88L)).thenReturn(
			shiftRow(id = 88, wardCode = "NK0101", shiftDate = date, shiftType = "DAY", inCount = 1),
		)
		whenever(hands.findPatients(88L)).thenReturn(emptyList())

		val detail = service.createDraft(
			nurseNk1(),
			CreateHandShiftRequest(wardCode = "NK0101", shiftDate = "2026-09-14", shiftType = "DAY"),
		)

		assertEquals(88L, detail.shift.id)
		verify(hands).findVisitsForWard(
			check { codes ->
				assertEquals(setOf("NK1W", "NK0101"), codes.toSet())
			},
		)
		verify(hands).insertShift(
			eq("NK0101"),
			eq("内科一病区"),
			eq(date),
			eq("DAY"),
			eq("NNK1W1"),
			eq("护士"),
			check { summary ->
				assertTrue(summary.contains("在院1人"))
				assertTrue(summary.contains("重点关注0人"))
			},
			eq(1),
			eq(0),
			eq(0),
			any(),
			eq("NNK1W1"),
			eq("护士"),
		)
		val rows = argumentCaptor<Collection<HandJdbcRepository.PatientInsert>>()
		verify(hands, times(1)).insertPatients(
			eq(88L), rows.capture(), any(), eq("NNK1W1"), eq("护士"),
		)
		assertEquals(1, rows.firstValue.size)
		assertEquals(onBed, rows.firstValue.single().visit)
		assertEquals("IN_WARD", rows.firstValue.single().category)
		assertEquals(1, rows.firstValue.single().sortOrder)
	}

	@Test
	fun `createDraft skips visits without cureNo`() {
		val date = LocalDate.of(2026, 9, 14)
		val withCure = visitSnap(201, "有诊疗号", VisitStatuses.IN, nurseLevel = "II", dangerLevel = null)
		val noCure = visitSnap(202, "无诊疗号", VisitStatuses.IN, nurseLevel = "I", dangerLevel = null)
			.copy(cureNo = null)
		val blankCure = visitSnap(203, "空诊疗号", VisitStatuses.IN, nurseLevel = "I", dangerLevel = null)
			.copy(cureNo = "  ")
		whenever(hands.findActiveShift(any(), eq(date), eq("DAY"))).thenReturn(null)
		whenever(hands.findVisitsForWard(any())).thenReturn(listOf(withCure, noCure, blankCure))
		whenever(hands.insertShift(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
			.thenReturn(99L)
		whenever(hands.findShift(99L)).thenReturn(
			shiftRow(id = 99, wardCode = "NK0101", shiftDate = date, shiftType = "DAY", inCount = 1),
		)
		whenever(hands.findPatients(99L)).thenReturn(emptyList())

		service.createDraft(
			nurseNk1(),
			CreateHandShiftRequest(wardCode = "NK0101", shiftDate = "2026-09-14", shiftType = "DAY"),
		)

		val rows = argumentCaptor<Collection<HandJdbcRepository.PatientInsert>>()
		verify(hands, times(1)).insertPatients(eq(99L), rows.capture(), any(), any(), any())
		assertEquals(listOf(withCure), rows.firstValue.map { it.visit })
	}


	@Test
	fun `createDraft counts critical on-bed patients`() {
		val date = LocalDate.of(2026, 9, 14)
		val normal = visitSnap(1, "普通", VisitStatuses.IN, nurseLevel = "II", dangerLevel = null)
		val danger = visitSnap(2, "病危", VisitStatuses.IN, nurseLevel = "I", dangerLevel = "DANGER")
		val special = visitSnap(3, "特护", VisitStatuses.WARD_IN, nurseLevel = "SPECIAL", dangerLevel = null)
		whenever(hands.findActiveShift(any(), eq(date), eq("DAY"))).thenReturn(null)
		whenever(hands.findVisitsForWard(any())).thenReturn(listOf(normal, danger, special))
		whenever(hands.insertShift(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
			.thenReturn(99L)
		whenever(hands.findShift(99L)).thenReturn(
			shiftRow(id = 99, wardCode = "NK0101", shiftDate = date, shiftType = "DAY", inCount = 3, criticalCount = 2),
		)
		whenever(hands.findPatients(99L)).thenReturn(emptyList())

		service.createDraft(
			adminUser(),
			CreateHandShiftRequest(wardCode = "NK1W", shiftDate = "2026-09-14", shiftType = "DAY"),
		)

		verify(hands).insertShift(
			eq("NK0101"),
			any(),
			eq(date),
			eq("DAY"),
			any(),
			any(),
			check { summary ->
				assertTrue(summary.contains("在院3人"))
				assertTrue(summary.contains("重点关注2人"))
			},
			eq(3),
			eq(0),
			eq(2),
			any(),
			any(),
			any(),
		)
		val rows = argumentCaptor<Collection<HandJdbcRepository.PatientInsert>>()
		verify(hands, times(1)).insertPatients(eq(99L), rows.capture(), any(), any(), any())
		assertEquals(3, rows.firstValue.size)
		assertEquals(listOf(1, 2, 3), rows.firstValue.map { it.sortOrder })
	}

	@Test
	fun `requireWardAccess ignores case for scope ward code`() {
		val date = LocalDate.of(2026, 9, 14)
		whenever(hands.findShifts(any(), eq(date))).thenReturn(emptyList())

		val result = service.listShifts(
			nurseNk1(),
			"nk0101",
			"2026-09-14",
		)

		assertTrue(result.isEmpty())
		verify(hands).findShifts(eq("NK1W"), eq(date))
		verify(hands).findShifts(eq("NK0101"), eq(date))
	}

	@Test
	fun `allowedWards matches scope case-insensitively`() {
		val date = LocalDate.of(2026, 9, 14)
		whenever(hands.findShifts(any(), eq(date))).thenReturn(emptyList())

		val result = service.listShifts(
			nurseNk1LowerScope(),
			"NK0101",
			"2026-09-14",
		)

		assertTrue(result.isEmpty())
		verify(hands).findShifts(eq("NK1W"), eq(date))
	}

	@Test
	fun `saveShift writes summary and only changed patient rows`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 9, 0),
			),
		)
		whenever(hands.findPatients(10L)).thenReturn(
			listOf(patientRow(3, 10), patientRow(4, 10)),
		)

		val res = service.saveShift(
			nurseNk1(),
			10L,
			SaveHandShiftRequest(
				summary = "本班平稳",
				patients = listOf(
					SaveHandPatientItem(id = 3L, focusNote = "重点观察血压"),
				),
			),
		)

		assertEquals(1, res.patientCount)
		assertFalse(res.created)
		verify(hands).updateShiftSummary(eq(10L), eq("本班平稳"), eq("NNK1W1"), eq("护士"), any())
		val updates = argumentCaptor<Collection<HandJdbcRepository.PatientNotesUpdate>>()
		verify(hands, times(1)).updatePatientNotesBatch(
			updates.capture(), eq("NNK1W1"), eq("护士"), any(),
		)
		assertEquals(listOf(3L), updates.firstValue.map { it.id })
		assertEquals("重点观察血压", updates.firstValue.single().focusNote)
		assertEquals(1, updates.firstValue.single().included)
		verify(hands, never()).updatePatientNotes(
			any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), any(),
		)
	}

	@Test
	fun `saveShift batches all changed rows and resolves omitted fields`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 9, 0),
			),
		)
		val first = patientRow(3, 10).copy(focusNote = "旧要点", situation = "现状三")
		val second = patientRow(4, 10).copy(focusNote = "要点四", situation = "现状四")
		whenever(hands.findPatients(10L)).thenReturn(listOf(first, second))

		val result = service.saveShift(
			nurseNk1(),
			10L,
			SaveHandShiftRequest(
				summary = "本班平稳",
				patients = listOf(
					SaveHandPatientItem(id = 3L, focusNote = "新要点"),
					SaveHandPatientItem(id = 4L, included = false, situation = "新现状"),
				),
			),
		)

		assertEquals(2, result.patientCount)
		val updates = argumentCaptor<Collection<HandJdbcRepository.PatientNotesUpdate>>()
		verify(hands, times(1)).updatePatientNotesBatch(updates.capture(), any(), any(), any())
		assertEquals(listOf(3L, 4L), updates.firstValue.map { it.id })
		assertEquals("新要点", updates.firstValue.toList()[0].focusNote)
		assertEquals("现状三", updates.firstValue.toList()[0].situation)
		assertEquals("要点四", updates.firstValue.toList()[1].focusNote)
		assertEquals("新现状", updates.firstValue.toList()[1].situation)
		assertEquals(0, updates.firstValue.toList()[1].included)
	}

	@Test
	fun `saveShift conflicts when batch update only partially succeeds`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(
				updateTime = LocalDateTime.of(2026, 3, 15, 9, 0),
			),
		)
		whenever(hands.findPatients(10L)).thenReturn(listOf(patientRow(3, 10), patientRow(4, 10)))
		whenever(hands.updatePatientNotesBatch(any(), any(), any(), any())).thenReturn(intArrayOf(1, 0))

		val ex = assertThrows(BizException::class.java) {
			service.saveShift(
				nurseNk1(),
				10L,
				SaveHandShiftRequest(
					summary = "本班平稳",
					patients = listOf(SaveHandPatientItem(id = 3L), SaveHandPatientItem(id = 4L)),
				),
			)
		}

		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
		verify(realtime, never()).handoverChanged(any(), any(), any(), anyOrNull())
	}

	@Test
	fun `createDraft treats literal ordinary danger as non-danger`() {
		val date = LocalDate.of(2026, 9, 14)
		val normal = visitSnap(301, "普通", VisitStatuses.IN, nurseLevel = "II", dangerLevel = "普通")
		whenever(hands.findActiveShift(any(), eq(date), eq("DAY"))).thenReturn(null)
		whenever(hands.findVisitsForWard(any())).thenReturn(listOf(normal))
		whenever(hands.insertShift(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
			.thenReturn(77L)
		whenever(hands.findShift(77L)).thenReturn(
			shiftRow(id = 77, wardCode = "NK0101", shiftDate = date, shiftType = "DAY", inCount = 1),
		)
		whenever(hands.findPatients(77L)).thenReturn(emptyList())
		whenever(models.findEnabledModels()).thenReturn(
			mapOf(
				"NORMAL" to HandPatientModelJdbcRepository.ModelRow(
					code = "NORMAL",
					name = "普通交班",
					fieldsJson = "[]",
					defaultJson = """{"focus_note":"普通默认文案"}""",
				),
				"SBAR" to HandPatientModelJdbcRepository.ModelRow(
					code = "SBAR",
					name = "SBAR",
					fieldsJson = "[]",
					defaultJson = "{}",
				),
			),
		)
		whenever(models.findEnabledRules(any())).thenReturn(
			listOf(
				HandPatientModelJdbcRepository.RuleRow(
					"SBAR",
					100,
					"""nurseLevel = "SPECIAL" or ${'$'}contains(riskTags, "危") or ${'$'}contains(riskTags, "重")""",
					"",
				),
				HandPatientModelJdbcRepository.RuleRow("NORMAL", 10, "true", ""),
			),
		)

		service.createDraft(
			adminUser(),
			CreateHandShiftRequest(wardCode = "NK1W", shiftDate = "2026-09-14", shiftType = "DAY"),
		)

		val rows = argumentCaptor<Collection<HandJdbcRepository.PatientInsert>>()
		verify(hands).insertPatients(eq(77L), rows.capture(), any(), any(), any())
		assertEquals(normal, rows.firstValue.single().visit)
		assertEquals("NORMAL", rows.firstValue.single().modelCode)
		assertEquals("普通默认文案", rows.firstValue.single().focusNote)
	}


	@Test
	fun `saveShift rejects overlong summary`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY"))
		val ex = assertThrows(BizException::class.java) {
			service.saveShift(nurseNk1(), 10L, SaveHandShiftRequest(summary = "x".repeat(2001)))
		}
		assertEquals(com.ljq.nursing.common.api.ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("2000"))
		verify(hands, never()).updateShiftSummary(any(), any(), any(), any(), any())
	}

	@Test
	fun `submit conflicts when status changed concurrently`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY"))
		whenever(hands.markSubmitted(any(), any(), any(), any())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) { service.submit(nurseNk1(), 10L) }
		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `accept conflicts when already accepted concurrently`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(status = "SUBMITTED"),
		)
		whenever(hands.markAccepted(any(), any(), any(), any())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) { service.accept(nurseNk1(), 10L) }
		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `cancel conflicts when accepted concurrently`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(
			shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY").copy(status = "SUBMITTED"),
		)
		whenever(hands.markCancelled(any(), any(), any(), any())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) { service.cancel(nurseNk1(), 10L) }
		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `saveShift conflicts when cancelled concurrently`() {
		whenever(beds.findEnabledWards()).thenReturn(listOf(nk1))
		whenever(hands.findShift(10L)).thenReturn(shiftRow(10, "NK0101", LocalDate.of(2026, 3, 15), "DAY"))
		whenever(hands.updateShiftSummary(any(), any(), any(), any(), any())).thenReturn(0)
		val ex = assertThrows(BizException::class.java) {
			service.saveShift(nurseNk1(), 10L, SaveHandShiftRequest(summary = "病区平稳"))
		}
		assertEquals(com.ljq.nursing.common.api.ApiCodes.CONFLICT, ex.code)
		verify(hands, never()).updatePatientNotesBatch(any(), any(), any(), any())
	}

	private fun adminUser() = LoginUser(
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

	private fun nurseNk1() = LoginUser(
		id = 2,
		empNo = "NNK1W1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("handover:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
	)

	private fun nurseNk1LowerScope() = LoginUser(
		id = 3,
		empNo = "NNK1W2",
		name = "护士2",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("handover:view"),
		dataScope = DataScope(all = false, wards = listOf("nk1w"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "内科一病区",
	)

	private fun ward(
		id: Long,
		code: String,
		his: String,
		name: String,
		parentCode: String,
	) = BedJdbcRepository.WardRow(
		id = id,
		code = code,
		hisCode = his,
		name = name,
		parentId = 10,
		parentCode = parentCode,
		parentName = parentCode,
	)

	private fun dayTpl() = HandShiftTplJdbcRepository.TplRow(
		id = 1,
		scope = "GLOBAL",
		wardCode = "",
		code = "DAY",
		name = "白班",
		sortOrder = 1,
		startTime = "08:00",
		endTime = "16:00",
		enabled = 1,
	)

	private fun shiftRow(
		id: Long,
		wardCode: String,
		shiftDate: LocalDate,
		shiftType: String,
		inCount: Int = 0,
		criticalCount: Int = 0,
	) = HandJdbcRepository.ShiftRow(
		id = id,
		wardCode = wardCode,
		wardName = "内科一病区",
		shiftDate = shiftDate,
		shiftType = shiftType,
		status = "DRAFT",
		fromEmpNo = "NNK1W1",
		fromName = "护士",
		toEmpNo = null,
		toName = null,
		submitTime = null,
		acceptTime = null,
		summary = "",
		inCount = inCount,
		outCount = 0,
		criticalCount = criticalCount,
	)

	private fun patientRow(id: Long, shiftId: Long) = HandJdbcRepository.PatientRow(
		id = id,
		shiftId = shiftId,
		visitId = 101,
		cureNo = "C101",
		bedNo = "01",
		patientName = "张三",
		sex = "男",
		ageText = "40岁",
		nurseLevel = "I",
		dangerLevel = null,
		diagnosis = "高血压",
		category = "IN_WARD",
		modelCode = null,
		sortOrder = 1,
		included = 1,
		focusNote = null,
		situation = null,
		background = null,
		assessment = null,
		recommendation = null,
		todoText = null,
		riskTags = null,
	)

	private fun visitSnap(
		visitId: Long,
		name: String,
		status: String,
		nurseLevel: String?,
		dangerLevel: String?,
	) = HandJdbcRepository.VisitSnap(
		visitId = visitId,
		patientId = "P$visitId",
		hisVisitId = "H$visitId",
		cureNo = "C$visitId",
		bedNo = "0$visitId",
		name = name,
		sex = "男",
		ageText = "40岁",
		nurseLevel = nurseLevel,
		dangerLevel = dangerLevel,
		diagnosis = "高血压",
		riskTags = "",
		status = status,
	)
}
