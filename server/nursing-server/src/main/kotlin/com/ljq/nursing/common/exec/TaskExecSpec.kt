package com.ljq.nursing.common.exec

/**
 * 扫码/执行校验 DSL（护理任务 TASK.* 与床旁 phase_def 共用）。
 *
 * 例：`{"beforeComplete":[…],"sheetCode":"SKIN_TEST"}`
 *
 * - `beforeComplete`：完成前扫码；`scope=patient` 同病人批量只扫一次，`scope=task` 每任务扫
 * - `sheetCode`：文书类打开的文书码
 */
object TaskExecSpec {
	const val SCOPE_PATIENT = "patient"
	const val SCOPE_TASK = "task"

	data class Step(
		val op: String,
		val label: String,
		val expect: String,
		val scope: String = SCOPE_PATIENT,
	)

	data class Proof(
		val expect: String,
		val value: String,
	)

	/** pat.xxx → 就诊/病人快照键（camelCase） */
	val patFields: Map<String, String> = linkedMapOf(
		"bedNo" to "床号",
		"cureNo" to "诊疗号",
		"medicalRecordNo" to "病案号",
		"patientId" to "患者主索引",
		"patientName" to "姓名",
		"sex" to "性别",
		"ageText" to "年龄",
		"deptName" to "科室",
		"wardName" to "病区",
		"nurseLevel" to "护理级别",
		"dangerLevel" to "病情",
		"mainDiag" to "主诊断",
	)

	private val mapper: com.fasterxml.jackson.databind.ObjectMapper =
		com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()

	fun patField(expect: String): String? {
		val raw = expect.trim()
		if (!raw.startsWith("pat.")) return null
		val key = raw.removePrefix("pat.")
		if (key.isEmpty() || key !in patFields) return null
		return key
	}

	/** plan.barcode 等执行计划字段 */
	fun planField(expect: String): String? {
		val raw = expect.trim()
		if (!raw.startsWith("plan.")) return null
		val key = raw.removePrefix("plan.")
		return when (key) {
			"barcode" -> "barcode"
			else -> null
		}
	}

	/**
	 * 职工字段：双核复核人工牌等。
	 * 列表不预填 expectedValue（由客户端选定复核人后写入）；完成时 proofs.value 须为工号。
	 */
	fun staffField(expect: String): String? {
		val raw = expect.trim()
		if (!raw.startsWith("staff.")) return null
		val key = raw.removePrefix("staff.")
		return when (key) {
			"empNo" -> "empNo"
			else -> null
		}
	}

	fun isAllowedExpect(expect: String): Boolean =
		patField(expect) != null || planField(expect) != null || staffField(expect) != null

	fun normalizeExpect(expect: String): String? {
		patField(expect)?.let { return "pat.$it" }
		planField(expect)?.let { return "plan.$it" }
		staffField(expect)?.let { return "staff.$it" }
		return null
	}

	/** 未写 scope 时：pat.* → patient，plan.* / staff.* → task */
	fun defaultScope(expect: String): String =
		when {
			planField(expect) != null || staffField(expect) != null -> SCOPE_TASK
			else -> SCOPE_PATIENT
		}

	fun normalizeScope(raw: String?, expect: String): String {
		val s = raw?.trim()?.lowercase().orEmpty()
		return when (s) {
			SCOPE_PATIENT, SCOPE_TASK -> s
			"" -> defaultScope(expect)
			else -> throw com.ljq.nursing.common.exception.BizException.badRequest(
				"scope 仅支持 patient 或 task",
			)
		}
	}

	/** 由步骤 Map 列表序列化为 beforeComplete JSON（单一真源，避免手写双份字符串）。 */
	fun encodeBeforeComplete(steps: List<Map<String, Any?>>): String =
		mapper.writeValueAsString(mapOf("beforeComplete" to steps))

	/** 保存方案时规范化；空步骤返回 null。非法则抛业务异常。 */
	fun normalize(raw: String?): String? {
		val text = raw?.trim().orEmpty()
		if (text.isEmpty() || text == "{}" || text == "null") return null
		val root = try {
			mapper.readTree(text)
		} catch (_: Exception) {
			throw com.ljq.nursing.common.exception.BizException.badRequest("执行校验配置不是合法 JSON")
		}
		val arr = root.get("beforeComplete") ?: return null
		if (!arr.isArray) {
			throw com.ljq.nursing.common.exception.BizException.badRequest("beforeComplete 必须是数组")
		}
		if (arr.size() == 0) return null
		val steps = arr.mapIndexed { index, node ->
			val op = node.path("op").asText("").trim().lowercase()
			val label = node.path("label").asText("").trim()
			val expect = node.path("expect").asText("").trim()
			if (op != "scan") {
				throw com.ljq.nursing.common.exception.BizException.badRequest("第 ${index + 1} 步仅支持 scan")
			}
			if (label.isEmpty()) {
				throw com.ljq.nursing.common.exception.BizException.badRequest("第 ${index + 1} 步缺少提示名称")
			}
			val norm = normalizeExpect(expect)
				?: throw com.ljq.nursing.common.exception.BizException.badRequest(
					"第 ${index + 1} 步比对路径仅支持 pat.病人字段、plan.barcode 或 staff.empNo",
				)
			val scope = try {
				normalizeScope(node.path("scope").asText(null), norm)
			} catch (ex: com.ljq.nursing.common.exception.BizException) {
				throw com.ljq.nursing.common.exception.BizException.badRequest(
					"第 ${index + 1} 步${ex.message}",
				)
			}
			linkedMapOf(
				"op" to "scan",
				"label" to label,
				"expect" to norm,
				"scope" to scope,
			)
		}
		return mapper.writeValueAsString(mapOf("beforeComplete" to steps))
	}

	/**
	 * 读取步骤。没有配置时返回空列表。
	 * JSON 损坏、步骤非法时返回 null，调用方不能当成「无需校验」。
	 */
	fun loadSteps(execJson: String?): List<Step>? {
		val text = execJson?.trim().orEmpty()
		if (text.isEmpty() || text == "{}" || text == "null") return emptyList()
		return try {
			val root = mapper.readTree(text)
			val arr = root.get("beforeComplete") ?: return emptyList()
			if (!arr.isArray) return null
			if (arr.size() == 0) return emptyList()
			val steps = ArrayList<Step>(arr.size())
			for (node in arr) {
				val op = node.path("op").asText("").trim().lowercase()
				val label = node.path("label").asText("").trim()
				val expect = node.path("expect").asText("").trim()
				val norm = normalizeExpect(expect)
				if (op != "scan" || label.isEmpty() || norm == null) return null
				val scope = try {
					normalizeScope(node.path("scope").asText(null), norm)
				} catch (_: Exception) {
					return null
				}
				steps += Step(op = "scan", label = label, expect = norm, scope = scope)
			}
			steps
		} catch (_: Exception) {
			null
		}
	}

	fun stepsOf(execJson: String?): List<Step> = loadSteps(execJson) ?: emptyList()

	/** 读取文书码；缺省或非法返回 [default]。 */
	fun sheetCodeOf(execJson: String?, default: String = "SKIN_TEST"): String {
		val text = execJson?.trim().orEmpty()
		if (text.isEmpty() || text == "{}" || text == "null") return default
		return try {
			val v = mapper.readTree(text).path("sheetCode").asText("").trim()
			v.ifBlank { default }
		} catch (_: Exception) {
			default
		}
	}

	fun patientSteps(steps: List<Step>): List<Step> = steps.filter { it.scope == SCOPE_PATIENT }

	fun taskSteps(steps: List<Step>): List<Step> = steps.filter { it.scope == SCOPE_TASK }

	/**
	 * 按步骤顺序核对 proofs。失败文案：`{label}未校验无法执行`。
	 * resolve 返回期望值；空或路径非法也视为未校验。
	 */
	fun verify(steps: List<Step>, proofs: List<Proof>, resolve: (String) -> String?): String? {
		if (steps.isEmpty()) return null
		for (i in steps.indices) {
			val step = steps[i]
			val proof = proofs.getOrNull(i)
			val label = step.label.ifBlank { "校验项" }
			val fail = "${label}未校验无法执行"
			if (proof == null) return fail
			if (proof.expect.trim() != step.expect) return fail
			val expected = resolve(step.expect)?.trim().orEmpty()
			if (expected.isEmpty()) return fail
			if (proof.value.trim() != expected) return fail
		}
		if (proofs.size != steps.size) {
			val label = steps.lastOrNull()?.label?.ifBlank { null } ?: "校验项"
			return "${label}未校验无法执行"
		}
		return null
	}
}
