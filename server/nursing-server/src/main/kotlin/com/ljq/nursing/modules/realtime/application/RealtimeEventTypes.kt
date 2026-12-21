package com.ljq.nursing.modules.realtime.application

/**
 * 实时事件类型（SSE 同通道，按 type 分类）：
 * - 数据刷新：TASK_/PATIENT_/ASSESS_/VITAL_/ADVERSE_/CHECK_/RISK_/KPI_/HANDOVER_CHANGED
 * - 院内通知：NOTICE_CHANGED（收件箱；落库后推送，客户端刷新铃铛）
 * - HEARTBEAT：保活
 */
object RealtimeEventTypes {
	const val TASK_CHANGED = "TASK_CHANGED"
	const val PATIENT_CHANGED = "PATIENT_CHANGED"
	const val ASSESS_CHANGED = "ASSESS_CHANGED"
	const val VITAL_CHANGED = "VITAL_CHANGED"
	const val ADVERSE_CHANGED = "ADVERSE_CHANGED"
	const val CHECK_CHANGED = "CHECK_CHANGED"
	const val RISK_CHANGED = "RISK_CHANGED"
	const val KPI_CHANGED = "KPI_CHANGED"
	const val HANDOVER_CHANGED = "HANDOVER_CHANGED"
	/** 院内通知收件箱有更新（与业务列表刷新分开）。 */
	const val NOTICE_CHANGED = "NOTICE_CHANGED"
	const val HEARTBEAT = "HEARTBEAT"
}
