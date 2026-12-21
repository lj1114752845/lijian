package com.ljq.nursing.modules.sheet.application.extract
import com.fasterxml.jackson.databind.JsonNode
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 文书抽数：流程步骤使用 ui_options.extractJsonata，全局用途使用 EXTRACT 系统参数。
 * - 表达式对 [SheetExtractContext] 求值，应输出 **对象**（字段见各出口契约）。
 * - 未配置 / 求值失败 / 全空字段 → 返回 null，由业务 **报错**（无 mapping 回落）。
 * - 归一与必填校验在业务代码，禁止在表达式里写副作用。
 */
@Service
class SheetExtractService(
	private val sysConfig: SysConfigService,
	private val jsonata: JsonataEval,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	fun expressionOrNull(key: String): String? =
		sysConfig.getString(SysConfigGroups.EXTRACT, key, "").trim().ifBlank { null }

	/** 对上下文求值；非对象节点按字段名透传 textual/number。失败或未配返回 null。 */
	fun extractObject(key: String, context: Map<String, Any?>): Map<String, String?>? {
		val expr = expressionOrNull(key) ?: return null
		return try {
			val node: JsonNode = jsonata.evaluate(expr, context)
			nodeToMap(node)
		} catch (e: Exception) {
			log.warn("EXTRACT {} JSONata 求值失败：{}", key, e.message)
			null
		}
	}

	/**
	 * 不良事件按事件类型抽数：脚本取自元数据 `ADVERSE_EVENT_TYPE.reserved1`。
	 * 未配置 / 语法错 / 求值失败 / 输出全空 → 抛业务异常，**不回落全局、不静默立案**。
	 */
	fun extractAdverse(
		eventType: String,
		script: String?,
		context: Map<String, Any?>,
	): Map<String, String?> {
		val code = eventType.trim()
		val expr = script?.trim().orEmpty()
		if (expr.isEmpty()) {
			throw BizException.badRequest(
				"未配置不良事件类型 ${code.ifEmpty { "-" }} 的抽数脚本（元数据 ADVERSE_EVENT_TYPE → 保留1）",
			)
		}
		val node = try {
			jsonata.evaluate(expr, context)
		} catch (e: Exception) {
			log.warn("ADVERSE({}) JSONata 求值失败：{}", code, e.message)
			throw BizException.badRequest("不良事件类型 $code 抽数脚本求值失败：${e.message}")
		}
		return nodeToMap(node)
			?: throw BizException.badRequest("不良事件类型 $code 抽数脚本输出为空（需输出对象且至少一个字段有值）")
	}

	fun extractIoLine(context: Map<String, Any?>): Map<String, String?>? =
		extractObject(SysConfigKeys.EXTRACT_IO_LINE, context)

	/**
	 * 床旁 / 输血流程文书步骤脚本（ui_options.extractJsonata）。
	 * 未配置返回 null；语法/求值失败抛业务异常，避免 HIS 静默收到空数据。
	 */
	fun extractByExpression(
		expression: String?,
		context: Map<String, Any?>,
		label: String,
	): Map<String, String?>? {
		val expr = expression?.trim().orEmpty()
		if (expr.isEmpty()) return null
		val node = try {
			jsonata.evaluate(expr, context)
		} catch (e: Exception) {
			log.warn("{} JSONata 求值失败：{}", label, e.message)
			throw BizException.badRequest("${label}抽数脚本求值失败：${e.message}")
		}
		return nodeToMap(node)
	}

	private fun nodeToMap(node: JsonNode): Map<String, String?>? {
		if (node.isNull || node.isMissingNode) return null
		if (!node.isObject) {
			// 单标量不视为合法出口
			return null
		}
		val out = linkedMapOf<String, String?>()
		for ((key, v) in node.properties()) {
			out[key] = when {
				v.isNull || v.isMissingNode -> null
				v.isTextual || v.isNumber || v.isBoolean -> v.asText()
				else -> v.toString()
			}
		}
		// 全空对象视同抽数失败，避免「成功但字段全 null」走优先分支
		if (out.values.all { it.isNullOrBlank() }) return null
		return out
	}
}
