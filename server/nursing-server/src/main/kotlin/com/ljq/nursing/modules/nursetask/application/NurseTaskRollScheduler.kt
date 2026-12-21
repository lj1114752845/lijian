package com.ljq.nursing.modules.nursetask.application

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(prefix = "nursing.task-roll", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class NurseTaskRollScheduler(
	private val rollService: NurseTaskRollService,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	@Scheduled(
		fixedDelayString = "\${nursing.task-roll.fixed-delay-ms:300000}",
		initialDelayString = "\${nursing.task-roll.initial-delay-ms:60000}",
	)
	fun onSchedule() {
		val ok = rollService.roll()
		if (ok) log.debug("护理任务滚动已执行")
	}
}
