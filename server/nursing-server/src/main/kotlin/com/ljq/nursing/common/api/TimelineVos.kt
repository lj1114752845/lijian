package com.ljq.nursing.common.api

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 时间轴一项：行=病人，列=小时。
 * [planTime] 为空表示未排期（不回落 dueTime），由前端落到「未排期」列并标注。
 */
data class TimelineItemVo(
	val id: String,
	val cureNo: String,
	val bedNo: String? = null,
	val patientName: String? = null,
	/** 护理任务类型 / 床旁作业种类码；中文与配色由前端映射 */
	val category: String,
	val title: String,
	val status: Int,
	val planTime: Instant? = null,
	val assigneeName: String? = null,
	val overdue: Boolean = false,
)

/**
 * 病区时间轴只读视图。
 * 列不再固定 24 格，而是由 [items] 实际占用的整点小时在前端生成（无任务的小时不展示）。
 * [startTime] 仅为当前小时整点，供前端高亮「当前小时」，不代表查询窗口。
 */
data class TimelineVo(
	val startTime: Instant,
	val items: List<TimelineItemVo> = emptyList(),
)

/** 时间轴辅助时间点。 */
object TimelineWindow {
	/** 当前小时起点（分/秒/纳秒归零）。 */
	fun startOfHour(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant =
		now.atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant()

	/** 当天 00:00：历史终态任务只回看到当天，未完成任务另行放开。 */
	fun startOfDay(start: Instant, zone: ZoneId = ZoneId.systemDefault()): Instant =
		start.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
}
