package com.ljq.nursing.modules.sheetassessment.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bedside.application.PreparedStep
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheet.infra.SheetUsageJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SaveSheetAssessmentDraftRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentChildRecordRequest
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SubmitSheetAssessmentRequest
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec
import com.ljq.nursing.modules.sheetassessment.application.access.SheetAssessmentAccess
import com.ljq.nursing.modules.sheetassessment.application.details.SheetAssessmentDetails
import com.ljq.nursing.modules.sheetassessment.application.persist.SheetAssessmentPersist
import com.ljq.nursing.modules.sheetassessment.application.query.SheetAssessmentQuery
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.application.exec.PreparedBloodStep
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.SimpleTransactionStatus
import java.math.BigDecimal
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SheetAssessmentServiceTest {

	@Mock
	lateinit var records: SheetAssessmentJdbcRepository

	@Mock
	lateinit var sheets: SheetJdbcRepository

	@Mock
	lateinit var careRuleEngine: CareRuleEngine

	@Mock
	lateinit var careMeasures: CareMeasureSelectionService

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var nurseTasks: com.ljq.nursing.modules.nursetask.application.NurseTaskService

	@Mock
	lateinit var bedsideSteps: com.ljq.nursing.modules.bedside.application.BedsideStepService

	@Mock
	lateinit var bedsideWorks: com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository

	@Mock
	lateinit var transfusions: com.ljq.nursing.modules.transfusion.application.TransfusionExecService

	@Mock
	lateinit var sheetUsage: SheetUsageJdbcRepository

	@Mock
	lateinit var visits: AllergyJdbcRepository

	@Mock
	lateinit var wardScope: com.ljq.nursing.modules.bed.application.WardDataScope

	@Mock
	lateinit var transactionManager: PlatformTransactionManager

	@Mock
	lateinit var flowSheets: FlowSheetReference

	lateinit var service: SheetAssessmentService

	private val objectMapper = jacksonObjectMapper()
	private val detailsCodec = SheetAssessmentDetailsCodec(objectMapper)

	@BeforeEach
	fun setUp() {
		whenever(transactionManager.getTransaction(any())).thenReturn(SimpleTransactionStatus())
		whenever(careRuleEngine.consumeRuleFailures()).thenReturn(emptyList())
		whenever(bedsideSteps.prepareLinkedSheetWork(any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull())).thenReturn(null)
		// 条件更新默认命中 1 行（真实库更新成功的语义）；并发冲突用例单独打桩 0。
		whenever(records.updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())).thenReturn(1)
		whenever(records.archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())).thenReturn(1)
		val access = SheetAssessmentAccess(sheets, visits, wardScope, flowSheets)
		val details = SheetAssessmentDetails(detailsCodec)
		val requiredFields = SheetAssessmentRequiredFields(sheets, objectMapper)
		val query = SheetAssessmentQuery(records, sheets, details, access, flowSheets)
		val persistWriter = SheetAssessmentPersist(
			records, sheets, objectMapper, details, requiredFields, careRuleEngine, careMeasures, realtime,
			nurseTasks, bedsideSteps, bedsideWorks, transfusions, sheetUsage, access,
			SheetAssessmentSubSheetPersist(records, sheets, objectMapper, details, requiredFields),
			transactionManager,
		)
		service = SheetAssessmentService(
			query,
			persistWriter,
			access,
			SheetAssessmentDraftSupport(records, sheets, detailsCodec, objectMapper),
			realtime,
			records,
			transactionManager,
		)
		whenever(visits.findVisitByCureNo(any())).thenReturn(
			AllergyJdbcRepository.VisitContext(
				visitId = 101L,
				patientId = "P1",
				medicalRecordNo = "MR1",
				cureNo = "C1",
				wardCode = "W1",
			),
		)
	}

	@Test
	fun `list rejects blank cureNo`() {
		val ex = assertThrows(BizException::class.java) {
			service.list(admin(), "  ")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `list rejects from after to`() {
		val from = Instant.parse("2026-03-10T00:00:00Z")
		val to = Instant.parse("2026-03-01T00:00:00Z")
		val ex = assertThrows(BizException::class.java) {
			service.list(admin(), "C1", from = from, to = to)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `list passes time range to repository`() {
		val from = Instant.parse("2026-03-01T00:00:00Z")
		val to = Instant.parse("2026-03-03T23:59:59Z")
		whenever(records.findByCureNo(eq("C1"), eq(null), eq(null), eq(from), eq(to), eq(false)))
			.thenReturn(emptyList())

		val out = service.list(admin(), "C1", from = from, to = to)
		assertTrue(out.isEmpty())
		verify(records).findByCureNo(eq("C1"), eq(null), eq(null), eq(from), eq(to), eq(false))
	}

	@Test
	fun `assess scope excludes assess hidden sheets`() {
		whenever(records.findByCureNo(eq("C1"), eq(null), eq(null), eq(null), eq(null), eq(false)))
			.thenReturn(
				listOf(
					recordRow(status = 1).copy(id = "P1", sheetCode = "IO_RECORD"),
					recordRow(status = 1).copy(id = "C1REC", sheetCode = "IO_ITEM_RECORD_CHILD"),
				),
			)
		whenever(sheets.findSheetsByCodes(any())).thenReturn(
			listOf(
				sheetRow("IO_RECORD").copy(recordVisible = 1),
				sheetRow("IO_ITEM_RECORD_CHILD").copy(name = "????", assessHidden = 1),
			),
		)
		whenever(sheets.findLookupEnabled()).thenReturn(emptyList())

		val out = service.list(admin(), "C1", scope = "ASSESS")

		assertEquals(1, out.size)
		assertEquals("P1", out[0].id)
		assertEquals("IO_RECORD", out[0].sheetCode)
	}

	@Test
	fun `record scope returns record visible sheets even when assess hidden`() {
		whenever(records.findByCureNo(eq("C1"), eq("NURSE_RECORD"), anyOrNull(), anyOrNull(), anyOrNull(), eq(true)))
			.thenReturn(listOf(recordRow(status = 2).copy(id = "R1", sheetCode = "NURSE_RECORD")))
		val row = sheetRow("NURSE_RECORD").copy(recordVisible = 1, assessHidden = 1)
		whenever(sheets.findSheetsByCodes(any())).thenReturn(listOf(row))
		whenever(sheets.findLookupEnabled()).thenReturn(listOf(row))

		val out = service.list(
			admin(),
			"C1",
			sheetCode = "NURSE_RECORD",
			includeDetails = true,
			scope = "RECORD",
		)

		assertEquals(listOf("R1"), out.map { it.id })
	}

	@Test
	fun `record scope requires record permission`() {
		val ex = assertThrows(BizException::class.java) {
			service.list(nurse(listOf(PermissionCodes.CLINICAL_ASSESS)), "C1", scope = "RECORD")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(records, never()).findByCureNo(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `flow mounted sheet accepts bedside permission`() {
		whenever(flowSheets.referenced("TRANSFUSION_RECORD")).thenReturn(true)
		whenever(records.findByCureNo(eq("C1"), eq("TRANSFUSION_RECORD"), anyOrNull(), anyOrNull(), anyOrNull(), eq(false)))
			.thenReturn(emptyList())

		val out = service.list(
			nurse(listOf(PermissionCodes.CLINICAL_BEDSIDE)),
			"C1",
			sheetCode = "TRANSFUSION_RECORD",
		)

		assertTrue(out.isEmpty())
		verify(records).findByCureNo(eq("C1"), eq("TRANSFUSION_RECORD"), anyOrNull(), anyOrNull(), anyOrNull(), eq(false))
	}

	@Test
	fun `unmounted record sheet still requires record permission`() {
		whenever(flowSheets.referenced("TRANSFUSION_RECORD")).thenReturn(false)
		whenever(sheets.findLookupEnabled())
			.thenReturn(listOf(sheetRow("TRANSFUSION_RECORD").copy(recordVisible = 1)))

		val ex = assertThrows(BizException::class.java) {
			service.list(nurse(listOf(PermissionCodes.CLINICAL_BEDSIDE)), "C1", sheetCode = "TRANSFUSION_RECORD")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `assess and task permissions cannot open record visible sheet`() {
		whenever(flowSheets.referenced("NURSE_RECORD")).thenReturn(false)
		whenever(sheets.findLookupEnabled())
			.thenReturn(listOf(sheetRow("NURSE_RECORD").copy(recordVisible = 1, assessHidden = 0)))

		val ex = assertThrows(BizException::class.java) {
			service.list(
				nurse(listOf(PermissionCodes.CLINICAL_ASSESS, PermissionCodes.CLINICAL_TASKS)),
				"C1",
				sheetCode = "NURSE_RECORD",
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("护理记录"))
		verify(records, never()).findByCureNo(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `assess permission opens record invisible sheet`() {
		whenever(flowSheets.referenced("ADM")).thenReturn(false)
		whenever(sheets.findLookupEnabled())
			.thenReturn(listOf(sheetRow("ADM").copy(recordVisible = 0, assessHidden = 0)))
		whenever(records.findByCureNo(eq("C1"), eq("ADM"), anyOrNull(), anyOrNull(), anyOrNull(), eq(false)))
			.thenReturn(emptyList())

		val out = service.list(nurse(listOf(PermissionCodes.CLINICAL_ASSESS)), "C1", sheetCode = "ADM")

		assertTrue(out.isEmpty())
	}

	@Test
	fun `saveDraft first insert requires cureNo`() {
		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					sheetCode = "ADM",
					cureNo = "  ",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `saveDraft update rejects archived`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 2))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					id = "R1",
					sheetCode = "ADM",
					patientId = "P1",
					cureNo = "C1",
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `saveDraft first insert dual-writes details and details_json`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val idVo = service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				visitId = "101",
				details = mapOf(
					"f1" to SheetAssessmentDetailCellVo(value = "1", text = "?", score = BigDecimal.ONE),
				),
			),
			admin(),
		)

		assertEquals(32, idVo.id.length)
		verify(records).insertRecord(
			eq(idVo.id),
			eq("ADM"),
			eq("P1"),
			eq("101"),
			eq("C1"),
			anyOrNull(),
			eq(null),
			any(),
			eq(1),
			eq(null),
			eq(null),
			eq(null),
			org.mockito.kotlin.check { json ->
				assertTrue(json.contains("\"f1\""))
				assertTrue(json.contains("?"))
			},
			any(),
		)
		verify(records).replaceDetails(eq(idVo.id), any(), any())
		verify(transactionManager).getTransaction(
			org.mockito.kotlin.argThat<org.springframework.transaction.TransactionDefinition> {
				isolationLevel == TransactionDefinition.ISOLATION_READ_COMMITTED
			},
		)
	}

	@Test
	fun `saveDraft first insert derives patient and visit from cureNo`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val idVo = service.saveDraft(
			SaveSheetAssessmentDraftRequest(sheetCode = "ADM", cureNo = "C1"),
			admin(),
		)

		verify(records).insertRecord(
			eq(idVo.id), eq("ADM"), eq("P1"), eq("101"), eq("C1"),
			anyOrNull(), eq(null), any(), eq(1), eq(null), eq(null), eq(null), anyOrNull(), any(),
		)
	}

	@Test
	fun `submit first insert derives patient and visit from cureNo`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val idVo = service.submit(
			SubmitSheetAssessmentRequest(sheetCode = "ADM", cureNo = "C1"),
			admin(),
		)

		verify(records).insertRecord(
			eq(idVo.id), eq("ADM"), eq("P1"), eq("101"), eq("C1"),
			anyOrNull(), any(), any(), eq(2), eq("Admin"), eq("SuperAdmin"), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `submit rejects missing required fields before linkage and transaction`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = "{}").copy(sheetCode = "ASSESS_PAIN"),
		)
		whenever(sheets.findItems("ASSESS_PAIN")).thenReturn(
			listOf(requiredItem("SITE", "疼痛部位"), requiredItem("NRS", "NRS评分")),
		)

		val ex = assertThrows(BizException::class.java) {
			service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("必填项不能为空"))
		assertTrue(ex.message!!.contains("疼痛部位"))
		assertTrue(ex.message!!.contains("NRS评分"))
		verify(bedsideSteps, never()).prepareLinkedSheetWork(any(), any(), anyOrNull(), any(), any(), any(), anyOrNull())
		verify(transactionManager, never()).getTransaction(any())
	}

	@Test
	fun `submit accepts required values and skips conditionally hidden required item`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(
				status = 1,
				detailsJson = """{"SITE":{"value":"胸部"},"NRS":{"value":"0","text":"无痛"}}""",
			).copy(sheetCode = "ASSESS_PAIN"),
		)
		whenever(sheets.findItems("ASSESS_PAIN")).thenReturn(
			listOf(
				requiredItem("SITE", "疼痛部位"),
				requiredItem("NRS", "NRS评分"),
				requiredItem("MEASURES", "处理措施").copy(
					uiExpr = "SELECT CASE WHEN @Item.NRS.Value != '0' THEN 1 ELSE 0 END AS visible",
					extProperties = """{"Required":1,"HideClear":1}""",
				),
			),
		)

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1"), admin())

		assertEquals("R1", idVo.id)
		verify(records).archive(
			eq("R1"), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `submit validates final details after merge patch`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"SITE":{"value":"胸部"}}""")
				.copy(sheetCode = "ASSESS_PAIN"),
		)
		whenever(sheets.findItems("ASSESS_PAIN")).thenReturn(listOf(requiredItem("SITE", "疼痛部位")))

		val ex = assertThrows(BizException::class.java) {
			service.submit(
				SubmitSheetAssessmentRequest(
					id = "R1",
					detailsMerge = true,
					details = mapOf("SITE" to SheetAssessmentDetailCellVo(value = " ")),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("疼痛部位"))
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft allows missing required fields`() {
		whenever(sheets.findSheet("ASSESS_PAIN")).thenReturn(sheetRow("ASSESS_PAIN"))
		whenever(sheets.findItems("ASSESS_PAIN")).thenReturn(listOf(requiredItem("SITE", "疼痛部位")))

		val idVo = service.saveDraft(
			SaveSheetAssessmentDraftRequest(sheetCode = "ASSESS_PAIN", cureNo = "C1"),
			admin(),
		)

		assertEquals(32, idVo.id.length)
		verify(records).insertRecord(
			eq(idVo.id), eq("ASSESS_PAIN"), eq("P1"), eq("101"), eq("C1"),
			anyOrNull(), eq(null), any(), eq(1), eq(null), eq(null), eq(null), anyOrNull(), any(),
		)
	}

	@Test
	fun `submit rejects missing child required fields before parent linkage`() {
		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = "{}"))
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(sheets.findItems("CHILD")).thenReturn(listOf(requiredItem("CONTENT", "记录内容", "CHILD")))
		whenever(records.findByIds(listOf(childId))).thenReturn(emptyList())

		val ex = assertThrows(BizException::class.java) {
			service.submit(
				SubmitSheetAssessmentRequest(
					id = "R1",
					nurseTaskId = "BW1",
					subSheets = mapOf(
						"T1" to listOf(
							SheetAssessmentChildRecordRequest(id = childId, sheetCode = "CHILD"),
						),
					),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("记录内容"))
		verify(bedsideSteps, never()).prepareLinkedSheetWork(any(), any(), anyOrNull(), any(), any(), any(), anyOrNull())
		verify(transactionManager, never()).getTransaction(any())
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `submit rejects required table sheet without child rows`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = "{}"))
		whenever(sheets.findItems("ADM")).thenReturn(
			listOf(
				tableSheetItem("T1").copy(
					extProperties = """{"Required":1,"childSheetCode":"CHILD"}""",
				),
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("子表"))
		verify(bedsideSteps, never()).prepareLinkedSheetWork(any(), any(), anyOrNull(), any(), any(), any(), anyOrNull())
		verify(transactionManager, never()).getTransaction(any())
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `submit accepts required table sheet when child rows provided`() {
		val childId = "cccccccccccccccccccccccccccccccc"
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = "{}"))
		whenever(sheets.findItems("ADM")).thenReturn(
			listOf(
				tableSheetItem("T1").copy(
					extProperties = """{"Required":1,"childSheetCode":"CHILD"}""",
				),
			),
		)
		whenever(sheets.findSheet("CHILD")).thenReturn(sheetRow("CHILD"))
		whenever(records.findByIds(listOf(childId))).thenReturn(emptyList())

		service.submit(
			SubmitSheetAssessmentRequest(
				id = "R1",
				subSheets = mapOf(
					"T1" to listOf(
						SheetAssessmentChildRecordRequest(id = childId, sheetCode = "CHILD"),
					),
				),
			),
			admin(),
		)

		verify(records).archive(
			eq("R1"), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `saveDraft first insert rejects mismatched patientId`() {
		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(sheetCode = "ADM", patientId = "P2", cureNo = "C1"),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(transactionManager, never()).getTransaction(any())
	}

	@Test
	fun `saveDraft rejects existing draft whose patient differs from authoritative visit`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1).copy(patientId = "P2"))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", cureNo = "C1"),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verifyNoRecordWrites()
	}

	@Test
	fun `submit first insert rejects mismatched visitId`() {
		val ex = assertThrows(BizException::class.java) {
			service.submit(
				SubmitSheetAssessmentRequest(sheetCode = "ADM", patientId = "P1", cureNo = "C1", visitId = "999"),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(transactionManager, never()).getTransaction(any())
	}

	@Test
	fun `saveDraft first insert rejects missing visit context`() {
		whenever(visits.findVisitByCureNo("C1")).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(sheetCode = "ADM", patientId = "P1", cureNo = "C1"),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(transactionManager, never()).getTransaction(any())
	}

	@Test
	fun `saveDraft first insert rejects out of ward scope`() {
		doThrow(BizException.forbidden("就诊不在数据范围内"))
			.whenever(wardScope).assertVisitWardInScope(any(), anyOrNull())

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(sheetCode = "ADM", patientId = "P1", cureNo = "C1"),
				admin(),
			)
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(transactionManager, never()).getTransaction(any())
	}

	@Test
	fun `submit archives draft and refreshes details_json`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1"), admin())

		assertEquals("R1", idVo.id)
		verify(records).archive(
			eq("R1"),
			any(),
			anyOrNull(),
			any(),
			eq("Admin"),
			eq("SuperAdmin"),
			any(),
			org.mockito.kotlin.check { json ->
				assertTrue(json.contains("f1"))
			},
			any(),
		)
		verify(careRuleEngine).publishSheetArchived(
			eq("R1"),
			eq("ADM"),
			eq("P1"),
			eq("101"),
			eq("C1"),
			any(),
			any(),
			any(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
		)
	}

	@Test
	fun `submit archive event uses current record time and signer`() {
		val oldTime = Instant.parse("2026-03-01T00:00:00Z")
		val newTime = Instant.parse("2026-03-02T08:30:00Z")
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1).copy(
				recordTime = oldTime,
				signerId = "OLD",
				signerName = "旧签名人",
			),
		)

		service.submit(
			SubmitSheetAssessmentRequest(
				id = "R1",
				recordTime = newTime,
				signerId = "N9",
				signerName = "本次签名人",
			),
			admin(),
		)

		verify(careRuleEngine).publishSheetArchived(
			eq("R1"), eq("ADM"), eq("P1"), eq("101"), eq("C1"), any(), any(), any(),
			anyOrNull(), anyOrNull(), eq(newTime), any(), any(), eq(2), eq("N9"), eq("本次签名人"),
		)
	}

	@Test
	fun `submit without details uses details_json not detail rows`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"f1":{"value":"1","text":"?"}}"""),
		)

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1"), admin())

		assertEquals("R1", idVo.id)
		org.mockito.kotlin.verify(records, org.mockito.kotlin.never()).findDetails(any())
	}

	@Test
	fun `submit with nurseTaskId completes sheet fill task`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		whenever(nurseTasks.completeSheetFillTask(eq("NT1"), any(), eq("R1"), any()))
			.thenReturn(com.ljq.nursing.modules.nursetask.api.dto.NurseTaskIdVo("NT1"))

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "NT1"), admin())

		assertEquals("R1", idVo.id)
		verify(nurseTasks).completeSheetFillTask(eq("NT1"), any(), eq("R1"), any())
	}

	@Test
	fun `submit without nurseTaskId skips task complete`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))

		service.submit(SubmitSheetAssessmentRequest(id = "R1"), admin())

		org.mockito.kotlin.verify(nurseTasks, org.mockito.kotlin.never()).completeSheetFillTask(any(), any(), any(), any())
	}

	@Test
	fun `archive linkage outbound failure rolls back archive`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		whenever(bedsideSteps.prepareLinkedSheetWork(any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull()))
			.thenThrow(BizException.badRequest("执行回写失败：HIS 超时"))

		val ex = assertThrows(BizException::class.java) {
			service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("HIS 超时"))
		// 联动出站失败：归档不落库、无半成品，操作者重新提交即可
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
		verify(records, never()).insertRecord(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(nurseTasks, never()).completeSheetFillTask(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `archive linkage applies bedside step in same tx as archive`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		val prepared = mock<PreparedStep>()
		whenever(bedsideSteps.prepareLinkedSheetWork(eq("BW1"), any(), eq("R1"), any(), any(), eq("ADM"), anyOrNull())).thenReturn(prepared)

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())

		assertEquals("R1", idVo.id)
		verify(records).archive(eq("R1"), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
		// 床旁推进 + 事件行并入归档短事务；广播在整事务提交后
		verify(prepared).applyInTx()
		verify(prepared).publishChanged()
		verify(nurseTasks, never()).completeSheetFillTask(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `archive linkage passes final sheet score to bedside extraction`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"f1":{"value":"1","score":3},"f2":{"value":"2","score":4}}"""),
		)
		val prepared = mock<PreparedStep>()
		whenever(bedsideSteps.prepareLinkedSheetWork(eq("BW1"), any(), eq("R1"), any(), any(), eq("ADM"), anyOrNull()))
			.thenReturn(prepared)

		service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())

		val scoreCap = argumentCaptor<BigDecimal>()
		verify(bedsideSteps).prepareLinkedSheetWork(
			eq("BW1"), any(), eq("R1"), any(), scoreCap.capture(), eq("ADM"), anyOrNull(),
		)
		assertEquals(BigDecimal("7"), scoreCap.firstValue)
	}

	@Test
	fun `archive linkage pre-generates record id for first insert`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		val prepared = mock<PreparedStep>()
		whenever(bedsideSteps.prepareLinkedSheetWork(eq("BW1"), any(), any(), any(), any(), eq("ADM"), anyOrNull())).thenReturn(prepared)

		val idVo = service.submit(
			SubmitSheetAssessmentRequest(sheetCode = "ADM", patientId = "P1", cureNo = "C1", nurseTaskId = "BW1"),
			admin(),
		)

		// 出站证据与归档落库复用同一预取 id
		val idCap = argumentCaptor<String>()
		verify(bedsideSteps).prepareLinkedSheetWork(eq("BW1"), any(), idCap.capture(), any(), any(), eq("ADM"), anyOrNull())
		assertEquals(idVo.id, idCap.firstValue)
		verify(records).insertRecord(
			eq(idVo.id), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(prepared).applyInTx()
	}

	@Test
	fun `blood archive linkage requires bag and action together`() {
		val ex = assertThrows(BizException::class.java) {
			service.submit(SubmitSheetAssessmentRequest(id = "R1", bloodBagId = "BAG1"), admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(transfusions, never()).prepareLinkedSheetStep(
			any(), any(), any(), any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(),
		)
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
	}

	@Test
	fun `blood archive linkage HIS failure leaves record unarchived`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		whenever(
			transfusions.prepareLinkedSheetStep(
				eq("BAG1"), eq("RECORD"), any(), eq("R1"), eq("ADM"), any(), any(), any(), anyOrNull(), anyOrNull(),
			),
		).thenThrow(BizException.badRequest("输血事件回写失败：HIS 超时"))

		val ex = assertThrows(BizException::class.java) {
			service.submit(
				SubmitSheetAssessmentRequest(id = "R1", bloodBagId = "BAG1", bloodAction = "RECORD"),
				admin(),
			)
		}
		assertTrue(ex.message!!.contains("HIS 超时"))
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
		verify(transactionManager, never()).commit(any())
	}

	@Test
	fun `blood archive linkage commits archive and step together after ACK`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		val prepared = mock<PreparedBloodStep>()
		whenever(
			transfusions.prepareLinkedSheetStep(
				eq("BAG1"), eq("RECORD"), any(), eq("R1"), eq("ADM"), any(), any(), any(), anyOrNull(), anyOrNull(),
			),
		).thenReturn(prepared)

		val idVo = service.submit(
			SubmitSheetAssessmentRequest(id = "R1", bloodBagId = "BAG1", bloodAction = "RECORD"),
			admin(),
		)

		assertEquals("R1", idVo.id)
		val order = inOrder(transfusions, transactionManager, records, prepared)
		order.verify(transfusions).prepareLinkedSheetStep(
			eq("BAG1"), eq("RECORD"), any(), eq("R1"), eq("ADM"), any(), any(), any(), anyOrNull(), anyOrNull(),
		)
		order.verify(transactionManager).getTransaction(any())
		order.verify(records).archive(eq("R1"), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
		order.verify(prepared).applyInTx()
		order.verify(transactionManager).commit(any())
		order.verify(prepared).publishChanged()
		verify(transactionManager, never()).rollback(any())
	}

	@Test
	fun `blood archive linkage local failure rolls back and does not publish`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		val prepared = mock<PreparedBloodStep>()
		doThrow(BizException.conflict("血袋状态已变化")).whenever(prepared).applyInTx()
		whenever(
			transfusions.prepareLinkedSheetStep(
				eq("BAG1"), eq("RECORD"), any(), eq("R1"), eq("ADM"), any(), any(), any(), anyOrNull(), anyOrNull(),
			),
		).thenReturn(prepared)

		assertThrows(BizException::class.java) {
			service.submit(
				SubmitSheetAssessmentRequest(id = "R1", bloodBagId = "BAG1", bloodAction = "RECORD"),
				admin(),
			)
		}
		verify(transactionManager).rollback(any())
		verify(transactionManager, never()).commit(any())
		verify(prepared, never()).publishChanged()
	}

	@Test
	fun `bedside work id falls back to payload parentTaskId for nurse task`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		whenever(bedsideWorks.findById("BW1")).thenReturn(bedsideWork(payload = """{"parentTaskId":"NT9"}"""))

		service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())

		// 床旁未命中：不得把作业号当护理任务号，取 payload.parentTaskId
		verify(nurseTasks).completeSheetFillTask(eq("NT9"), any(), eq("R1"), any())
		verify(nurseTasks, never()).completeSheetFillTask(eq("BW1"), any(), anyOrNull(), any())
	}

	@Test
	fun `bedside work without parentTaskId skips nurse task fallback`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{"f1":{"value":"1"}}"""))
		whenever(bedsideWorks.findById("BW1")).thenReturn(bedsideWork(payload = """{"skinPhase":"RESULT"}"""))

		val idVo = service.submit(SubmitSheetAssessmentRequest(id = "R1", nurseTaskId = "BW1"), admin())

		assertEquals("R1", idVo.id)
		verify(nurseTasks, never()).completeSheetFillTask(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `open prefers details_json`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"LEVEL":{"value":"H","text":"??","score":3}}"""),
		)
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val vo = service.open(admin(), "R1")

		assertEquals("H", vo.details["LEVEL"]?.value)
		assertEquals("??", vo.details["LEVEL"]?.text)
		org.mockito.kotlin.verify(records, org.mockito.kotlin.never()).findDetails(any())
	}

	@Test
	fun `open without details_json returns empty and never reads detail rows`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = null))
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		val vo = service.open(admin(), "R1")

		assertTrue(vo.details.isEmpty())
		org.mockito.kotlin.verify(records, org.mockito.kotlin.never()).findDetails(any())
	}

	@Test
	fun `open missing assessment`() {
		whenever(records.findById("X")).thenReturn(null)
		val ex = assertThrows(BizException::class.java) {
			service.open(admin(), "X")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `saveDraft client id inserts when record missing`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(records.findById("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")).thenReturn(null)

		val idVo = service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				id = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				details = mapOf("f1" to SheetAssessmentDetailCellVo(value = "1", text = "?")),
			),
			admin(),
		)

		assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", idVo.id)
		verify(records).insertRecord(
			eq("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"),
			eq("ADM"),
			eq("P1"),
			anyOrNull(),
			eq("C1"),
			anyOrNull(),
			eq(null),
			any(),
			eq(1),
			eq(null),
			eq(null),
			eq(null),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `saveDraft with subSheets writes children before parent`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findSheet("CHILD")).thenReturn(sheetRow("CHILD"))
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findById(any())).thenReturn(null)

		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				visitId = "101",
				details = mapOf("T1" to SheetAssessmentDetailCellVo(value = childId, text = null)),
				subSheets = mapOf(
					"T1" to listOf(
						SheetAssessmentChildRecordRequest(
							id = childId,
							sheetCode = "CHILD",
							details = mapOf(
								"c1" to SheetAssessmentDetailCellVo(value = "v", text = "?"),
							),
						),
					),
				),
			),
			admin(),
		)

		val order = inOrder(records)
		order.verify(records).insertRecord(
			eq(childId),
			eq("CHILD"),
			eq("P1"),
			eq("101"),
			eq("C1"),
			anyOrNull(),
			eq(null),
			any(),
			eq(1),
			eq(null),
			eq(null),
			eq(null),
			anyOrNull(),
			any(),
		)
		order.verify(records).replaceDetails(eq(childId), any(), any())
		order.verify(records).insertRecord(
			any(),
			eq("ADM"),
			eq("P1"),
			eq("101"),
			eq("C1"),
			anyOrNull(),
			eq(null),
			any(),
			eq(1),
			eq(null),
			eq(null),
			eq(null),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `saveDraft does not write parent when child template missing`() {
		whenever(sheets.findSheet("CHILD")).thenReturn(null)
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findById(any())).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					sheetCode = "ADM",
					patientId = "P1",
					cureNo = "C1",
					subSheets = mapOf(
						"T1" to listOf(
							SheetAssessmentChildRecordRequest(
								id = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
								sheetCode = "CHILD",
								details = emptyMap(),
							),
						),
					),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).insertRecord(
			any(),
			eq("ADM"),
			any(),
			anyOrNull(),
			any(),
			anyOrNull(),
			anyOrNull(),
			any(),
			any(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `saveDraft rejects unknown TableSheet item key even without children`() {
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					sheetCode = "ADM",
					cureNo = "C1",
					subSheets = mapOf("UNKNOWN" to emptyList()),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verifyNoRecordWrites()
	}

	@Test
	fun `saveDraft rejects child sheetCode not mapped by parent item`() {
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					sheetCode = "ADM",
					cureNo = "C1",
					subSheets = mapOf(
						"T1" to listOf(SheetAssessmentChildRecordRequest(id = "CHILD1", sheetCode = "OTHER")),
					),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).findByIds(any())
		verifyNoRecordWrites()
	}

	@Test
	fun `saveDraft rejects key whose controlType is not TableSheet`() {
		whenever(sheets.findItems("ADM"))
			.thenReturn(listOf(tableSheetItem("T1").copy(controlType = "Text")))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					sheetCode = "ADM",
					cureNo = "C1",
					subSheets = mapOf(
						"T1" to listOf(SheetAssessmentChildRecordRequest(id = "CHILD1", sheetCode = "CHILD")),
					),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verifyNoRecordWrites()
	}

	@Test
	fun `saveDraft rejects existing child stored under another template`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findByIds(listOf("CHILD1")))
			.thenReturn(listOf(recordRow(status = 1).copy(id = "CHILD1", sheetCode = "OTHER")))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					id = "R1",
					sheetCode = "ADM",
					patientId = "P1",
					cureNo = "C1",
					subSheets = mapOf(
						"T1" to listOf(SheetAssessmentChildRecordRequest(id = "CHILD1", sheetCode = "CHILD")),
					),
				),
				admin(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verifyNoRecordWrites()
	}

	@Test
	fun `saveDraft first insert bumps sheet usage for parent`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))

		service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				visitId = "101",
				details = emptyMap(),
			),
			admin(),
		)

		verify(sheetUsage).bump("Admin", "ADM")
	}

	@Test
	fun `saveDraft update does not bump sheet usage`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1, detailsJson = """{}"""))

		service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				id = "R1",
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				details = emptyMap(),
			),
			admin(),
		)

		verify(sheetUsage, never()).bump(any(), any())
	}

	@Test
	fun `saveDraft with subSheets bumps only parent sheet`() {
		whenever(sheets.findSheet("ADM")).thenReturn(sheetRow("ADM"))
		whenever(sheets.findSheet("CHILD")).thenReturn(sheetRow("CHILD"))
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findById(any())).thenReturn(null)

		val childId = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
		service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				visitId = "101",
				details = mapOf("T1" to SheetAssessmentDetailCellVo(value = childId, text = null)),
				subSheets = mapOf(
					"T1" to listOf(
						SheetAssessmentChildRecordRequest(
							id = childId,
							sheetCode = "CHILD",
							details = mapOf(
								"c1" to SheetAssessmentDetailCellVo(value = "v", text = "?"),
							),
						),
					),
				),
			),
			admin(),
		)

		verify(sheetUsage).bump("Admin", "ADM")
		verify(sheetUsage, never()).bump(any(), eq("CHILD"))
	}

	@Test
	fun `saveDraft detailsMerge patches and deletes keys`() {
		whenever(records.findById("R1")).thenReturn(
			recordRow(
				status = 1,
				detailsJson = """{"KEEP":{"value":"k","text":"k","score":0},"DROP":{"value":"d","text":"d","score":0},"OLD":{"value":"o","text":"o","score":1}}""",
			),
		)

		service.saveDraft(
			SaveSheetAssessmentDraftRequest(
				id = "R1",
				sheetCode = "ADM",
				patientId = "P1",
				cureNo = "C1",
				detailsMerge = true,
				details = mapOf(
					"OLD" to SheetAssessmentDetailCellVo(value = "n", text = "?", score = BigDecimal.TEN),
					"DROP" to SheetAssessmentDetailCellVo(value = null, text = null, score = BigDecimal.ZERO),
					"NEW" to SheetAssessmentDetailCellVo(value = "x", text = "?", score = BigDecimal.ONE),
				),
			),
			admin(),
		)

		verify(records).replaceDetails(
			eq("R1"),
			org.mockito.kotlin.check { writes ->
				val codes = writes.map { it.fieldCode }.toSet()
				assertTrue(codes.contains("KEEP"))
				assertTrue(codes.contains("OLD"))
				assertTrue(codes.contains("NEW"))
				assertTrue(!codes.contains("DROP"))
				assertEquals("n", writes.first { it.fieldCode == "OLD" }.value)
			},
			any(),
		)
		verify(records).updateDraft(
			eq("R1"),
			any(),
			anyOrNull(),
			org.mockito.kotlin.check { json ->
				assertTrue(json.contains("KEEP"))
				assertTrue(json.contains("NEW"))
				assertTrue(json.contains("\"n\""))
				assertTrue(!json.contains("DROP"))
			},
			any(),
		)
	}

	
	@Test
	fun `list rejects out of ward scope`() {
		val nurse = LoginUser(
			id = 2,
			empNo = "N1",
			name = "Nurse1",
			reserved = false,
			roles = listOf("NURSE"),
			permissions = listOf("clinical:assess"),
			dataScope = DataScope(all = false, wards = listOf("OTHER"), depts = emptyList()),
			defaultDeptId = null,
			defaultDeptName = null,
		)
		org.mockito.kotlin.doThrow(BizException.forbidden("就诊不在数据范围内"))
			.whenever(wardScope).assertVisitWardInScope(any(), anyOrNull())
		val ex = assertThrows(BizException::class.java) {
			service.list(nurse, "C1")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(records, never()).findByCureNo(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft rejects record id belonging to another cure`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1).copy(cureNo = "C2"))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", patientId = "P1", cureNo = "C1"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
		verify(records, never()).replaceDetails(any(), any(), any())
	}

	@Test
	fun `saveDraft rejects changing patientId of existing draft`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", patientId = "P2", cureNo = "C1"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft rejects changing cureNo of existing draft`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", patientId = "P1", cureNo = "C2"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft rejects child record of another cure`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findByIds(listOf("CHILD1")))
			.thenReturn(listOf(recordRow(status = 1).copy(id = "CHILD1", sheetCode = "CHILD", cureNo = "C2")))

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(
					id = "R1",
					sheetCode = "ADM",
					patientId = "P1",
					cureNo = "C1",
					subSheets = mapOf(
						"T1" to listOf(SheetAssessmentChildRecordRequest(id = "CHILD1", sheetCode = "CHILD")),
					),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `archive conflicts when draft already archived concurrently`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(records.archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any()))
			.thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service.submit(SubmitSheetAssessmentRequest(id = "R1"), admin())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(careRuleEngine, never()).publishSheetArchived(
			any(), any(), any(), anyOrNull(), any(), any(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
		verify(nurseTasks, never()).completeSheetFillTask(any(), any(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft conflicts when draft already archived concurrently`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(records.updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", patientId = "P1", cureNo = "C1"),
				admin(),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}


	@Test
	fun `list loads sheets in batch without per-row queries`() {
		whenever(records.findByCureNo(eq("C1"), eq(null), eq(null), eq(null), eq(null), eq(false)))
			.thenReturn(
				listOf(
					recordRow(status = 1).copy(id = "A1"),
					recordRow(status = 1).copy(id = "A2"),
					recordRow(status = 1).copy(id = "A3", sheetCode = "OTHER"),
				),
			)
		whenever(sheets.findSheetsByCodes(any())).thenReturn(listOf(sheetRow("ADM"), sheetRow("OTHER")))
		whenever(sheets.findLookupEnabled()).thenReturn(listOf(sheetRow("ADM"), sheetRow("OTHER")))

		val out = service.list(admin(), "C1")

		assertEquals(3, out.size)
		assertEquals(null, out[0].details)
		verify(sheets, times(1)).findSheetsByCodes(any())
		verify(sheets, times(1)).findLookupEnabled()
		verify(sheets, never()).findSheet(any())
	}

	@Test
	fun `list includeDetails returns snapshot and signer in same query`() {
		val signTime = Instant.parse("2026-03-02T10:00:00Z")
		whenever(records.findByCureNo(eq("C1"), eq(null), eq(null), eq(null), eq(null), eq(true)))
			.thenReturn(
				listOf(
					recordRow(status = 2, detailsJson = """{"LEVEL":{"value":"H","text":"高危","score":3}}""")
						.copy(signerId = "N1", signerName = "护士甲", signTime = signTime),
				),
			)
		whenever(sheets.findSheetsByCodes(any())).thenReturn(listOf(sheetRow("ADM")))
		whenever(sheets.findLookupEnabled()).thenReturn(listOf(sheetRow("ADM")))

		val out = service.list(admin(), "C1", includeDetails = true)

		assertEquals(1, out.size)
		assertEquals("N1", out[0].signerId)
		assertEquals("护士甲", out[0].signerName)
		assertEquals(signTime, out[0].signTime)
		assertEquals("H", out[0].details?.get("LEVEL")?.value)
		verify(records).findByCureNo(eq("C1"), eq(null), eq(null), eq(null), eq(null), eq(true))
		verify(records, never()).findById(any())
	}

	@Test
	fun `saveDraft rejects changing sheetCode of existing draft`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "OTHER", patientId = "P1", cureNo = "C1"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `saveDraft rejects changing visitId of existing draft`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		val ex = assertThrows(BizException::class.java) {
			service.saveDraft(
				SaveSheetAssessmentDraftRequest(id = "R1", sheetCode = "ADM", patientId = "P1", cureNo = "C1", visitId = "999"),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `deleteDraft removes draft and notifies assessChanged`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(records.deleteDraft("R1")).thenReturn(1)

		service.deleteDraft(admin(), "R1")

		verify(records).deleteDraft("R1")
		verify(realtime).assessChanged("C1", op = "DELETE")
	}

	@Test
	fun `deleteDraft rejects archived record`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 2))

		val ex = assertThrows(BizException::class.java) {
			service.deleteDraft(admin(), "R1")
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(records, never()).deleteDraft(any())
	}

	@Test
	fun `deleteDraft rejects missing record`() {
		whenever(records.findById("R1")).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.deleteDraft(admin(), "R1")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(records, never()).deleteDraft(any())
	}

	@Test
	fun `deleteDraft cascades draft child rows of TableSheet items`() {
		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"T1":{"value":"$childId"}}"""),
		)
		whenever(records.deleteDraft("R1")).thenReturn(1)
		whenever(sheets.findItems("ADM")).thenReturn(
			listOf(tableSheetItem("T1")),
		)
		whenever(records.findByIds(listOf(childId))).thenReturn(
			listOf(recordRow(status = 1).copy(id = childId, sheetCode = "CHILD")),
		)
		whenever(records.deleteDraft(childId)).thenReturn(1)

		service.deleteDraft(admin(), "R1")

		// 子行先删、父单后删（同事务）
		val order = inOrder(records)
		order.verify(records).deleteDraft(childId)
		order.verify(records).deleteDraft("R1")
	}

	@Test
	fun `deleteDraft does not cascade child of another template`() {
		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"T1":{"value":"$childId"}}"""),
		)
		whenever(records.deleteDraft("R1")).thenReturn(1)
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		// 父单值被塞入同就诊另一模板的草稿 id：不得越权物理删除
		whenever(records.findByIds(listOf(childId))).thenReturn(
			listOf(recordRow(status = 1).copy(id = childId, sheetCode = "OTHER_DRAFT")),
		)

		service.deleteDraft(admin(), "R1")

		verify(records, never()).deleteDraft(childId)
		verify(records).deleteDraft("R1")
	}

	@Test
	fun `deleteDraft does not cascade child mapped to another parent item`() {
		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"T1":{"value":"$childId"}}"""),
		)
		whenever(records.deleteDraft("R1")).thenReturn(1)
		whenever(sheets.findItems("ADM"))
			.thenReturn(listOf(tableSheetItem("T1", "CHILD1"), tableSheetItem("T2", "CHILD2")))
		whenever(records.findByIds(listOf(childId)))
			.thenReturn(listOf(recordRow(status = 1).copy(id = childId, sheetCode = "CHILD2")))

		service.deleteDraft(admin(), "R1")

		verify(records, never()).deleteDraft(childId)
		verify(records).deleteDraft("R1")
	}

	@Test
	fun `deleteDraft keeps archived child rows untouched`() {
		val childId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
		whenever(records.findById("R1")).thenReturn(
			recordRow(status = 1, detailsJson = """{"T1":{"value":"$childId"}}"""),
		)
		whenever(records.deleteDraft("R1")).thenReturn(1)
		whenever(sheets.findItems("ADM")).thenReturn(listOf(tableSheetItem("T1")))
		whenever(records.findByIds(listOf(childId))).thenReturn(
			listOf(recordRow(status = 2).copy(id = childId, sheetCode = "CHILD")),
		)

		service.deleteDraft(admin(), "R1")

		verify(records, never()).deleteDraft(childId)
		verify(records).deleteDraft("R1")
	}

	@Test
	fun `deleteDraft conflicts when archived concurrently`() {
		whenever(records.findById("R1")).thenReturn(recordRow(status = 1))
		whenever(records.deleteDraft("R1")).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service.deleteDraft(admin(), "R1")
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(realtime, never()).assessChanged(any(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	private fun verifyNoRecordWrites() {
		verify(records, never()).insertRecord(
			any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(records, never()).updateDraft(any(), any(), anyOrNull(), anyOrNull(), any())
		verify(records, never()).archive(any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), any(), anyOrNull(), any())
		verify(records, never()).replaceDetails(any(), any(), any())
	}

	private fun bedsideWork(payload: String?) = BedsideWorkRow(
		id = "BW1",
		category = "SKIN",
		flowVersion = 1,
		status = -1,
		currentAction = "RESULT",
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "101",
		wardCode = "W1",
		title = "皮试",
		barcode = null,
		sourceType = "HIS_EXEC",
		sourceRefId = "EP1",
		payload = payload,
		planTime = null,
		dueTime = null,
		startedAt = null,
		endedAt = null,
		createTime = null,
		createBy = null,
		createName = null,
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

	private fun nurse(permissions: List<String>) = LoginUser(
		id = 2,
		empNo = "N001",
		name = "护士甲",
		reserved = false,
		roles = emptyList(),
		permissions = permissions,
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun sheetRow(code: String) = SheetJdbcRepository.SheetRow(
		code = code,
		name = "???",
		category = "EVAL",
		enabled = 1,
		sortOrder = 0,
		tags = null,
		extProperties = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "??",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	private fun tableSheetItem(code: String, childSheetCode: String = "CHILD") = SheetJdbcRepository.ItemRow(
		sheetCode = "ADM",
		code = code,
		caption = "子表",
		controlType = "TableSheet",
		sortOrder = 1,
		groupName = null,
		mappingCode = null,
		optionSourceScript = null,
		preloadScript = null,
		triggerFields = null,
		uiExpr = null,
		dataExpr = null,
		onClickScript = null,
		extProperties = """{"childSheetCode":"$childSheetCode"}""",
	)

	private fun requiredItem(code: String, caption: String, sheetCode: String = "ASSESS_PAIN") =
		tableSheetItem(code).copy(
			sheetCode = sheetCode,
			caption = caption,
			controlType = "Text",
			extProperties = """{"Required":1}""",
		)

	private fun recordRow(status: Int, detailsJson: String? = null) = SheetAssessmentJdbcRepository.RecordRow(
		id = "R1",
		sheetCode = "ADM",
		patientId = "P1",
		visitId = "101",
		cureNo = "C1",
		recordTime = null,
		submitTime = null,
		score = BigDecimal.ZERO,
		status = status,
		signerId = null,
		signerName = null,
		signTime = null,
		detailsJson = detailsJson,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "??",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
