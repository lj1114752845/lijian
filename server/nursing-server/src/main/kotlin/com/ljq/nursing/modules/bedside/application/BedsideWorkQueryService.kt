package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.TimelineItemVo
import com.ljq.nursing.common.api.TimelineVo
import com.ljq.nursing.common.api.TimelineWindow
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkDetailVo
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class BedsideWorkQueryService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val stepUi: BedsideStepUi,
	private val flow: BedsideFlowConfigService,
	private val events: BedsideEventService,
	private val mapper: ObjectMapper,
) {
	fun get(user: LoginUser, id: String): BedsideWorkDetailVo {
		val row = works.findById(id.trim()) ?: throw BizException.badRequest("床旁作业不存在")
		scope.assertCureInScope(user, row.cureNo)
		val step = flow.resolveCurrent(row)
		val workEvents = events.listByWork(row.id)
		val executedActions = workEvents.map { it.action.trim().uppercase() }.toSet()
		val displaySteps = flow.allSteps(row.category, row.flowVersion).filter {
			!it.isEntry && (it.enabled || it.action.trim().uppercase() in executedActions)
		}
		val now = java.time.Instant.now()
		val overdueMinutes = overdueMinutes(row, now)
		return BedsideWorkDetailVo(
			id = row.id,
			category = row.category,
			flowVersion = row.flowVersion,
			status = row.status,
			currentAction = row.currentAction ?: step?.action,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			title = row.title,
			barcode = row.barcode,
			groupId = row.groupId,
			sourceType = row.sourceType,
			sourceRefId = row.sourceRefId,
			payload = parsePayload(row.payload),
			beforeComplete = flow.scanSteps(step),
			nextAction = step?.action,
			nextActionType = step?.stepType,
			nextActionName = step?.actionName,
			nextSheetCode = flow.sheetCode(step),
			requireSecondCheck = flow.secondCheck(step),
			nextIntervalMinutes = if (BedsideStepTypes.isTour(step?.stepType)) flow.intervalMinutes(step) else null,
			entries = stepUi.detailEntries(row, executedActions),
			events = workEvents,
			flowSteps = displaySteps.map { flow.toVo(it) },
			planTime = row.planTime,
			dueTime = row.dueTime,
			overdue = overdueMinutes > 0,
			overdueMinutes = overdueMinutes,
			startedAt = row.startedAt,
			endedAt = row.endedAt,
		)
	}

	/**
	 * 时间轴（只读）：行=病人、列=实际有作业的整点小时（前端生成，空小时不展示）。
	 * 不限制未来时间，当天起的作业全部返回；`cureNos` 为空即整个病区。
	 * `planTime` 为空不回落 dueTime，原样返回（前端标「未排期」）。
	 */
	fun timeline(
		user: LoginUser,
		wardCode: String,
		cureNos: Collection<String> = emptyList(),
		myPatients: Boolean = false,
		kinds: Collection<String>? = null,
	): TimelineVo {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		val cureKeys = cureNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		scope.assertWardInScope(user, ward)
		val kindList = normalizeKinds(kinds)
		val now = java.time.Instant.now()
		val start = TimelineWindow.startOfHour(now)
		val historyFloor = TimelineWindow.startOfDay(start)
		val rows = works.listTimelineByWard(
			scope.wardKeys(ward),
			historyFloor,
			cureNos = cureKeys,
			kinds = kindList,
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		)
		return TimelineVo(
			startTime = start,
			items = rows.map { row ->
				TimelineItemVo(
					id = row.id,
					cureNo = row.cureNo,
					bedNo = row.bedNo,
					patientName = row.patientName,
					category = row.category,
					title = row.title,
					status = row.status,
					planTime = row.planTime,
					overdue = BedsideWorkStatuses.canExecute(row.status) &&
						row.dueTime?.let { it < now } == true,
				)
			},
		)
	}

	/** 作业种类：未传不筛；传了非法值直接报错，避免静默放大成全量。 */
	private fun normalizeKinds(kinds: Collection<String>?): List<String>? {
		val raw = kinds?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
		if (raw.isEmpty()) return null
		return raw.map {
			BedsideWorkKinds.normalize(it) ?: throw BizException.badRequest("无效的作业类型：$it")
		}.distinct()
	}

	/** 逾期分钟数：仅开放态且 due_time 已过才算，其它情况返回 0。 */
	private fun overdueMinutes(row: BedsideWorkRow, now: java.time.Instant): Long {
		if (!BedsideWorkStatuses.canExecute(row.status)) return 0
		val due = row.dueTime ?: return 0
		val secs = java.time.Duration.between(due, now).seconds
		return if (secs <= 0) 0 else (secs + 59) / 60
	}

	private fun parsePayload(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}
}
