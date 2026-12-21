package com.ljq.nursing.modules.care.application

/**
 * 护理规则/模板病区范围：
 * - `*`（或空）= 匹配全部病区
 * - 其它 = 逗号分隔的多选病区代码（去空白、忽略大小写；含 `*` 时视为全部）
 */
object CareWardScope {
	const val ALL = "*"
	/** 落库上限（与 DDL `ward_scope` 对齐） */
	const val MAX_STORED_LEN = 512

	/**
	 * 规范化为落库串：全部 → `*`；否则去重后按原码顺序用逗号拼接。
	 * @throws IllegalArgumentException 非法或超长
	 */
	fun normalize(raw: String?): String {
		val tokens = tokenize(raw)
		if (tokens.isEmpty() || tokens.any { it == ALL }) {
			return ALL
		}
		val seen = LinkedHashSet<String>()
		for (t in tokens) {
			if (t.isEmpty()) continue
			val key = t.uppercase()
			if (seen.any { it.uppercase() == key }) continue
			seen += t
		}
		if (seen.isEmpty()) return ALL
		val stored = seen.joinToString(",")
		if (stored.length > MAX_STORED_LEN) {
			throw IllegalArgumentException("病区范围过长（最多 ${MAX_STORED_LEN} 字符）")
		}
		return stored
	}

	/** 规则是否适用于病人当前病区；病人病区未知时仅 `*` 可匹配。 */
	fun matches(scope: String?, wardCode: String?): Boolean {
		val tokens = tokenize(scope)
		if (tokens.isEmpty() || tokens.any { it == ALL }) return true
		val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
		return tokens.any { it.equals(ward, ignoreCase = true) }
	}

	private fun tokenize(raw: String?): List<String> {
		val s = raw?.trim().orEmpty()
		if (s.isEmpty()) return emptyList()
		return s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
	}
}
