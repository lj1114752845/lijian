package com.ljq.nursing.modules.bedside.application

/**
 * 床旁作业 `lmn_bedside_work.source_type`。
 * 与护理任务来源分离；取值字符串可与护理任务侧同名（如 HIS_EXEC），但归属床旁契约。
 * 输血已独立到 `lmn_blood_*`，不再占用本枚举。
 */
object BedsideSourceTypes {
	/** HIS 执行计划 / 检验申请等 */
	const val HIS_EXEC = "HIS_EXEC"

	val ALL = setOf(HIS_EXEC)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
		return if (v in ALL) v else null
	}
}
