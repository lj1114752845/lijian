package com.ljq.nursing.config

import org.springframework.boot.context.properties.ConfigurationProperties

/** 护理任务按义务频次滚动的调度配置。 */
@ConfigurationProperties(prefix = "nursing.task-roll")
data class NurseTaskRollProperties(
	/** 是否启用定时滚动（NurseTaskRollService） */
	val enabled: Boolean = true,
	/** 固定间隔（毫秒），默认 5 分钟 */
	val fixedDelayMs: Long = 300_000,
)
