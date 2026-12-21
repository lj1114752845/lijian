package com.ljq.nursing.modules.qc.domain

import com.ljq.nursing.common.status.WorkStatus

/**
 * 质控三张「措施 / 整改」表共用统一结论码（与护理任务、床旁、输血、手术一致）：
 * `-1 未完成 / 1 已完成 / 2 已取消`。
 *
 * 覆盖：
 *  - `lmn_qc_adverse_action`（不良事件整改措施，责任人待办）
 *  - `lmn_qc_check_issue`（检查问题整改，责任人待办）
 *  - `lmn_qc_risk_measure`（高危风险措施，责任人待办）
 *
 * **不套**这套码的（保留原码，别硬迁）：
 *  - 不良事件单 `lmn_qc_adverse_event`（DRAFT/SUBMITTED/ANALYZING/IMPROVING/CLOSED）
 *  - 检查计划 `lmn_qc_check_plan`（PLANNED/IN_PROGRESS/IMPROVING/CLOSED/CANCELLED）
 *  - 检查记录（DRAFT/SUBMITTED）、风险个案（ACTIVE/CLEARED/CANCELLED）、KPI 周期（DRAFT/CONFIRMED）
 *  它们是审批/流转语义，一个周期内会来回切换，塞进结论码会丢掉「审到哪一步」。
 *
 * 进度（交了几份证据、被打回几次）不进 status：看 `evidence_forms`、`done_at`、跟进记录。
 */
object QcWorkStatuses {
	/** 未完成：责任人还没做完（含被打回重做）。 */
	const val PENDING = WorkStatus.PENDING

	/** 已完成。 */
	const val DONE = WorkStatus.DONE

	/** 已取消：未执行就被关掉（个案取消、出院关待办等）。 */
	const val CANCELLED = WorkStatus.CANCELLED

	/** 不良事件整改措施：未完成 / 已完成。 */
	fun actionLabel(status: Int?): String = when (status) {
		WorkStatus.PENDING -> "未完成"
		WorkStatus.DONE -> "已完成"
		else -> WorkStatus.displayName(status)
	}

	/** 检查问题（整改）：待整改 / 已完成 / 已取消。 */
	fun issueLabel(status: Int?): String = when (status) {
		WorkStatus.PENDING -> "待整改"
		WorkStatus.DONE -> "已完成"
		else -> WorkStatus.displayName(status)
	}

	/** 高危风险措施：待完成 / 已完成 / 已取消。 */
	fun measureLabel(status: Int?): String = when (status) {
		WorkStatus.PENDING -> "待完成"
		WorkStatus.DONE -> "已完成"
		else -> WorkStatus.displayName(status)
	}

	/** 自查条目「证据交没交」：同一套码的 -1/1，标签另给（待交证 / 已交证）。 */
	fun evidenceLabel(status: Int?): String = if (status == WorkStatus.DONE) "已交证" else "待交证"
}
