package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.stereotype.Component

data class BedsideProof(
	@field:NotBlank
	@field:Size(max = 64)
	val expect: String = "",
	@field:NotBlank
	@field:Size(max = 128)
	val value: String = "",
)

/**
 * 床旁扫码校验：按流程步骤配置的 scan_json 逐项比对。
 * 复核人（staff.*）不在此校验——避免「客户端给什么值就认什么值」的同值自证，
 * 统一由 [BedsideSecondCheckGuard] 做真实双人校验。
 */
@Component
class BedsideScanSupport(
	private val scope: BedsideWorkScope,
	private val flow: BedsideFlowConfigService,
	private val mapper: ObjectMapper,
) {
	fun verify(work: BedsideWorkRow, step: BedsideFlowStepRow, proofs: List<BedsideProof>) {
		val steps = flow.scanSteps(step)
		if (steps.isEmpty()) return
		val values = scope.findPatientValues(work.cureNo)
		val planBarcode = work.barcode?.trim()?.takeIf { it.isNotEmpty() }
			?: payloadText(work.payload, HisTaskPayloadKeys.BARCODE)
		val scanProofs = proofs.filterNot {
			it.expect.equals("staff.empNo", ignoreCase = true) ||
				it.expect.equals("task.staffEmpNo", ignoreCase = true)
		}
		val err = TaskExecSpec.verify(
			steps.map {
				TaskExecSpec.Step(
					it["op"]?.toString() ?: "scan",
					it["label"]?.toString() ?: "",
					it["expect"]?.toString() ?: "",
					it["scope"]?.toString() ?: "task",
				)
			},
			scanProofs.map { TaskExecSpec.Proof(it.expect, it.value) },
		) { expect -> resolveExpected(expect, values, planBarcode) }
		if (err != null) throw BizException.badRequest(err)
	}

	private fun resolveExpected(
		expect: String,
		patientValues: Map<String, String>,
		planBarcode: String?,
	): String? {
		TaskExecSpec.patField(expect)?.let { key ->
			patientValues[key]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
		}
		TaskExecSpec.planField(expect)?.let {
			planBarcode?.trim()?.takeIf { v -> v.isNotEmpty() }?.let { return it }
		}
		return null
	}

	fun payloadText(payload: String?, key: String): String? {
		if (payload.isNullOrBlank()) return null
		return try {
			val node = mapper.readTree(payload)
			val v = node.path(key)
			if (v.isMissingNode || v.isNull) null else v.asText("").trim().ifBlank { null }
		} catch (_: Exception) {
			null
		}
	}
}
