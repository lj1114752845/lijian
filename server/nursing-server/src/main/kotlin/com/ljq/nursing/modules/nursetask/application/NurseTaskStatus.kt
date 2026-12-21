package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import java.time.Instant

/**
 * 护理任务结论码：直接复用跨模块 [WorkStatus]，本对象只留任务域的别名与判定。
 *
 * 任务没有「在途」概念（一次点击完成），所以本表只落这几个值：
 * ```
 * -1 未完成（待办，含已过 due_time 的逾期）  1 已完成
 *  2 未执行取消（待办/未执行被 HIS 停嘱作废）  4 已执行作废（完成后被 HIS 停嘱作废）
 *  5 未执行（拒药 / 挂起）  6 无需执行（HIS 手术通知等纯告知任务）
 * ```
 * [WorkStatus.VOIDED]（3 执行中作废）在本表**不会产生**，因为不存在「开工但未走完」的中间态；
 * 若要引入，必须同时改 CHECK 与所有 `status = 1` 的读写路径。
 *
 * 两条硬规矩：
 *  1. **超时不进 status**。逾期 = `status = -1 AND due_time < now`，超时完成 =
 *     `status = 1 AND complete_time > due_time`，一律读路径实时算（见 [isPastDue] / [isDoneLate]）；
 *     滚动调度不再落库改状态。
 *  2. `list_open` 只跟 `status = -1` 对齐（列表置顶），不再有「已超时」码需要一起置顶。
 */
object NurseTaskStatus {
	/** 未完成 / 待办。 */
	const val PENDING = WorkStatus.PENDING

	/** 已完成。 */
	const val DONE = WorkStatus.DONE

	/** 未执行取消。 */
	const val CANCELLED = WorkStatus.CANCELLED

	/** 已执行作废：完成之后才被外部作废。 */
	const val DONE_CANCELLED = WorkStatus.DONE_CANCELLED

	/** 未执行（拒药 / 挂起）。 */
	const val SKIP = WorkStatus.SKIPPED

	/** 无需执行：纯告知类任务（HIS 手术通知），只展示、不产生执行动作。 */
	const val NOT_REQUIRED = WorkStatus.NOT_REQUIRED

	/**
	 * 可被外部（HIS 停嘱/作废等）取消的状态：待办(-1) / 已完成(1) / 未执行(5)。
	 * SKIP 也须可取消，否则停嘱后永久滞留成僵尸待办；待办与 SKIP 落 2，已完成落 4（保留完成痕迹）。
	 */
	const val CANCELLABLE_SQL_IN = "-1, 1, 5"

	/** 已生成且未取消：仅未执行取消(2)不占措施生成额度。 */
	const val GENERATED_NOT_CANCELLED_SQL_IN = "-1, 1, 4, 5, 6"

	/** 措施停用/复评/出院时取消：待办与拒药/挂起，保留已有结论历史。 */
	const val UNEXECUTED_CANCELLABLE_SQL_IN = "-1, 5"

	/** 告知类任务（无需执行）可被 HIS 重推覆盖：待办 / 已取消（可恢复排期）/ 无需执行。 */
	const val NOTICE_REFRESHABLE_SQL_IN = "-1, 2, 6"

	/** 告知类任务可取消：待办 / 无需执行。 */
	const val NOTICE_CANCELLABLE_SQL_IN = "-1, 6"

	/** 仍可点「完成」：只有未完成（逾期也属于未完成）。 */
	fun canComplete(status: Int?): Boolean = status == PENDING

	/** 未结束、占坑（阻止同措施再插首条任务）。 */
	fun isOpen(status: Int?): Boolean = status == PENDING

	fun isDoneLike(status: Int?): Boolean = status == DONE

	/** 待办且 due_time 已过：逾期（只在读路径判定，不改状态）。 */
	fun isPastDue(status: Int?, dueTime: Instant?, now: Instant = Instant.now()): Boolean =
		status == PENDING && dueTime != null && dueTime.isBefore(now)

	/** 已完成且完成时间晚于截止：超时完成（只在读路径判定）。 */
	fun isDoneLate(status: Int?, dueTime: Instant?, completeTime: Instant?): Boolean =
		status == DONE && dueTime != null && completeTime != null && completeTime.isAfter(dueTime)

	/** 界面/提示用中文名，不把数字暴露给用户；未落到本域的值回落到 [WorkStatus]。 */
	fun displayName(status: Int?): String = when (status) {
		PENDING -> "待办"
		DONE -> "已完成"
		CANCELLED -> "已取消"
		DONE_CANCELLED -> "已执行作废"
		SKIP -> "未执行"
		NOT_REQUIRED -> "无需执行"
		else -> WorkStatus.displayName(status)
	}

	fun staleConflict(status: Int?): Nothing {
		throw BizException.conflict("任务状态已变化，当前为：${displayName(status)}")
	}

	/** 写入 list_open：1=待办（置顶），0=其余（含 SKIP / NOT_REQUIRED）。 */
	fun listOpenFlag(status: Int?): Int = if (isOpen(status)) 1 else 0
}
