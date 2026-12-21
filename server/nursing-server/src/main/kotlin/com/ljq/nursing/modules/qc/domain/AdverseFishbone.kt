package com.ljq.nursing.modules.qc.domain

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper

/**
 * 不良事件 RCA 鱼骨因素：分类码 → 因素文案。
 * 分类清单不在程序内定义，全部来自系统配置。
 */
data class AdverseFishbone(
	val causes: Map<String, List<String>> = emptyMap(),
) {
	fun normalized(): AdverseFishbone {
		val out = LinkedHashMap<String, List<String>>()
		for ((rawCode, items) in causes) {
			val code = rawCode.trim()
			if (code.isEmpty()) continue
			val cleaned = clean(items)
			if (cleaned.isNotEmpty()) out[code] = cleaned
		}
		return AdverseFishbone(out)
	}

	fun isEmpty(): Boolean = causes.values.all { it.isEmpty() }

	/** 汇总文案；[labelByCode] 缺省则用分类码。 */
	fun flatCauses(labelByCode: Map<String, String> = emptyMap()): List<String> {
		val lines = ArrayList<String>()
		for ((code, items) in causes) {
			val label = labelByCode[code]?.trim()?.ifBlank { null } ?: code
			for (it in items) {
				val t = it.trim()
				if (t.isNotEmpty()) lines.add("$label：$t")
			}
		}
		return lines
	}

	companion object {
		private val MAP_TYPE = object : TypeReference<LinkedHashMap<String, List<String>>>() {}

		fun empty() = AdverseFishbone()

		fun fromJson(raw: String?, mapper: ObjectMapper): AdverseFishbone {
			val text = raw?.trim().orEmpty()
			if (text.isEmpty()) return empty()
			return try {
				val map = mapper.readValue(text, MAP_TYPE)
				AdverseFishbone(map ?: emptyMap()).normalized()
			} catch (_: Exception) {
				empty()
			}
		}

		fun toJson(bone: AdverseFishbone?, mapper: ObjectMapper): String? {
			val n = bone?.normalized() ?: return null
			if (n.isEmpty()) return null
			return mapper.writeValueAsString(n.causes)
		}

		private fun clean(items: List<String>): List<String> =
			items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20)
	}
}
