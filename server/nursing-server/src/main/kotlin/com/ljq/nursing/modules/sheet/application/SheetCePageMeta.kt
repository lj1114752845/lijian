package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService

/**
 * 文书 CE 纸张页边距（系统配置 [SysConfigGroups.SHEET] / [SysConfigKeys.PAGE_MARGINS]）。
 * 与 @hufe921/canvas-editor `margins: [上,右,下,左]` px 一致；默认 100,120,100,120。
 */
object SheetCePageMeta {
	val DEFAULT_MARGINS: List<Int> = listOf(100, 120, 100, 120)

	fun pageMargins(config: SysConfigService): List<Int> =
		parseMargins(config.getString(SysConfigGroups.SHEET, SysConfigKeys.PAGE_MARGINS, ""))
			?: DEFAULT_MARGINS

	/**
	 * 解析 `100,120,100,120` 或 `[100,120,100,120]`；非法/不足四项返回 null。
	 * 各项须为 0–500 的整数。
	 */
	fun parseMargins(raw: String?): List<Int>? {
		val s = raw?.trim().orEmpty()
		if (s.isEmpty()) return null
		val body = s.removePrefix("[").removeSuffix("]").trim()
		val parts = body.split(Regex("[,，;；\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }
		if (parts.size != 4) return null
		val nums = parts.mapNotNull { it.toIntOrNull() }
		if (nums.size != 4) return null
		if (nums.any { it < 0 || it > 500 }) return null
		return nums
	}
}
