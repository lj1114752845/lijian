package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.infra.AdverseActionJdbcRepository
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class AdverseActionProgressTest {

	@Mock lateinit var actions: AdverseActionJdbcRepository
	@Mock lateinit var uploads: UploadResourceJdbcRepository

	private val mapper = jacksonObjectMapper()
	private val actor = AuditActor(empNo = "N01", name = "护士")

	private fun progress() = AdverseActionProgress(actions, uploads, mapper)

	private fun openAction(evidenceForms: String? = null) = AdverseActionJdbcRepository.Row(
		id = 8L,
		eventId = 1L,
		content = "交接班核查",
		ownerEmpNo = "N01",
		ownerName = "护士",
		dueDate = null,
		evidenceForms = evidenceForms,
		status = WorkStatus.PENDING,
		doneAt = null,
		followupResult = null,
		followupNote = null,
		followupEmpNo = null,
		followupName = null,
		followupAt = null,
		sortOrder = 0,
		createTime = Instant.parse("2026-11-07T00:00:00Z"),
		updateTime = Instant.parse("2026-11-07T00:00:00Z"),
	)

	@Test
	fun `maybeFinish marks done when all evidence ready`() {
		val evidence = EvidenceForms.encode(
			listOf(EvidenceForms.Input("完成说明", AdverseEvidenceForm.Reqs(note = true))),
			mapper,
		)!!
		val doneEvidence = EvidenceForms.write(
			EvidenceForms.read(evidence, mapper).map {
				it.copy(
					status = EvidenceForms.STATUS_DONE,
					data = """{"record":{"status":2},"details":{"NOTE":{"value":"ok","text":"ok"}}}""",
				)
			},
			mapper,
		)
		whenever(actions.findById(8L)).thenReturn(openAction(doneEvidence))

		progress().maybeFinish(8L, actor)

		verify(actions).markDone(eq(8L), any())
	}
}
