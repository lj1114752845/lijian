package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService

/**
 * 护理任务参数（系统配置 [SysConfigGroups.TASK]）。
 * - [SysConfigKeys.ST_DUE_MINUTES]：单次(ST)超时宽限分钟。
 */
object NurseTaskMeta {
	const val ST_DUE_MINUTES = SysConfigKeys.ST_DUE_MINUTES
	const val DEFAULT_ST_DUE_MINUTES = 60

	fun stDueMinutes(config: SysConfigService): Int {
		val v = config.getInt(SysConfigGroups.TASK, SysConfigKeys.ST_DUE_MINUTES, DEFAULT_ST_DUE_MINUTES)
		return if (v >= 0) v else DEFAULT_ST_DUE_MINUTES
	}
}
