package com.ljq.nursing.common.status

/**
 * 作业结论码：护理任务、床旁执行、输血（血袋/核对）、手术、质控措施整改等共用一套。
 *
 * 一个作业（任务/执行单/血袋/核对单）落库只有两类信息：
 *  1. **走到哪一步** —— 由各表 `current_action` 指针表达，流程是活配置（步骤可增删），
 *     所以进度**不进** status：皮试两步只做完第一步，status 仍是 [PENDING]。
 *  2. **有没有结论** —— 就是本对象的六个值，[DONE] 在「末步执行成功」时统一附加。
 *
 * 明确不放进来的两件事：
 *  - **是否超时**：由 `due_time` 与完成时间在读写路径推导（床旁已是读路径算），
 *    不占状态码，否则待办又会分叉出「待办/已超时」「准时完成/超时完成」。
 *  - **做了什么/为什么**：原因、操作人、证据留在事件表，状态只表示结论。
 *
 * 已迁移：护理任务（`lmn_nurse_task`）、床旁执行（`lmn_bedside_work`）、
 * 输血血袋（`lmn_blood_bag`）、输血核对（`lmn_blood_check`）、手术台账（`lmn_surgery`）、
 * 质控三张「措施 / 整改」表（`lmn_qc_adverse_action` / `lmn_qc_check_issue` / `lmn_qc_risk_measure`）。
 * 至此所有「责任人待办型」作业都同一套码；新增作业表直接复用，不再另立状态枚举。
 *
 * 历史映射（已完成，留档用）：
 * ```
 * 护理任务 1 待办 / 4 已超时 → -1；2 已完成 / 7 超时执行 → 1；3 已取消 → 2；6 执行已取消 → 4；5 无需执行 → 5
 * 护理任务「手术通知」等纯告知任务 → 6（无需执行，不产生执行动作）
 * 床旁 OPEN / INFUSING → -1（输注中看 payload.infusionPhase 与 started_at）
 * 床旁 DONE / CANCELLED / VOIDED / DONE_CANCELLED → 1 / 2 / 3 / 4
 * 血袋 ISSUED~RETURNED 中间态 → -1（环节由四个时间戳推导）；销毁属正常完成 → 1；CANCELLED / VOIDED → 2 / 3
 * 输血核对 OPEN / DONE / FAILED / CANCELLED → -1 / 1 / 5 / 2
 * 手术 SCHEDULED / IN_PROGRESS → -1（手术中看 actual_start_time）；COMPLETED → 1；CANCELLED → 2
 * 质控措施/整改 OPEN / DONE / CANCELLED → -1 / 1 / 2（自查条目「待交证/已交证」同样 -1 / 1）
 * ```
 * 不套这套码的：输血**病例**（`lmn_blood_transfusion`）是流转聚合（RECEIVED/INFUSING/ENDED/COMPLETED…），
 * 审批/流转类与 HIS 镜像类同样保留原码。
 *
 * 三条使用规矩：
 *  1. 数字只表示结论，标签/中文由前端或 [displayName] 给，DB 列注释与 CHECK 必须同步。
 *  2. 业务代码不许散写数字比较，一律走本对象的方法或各模块自己的常量，否则 -1/1 会变成魔法数。
 *  3. 列表筛选桶名（[BUCKET_PENDING]/[BUCKET_DONE]/[BUCKET_CANCELLED]/[BUCKET_ALL]）保持字符串，
 *     它是查询语义、与存储值解耦；新增状态码时只改本对象，不动客户端。
 */
object WorkStatus {
	/** 未完成：一步都没做，或做到中间（进度看 current_action）。 */
	const val PENDING = -1

	/** 已完成：流程末步执行成功，由执行器统一附加。 */
	const val DONE = 1

	/** 未执行取消：HIS 停嘱/作废，一步都没做就终止。 */
	const val CANCELLED = 2

	/** 执行中作废：已经开工（如输注中）后被 HIS 停嘱/作废。 */
	const val VOIDED = 3

	/** 已执行作废：走完流程后又被 HIS 作废/停嘱，保留完成痕迹。 */
	const val DONE_CANCELLED = 4

	/** 未执行（非取消）：拒药/挂起/核对未通过等由患者或现场原因导致的「没做成」。 */
	const val SKIPPED = 5

	/** 无需执行：纯告知类作业（HIS 手术通知等），只展示不产生执行动作。 */
	const val NOT_REQUIRED = 6

	val ALL = setOf(PENDING, DONE, CANCELLED, VOIDED, DONE_CANCELLED, SKIPPED, NOT_REQUIRED)

	/** 有结论（含完成、中止、未执行）。 */
	val TERMINAL = ALL - PENDING

	/** 中止（列表「已取消」桶）。 */
	val ABORTED = setOf(CANCELLED, VOIDED, DONE_CANCELLED)

	/** SQL 片段：待办即 status = -1。 */
	const val PENDING_SQL = "-1"

	const val BUCKET_PENDING = "PENDING"
	const val BUCKET_DONE = "DONE"
	const val BUCKET_CANCELLED = "CANCELLED"
	const val BUCKET_SKIPPED = "SKIPPED"
	const val BUCKET_NOT_REQUIRED = "NOT_REQUIRED"
	const val BUCKET_ALL = "ALL"

	fun isPending(status: Int?): Boolean = status == PENDING

	fun isDoneLike(status: Int?): Boolean = status == DONE

	fun isAborted(status: Int?): Boolean = status != null && status in ABORTED

	fun isSkipped(status: Int?): Boolean = status == SKIPPED

	fun isTerminal(status: Int?): Boolean = status != null && status in TERMINAL

	/** 查询参数（"-1"/"1"/…）解析成状态码；未知值返回 null，由调用方报 400 或忽略。 */
	fun parse(raw: String?): Int? {
		val v = raw?.trim().orEmpty()
		if (v.isEmpty()) return null
		val code = v.toIntOrNull() ?: return null
		return if (code in ALL) code else null
	}

	/** 列表桶 → 该桶包含的状态码；[BUCKET_ALL] 返回全部。 */
	fun bucketStatuses(bucket: String?): Set<Int> = when (bucket?.trim()?.uppercase()) {
		BUCKET_PENDING -> setOf(PENDING)
		BUCKET_DONE -> setOf(DONE)
		BUCKET_CANCELLED -> ABORTED
		BUCKET_SKIPPED -> setOf(SKIPPED)
		BUCKET_NOT_REQUIRED -> setOf(NOT_REQUIRED)
		BUCKET_ALL -> ALL
		else -> emptySet()
	}

	/** 状态码 → 桶名（列表筛选回显用）。 */
	fun bucketOf(status: Int?): String = when (status) {
		PENDING -> BUCKET_PENDING
		DONE -> BUCKET_DONE
		CANCELLED, VOIDED, DONE_CANCELLED -> BUCKET_CANCELLED
		SKIPPED -> BUCKET_SKIPPED
		NOT_REQUIRED -> BUCKET_NOT_REQUIRED
		else -> BUCKET_ALL
	}

	/** 日志/审计用中文名；界面文案仍由前端维护。 */
	fun displayName(status: Int?): String = when (status) {
		PENDING -> "未完成"
		DONE -> "已完成"
		CANCELLED -> "已取消"
		VOIDED -> "执行中作废"
		DONE_CANCELLED -> "已执行作废"
		SKIPPED -> "未执行"
		NOT_REQUIRED -> "无需执行"
		else -> "未知"
	}
}
