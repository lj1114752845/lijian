package com.ljq.nursing.modules.bedside.application

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 床旁逾期扫描：默认每分钟一次，只做「刚逾期」提醒，不写库。
 * 关掉不影响清单查询（列表按 due_time 实时计算），只是没有实时提醒。
 */
@Component
@ConditionalOnProperty(prefix = "nursing.bedside.overdue", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class BedsideOverdueScheduler(
	private val overdue: BedsideOverdueService,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@Scheduled(
		fixedDelayString = "\${nursing.bedside.overdue.fixed-delay-ms:60000}",
		initialDelayString = "\${nursing.bedside.overdue.initial-delay-ms:90000}",
	)
	fun onSchedule() {
		try {
			overdue.scan()
		} catch (e: Exception) {
			// 扫描失败不能影响下一次调度
			log.warn("床旁逾期扫描失败：{}", e.message)
		}
	}
}
