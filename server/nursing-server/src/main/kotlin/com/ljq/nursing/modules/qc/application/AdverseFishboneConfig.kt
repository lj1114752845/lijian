package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.qc.api.dto.AdverseFishboneCategoryVo
import com.ljq.nursing.modules.qc.api.dto.AdverseFishboneConfigVo

/**
 * 鱼骨分类与常见因素：全部来自系统配置分组 [QC_CATEGORY]，程序不内置分类。
 *
 * 一行一个分类：
 * - cfg_key = 分类码（如 people）
 * - name = 显示名
 * - sort_no = 排序
 * - cfg_value = 常见因素，一行一条（也可用 ； 或 , 分隔）
 * - remark = 可选颜色（#RRGGBB）
 */
object AdverseFishboneConfig {
	data class CategoryRow(
		val cfgKey: String,
		val name: String,
		val cfgValue: String?,
		val remark: String?,
		val sortNo: Int,
	)

	fun fromCategoryRows(rows: List<CategoryRow>): AdverseFishboneConfigVo {
		val categories = ArrayList<AdverseFishboneCategoryVo>()
		val presets = LinkedHashMap<String, List<String>>()
		val seen = HashSet<String>()
		val sorted = rows.sortedWith(compareBy({ it.sortNo }, { it.cfgKey }))
		for (row in sorted) {
			val code = normalizeCode(row.cfgKey) ?: continue
			if (!seen.add(code)) continue
			val name = row.name.trim().ifBlank { code }
			if (name.length > 64) continue
			categories.add(
				AdverseFishboneCategoryVo(
					code = code,
					name = name.take(64),
					sortNo = row.sortNo,
					color = normalizeColor(row.remark),
				),
			)
			val items = parsePresetsText(row.cfgValue)
			if (items.isNotEmpty()) presets[code] = items
			if (categories.size >= 20) break
		}
		return AdverseFishboneConfigVo(categories = categories, presets = presets)
	}

	/** 分类码：字母开头、字母数字下划线，最长 64。 */
	fun normalizeCode(cfgKey: String): String? {
		val key = cfgKey.trim()
		if (key.isEmpty() || key.length > 64) return null
		if (!key.matches(Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$"))) return null
		return key
	}

	fun parsePresetsText(raw: String?): List<String> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		val out = LinkedHashSet<String>()
		for (line in text.split('\n', '\r')) {
			val parts = line.split('；', ';', '，', ',', '|')
			for (part in parts) {
				val t = part.trim()
				if (t.isEmpty() || t.length > 80) continue
				out.add(t)
				if (out.size >= 20) return out.toList()
			}
		}
		return out.toList()
	}

	/**
	 * 责任人角色编码列表：一行一个，也可用 ；/, 分隔；保序去重。
	 * 仅接受字母开头的编码（与角色 code 约定一致）。
	 */
	fun parseRoleCodes(raw: String?): List<String> {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		val out = LinkedHashSet<String>()
		for (line in text.split('\n', '\r')) {
			val parts = line.split('；', ';', '，', ',', '|')
			for (part in parts) {
				val t = part.trim()
				if (t.isEmpty() || t.length > 64) continue
				if (!t.matches(Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$"))) continue
				out.add(t)
				if (out.size >= 40) return out.toList()
			}
		}
		return out.toList()
	}

	private fun normalizeColor(raw: String?): String? {
		val v = raw?.trim().orEmpty()
		if (v.isEmpty()) return null
		return if (v.matches(Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$"))) v else null
	}
}
