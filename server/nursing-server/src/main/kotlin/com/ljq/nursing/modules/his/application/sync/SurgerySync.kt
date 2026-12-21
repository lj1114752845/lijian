package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.surgery.application.SurgeryStatuses
import com.ljq.nursing.modules.surgery.infra.SurgeryJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 手术入站：落台账 upsert / 取消，并同步一条「无需执行」的手术通知护理任务（只展示）。
 * 术前动作仍由规则 HIS_SURGERY_PRE_OP → PRE_OP_CARE 护理包派生（patrol 措施带扫码/交证）；
 * 交班手术重点读 lmn_surgery 台账。取消由规则 hasOpenSurgery=false 分支 stopTpl 处理。
 */
@Service
class SurgerySync(
	private val riskRepo: PatVisitRiskJdbcRepository,
	private val surgeries: SurgeryJdbcRepository,
	private val tasks: NurseTaskJdbcRepository,
	private val mapper: ObjectMapper,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	@Transactional
	fun applySurgery(body: JsonNode, action: String = SurgeryActions.SCHEDULED): HisApplySummary {
		val surgeryId = HisJson.text(body, "surgeryId")
			?: throw BizException.badRequest("surgeryId 不能为空")
		val rawStatus = HisJson.text(body, "status")
		if (!SurgeryStatuses.isKnown(rawStatus)) {
			throw BizException.badRequest("手术状态无法识别：${rawStatus?.trim()}，请核对 adapter 映射")
		}
		val phase = SurgeryStatuses.phaseOf(rawStatus)
		val status = SurgeryStatuses.codeOf(phase)

		if (phase == SurgeryStatuses.Phase.CANCELLED) {
			val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
				?: throw BizException.badRequest("cureNo 不能为空")
			// 台账先置取消（保留行，便于追溯）。
			// 手术通知任务随之置为已取消；术前护理包仍由规则 HIS_SURGERY_PRE_OP 的
			// hasOpenSurgery=false 分支 stopTpl 停掉。
			val cancelled = surgeries.cancel(cureNo, surgeryId, HisJson.text(body, "statusReason"), actor)
			tasks.cancelNotice(NurseTaskSourceTypes.SURGERY, surgeryId, actor)
			// 术标只看台账是否还有未结束手术，不再从任务反推
			val stillHasSurgery = surgeries.existsOpenByCureNo(cureNo)
			val visitId = riskRepo.findVisitIdByCureNo(cureNo)
			val visit = support.visitSnapshot(cureNo)
			support.notifyTasks(cureNo, action)
			if (visit != null) support.notifyPatient(cureNo, "SURGERY")
			return HisApplySummary(
				updated = cancelled.coerceAtLeast(0),
				skipped = if (cancelled > 0) 0 else 1,
				ruleTrigger = visit?.let {
					HisRuleTrigger(
						eventCode = action,
						patientId = it.patientId,
						visitId = it.visitId ?: visitId?.toString(),
						cureNo = cureNo,
						payload = mapOf(
							"status" to status,
							"surgeryId" to surgeryId,
							"hasOpenSurgery" to stillHasSurgery,
						),
					)
				},
			)
		}

		val cureNo = HisJson.text(body, "visitNo")
			?: throw BizException.badRequest("cureNo 不能为空")
		val visitId = riskRepo.findVisitIdByCureNo(cureNo)
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在: $cureNo")
		// 手术名必填（台账 NOT NULL）：不得用手术号臆造名称落库并派进任务标题
		val surgeryName = HisJson.text(body, "surgeryName")
			?: throw BizException.badRequest("surgeryName 不能为空")
		val scheduled = HisJson.parseInstant(HisJson.text(body, "scheduledTime"))
		val orName = HisJson.text(body, "orName")
		val surgeonName = HisJson.text(body, "surgeonName")
		val preOpPrep = HisJson.text(body, "preOpPrep")
		// 手术信息落台账：一台手术一行，多次手术即多行；术前动作由规则派生护理包，
		// 护理任务侧只同步一条「无需执行」的手术通知，供病区列表展示。
		val ledgerExisted = surgeries.findId(cureNo, surgeryId) != null
		val surgeryPk = surgeries.upsert(
			SurgeryJdbcRepository.SurgeryUpsert(
				hisSurgeryId = surgeryId,
				cureNo = cureNo,
				patientId = visit.patientId,
				visitId = visit.visitId?.toLongOrNull(),
				wardCode = visit.wardCode,
				surgeryName = surgeryName,
				scheduledTime = scheduled,
				orName = orName,
				surgeonName = surgeonName,
				preOpPrep = preOpPrep,
				status = status,
				// 结论码只说「有没有结论」，环节靠这两个时刻：手术中补开始、完成补结束（只补不清）
				startedAt = if (phase == SurgeryStatuses.Phase.IN_PROGRESS) actor.at else null,
				endedAt = if (phase == SurgeryStatuses.Phase.COMPLETED) actor.at else null,
				statusReason = HisJson.text(body, "statusReason"),
				// 非取消态（含取消后恢复排期）不残留上次取消原因
				clearStatusReason = true,
				sourceEvent = "INTEGRATION",
				payloadJson = body.toString(),
			),
			actor,
		)
		// 术前任务硬编码派生已退役（原 SURGERY_PREP_STEPS 4条与 PRE_OP_CARE 护理包双轨冗余）：
		// 手术落台账 + 一条无需执行的手术通知；术前动作由规则 HIS_SURGERY_PRE_OP → PRE_OP_CARE 护理包派生（patrol 措施带扫码/交证）。
		// created 语义 = 台账首推（供规则 when payload.created=true 派护理包）；重推更新不重复派。
		val ledgerCreated = surgeryPk != null && !ledgerExisted
		upsertSurgeryNotice(cureNo, visit, surgeryId, surgeryName, scheduled, orName, surgeonName, preOpPrep, status, phase, action)
		support.notifyTasks(cureNo, action)
		support.notifyPatient(cureNo, "SURGERY")
		return HisApplySummary(
			created = if (ledgerCreated) 1 else 0,
			updated = if (ledgerCreated) 0 else 1,
			ruleTrigger = HisRuleTrigger(
				eventCode = action,
				patientId = visit.patientId,
				visitId = visit.visitId ?: visitId?.toString(),
				cureNo = cureNo,
				payload = mapOf(
					"status" to status,
					"phase" to phase.name,
					"surgeryId" to surgeryId,
					"surgeryName" to surgeryName,
					// 以台账为准：已完成/取消的手术不再挂术标
					"hasOpenSurgery" to surgeries.existsOpenByCureNo(cureNo),
					// 仅台账首推触发下游护理包派发；HIS 重推（更新）不重复派
					"created" to ledgerCreated,
				),
			),
		)
	}

	/**
	 * 手术通知：一条 HIS 手术 → 一条「无需执行」护理任务，供病区列表/时间轴展示。
	 * 同一 surgeryId 重推只刷新时间与内容；取消由 [cancelNotice] 置为已取消。
	 */
	private fun upsertSurgeryNotice(
		cureNo: String,
		visit: VisitSnap,
		surgeryId: String,
		surgeryName: String,
		scheduled: Instant?,
		orName: String?,
		surgeonName: String?,
		preOpPrep: String?,
		status: Int,
		phase: SurgeryStatuses.Phase,
		action: String,
	) {
		val planTime = scheduled ?: actor.at
		val timeText = LocalDateTime.ofInstant(planTime, ZoneId.systemDefault()).format(NOTICE_TIME_FMT)
		val parts = buildList {
			add("计划时间：$timeText")
			orName?.trim()?.takeIf { it.isNotEmpty() }?.let { add("手术室：$it") }
			surgeonName?.trim()?.takeIf { it.isNotEmpty() }?.let { add("主刀：$it") }
			preOpPrep?.trim()?.takeIf { it.isNotEmpty() }?.let { add("术前准备：$it") }
		}
		val payload = mapper.createObjectNode().apply {
			put("surgeryId", surgeryId)
			put("surgeryName", surgeryName)
			put("status", status)
			put("phase", phase.name)
			put("planTime", planTime.toString())
			scheduled?.let { put("scheduledTime", it.toString()) }
			orName?.takeIf { it.isNotBlank() }?.let { put("orName", it) }
			surgeonName?.takeIf { it.isNotBlank() }?.let { put("surgeonName", it) }
			preOpPrep?.takeIf { it.isNotBlank() }?.let { put("preOpPrep", it) }
		}
		tasks.upsertNotice(
			NurseTaskJdbcRepository.ExternalTaskInsert(
				taskType = NurseTaskTypes.HIS_SURGERY_NOTICE,
				title = "手术通知：$surgeryName".take(200),
				content = parts.joinToString("；").take(1000),
				usageText = null,
				freq = null,
				status = NurseTaskStatus.NOT_REQUIRED,
				patientId = visit.patientId,
				visitId = visit.visitId,
				cureNo = cureNo,
				wardCode = visit.wardCode,
				planTime = planTime,
				dueTime = null,
				sourceType = NurseTaskSourceTypes.SURGERY,
				sourceRefId = surgeryId,
				sourceEvent = action,
				payload = payload.toString(),
			),
			actor,
		)
	}

	private companion object {
		val NOTICE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
	}
}