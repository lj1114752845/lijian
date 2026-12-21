package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepUpsertRequest
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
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

/** 输血流程配置保存：独立入口只能是文书步骤，步骤可停用/删除/改码。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BloodFlowConfigServiceTest {
	@Mock lateinit var repo: BloodFlowStepJdbcRepository
	@Mock lateinit var jsonata: JsonataEval

	private val actor = AuditActor(empNo = "N001", name = "护士甲")

	private fun service() = BloodFlowConfigService(repo, jacksonObjectMapper(), jsonata)

	@Test
	fun `entry exec step is rejected before saving`() {
		val ex = assertThrows(BizException::class.java) {
			service().upsert(
				request(action = "REACTION", stepType = "EXEC", isEntry = true, uiOptions = mapOf("sheetCode" to "X")),
				actor,
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("独立入口"))
		verify(repo, never()).upsert(any(), any())
	}

	@Test
	fun `entry record step without sheet code is rejected`() {
		val ex = assertThrows(BizException::class.java) {
			service().upsert(request(action = "REACTION", stepType = "RECORD", isEntry = true), actor)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("sheetCode"))
		verify(repo, never()).upsert(any(), any())
	}

	@Test
	fun `entry record step with sheet code saves as entry`() {
		whenever(repo.upsert(any(), any())).thenReturn("S1")
		whenever(repo.findById("S1")).thenReturn(
			row(id = "S1", action = "REACTION", stepType = "RECORD", isEntry = true),
		)

		val vo = service().upsert(
			request(
				action = "REACTION",
				stepType = "RECORD",
				isEntry = true,
				uiOptions = mapOf("sheetCode" to "TRANSFUSION_REACTION"),
			),
			actor,
		)

		assertEquals("REACTION", vo.action)
		assertTrue(vo.isEntry)
		val cap = argumentCaptor<BloodFlowStepJdbcRepository.Upsert>()
		verify(repo).upsert(cap.capture(), eq(actor))
		assertTrue(cap.firstValue.isEntry)
	}

	@Test
	fun `linear record step saves without entry flag`() {
		whenever(repo.upsert(any(), any())).thenReturn("S2")
		whenever(repo.findById("S2")).thenReturn(row(id = "S2", action = "OBSERVE", stepType = "RECORD"))

		val vo = service().upsert(
			request(
				action = "observe",
				stepType = "RECORD",
				uiOptions = mapOf("sheetCode" to "TRANSFUSION_RECORD"),
			),
			actor,
		)

		assertEquals("OBSERVE", vo.action)
		assertFalse(vo.isEntry)
	}

	@Test
	fun `any action can be disabled`() {
		whenever(repo.upsert(any(), any())).thenReturn("S1")
		whenever(repo.findById("S1")).thenReturn(row(id = "S1", action = "START", stepType = "EXEC").copy(enabled = false))

		val vo = service().upsert(request(action = "START", stepType = "EXEC", enabled = false), actor)

		assertFalse(vo.enabled)
	}

	@Test
	fun `delete removes any action`() {
		whenever(repo.findById("S1")).thenReturn(row(id = "S1", action = "START", stepType = "EXEC"))

		service().delete("S1")

		verify(repo).deleteById("S1")
	}

	@Test
	fun `rename action updates row by id`() {
		whenever(repo.findById("S1")).thenReturn(row(id = "S1", action = "OBSERVE", stepType = "EXEC"))
		whenever(repo.findByAction("BLOOD", 1, "OBSERVE_60")).thenReturn(null)
		whenever(repo.upsert(any(), any())).thenReturn("S1")

		service().upsert(request(action = "observe_60", stepType = "EXEC", id = "S1"), actor)

		val cap = argumentCaptor<BloodFlowStepJdbcRepository.Upsert>()
		verify(repo).upsert(cap.capture(), eq(actor))
		assertEquals("S1", cap.firstValue.id)
		assertEquals("OBSERVE_60", cap.firstValue.action)
	}

	@Test
	fun `rename rejects action already used by another row`() {
		whenever(repo.findById("S1")).thenReturn(row(id = "S1", action = "OBSERVE", stepType = "EXEC"))
		whenever(repo.findByAction("BLOOD", 1, "START")).thenReturn(row(id = "S2", action = "START", stepType = "EXEC"))

		val ex = assertThrows(BizException::class.java) {
			service().upsert(request(action = "START", stepType = "EXEC", id = "S1"), actor)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("动作编码已存在"))
		verify(repo, never()).upsert(any(), any())
	}

	@Test
	fun `outboundEnabled follows step writeback flag only`() {
		val step = row(id = "S3", action = "START", stepType = "EXEC").copy(hisWriteback = true)

		assertTrue(service().outboundEnabled(step))
		assertFalse(service().outboundEnabled(step.copy(hisWriteback = false)))
		assertFalse(service().outboundEnabled(null))
	}

	private fun request(
		action: String,
		stepType: String,
		isEntry: Boolean = false,
		enabled: Boolean = true,
		uiOptions: Map<String, Any?>? = null,
		id: String? = null,
	) = BloodFlowStepUpsertRequest(
		id = id,
		action = action,
		actionName = action,
		stepType = stepType,
		isEntry = isEntry,
		sortNo = 10,
		enabled = enabled,
		uiOptions = uiOptions,
	)

	private fun row(
		id: String,
		action: String,
		stepType: String,
		isEntry: Boolean = false,
	) = BloodFlowStepJdbcRepository.StepRow(
		id = id,
		category = "BLOOD",
		flowVersion = 1,
		action = action,
		actionName = action,
		stepType = stepType,
		isEntry = isEntry,
		sortNo = 10,
		required = false,
		enabled = true,
		hisWriteback = false,
		scanJson = null,
		uiOptions = null,
	)
}
