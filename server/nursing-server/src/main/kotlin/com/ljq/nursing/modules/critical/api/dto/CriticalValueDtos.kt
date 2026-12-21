package com.ljq.nursing.modules.critical.api.dto

import java.time.Instant

/**
 * 危急值（唯一数据源 lmn_critical_value）。
 * 弹窗、病人检查检验记录、签收/作废共用同一结构。
 */
data class CriticalValueVo(
	val id: String,
	/** HIS 危急值唯一号（幂等键） */
	val criticalId: String,
	/** LAB=检验 / EXAM=检查 */
	val kind: String,
	/** WorkStatus：-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废 */
	val status: Int,
	val cureNo: String,
	val patientId: String,
	val visitId: String? = null,
	/** 报告时病区快照 */
	val wardCode: String? = null,
	val bedNo: String? = null,
	val patientName: String? = null,
	/** 责护工号（弹窗归属判定：责护本人优先，无责护兜底病区全员） */
	val dutyNurseEmpNo: String? = null,
	val itemCode: String? = null,
	val itemName: String? = null,
	val resultValue: String? = null,
	val resultUnit: String? = null,
	val criticalLevel: String? = null,
	val applyNo: String? = null,
	val notifyRemark: String? = null,
	val reportTime: Instant? = null,
	val dueTime: Instant? = null,
	val signOffAt: Instant? = null,
	val signOffBy: String? = null,
	val signOffName: String? = null,
	/** 报告到签收的分钟数；未签收为空 */
	val responseMinutes: Long? = null,
	val overdue: Boolean = false,
)

/** 签收结果：返回最新状态，客户端据此出队或提示并发冲突。 */
data class CriticalValueSignVo(
	val id: String,
	val status: Int,
)
