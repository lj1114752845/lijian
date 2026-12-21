package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AdverseEventReviewRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.CreateAdverseEventRequest
import com.ljq.nursing.modules.qc.api.dto.FollowupAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseRcaRequest
import com.ljq.nursing.modules.qc.application.adverse.AdverseActionService
import com.ljq.nursing.modules.qc.application.adverse.AdverseQueryService
import com.ljq.nursing.modules.qc.application.adverse.AdverseReportService
import com.ljq.nursing.modules.qc.application.adverse.AdverseReviewService
import com.ljq.nursing.modules.qc.application.adverse.AdverseSupport
import com.ljq.nursing.modules.qc.application.adverse.AdverseVoMapper
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.qc.infra.AdverseRcaJdbcRepository
import com.ljq.nursing.modules.user.application.UserService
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
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdverseEventServiceTest {

	@Mock
	lateinit var repo: AdverseEventJdbcRepository

	@Mock
	lateinit var rcaRepo: AdverseRcaJdbcRepository

	@Mock
	lateinit var actionRepo: AdverseActionJdbcRepository

	@Mock
	lateinit var depts: DeptJdbcRepository

	@Mock
	lateinit var beds: com.ljq.nursing.modules.bed.infra.BedJdbcRepository

	@Mock
	lateinit var userService: UserService

	@Mock
	lateinit var actionProgress: AdverseActionProgress

	@Mock
	lateinit var realtime: com.ljq.nursing.modules.realtime.application.RealtimePublisher

	@Mock
	lateinit var sheetRecords: com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository

	@Mock
	lateinit var sheets: com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository

	@Mock
	lateinit var sheetService: com.ljq.nursing.modules.sheet.application.SheetService

	@Mock
	lateinit var eventTypes: AdverseEventTypeCatalog

	lateinit var service: AdverseEventService

	private val mapper = jacksonObjectMapper()
	private val detailsCodec =
		com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec(mapper)

	@BeforeEach
	fun setUp() {
		val support = AdverseSupport(repo, actionRepo, depts, beds, userService, realtime, eventTypes)
		val voMapper = AdverseVoMapper(rcaRepo, actionRepo, depts, beds, eventTypes, mapper)
		service = AdverseEventService(
			AdverseReportService(repo, support),
			AdverseReviewService(repo, rcaRepo, actionRepo, support, mapper),
			AdverseActionService(actionRepo, userService, actionProgress, support, voMapper, mapper),
			AdverseQueryService(repo, support, voMapper, eventTypes, detailsCodec, sheetRecords, sheets, sheetService),
		)
		whenever(userService.empBelongsToWard(any(), any())).thenReturn(true)
		whenever(eventTypes.requireEnabled(any())).thenAnswer { inv ->
			val code = (inv.getArgument<String>(0)).trim().uppercase()
			AdverseEventTypeCatalog.Ref(code = code, label = code)
		}
		whenever(eventTypes.requireKnown(any())).thenAnswer { inv ->
			(inv.getArgument<String>(0)).trim().uppercase()
		}
		whenever(eventTypes.displayName(any())).thenAnswer { inv ->
			(inv.getArgument<String?>(0))?.trim()?.uppercase().orEmpty()
		}
	}

	@Test
	fun `create submits event with occurrence kind`() {
		whenever(repo.nextEventNo(any())).thenReturn("AE202610100001")
		whenever(
			repo.insert(
				any(), any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				any(), any(), anyOrNull(), any(),
			),
		).thenReturn(9L)

		val id = service.create(
			admin(),
			CreateAdverseEventRequest(
				eventType = "FALL",
				severity = "III",
				occurredAt = "2026-10-10 08:00:00",
				title = "跌倒一例",
				description = "患者下床时跌倒，未受伤",
				submit = true,
			),
		)

		assertEquals(9L, id)
		verify(repo).insert(
			eq("AE202610100001"),
			eq("FALL"),
			eq("III"),
			eq("HAPPENED"),
			eq(AdverseEventStatus.SUBMITTED.code),
			any(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			eq("跌倒一例"),
			eq("患者下床时跌倒，未受伤"),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			eq("Admin"),
			eq("超管"),
			any(),
			any(),
		)
	}

	@Test
	fun `createOrUpdateFromSheetSource accepts minute precision occurred time`() {
		whenever(repo.findBySourceRecordId("R_AE_MIN")).thenReturn(null)
		whenever(repo.nextEventNo(any())).thenReturn("AE202610200001")
		whenever(
			repo.insert(
				any(), any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				any(), any(), anyOrNull(), any(),
			),
		).thenReturn(101L)

		val id = service.createOrUpdateFromSheetSource(
			eventType = "FALL",
			severity = "III",
			occurredAtRaw = "2026-10-20 00:24",
			title = "跌倒发生报告",
			description = "经过",
			immediateAction = null,
			wardCode = "W1",
			cureNo = "C1",
			patientName = null,
			bedNo = null,
			sourceSheetCode = "AE_FALL",
			sourceRecordId = "R_AE_MIN",
			reporterEmpNo = "N01",
			reporterName = "护士",
			submit = true,
			actor = AuditActor(empNo = "N01", name = "护士"),
		)
		assertEquals(101L, id)
	}

	@Test
	fun `createOrUpdateFromSheetSource inserts once then updates`() {
		whenever(repo.findBySourceRecordId("R_AE1")).thenReturn(null)
		whenever(repo.nextEventNo(any())).thenReturn("AE202610100099")
		whenever(
			repo.insert(
				any(), any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				any(), any(), anyOrNull(), any(),
			),
		).thenReturn(99L)

		val actor = AuditActor(empNo = "N01", name = "护士")
		val id = service.createOrUpdateFromSheetSource(
			eventType = "FALL",
			severity = "III",
			occurredAtRaw = "2026-10-10 08:00:00",
			title = "跌倒发生报告",
			description = "经过",
			immediateAction = "处置",
			wardCode = "W1",
			cureNo = "C1",
			patientName = "张三",
			bedNo = "1",
			sourceSheetCode = "AE_FALL",
			sourceRecordId = "R_AE1",
			reporterEmpNo = "N01",
			reporterName = "护士",
			submit = true,
			actor = actor,
		)
		assertEquals(99L, id)

		whenever(repo.findBySourceRecordId("R_AE1")).thenReturn(
			row(status = AdverseEventStatus.SUBMITTED.code).copy(
				id = 99L,
				sourceRecordId = "R_AE1",
				sourceSheetCode = "AE_FALL",
			),
		)
		val again = service.createOrUpdateFromSheetSource(
			eventType = "FALL",
			severity = "II",
			occurredAtRaw = "2026-10-10 09:00:00",
			title = "跌倒发生报告-改",
			description = "经过改",
			immediateAction = null,
			wardCode = "W1",
			cureNo = "C1",
			patientName = "张三",
			bedNo = "1",
			sourceSheetCode = "AE_FALL",
			sourceRecordId = "R_AE1",
			reporterEmpNo = "N01",
			reporterName = "护士",
			submit = true,
			actor = actor,
		)
		assertEquals(99L, again)
		verify(repo).updateContent(
			eq(99L),
			eq("FALL"),
			eq("II"),
			eq("HAPPENED"),
			any(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
			eq("跌倒发生报告-改"),
			eq("经过改"),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `returnBack requires comment`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.SUBMITTED.code))

		val ex = assertThrows(BizException::class.java) {
			service.returnBack(admin(), 1, AdverseEventReviewRequest(comment = "  "))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).updateStatus(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `createOrUpdateFromSheetSource does not rewrite RETURNED`() {
		val actor = AuditActor(empNo = "N01", name = "护士")
		whenever(repo.findBySourceRecordId("R_AE1")).thenReturn(
			row(status = AdverseEventStatus.RETURNED.code).copy(
				id = 55L,
				sourceRecordId = "R_AE1",
				reporterEmpNo = "N01",
			),
		)

		val id = service.createOrUpdateFromSheetSource(
			eventType = "FALL",
			severity = "III",
			occurredAtRaw = "2026-10-10 08:00:00",
			title = "跌倒发生报告-改",
			description = "补充说明",
			immediateAction = null,
			wardCode = "W1",
			cureNo = "C1",
			patientName = "张三",
			bedNo = "1",
			sourceSheetCode = "AE_FALL",
			sourceRecordId = "R_AE1",
			reporterEmpNo = "N01",
			reporterName = "护士",
			submit = true,
			actor = actor,
		)
		assertEquals(55L, id)
		verify(repo, never()).updateContent(
			any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), any(), any(), anyOrNull(), any(),
		)
		verify(repo, never()).updateStatus(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `submitMine from RETURNED is rejected`() {
		whenever(repo.findById(1)).thenReturn(
			row(status = AdverseEventStatus.RETURNED.code).copy(reporterEmpNo = "N01"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.submitMine(nurse("W1"), 1)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(repo, never()).updateStatus(
			any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `returnBack notifies reporter`() {
		whenever(repo.findById(1)).thenReturn(
			row(status = AdverseEventStatus.SUBMITTED.code).copy(reporterEmpNo = "N01", wardCode = "W1"),
		)

		service.returnBack(admin(), 1, AdverseEventReviewRequest(comment = "请补充经过"))

		verify(realtime).adverseChanged(
			eq("W1"), anyOrNull(), eq("RETURNED"), eq(1L), anyOrNull(), eq("N01"), anyOrNull(),
		)
	}

	@Test
	fun `listMine only own reports`() {
		whenever(repo.listByReporter(eq("N01"), anyOrNull())).thenReturn(
			listOf(row(status = AdverseEventStatus.RETURNED.code).copy(reporterEmpNo = "N01")),
		)
		val rows = service.listMine(nurse("W1"), null)
		assertEquals(1, rows.size)
		verify(repo).listByReporter(eq("N01"), anyOrNull())
	}

	@Test
	fun `list with wardCode narrows to that ward`() {
		whenever(
			repo.list(
				isNull(),
				isNull(),
				isNull(),
				eq(listOf("W1")),
				eq(emptyList()),
				eq(false),
			),
		).thenReturn(listOf(row(status = AdverseEventStatus.SUBMITTED.code)))

		val rows = service.list(admin(), null, null, null, wardCode = "W1", deptCode = null)
		assertEquals(1, rows.size)
		verify(repo).list(
			isNull(),
			isNull(),
			isNull(),
			eq(listOf("W1")),
			eq(emptyList()),
			eq(false),
		)
	}

	@Test
	fun `list with ward outside scope returns empty`() {
		val rows = service.list(nurse("W1"), null, null, null, wardCode = "W9", deptCode = null)
		assertEquals(0, rows.size)
		verify(repo).list(
			isNull(),
			isNull(),
			isNull(),
			eq(emptyList()),
			eq(emptyList()),
			eq(false),
		)
	}

	@Test
	fun `close rejects submitted`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.SUBMITTED.code))

		val ex = assertThrows(BizException::class.java) {
			service.close(admin(), 1, AdverseEventReviewRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `close rejects ineffective followup without a later action`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.countByEvent(1)).thenReturn(1)
		whenever(actionRepo.countOpenByEvent(1)).thenReturn(0)
		whenever(actionRepo.countMissingFollowupByEvent(1)).thenReturn(0)
		whenever(actionRepo.listByEventId(1)).thenReturn(
			listOf(actionRow(ownerEmpNo = "N01", status = WorkStatus.DONE).copy(followupResult = "INEFFECTIVE")),
		)

		val ex = assertThrows(BizException::class.java) {
			service.close(admin(), 1, AdverseEventReviewRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals(true, ex.message?.contains("无效") == true)
	}

	@Test
	fun `close rejects partial followup without a later action`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.countByEvent(1)).thenReturn(1)
		whenever(actionRepo.countOpenByEvent(1)).thenReturn(0)
		whenever(actionRepo.countMissingFollowupByEvent(1)).thenReturn(0)
		whenever(actionRepo.listByEventId(1)).thenReturn(
			listOf(actionRow(ownerEmpNo = "N01", status = WorkStatus.DONE).copy(followupResult = "PARTIAL")),
		)

		val ex = assertThrows(BizException::class.java) {
			service.close(admin(), 1, AdverseEventReviewRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals(true, ex.message?.contains("部分有效") == true)
	}

	@Test
	fun `partial followup without reason is rejected`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.findById(8)).thenReturn(actionRow(ownerEmpNo = "N01", status = WorkStatus.DONE))

		val ex = assertThrows(BizException::class.java) {
			service.followupAction(admin(), 1, 8, FollowupAdverseActionRequest(result = "PARTIAL"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(actionRepo, never()).reopen(any(), any())
	}

	@Test
	fun `ineffective followup reopens action`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.findById(8)).thenReturn(actionRow(ownerEmpNo = "N01", status = WorkStatus.DONE))

		service.followupAction(
			admin(),
			1,
			8,
			FollowupAdverseActionRequest(result = "INEFFECTIVE", note = "证据看不清"),
		)

		verify(actionRepo).saveFollowup(eq(8L), eq("INEFFECTIVE"), eq("证据看不清"), any())
		verify(actionRepo).reopen(eq(8L), any())
		verify(actionRepo).saveEvidenceForms(eq(8L), anyOrNull(), any())
	}

	@Test
	fun `finalize rca moves to improving`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.ANALYZING.code))
		whenever(rcaRepo.findByEventId(1)).thenReturn(null)
		whenever(
			rcaRepo.finalize(any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any()),
		).thenReturn(3L)

		service.saveRca(
			admin(),
			1,
			SaveAdverseRcaRequest(
				directCause = "未拉起床档",
				rootCause = "交接遗漏",
				fishbone = mapOf(
					"people" to listOf("交班未交代床档"),
					"method" to listOf("巡视不足"),
				),
				finalize = true,
			),
		)

		verify(rcaRepo).finalize(
			eq(1),
			anyOrNull(),
			eq("未拉起床档"),
			eq("交接遗漏"),
			any(),
			anyOrNull(),
			any(),
		)
		verify(repo).updateStatus(
			eq(1),
			eq(AdverseEventStatus.IMPROVING.code),
			anyOrNull(),
			any(),
			any(),
			anyOrNull(),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `close rejects open actions`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.countByEvent(1)).thenReturn(1)
		whenever(actionRepo.countOpenByEvent(1)).thenReturn(1)

		val ex = assertThrows(BizException::class.java) {
			service.close(admin(), 1, AdverseEventReviewRequest())
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `followup requires done action`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		whenever(actionRepo.findById(8)).thenReturn(
			actionRow(ownerEmpNo = null, ownerName = null, status = WorkStatus.PENDING),
		)

		val ex = assertThrows(BizException::class.java) {
			service.followupAction(
				admin(),
				1,
				8,
				FollowupAdverseActionRequest(result = "EFFECTIVE"),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `addAction rejects analyzing`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.ANALYZING.code))

		val ex = assertThrows(BizException::class.java) {
			service.addAction(
				admin(),
				1,
				SaveAdverseActionRequest(content = "措施", ownerEmpNo = "N01", ownerName = "护士"),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `addAction requires owner`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))

		val ex = assertThrows(BizException::class.java) {
			service.addAction(admin(), 1, SaveAdverseActionRequest(content = "措施"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `addAction rejects owner outside event ward`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code, wardCode = "W1"))
		whenever(userService.empBelongsToWard("N99", "W1")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.addAction(
				admin(),
				1,
				SaveAdverseActionRequest(content = "措施", ownerEmpNo = "N99", ownerName = "外院"),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(actionRepo, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), any(),
		)
	}

	@Test
	fun `addAction rejects when event has no ward`() {
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code, wardCode = null))

		val ex = assertThrows(BizException::class.java) {
			service.addAction(
				admin(),
				1,
				SaveAdverseActionRequest(content = "措施", ownerEmpNo = "N01", ownerName = "护士"),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `completeMyAction allows owner without qc permission`() {
		whenever(actionRepo.findById(8)).thenReturn(
			actionRow(ownerEmpNo = "N01", status = WorkStatus.PENDING).copy(
				evidenceForms = EvidenceForms.encode(
					listOf(EvidenceForms.Input("现场说明", AdverseEvidenceForm.Reqs(note = true))),
					mapper,
				),
			),
		)
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))

		service.completeMyAction(
			ownerNurse(),
			8,
			CompleteAdverseActionRequest(
				evidenceKey = "1",
				evidenceData = mapOf(
					"record" to mapOf("sheetCode" to "QC_ADVERSE_EVIDENCE", "status" to 2),
					"details" to mapOf(
						"NOTE" to mapOf("value" to "已落实", "text" to "已落实"),
					),
				),
			),
		)

		verify(actionProgress).submitEvidence(any(), eq("1"), any(), any())
	}

	@Test
	fun `addAction syncs nurse task for owner`() {
		whenever(repo.findById(1)).thenReturn(
			row(status = AdverseEventStatus.IMPROVING.code, wardCode = "W1", cureNo = "C1"),
		)
		whenever(
			actionRepo.insert(any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), any()),
		).thenReturn(12L)
		whenever(actionRepo.findById(12)).thenReturn(
			actionRow(id = 12, ownerEmpNo = "N01", ownerName = "护士", status = WorkStatus.PENDING),
		)

		val id = service.addAction(
			admin(),
			1,
			SaveAdverseActionRequest(content = "加强巡视", ownerEmpNo = "N01", ownerName = "护士"),
		)

		assertEquals(12L, id)
	}

	@Test
	fun `completeMyAction forwards evidence key to progress`() {
		whenever(actionRepo.findById(8)).thenReturn(
			actionRow(ownerEmpNo = "N01", status = WorkStatus.PENDING).copy(
				evidenceForms = EvidenceForms.encode(
					listOf(EvidenceForms.Input("现场说明", AdverseEvidenceForm.Reqs(note = true))),
					mapper,
				),
			),
		)
		whenever(repo.findById(1)).thenReturn(row(status = AdverseEventStatus.IMPROVING.code))
		service.completeMyAction(ownerNurse(), 8, CompleteAdverseActionRequest(evidenceKey = "1"))
		verify(actionProgress).submitEvidence(any(), eq("1"), anyOrNull(), any())
	}

	@Test
	fun `completeMyAction rejects non owner`() {
		whenever(actionRepo.findById(8)).thenReturn(actionRow(ownerEmpNo = "N02", status = WorkStatus.PENDING))

		val ex = assertThrows(BizException::class.java) {
			service.completeMyAction(ownerNurse(), 8, CompleteAdverseActionRequest())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(actionProgress, never()).submitEvidence(any(), anyOrNull(), anyOrNull(), any())
	}

	@Test
	fun `listMyOpenActions maps owner rows`() {
		whenever(actionRepo.listMineByOwner("N01")).thenReturn(
			listOf(
				AdverseActionJdbcRepository.TodoRow(
					action = actionRow(ownerEmpNo = "N01", status = WorkStatus.PENDING),
					eventNo = "AE1",
					eventTitle = "跌倒",
					eventStatus = "IMPROVING",
					eventType = "FALL",
					wardCode = "W1",
					deptCode = null,
					cureNo = "C1",
					patientName = "张三",
					bedNo = "01",
				),
			),
		)

		val list = service.listMyOpenActions(ownerNurse())
		assertEquals(1, list.size)
		assertEquals(8L, list[0].id)
		assertEquals("AE1", list[0].eventNo)
	}

	@Test
	fun `get rejects out of scope`() {
		whenever(repo.findById(1)).thenReturn(
			row(status = AdverseEventStatus.SUBMITTED.code, wardCode = "W2"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.get(nurse("W1"), 1)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `source sheet lists template items plus extra hospital fields`() {
		whenever(repo.findById(1)).thenReturn(
			row(status = AdverseEventStatus.SUBMITTED.code).copy(
				sourceSheetCode = "AE_FALL",
				sourceRecordId = "R1",
			),
		)
		whenever(sheetRecords.findById("R1")).thenReturn(
			com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository.RecordRow(
				id = "R1",
				sheetCode = "AE_FALL",
				patientId = "P1",
				visitId = null,
				cureNo = "C1",
				recordTime = Instant.parse("2026-10-10T00:00:00Z"),
				submitTime = Instant.parse("2026-10-10T01:00:00Z"),
				score = java.math.BigDecimal.ZERO,
				status = 2,
				signerId = null,
				signerName = null,
				signTime = null,
				detailsJson = """{"DESC":{"value":"地面湿滑","text":"地面湿滑"},"WITNESS":{"value":"家属","text":"家属"}}""",
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
		whenever(sheets.findItems("AE_FALL")).thenReturn(
			listOf(item("DESC", "经过描述", 10)),
		)
		whenever(sheets.findSheet("AE_FALL")).thenReturn(
			com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository.SheetRow(
				code = "AE_FALL",
				name = "事件发生报告：跌倒",
				category = "EVENT",
				enabled = 1,
				sortOrder = 10,
				tags = null,
				extProperties = null,
				ceDocument = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)

		val vo = service.getSourceSheet(admin(), 1)
		assertEquals(true, vo.available)
		assertEquals(2, vo.items.size)
		assertEquals("经过描述", vo.items[0].caption)
		assertEquals("WITNESS", vo.items[1].itemCode)
		assertEquals("家属", vo.items[1].displayValue)

		whenever(sheetService.getConfig("AE_FALL")).thenReturn(
			com.ljq.nursing.modules.sheet.api.dto.SheetConfigVo(
				code = "AE_FALL",
				name = "事件发生报告：跌倒",
				ceDocument = mapOf("main" to emptyList<Any>()),
				items = emptyList(),
			),
		)
		val preview = service.getSourceSheetPreview(admin(), 1)
		assertEquals(true, preview.available)
		assertEquals("R1", preview.record?.id)
		assertEquals("AE_FALL", preview.config?.code)
		assertEquals("地面湿滑", preview.record?.details?.get("DESC")?.value)
	}

	private fun item(code: String, caption: String, sort: Int) =
		com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository.ItemRow(
			sheetCode = "AE_FALL",
			code = code,
			caption = caption,
			controlType = "Text",
			sortOrder = sort,
			groupName = null,
			mappingCode = null,
			optionSourceScript = null,
			preloadScript = null,
			triggerFields = null,
			uiExpr = null,
			dataExpr = null,
			onClickScript = null,
			extProperties = null,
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

	private fun nurse(ward: String) = LoginUser(
		id = 2,
		empNo = "N01",
		name = "护士",
		reserved = false,
		roles = listOf("HEAD_NURSE"),
		permissions = listOf("qc:adverse:view"),
		dataScope = DataScope(all = false, wards = listOf(ward), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "病区",
	)

	/** 临床责任人：无质控权限，仅能完成指派给自己的措施。 */
	private fun ownerNurse() = LoginUser(
		id = 3,
		empNo = "N01",
		name = "责任护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("clinical:qc-check"),
		dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
		defaultDeptId = 1,
		defaultDeptName = "病区",
	)

	private fun actionRow(
		ownerEmpNo: String?,
		status: Int,
		id: Long = 8,
		ownerName: String? = "责任护士",
	) = AdverseActionJdbcRepository.Row(
		id = id,
		eventId = 1,
		content = "加强巡视",
		ownerEmpNo = ownerEmpNo,
		ownerName = ownerName,
		dueDate = null,
		evidenceForms = null,
		status = status,
		doneAt = null,
		followupResult = null,
		followupNote = null,
		followupEmpNo = null,
		followupName = null,
		followupAt = null,
		sortOrder = 0,
		createTime = Instant.parse("2026-10-10T01:00:00Z"),
		updateTime = null,
	)

	private fun row(
		status: String,
		wardCode: String? = "W1",
		cureNo: String? = null,
	) = AdverseEventJdbcRepository.Row(
		id = 1,
		eventNo = "AE202610100001",
		eventType = "FALL",
		severity = "III",
		occurrenceKind = "HAPPENED",
		status = status,
		occurredAt = Instant.parse("2026-10-10T00:00:00Z"),
		wardCode = wardCode,
		deptCode = null,
		cureNo = cureNo,
		patientName = null,
		bedNo = null,
		title = "t",
		description = "d",
		immediateAction = null,
		reviewComment = null,
		sourceSheetCode = null,
		sourceRecordId = null,
		reporterEmpNo = "N01",
		reporterName = "护士",
		reviewerEmpNo = null,
		reviewerName = null,
		submittedAt = Instant.parse("2026-10-10T01:00:00Z"),
		closedAt = null,
		createTime = Instant.parse("2026-10-10T01:00:00Z"),
		updateTime = null,
	)
}
