package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 体温单策略（系统配置 [SysConfigGroups.VITAL]）。
 * - [SysConfigKeys.EDIT_WINDOW_HOURS]：可编辑滑动窗小时，默认 12。
 */
object VitalPolicyMeta {
	const val EDIT_WINDOW_HOURS = SysConfigKeys.EDIT_WINDOW_HOURS

	const val DEFAULT_EDIT_WINDOW_HOURS = 12
	const val MIN_EDIT_WINDOW_HOURS = 1
	const val MAX_EDIT_WINDOW_HOURS = 168

	/** 血压底栏区间起点：[00,12) / [12,24)。 */
	val BP_HOURS: List<Int> = listOf(0, 12)

	fun editWindowHours(config: SysConfigService): Int {
		val raw = config.getInt(SysConfigGroups.VITAL, SysConfigKeys.EDIT_WINDOW_HOURS, DEFAULT_EDIT_WINDOW_HOURS)
		return raw.coerceIn(MIN_EDIT_WINDOW_HOURS, MAX_EDIT_WINDOW_HOURS)
	}

	/** 血压底栏固定展示条数：区间 [00,12) / [12,24) 各取最新。 */
	fun bpTimesPerDay(): Int = BP_HOURS.size

	/** 血压区间起点（小时），左闭右开。 */
	fun bpHours(): List<Int> = BP_HOURS

	fun isSlotEditable(recordTime: Instant, now: Instant, windowHours: Int): Boolean {
		val notBefore = now.minus(windowHours.toLong(), ChronoUnit.HOURS)
		return !recordTime.isBefore(notBefore) && !recordTime.isAfter(now)
	}

	fun isDayEditable(recordDate: LocalDate, notBeforeLocalDate: LocalDate, today: LocalDate): Boolean {
		return !recordDate.isBefore(notBeforeLocalDate) && !recordDate.isAfter(today)
	}
}
