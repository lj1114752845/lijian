package com.ljq.nursing.modules.transfusion.application

/**
 * 护理输血流程内部事件码。
 *
 * 护理流程只认自己的步骤语义，不感知 HIS 事件编码；HIS/HIRP014 的编码映射
 * 由 adapter 负责（HIS 模拟器 HIRP014：RECEIVE→9、START→10、TOUR→11、RECYCLE→12、
 * DESTROY→13、OBSERVE→14、END→15、POST_OBSERVE→16、RECORD→17）。
 */
object BloodEventCodes {
	const val RECEIVE = "RECEIVE"
	const val START = "START"
	const val OBSERVE = "OBSERVE"
	const val END = "END"
	const val POST_OBSERVE = "POST_OBSERVE"
	const val RECYCLE = "RECYCLE"
	const val RECORD = "RECORD"
	/** 文书类主链步骤（按病区可停用）。 */
	const val PRE_ASSESS = "PRE_ASSESS"
	const val VITAL = "VITAL"
	const val POST_ASSESS = "POST_ASSESS"
	/** 输血反应：独立入口，不进入线性主链；HIS 模拟器 HIRP014 无对应编码。 */
	const val REACTION = "REACTION"
	/** 中止输血：独立入口，输注中提前结束，回写 HIS 仍复用 END(15)。 */
	const val ABORT = "ABORT"
	/** 取消输血：独立入口，未开始输注前本地作废，HIRP014 无对应事件。 */
	const val CANCEL = "CANCEL"
	/** 输血巡回开始（HIRP014 11）。 */
	const val TOUR = "TOUR"
	/** 血袋销毁（HIRP014 13）。 */
	const val DESTROY = "DESTROY"

	/** 血袋事件幂等键；本地台账与 HIS requestId 必须完全一致。 */
	fun bagSubjectKey(bagId: String, action: String): String =
		"BE-BAG:${bagId.trim()}:${action.trim().uppercase()}"

	/** 病例级事件幂等键；当前输血事件以血袋级为主。 */
	fun caseSubjectKey(transfusionId: String, action: String): String =
		"BE-CASE:${transfusionId.trim()}:${action.trim().uppercase()}"

	/** 仅用于未配置 actionName 的内置动作兜底，不限制自定义 action。 */
	fun name(code: String): String = when (code.trim().uppercase()) {
		RECEIVE -> "血袋核收"
		START -> "床旁输注"
		OBSERVE -> "开始后观察"
		END -> "输血结束"
		POST_OBSERVE -> "结束后观察"
		RECYCLE -> "血袋回收"
		RECORD -> "填写输血记录"
		PRE_ASSESS -> "输血前评估"
		VITAL -> "输血中体征"
		POST_ASSESS -> "输血后评估"
		REACTION -> "输血反应"
		ABORT -> "中止输血"
		CANCEL -> "取消输血"
		TOUR -> "输血巡回开始"
		DESTROY -> "血袋销毁"
		else -> code.trim()
	}
}
