package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideOverdueVo
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.LoginUser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * 床旁作业逾期识别。
 *
 * 逾期**不改状态**：状态只有「未完成(-1) + 终态」，多一个 OVERDUE 会污染所有
 * `status = -1` 的查询与推进判断。这里按 due_time 在读路径算展示态，
 * 定时扫描只负责「刚逾期」时给病区推一次实时提醒。
 */
@Service
class BedsideOverdueService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val flow: BedsideFlowConfigService,
	private val realtime: RealtimePublisher,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** 已提醒过的作业 id：同一作业只提醒一次；执行/取消后随扫描自然清出。 */
	private val notified: MutableSet<String> = ConcurrentHashMap.newKeySet()

	/** 病区逾期清单（读路径计算 overdueMinutes）。 */
	fun list(user: LoginUser, wardCode: String, now: Instant = Instant.now()): List<BedsideOverdueVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return works.listOverdue(scope.wardKeys(ward), now).map { toVo(it, now) }
	}

	/** 定时扫描：对新逾期作业按病人推送一次；返回本次新增提醒数。 */
	fun scan(now: Instant = Instant.now()): Int {
		val rows = works.listOverdue(null, now, limit = 500)
		// 已不逾期（执行完 / 取消 / 时间被改）的作业退出提醒记录，避免集合无限增长
		notified.retainAll(rows.mapTo(HashSet()) { it.id })
		val fresh = rows.filter { notified.add(it.id) }
		if (fresh.isEmpty()) return 0
		fresh.groupBy { it.cureNo }.forEach { (cureNo, list) ->
			realtime.taskChanged(
				cureNo = cureNo,
				op = "BEDSIDE_OVERDUE",
				taskId = null,
				wardCode = list.first().wardCode,
			)
		}
		log.info("床旁逾期扫描：新增逾期 {} 条，覆盖 {} 位病人", fresh.size, fresh.map { it.cureNo }.distinct().size)
		return fresh.size
	}

	private fun toVo(row: BedsideWorkRow, now: Instant): BedsideOverdueVo {
		val step = flow.resolveCurrent(row)
		val due = row.dueTime
		val minutes = if (due == null) 0L else {
			val secs = Duration.between(due, now).seconds
			if (secs <= 0) 0L else (secs + 59) / 60
		}
		return BedsideOverdueVo(
			id = row.id,
			category = row.category,
			title = row.title,
			status = row.status,
			cureNo = row.cureNo,
			wardCode = row.wardCode,
			currentAction = row.currentAction ?: step?.action,
			currentActionName = step?.actionName,
			planTime = row.planTime,
			dueTime = due,
			overdueMinutes = minutes,
		)
	}
}
