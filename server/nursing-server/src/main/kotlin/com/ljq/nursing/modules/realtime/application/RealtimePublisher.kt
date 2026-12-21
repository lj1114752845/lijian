package com.ljq.nursing.modules.realtime.application

import com.ljq.nursing.config.AppTimeZone
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.OffsetDateTime

@Service
class RealtimePublisher(
	private val hub: WardRealtimeHub,
	private val visits: CoreVisitJdbcRepository,
	private val beds: BedJdbcRepository,
) {
	fun taskChanged(
		cureNo: String?,
		op: String? = null,
		taskId: String? = null,
		status: Int? = null,
		wardCode: String? = null,
		excludeConnectionId: String? = null,
	) {
		publish(RealtimeEventTypes.TASK_CHANGED, cureNo, op, taskId, status, wardCode, excludeConnectionId)
	}

	fun patientChanged(
		cureNo: String?,
		op: String? = null,
		wardCode: String? = null,
		excludeConnectionId: String? = null,
	) {
		publish(RealtimeEventTypes.PATIENT_CHANGED, cureNo, op, null, null, wardCode, excludeConnectionId)
	}

	fun assessChanged(
		cureNo: String?,
		op: String? = null,
		wardCode: String? = null,
		excludeConnectionId: String? = null,
	) {
		publish(RealtimeEventTypes.ASSESS_CHANGED, cureNo, op, null, null, wardCode, excludeConnectionId)
	}

	/** 体温/日项目录入变更（病人页体温单刷新；不刷床卡）。 */
	fun vitalChanged(
		cureNo: String?,
		op: String? = null,
		wardCode: String? = null,
		excludeConnectionId: String? = null,
	) {
		publish(RealtimeEventTypes.VITAL_CHANGED, cureNo, op, null, null, wardCode, excludeConnectionId)
	}

	/** 交班单创建/保存/交班/接班/作废（病区广播）。 */
	fun handoverChanged(
		wardCode: String?,
		op: String,
		shiftId: Long?,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val rawWard = wardCode?.trim()?.takeIf { it.isNotEmpty() } ?: return@runAfterCommit
			val payload = basePayload(
				type = RealtimeEventTypes.HANDOVER_CHANGED,
				cureNo = null,
				op = op,
				taskId = null,
				status = null,
				wardCode = canonicalWardCode(rawWard),
				patientName = null,
				bedNo = null,
			).toMutableMap()
			if (shiftId != null) payload["shiftId"] = shiftId
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/** 不良事件状态变更（退回/重报/结案等）。 */
	fun adverseChanged(
		wardCode: String?,
		cureNo: String?,
		op: String,
		eventId: Long,
		eventNo: String?,
		reporterEmpNo: String?,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val hint = resolveVisitHint(cureNo)
			val rawWard = wardCode?.trim()?.takeIf { it.isNotEmpty() }
				?: hint?.wardCode
				?: return@runAfterCommit
			val payload = basePayload(
				type = RealtimeEventTypes.ADVERSE_CHANGED,
				cureNo = cureNo,
				op = op,
				taskId = null,
				status = null,
				wardCode = canonicalWardCode(rawWard),
				patientName = hint?.patientName,
				bedNo = hint?.bedNo,
			).toMutableMap()
			payload["eventId"] = eventId
			if (!eventNo.isNullOrBlank()) payload["eventNo"] = eventNo.trim()
			if (!reporterEmpNo.isNullOrBlank()) payload["reporterEmpNo"] = reporterEmpNo.trim()
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/**
	 * 院内通知：全连接扇出；LIST 带 empNos 由客户端过滤，ALL 不带则人人可收。
	 */
	fun noticeChanged(
		noticeId: Long,
		op: String,
		title: String?,
		scope: String,
		empNos: Collection<String>?,
		bizType: String?,
		level: String? = null,
		wardCode: String? = null,
		screenEnabled: Boolean = false,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val payload = LinkedHashMap<String, Any?>()
			payload["v"] = 1
			payload["type"] = RealtimeEventTypes.NOTICE_CHANGED
			payload["at"] = OffsetDateTime.now(AppTimeZone.ZONE).toString()
			payload["op"] = op.trim().ifBlank { "CREATE" }
			payload["noticeId"] = noticeId
			payload["scope"] = scope.trim().uppercase()
			if (!title.isNullOrBlank()) payload["title"] = title.trim()
			if (!bizType.isNullOrBlank()) payload["bizType"] = bizType.trim()
			// 客户端据此分流：IMPORTANT 拉起强制弹窗，NORMAL 只刷红点
			if (!level.isNullOrBlank()) payload["level"] = level.trim().uppercase()
			if (!wardCode.isNullOrBlank()) payload["wardCode"] = wardCode.trim()
			// 大屏据 screenEnabled 过滤：未勾选「发往大屏」的通知即使到了 DASH 连接也不展示
			payload["screenEnabled"] = screenEnabled
			val emps = empNos.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
			if (emps.isNotEmpty()) payload["empNos"] = emps
			putActorEmpNo(payload)
			hub.publishAll(payload, resolveExclude(excludeConnectionId))
		}
	}

	/** 质控检查问题指派/检查完成等（病区广播，客户端按 ownerEmpNo 过滤）。 */
	fun checkChanged(
		wardCode: String?,
		op: String,
		planId: Long,
		planNo: String?,
		issueId: Long?,
		ownerEmpNo: String?,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val rawWard = wardCode?.trim()?.takeIf { it.isNotEmpty() } ?: return@runAfterCommit
			val payload = basePayload(
				type = RealtimeEventTypes.CHECK_CHANGED,
				cureNo = null,
				op = op,
				taskId = null,
				status = null,
				wardCode = canonicalWardCode(rawWard),
				patientName = null,
				bedNo = null,
			).toMutableMap()
			payload["planId"] = planId
			if (!planNo.isNullOrBlank()) payload["planNo"] = planNo.trim()
			if (issueId != null) payload["issueId"] = issueId
			if (!ownerEmpNo.isNullOrBlank()) payload["ownerEmpNo"] = ownerEmpNo.trim()
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/** 质量指标周期确认/重开（病区广播；护理按病区刷新「指标关注」）。 */
	fun kpiChanged(
		wardCode: String?,
		op: String,
		periodId: Long,
		periodType: String?,
		periodKey: String?,
		alertCount: Int,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val rawWard = wardCode?.trim()?.takeIf { it.isNotEmpty() } ?: return@runAfterCommit
			val payload = basePayload(
				type = RealtimeEventTypes.KPI_CHANGED,
				cureNo = null,
				op = op,
				taskId = null,
				status = null,
				wardCode = canonicalWardCode(rawWard),
				patientName = null,
				bedNo = null,
			).toMutableMap()
			payload["periodId"] = periodId
			if (!periodType.isNullOrBlank()) payload["periodType"] = periodType.trim().uppercase()
			if (!periodKey.isNullOrBlank()) payload["periodKey"] = periodKey.trim()
			payload["alertCount"] = alertCount
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/** 高危个案认定/措施指派/转归（病区广播，客户端按 ownerEmpNo 过滤）。 */
	fun riskChanged(
		wardCode: String?,
		cureNo: String?,
		op: String,
		caseId: Long,
		caseNo: String?,
		measureId: Long?,
		ownerEmpNo: String?,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			val hint = resolveVisitHint(cureNo)
			// 转科改造（方案B）：高危个案推送以病人当前就诊病区为准（与列表口径一致）。
			val rawWard = hint?.wardCode?.trim()?.takeIf { it.isNotEmpty() }
				?: wardCode?.trim()?.takeIf { it.isNotEmpty() }
				?: return@runAfterCommit
			val payload = basePayload(
				type = RealtimeEventTypes.RISK_CHANGED,
				cureNo = cureNo,
				op = op,
				taskId = null,
				status = null,
				wardCode = canonicalWardCode(rawWard),
				patientName = hint?.patientName,
				bedNo = hint?.bedNo,
			).toMutableMap()
			payload["caseId"] = caseId
			if (!caseNo.isNullOrBlank()) payload["caseNo"] = caseNo.trim()
			if (measureId != null) payload["measureId"] = measureId
			if (!ownerEmpNo.isNullOrBlank()) payload["ownerEmpNo"] = ownerEmpNo.trim()
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/** 无法定位病区时（如滚动过程）通知所有在线订阅者刷新任务。 */
	fun taskChangedBroadcast(
		op: String? = null,
		excludeConnectionId: String? = null,
	) {
		runAfterCommit {
			hub.publishAll(
				basePayload(
					type = RealtimeEventTypes.TASK_CHANGED,
					cureNo = null,
					op = op,
					taskId = null,
					status = null,
					wardCode = null,
					patientName = null,
					bedNo = null,
				),
				excludeConnectionId = resolveExclude(excludeConnectionId),
			)
		}
	}

	fun resolveWardCode(cureNo: String?): String? = resolveVisitHint(cureNo)?.wardCode

	private fun publish(
		type: String,
		cureNo: String?,
		op: String?,
		taskId: String?,
		status: Int?,
		wardCode: String?,
		excludeConnectionId: String?,
	) {
		runAfterCommit {
			val hint = resolveVisitHint(cureNo)
			// 转科改造（方案B）：能按诊疗号定位就诊时以就诊当前病区为准，单据快照仅作回落。
			val rawWard = hint?.wardCode?.trim()?.takeIf { it.isNotEmpty() }
				?: wardCode?.trim()?.takeIf { it.isNotEmpty() }
				?: return@runAfterCommit
			val ward = findWard(rawWard)
			val payload = basePayload(
				type = type,
				cureNo = cureNo,
				op = op,
				taskId = taskId,
				status = status,
				wardCode = ward?.code?.trim()?.takeIf { it.isNotEmpty() } ?: rawWard.trim(),
				patientName = hint?.patientName,
				bedNo = hint?.bedNo,
			)
			val exclude = resolveExclude(excludeConnectionId)
			for (key in wardFanoutKeys(rawWard, ward)) {
				hub.publish(key, payload, exclude)
			}
		}
	}

	/** 事务内先发 SSE、客户端立刻拉库会读不到未提交行；提交后再扇出。 */
	private fun runAfterCommit(block: () -> Unit) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(
				object : TransactionSynchronization {
					override fun afterCommit() = block()
				},
			)
		} else {
			block()
		}
	}

	/** 就诊 ward_code 常为 HIS 编码，PC 订阅用护理 code：两个键都发。 */
	internal fun wardFanoutKeys(rawWard: String, hit: BedJdbcRepository.WardRow? = findWard(rawWard)): List<String> {
		return listOfNotNull(hit?.code, hit?.hisCode, rawWard)
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinctBy { it.uppercase() }
	}

	internal fun canonicalWardCode(rawWard: String): String =
		findWard(rawWard)?.code?.trim()?.takeIf { it.isNotEmpty() } ?: rawWard.trim()

	private fun findWard(rawWard: String): BedJdbcRepository.WardRow? {
		val key = rawWard.trim()
		if (key.isEmpty()) return null
		return try {
			beds.findEnabledWards().find {
				it.code.equals(key, ignoreCase = true) ||
					it.hisCode.equals(key, ignoreCase = true)
			}
		} catch (_: Exception) {
			null
		}
	}

	/**
	 * 显式传入优先；否则取当前请求 [RealtimeConnectionIds.HEADER]。
	 * 不再回退 jti：同账号多 tab 共用 jti，会误排除其它页签。
	 * 无头/无登录上下文（如定时滚动）→ 不排除。
	 */
	private fun resolveExclude(explicit: String?): String? =
		WardRealtimeHub.normalizeConnectionId(explicit)
			?: RealtimeConnectionIds.fromCurrentRequest()

	internal data class VisitHint(
		val wardCode: String?,
		val bedNo: String?,
		val patientName: String?,
	)

	internal fun resolveVisitHint(cureNo: String?): VisitHint? {
		val key = cureNo?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return try {
			val hint = visits.findRealtimeVisitHint(key) ?: return null
			VisitHint(hint.wardCode, hint.bedNo, hint.patientName)
		} catch (_: Exception) {
			null
		}
	}

	private fun basePayload(
		type: String,
		cureNo: String?,
		op: String?,
		taskId: String?,
		status: Int?,
		wardCode: String?,
		patientName: String?,
		bedNo: String?,
	): Map<String, Any?> {
		val map = LinkedHashMap<String, Any?>()
		map["v"] = 1
		map["type"] = type
		map["at"] = OffsetDateTime.now(AppTimeZone.ZONE).toString()
		if (!wardCode.isNullOrBlank()) map["wardCode"] = wardCode.trim()
		if (!cureNo.isNullOrBlank()) map["cureNo"] = cureNo.trim()
		if (!op.isNullOrBlank()) map["op"] = op.trim()
		if (!taskId.isNullOrBlank()) map["taskId"] = taskId.trim()
		if (status != null) map["status"] = status
		if (!patientName.isNullOrBlank()) map["patientName"] = patientName.trim()
		if (!bedNo.isNullOrBlank()) map["bedNo"] = bedNo.trim()
		putActorEmpNo(map)
		return map
	}

	/**
	 * 操作人工号：同账号其它端（PC↔App）可收提示但静音；发起连接仍由 [resolveExclude] 剔除。
	 * HIS/定时任务无登录上下文则不写。
	 */
	private fun putActorEmpNo(map: MutableMap<String, Any?>) {
		val emp = SecurityUsers.current()?.empNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		map["actorEmpNo"] = emp
	}
}
