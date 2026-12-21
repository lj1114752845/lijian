package com.ljq.nursing.modules.asr.application

import com.ljq.asr.Itn
import com.ljq.nursing.modules.asr.api.dto.AsrFieldRequest
import com.ljq.nursing.modules.asr.api.dto.AsrFieldType
import java.math.BigDecimal

data class ExtractedFields(
	val values: Map<String, Any?>,
	val outOfRange: List<String>,
	val missing: List<String>,
)

/**
 * NUMBER 取关键词所在子句的最后一个数字，TEXT 取关键词后到下一个关键词前的文本。
 * 数字子句遇到停顿标点或下一个关键词结束，因此「体温3额37.1度」取 37.1。
 */
object FieldExtractor {
	private const val NUM = "-?\\d+(?:\\.\\d+)?"
	private const val CN_NUM = "[零〇一幺二两三四五六七八九十百千万亿]+"
	private const val NUMBER_TOKEN = "(?:$NUM|$CN_NUM)"
	private const val CN_NUM_CHARS = "零〇一幺二两三四五六七八九十百千万亿"
	private const val FILLERS = "吧额呃嗯啊"
	private const val CONNECTORS = "是为有约大"
	private const val HARD_BOUNDARIES = "，。、；;,!?！？\n\r"
	private const val EDGE_PUNCT = "，。,.、；;：:!?！？（）()[]【】\"'“”‘’"
	private const val LEADING_JUNK = "，。,.、；;：:!?！？（）()[]【】$CONNECTORS"
	private val numberRegex = Regex(NUMBER_TOKEN)

	fun extract(text: String, fields: List<AsrFieldRequest>): ExtractedFields {
		val values = LinkedHashMap<String, Any?>()
		val outOfRange = ArrayList<String>()
		val missing = ArrayList<String>()
		val keys = fields.map { it.key }
		for (field in fields) {
			if (field.type == AsrFieldType.TEXT) {
				val value = extractText(text, field.key, keys)
				values[field.key] = value
				if (value == null) missing += field.key
				continue
			}
			val value = extractNumber(text, field.key, keys)
			values[field.key] = value
			if (value == null) {
				missing += field.key
				continue
			}
			val belowMin = field.min?.let { value < it } == true
			val aboveMax = field.max?.let { value > it } == true
			if (belowMin || aboveMax) outOfRange += field.key
		}
		return ExtractedFields(values, outOfRange, missing)
	}

	private fun extractNumber(text: String, key: String, keys: List<String>): BigDecimal? {
		for (start in indicesOf(text, key).asReversed()) {
			val keyEnd = start + key.length
			if (!isNumberLead(text, keyEnd)) continue
			val clause = text.substring(keyEnd, numberClauseEnd(text, keyEnd, keys))
			lastNumber(clause)?.let { return it }
		}
		return null
	}

	private fun extractText(text: String, key: String, keys: List<String>): String? {
		for (start in indicesOf(text, key).asReversed()) {
			val from = start + key.length
			val to = nextKeyIndex(text, from, keys) ?: text.length
			val value = text.substring(from, to).trim().trim { it.isWhitespace() || it in EDGE_PUNCT }
			if (value.isNotEmpty()) return value
		}
		return null
	}

	/** 关键词后先跳过停顿、连接词，内容开始后遇到标点或下一个关键词即结束。 */
	private fun numberClauseEnd(text: String, keyEnd: Int, keys: List<String>): Int {
		var end = text.length
		for (key in keys) {
			val idx = text.indexOf(key, keyEnd)
			if (idx >= 0 && idx < end) end = idx
		}
		var contentStarted = false
		for (i in keyEnd until end) {
			val c = text[i]
			if (c in HARD_BOUNDARIES) {
				if (contentStarted) {
					end = i
					break
				}
			} else if (!isLeadingJunk(c)) {
				contentStarted = true
			}
		}
		return end
	}

	private fun lastNumber(clause: String): BigDecimal? {
		val raw = numberRegex.findAll(clause).lastOrNull()?.value ?: return null
		return raw.toBigDecimalOrNull() ?: Itn.parseRun(raw)?.toBigDecimalOrNull()
	}

	private fun nextKeyIndex(text: String, from: Int, keys: List<String>): Int? {
		var next: Int? = null
		for (key in keys) {
			val idx = text.indexOf(key, from)
			if (idx < 0) continue
			val current = next
			if (current == null || idx < current) next = idx
		}
		return next
	}

	private fun indicesOf(text: String, key: String): List<Int> {
		val indices = ArrayList<Int>()
		var from = 0
		while (from <= text.length - key.length) {
			val idx = text.indexOf(key, from)
			if (idx < 0) break
			indices += idx
			from = idx + 1
		}
		return indices
	}

	private fun isNumberLead(text: String, index: Int): Boolean {
		if (index >= text.length) return true
		val c = text[index]
		return c.isWhitespace() ||
			c.isDigit() ||
			c == '-' ||
			c == '+' ||
			c in CN_NUM_CHARS ||
			c in FILLERS ||
			c in LEADING_JUNK
	}

	private fun isLeadingJunk(c: Char): Boolean = c.isWhitespace() || c in LEADING_JUNK
}
