package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant
import java.time.LocalDate

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QcRiskTaskSyncTest {

	@Mock
	lateinit var tasks: NurseTaskJdbcRepository

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var sysConfig: SysConfigService

	lateinit var sync: QcRiskTaskSync

	private val actor = AuditActor(empNo = "QC1", name = "质控", at = Instant.parse("2026-10-16T08:00:00Z"))
	private val mapper = jacksonObjectMapper()

	@BeforeEach
	fun setUp() {
		whenever(sysConfig.getInt(any(), any(), any())).thenReturn(60)
		whenever(tasks.findPatientValues(any())).thenReturn(mapOf("patientId" to "P1"))
		whenever(tasks.upsertExternal(any(), any())).thenReturn(NurseTaskJdbcRepository.UpsertResult.CREATED)
		sync = QcRiskTaskSync(tasks, mapper, realtime, sysConfig)
	}

	@Test
	fun `syncOpen custom writes RISK_MEASURE task`() {
		sync.syncOpen(caseRow(), measure(ownerEmpNo = "N01", ownerName = "护士"), actor)
		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertExternal(captor.capture(), eq(actor))
		val t = captor.firstValue
		assert(t.sourceType == NurseTaskSourceTypes.RISK_MEASURE)
		assert(t.sourceRefId == "8")
		assert(t.payload!!.contains("qcOrigin"))
		assert(t.payload!!.contains("riskCaseId"))
	}

	@Test
	fun `syncOpen with careItem tags open tasks`() {
		whenever(tasks.listOpenByCareItemId("CI1")).thenReturn(
			listOf(
				NurseTaskJdbcRepository.TaskRow(
					id = "T1",
					careItemId = "CI1",
					taskType = "patrol",
					title = "巡视",
					content = "巡视",
					usageText = null,
					freq = "q2h",
					status = 1,
					listOpen = 1,
					listRankTime = Instant.parse("2026-10-16T08:00:00Z"),
					patientId = "P1",
					visitId = "10",
					cureNo = "C1",
					wardCode = "W1",
					planTime = Instant.parse("2026-10-16T08:00:00Z"),
					dueTime = null,
					assigneeEmpNo = null,
					assigneeName = null,
					executorEmpNo = null,
					executorName = null,
					sourceType = "CARE_RULE",
					sourceRefId = null,
					sourceEvent = null,
					sourceRecordId = null,
					sourceSubCode = QcRiskTaskOrigin.RULE_CODE,
					sheetCode = null,
					payload = """{"beforeComplete":[]}""",
					completeTime = null,
					completeBy = null,
					completeName = null,
					createTime = Instant.parse("2026-10-16T08:00:00Z"),
					createBy = "S",
					createName = "S",
					updateTime = null,
					updateBy = null,
					updateName = null,
					bedNo = null,
					patientName = null,
				),
			),
		)
		sync.syncOpen(
			caseRow(),
			measure(ownerEmpNo = "N01", ownerName = "护士"),
			actor,
			careItemId = "CI1",
			oneshot = false,
		)
		verify(tasks).markQcRiskOrigin(eq("T1"), eq(false), eq(8L), any(), eq(actor))
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `cancel cancels RISK_MEASURE tasks`() {
		sync.cancel(8, actor)
		verify(tasks).cancelPendingBySourceExact(NurseTaskSourceTypes.RISK_MEASURE, "8", actor)
	}

	private fun caseRow() = QcRiskCaseJdbcRepository.Row(
		id = 1,
		caseNo = "RK001",
		riskCode = "FALL",
		riskName = "跌倒",
		riskLevel = "HIGH",
		status = "ACTIVE",
		source = "RULE",
		cureNo = "C1",
		visitId = 10L,
		wardCode = "W1",
		deptCode = "D1",
		patientName = "张三",
		bedNo = "01",
		ownerEmpNo = "N01",
		ownerName = "护士",
		enrolledAt = Instant.parse("2026-10-16T08:00:00Z"),
		latestAssessRecordId = null,
		latestAssessAt = null,
		latestAssessSubmittedAt = null,
		clearedAt = null,
		clearReason = null,
		clearNote = null,
		remark = null,
		reopenCount = 0,
		lastReopenedAt = null,
		createTime = Instant.parse("2026-10-16T08:00:00Z"),
		updateTime = null,
	)

	private fun measure(ownerEmpNo: String?, ownerName: String?) = QcRiskMeasureJdbcRepository.Row(
		id = 8,
		caseId = 1,
		content = "床栏防护",
		source = "CUSTOM",
		tplCode = null,
		itemCode = null,
		freq = null,
		ownerEmpNo = ownerEmpNo,
		ownerName = ownerName,
		dueDate = LocalDate.parse("2026-10-17"),
		status = WorkStatus.PENDING,
		doneNote = null,
		evidenceForms = null,
		doneAt = null,
		doneBy = null,
		doneName = null,
		sortOrder = 0,
		createTime = Instant.parse("2026-10-16T08:00:00Z"),
		updateTime = null,
	)
}
