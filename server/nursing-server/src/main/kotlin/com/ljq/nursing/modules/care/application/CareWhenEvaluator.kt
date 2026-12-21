package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.care.application.trigger.SheetItemView
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import org.springframework.stereotype.Component

/**
 * 规则分支求值（与触发源无关，仅 JSONata）：
 * - **branches**：有序 `[{when, then}, …]`，短路取首个 when=true 的 then
 * - **when**：匹配判定 → 严格 boolean（空/`true` 表示恒真）
 * - **then**：执行业务 → 动作数组；无 type 的计划对象（addTpl→applyTpl / stopTpl / riskTag）会展开
 *
 * 求值输入是 [TriggerContextBuilder] 产出的 JsonNode（`Data` + 环境键），
 * 引擎每个事件只构建一次，避免逐分支重复序列化。
 */
@Component
class CareWhenEvaluator(
	private val objectMapper: ObjectMapper,
	private val jsonata: JsonataEval,
	private val triggerContext: TriggerContextBuilder,
) {
	/** 解析 branches 数组；空数组合法（恒空操作）。 */
	fun parseBranches(branchesJson: String): List<CareRuleBranch> {
		val raw = branchesJson.trim().ifBlank { "[]" }
		val root = try {
			objectMapper.readTree(raw)
		} catch (ex: Exception) {
			throw IllegalArgumentException("branches 不是合法 JSON: ${ex.message}", ex)
		}
		if (!root.isArray) {
			throw IllegalArgumentException("branches 须为数组 [{when, then}, …]")
		}
		return root.mapIndexed { idx, n ->
			if (!n.isObject) {
				throw IllegalArgumentException("branches[$idx] 须为对象")
			}
			val whenExpr = n.path("when").asText(null)?.trim()?.ifBlank { null }
				?: throw IllegalArgumentException("branches[$idx].when 不能为空")
			val thenNode = n.get("then")
				?: throw IllegalArgumentException("branches[$idx].then 不能为空")
			CareRuleBranch(whenExpr = whenExpr, thenNode = thenNode)
		}
	}

	/** 保存校验：每条 when/then 合法。 */
	fun validateBranchesConfig(branchesJson: String) {
		val branches = parseBranches(branchesJson)
		for ((idx, b) in branches.withIndex()) {
			try {
				rejectItemMap(b.whenExpr)
				parseWhen(b.whenExpr)
			} catch (ex: Exception) {
				throw IllegalArgumentException("branches[$idx].when 无效: ${ex.message}", ex)
			}
			try {
				validateThenNode(b.thenNode)
			} catch (ex: Exception) {
				throw IllegalArgumentException("branches[$idx].then 无效: ${ex.message}", ex)
			}
		}
	}

	/**
	 * `mapping` / `ItemMap` 已废除：明细只有 `Item.<项码>`（语法糖）与 `Data.details.<项码>`，
	 * when 须写 `Item.LEVEL.Value` / `Data.details.LEVEL.value`，禁止 `ItemMap.risk_level`。
	 */
	fun rejectItemMap(whenExpr: String) {
		if (whenExpr.contains("ItemMap", ignoreCase = true)) {
			throw IllegalArgumentException(
				"when 已废除 ItemMap/mapping，请用 Item.<项码>.Value（如 Item.LEVEL.Value）",
			)
		}
	}

	/** 短路选分支：返回 (index, actions)；皆不命中返回 null（本规则空操作）。 */
	fun selectBranch(branchesJson: String, input: JsonNode): Pair<Int, List<CareFlowAction>>? {
		val branches = try {
			parseBranches(branchesJson)
		} catch (ex: Exception) {
			throw IllegalArgumentException("branches 无效: ${ex.message}", ex)
		}
		for ((idx, b) in branches.withIndex()) {
			if (!matches(b.whenExpr, input)) continue
			return idx to normalizeThenActions(b.thenNode)
		}
		return null
	}

	/** 保存校验：须能解析且求值为 boolean（与运行期 [matches] 同口径，非布尔一律拒绝）。 */
	fun parseWhen(whenJson: String) {
		val raw = whenJson.trim().ifBlank { "true" }
		val node = try {
			jsonata.evaluate(raw, triggerContext.emptySkeleton())
		} catch (ex: Exception) {
			throw IllegalArgumentException("when 不是合法 JSONata: ${ex.message}", ex)
		}
		// 空上下文求值可能为 null（字段缺失，结果不定）——放行；
		// 数字/字符串/对象/数组是确定的非布尔，运行期永不命中，保存即拒绝。
		if (!node.isBoolean && !node.isNull && !node.isMissingNode) {
			throw IllegalArgumentException("when 须求值为 boolean（数字/字符串/对象/数组均不接受）")
		}
	}

	/**
	 * 分支命中判定：true 命中；false / 字段缺失（null/missing）不命中。
	 * 求值报错或结果为数字/字符串/对象/数组时抛出，由调用方（引擎 dispatch/matchedRules）
	 * 记失败流水——配置错误不再静默当「不命中」。
	 */
	fun matches(whenJson: String, input: JsonNode): Boolean {
		val raw = whenJson.trim().ifBlank { "true" }
		val node = try {
			jsonata.evaluate(raw, input)
		} catch (ex: Exception) {
			throw IllegalArgumentException("when 求值失败: ${ex.message}", ex)
		}
		if (node.isBoolean) return node.booleanValue()
		if (node.isNull || node.isMissingNode) return false
		throw IllegalArgumentException("when 须求值为 boolean，实际为: ${node.nodeType}")
	}

	fun parseThenNode(n: JsonNode): CareThenAction {
		if (!n.isObject) {
			throw IllegalArgumentException("计划 then 须为对象")
		}
		val risk = n.get("riskTag")?.takeIf { !it.isNull }?.let { r ->
			CareRiskTagAction(
				code = r.path("code").asText("").trim(),
				name = r.path("name").asText(null)?.trim()?.ifBlank { null },
				action = r.path("action").asText("set").trim().lowercase(),
				level = r.path("level").asText(null)?.trim()?.ifBlank { null },
			).takeIf { it.code.isNotBlank() }
		}
		return CareThenAction(
			addTpl = n.path("addTpl").asText(null)?.trim()?.ifBlank { null },
			stopTpl = n.path("stopTpl").asText(null)?.trim()?.ifBlank { null },
			items = when {
				n.get("items") == null || n.get("items").isNull -> null
				n.get("items").isArray -> n.get("items").map { it.asText() }
				else -> n.get("items").asText()
			},
			riskTag = risk,
			reason = n.path("reason").asText(null)?.trim()?.ifBlank { null },
		)
	}

	fun isPlanThenNode(n: JsonNode): Boolean =
		n is ObjectNode && (n.hasNonNull("addTpl") || n.hasNonNull("stopTpl") || n.has("riskTag"))

	/**
	 * 解析 then 脚本。
	 * - 有上下文：一律 JSONata（失败直接抛，不静默当 JSON）
	 * - 无上下文（保存校验）：纯 JSON 字面量，或以 `[`/`{` 开头的 JSONata
	 */
	fun resolveThenNode(thenJson: String, input: JsonNode?): JsonNode {
		val raw = thenJson.trim().ifBlank { "{}" }
		if (input != null) {
			return jsonata.evaluate(raw, input)
		}
		if (raw.startsWith("{") || raw.startsWith("[")) {
			try {
				return objectMapper.readTree(raw)
			} catch (_: Exception) {
				// 以 { [ 开头的 JSONata
			}
		}
		return jsonata.evaluate(raw, triggerContext.emptySkeleton())
	}

	/**
	 * then → 统一动作列表（与触发源无关）。
	 * 计划对象 `{addTpl,stopTpl,riskTag}`：addTpl 展开为 applyTpl；顺序 stop → applyTpl → risk。
	 */
	fun normalizeThenActions(thenJson: String, input: JsonNode): List<CareFlowAction> =
		normalizeThenActions(resolveThenNode(thenJson, input))

	fun normalizeThenActions(node: JsonNode): List<CareFlowAction> {
		if (isPlanThenNode(node)) {
			val plan = parseThenNode(node)
			val out = ArrayList<CareFlowAction>(3)
			plan.stopTpl?.let { tpl ->
				out += CareFlowAction(
					type = CareFlowActionTypes.STOP_TPL,
					raw = mapOf("type" to CareFlowActionTypes.STOP_TPL, "tpl" to tpl, "reason" to plan.reason),
				)
			}
			plan.addTpl?.let { tpl ->
				out += CareFlowAction(
					type = CareFlowActionTypes.APPLY_TPL,
					raw = mapOf(
						"type" to CareFlowActionTypes.APPLY_TPL,
						"tpl" to tpl,
						"items" to plan.items,
						"reason" to plan.reason,
					),
				)
			}
			plan.riskTag?.let { tag ->
				out += CareFlowAction(
					type = CareFlowActionTypes.RISK_TAG,
					raw = mapOf(
						"type" to CareFlowActionTypes.RISK_TAG,
						"code" to tag.code,
						"name" to tag.name,
						"action" to tag.action,
						"level" to tag.level,
					),
				)
			}
			return out
		}
		return parseFlowActions(node)
	}

	fun parseFlowActions(node: JsonNode): List<CareFlowAction> {
		val arr: ArrayNode = when {
			node.isArray -> node as ArrayNode
			node.isNull || node.isMissingNode -> objectMapper.createArrayNode()
			else -> throw IllegalArgumentException("then 须产出动作数组（或计划对象），实际为 ${node.nodeType}")
		}
		return arr.mapNotNull { parseFlowAction(it) }
	}

	fun validateThenConfig(thenJson: String) {
		val node = try {
			resolveThenNode(thenJson, input = null)
		} catch (ex: Exception) {
			throw IllegalArgumentException("then 不是合法 JSON/JSONata: ${ex.message}", ex)
		}
		validateThenNode(node)
	}

	fun validateThenNode(node: JsonNode) {
		val actions = try {
			normalizeThenActions(node)
		} catch (ex: Exception) {
			throw IllegalArgumentException("then 无效: ${ex.message}", ex)
		}
		if (actions.isEmpty() && !isPlanThenNode(node) && !(node.isArray && node.isEmpty)) {
			throw IllegalArgumentException("then 须为内置动作数组，或计划对象（addTpl→applyTpl / stopTpl / riskTag）")
		}
		for (a in actions) {
			if (a.type !in CareFlowActionTypes.ALL) {
				throw IllegalArgumentException("未知 then 动作 type=${a.type}，支持: ${CareFlowActionTypes.ALL}")
			}
		}
	}

	private fun parseFlowAction(n: JsonNode): CareFlowAction? {
		if (!n.isObject) return null
		val type = n.path("type").asText("").trim()
		if (type.isEmpty()) return null
		val sheets = if (n.path("sheets").isArray) {
			n.path("sheets").mapNotNull { it.asText(null)?.trim()?.ifBlank { null } }
		} else {
			emptyList()
		}
		val copyPayload = when {
			n.has("copyPayload") -> n.path("copyPayload").asBoolean(true)
			else -> true
		}
		@Suppress("UNCHECKED_CAST")
		val raw = objectMapper.convertValue(n, Map::class.java) as Map<String, Any?>
		return CareFlowAction(type = type, sheets = sheets, copyPayload = copyPayload, raw = raw)
	}

	internal fun normalizeLevelToken(raw: String?): String? = SheetItemView.normalizeLevelToken(raw)
}
