package com.ljq.nursing.common.jsonata

import com.api.jsonata4java.expressions.Expressions
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.NullNode
import org.springframework.stereotype.Component
import java.util.Collections

/**
 * JSONata4Java 薄封装：只做求值，不做写库等副作用。
 * 表达式非法或求值失败时抛出，由调用方决定记流水 / 跳过。
 *
 * 表达式编译结果按源码串缓存（LRU，上限 [MAX_CACHE]）：规则求值按「事件 × 规则 × 分支」重复
 * 触发，不缓存时每次都 `Expressions.parse`。输入为 JsonNode 时直接求值，避免再序列化。
 */
@Component
class JsonataEval(
	private val mapper: ObjectMapper,
) {
	private val compiled: MutableMap<String, Expressions> = Collections.synchronizedMap(
		object : LinkedHashMap<String, Expressions>(64, 0.75f, true) {
			override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Expressions>?): Boolean =
				size > MAX_CACHE
		},
	)

	fun evaluate(expression: String, input: Any?): JsonNode {
		val expr = expression.trim()
		if (expr.isEmpty()) return NullNode.instance
		val parsed = compile(expr)
		val root: JsonNode = when (input) {
			null -> NullNode.instance
			is JsonNode -> input
			is String -> if (input.isBlank()) NullNode.instance else mapper.readTree(input)
			else -> mapper.valueToTree(input)
		}
		return parsed.evaluate(root) ?: NullNode.instance
	}

	/** 仅校验语法（不执行）；表达式非法时抛出。 */
	fun validate(expression: String) {
		compile(expression.trim())
	}

	fun evaluateBoolean(expression: String, input: Any?): Boolean {
		val node = evaluate(expression, input)
		if (node.isNull || node.isMissingNode) return false
		if (node.isBoolean) return node.booleanValue()
		if (node.isTextual) {
			val t = node.asText().trim()
			return t.equals("true", true) || t == "1"
		}
		if (node.isNumber) return node.asDouble() != 0.0
		return !node.isEmpty
	}

	private fun compile(expr: String): Expressions {
		compiled[expr]?.let { return it }
		val parsed = Expressions.parse(expr)
		compiled[expr] = parsed
		return parsed
	}

	private companion object {
		const val MAX_CACHE = 512
	}
}
