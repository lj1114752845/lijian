package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepUpsertRequest
import com.ljq.nursing.modules.bedside.api.dto.BedsideFlowStepVo
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import org.springframework.stereotype.Service

/**
 * 床旁流程配置：一条 category = 一条流程，action 按 sort_no 线性推进。
 * 配置为活配置：改排序/停用步骤立即影响在途作业，进度由 lmn_bedside_work.current_action 单指针表达。
 */
@Service
class BedsideFlowConfigService(
	private val repo: BedsideFlowStepJdbcRepository,
	private val mapper: ObjectMapper,
	private val jsonata: JsonataEval,
) {
	companion object {
		const val DEFAULT_VERSION = 1
	}

	fun allSteps(category: String, flowVersion: Int = DEFAULT_VERSION): List<BedsideFlowStepRow> =
		repo.list(category, flowVersion)

	fun steps(category: String, flowVersion: Int = DEFAULT_VERSION): List<BedsideFlowStepRow> =
		allSteps(category, flowVersion).filter { it.enabled }

	/** 线性主链：按 sortNo 推进；勾选「独立入口」的步骤不参与。 */
	fun linearSteps(category: String, flowVersion: Int = DEFAULT_VERSION): List<BedsideFlowStepRow> =
		steps(category, flowVersion).filterNot { it.isEntry }

	fun entries(category: String, flowVersion: Int = DEFAULT_VERSION): List<BedsideFlowStepRow> =
		steps(category, flowVersion).filter { it.isEntry }

	/** 按步骤码取启用步骤（含独立入口）。 */
	fun stepByAction(
		category: String,
		flowVersion: Int,
		action: String,
	): BedsideFlowStepRow? =
		steps(category, flowVersion).firstOrNull {
			it.action.equals(action.trim(), ignoreCase = true)
		}

	fun firstStep(category: String, flowVersion: Int = DEFAULT_VERSION): BedsideFlowStepRow? =
		linearSteps(category, flowVersion).minByOrNull { it.sortNo }

	fun nextAfter(
		category: String,
		flowVersion: Int = DEFAULT_VERSION,
		action: String?,
	): BedsideFlowStepRow? {
		val linear = linearSteps(category, flowVersion)
		if (linear.isEmpty()) return null
		if (action.isNullOrBlank()) return linear.first()
		val sortNo = allSteps(category, flowVersion)
			.firstOrNull { it.action.equals(action.trim(), ignoreCase = true) }
			?.sortNo
			?: return linear.first()
		return linear.firstOrNull { it.sortNo > sortNo }
	}

	/**
	 * 当前待完成步骤：优先取 current_action；该步骤已停用/已删除则跳到其后第一个启用步骤；
	 * 指针为空按作业状态回退推导。全部步骤走完返回 null。
	 */
	fun resolveCurrent(work: BedsideWorkRow): BedsideFlowStepRow? {
		if (!BedsideWorkStatuses.canExecute(work.status)) return null
		val all = allSteps(work.category, work.flowVersion)
		val linear = all.filter { it.enabled && !it.isEntry }
		if (linear.isEmpty()) return null
		val cur = work.currentAction?.trim()?.uppercase().orEmpty()
		if (cur.isNotEmpty()) {
			linear.firstOrNull { it.action.equals(cur, ignoreCase = true) }?.let { return it }
			val sortNo = all.firstOrNull { it.action.equals(cur, ignoreCase = true) }?.sortNo
				?: return fallbackStep(work, all, linear)
			return linear.filter { it.sortNo > sortNo }.minByOrNull { it.sortNo }
		}
		return fallbackStep(work, all, linear)
	}

	/**
	 * 指针为空时的兜底：按「未开始」回到第一步；输液若已写入在途阶段（payload.infusionPhase=INFUSING）
	 * 说明 START 已完成只是指针丢失，则跳过 START 往下推（正常数据不会走到这里）。
	 */
	private fun fallbackStep(
		work: BedsideWorkRow,
		all: List<BedsideFlowStepRow>,
		linear: List<BedsideFlowStepRow>,
	): BedsideFlowStepRow? {
		val started = infusionStarted(work)
		if (!started) return linear.first()
		val startSort = all.firstOrNull {
			it.action.equals(BedsideStepCodes.START, ignoreCase = true)
		}?.sortNo ?: return linear.first()
		return linear.firstOrNull { it.sortNo > startSort }
	}

	private fun infusionStarted(work: BedsideWorkRow): Boolean {
		val raw = work.payload ?: return false
		return try {
			val root = mapper.readTree(raw)
			root?.get("infusionPhase")?.asText()?.equals(InfusionPhases.INFUSING, ignoreCase = true) == true
		} catch (_: Exception) {
			false
		}
	}

	/** 步骤扫码项（去掉 staff.*：复核人走独立双人核对闸门，不做扫码自校验）。 */
	fun scanSteps(step: BedsideFlowStepRow?): List<Map<String, Any?>> =
		parseList(step?.scanJson).filterNot { (it["expect"]?.toString() ?: "").startsWith("staff.") }

	/** 双人核对（ui_options.requireSecondCheck），缺省 false；核心执行步可配 defaultWhenAbsent=true。 */
	fun secondCheck(step: BedsideFlowStepRow?, defaultWhenAbsent: Boolean = false): Boolean {
		if (step == null) return defaultWhenAbsent
		val ui = parseMap(step.uiOptions) ?: return defaultWhenAbsent
		return (ui["requireSecondCheck"] as? Boolean) ?: defaultWhenAbsent
	}

	/** 巡视/观察时长（分钟），缺省 15。 */
	fun intervalMinutes(step: BedsideFlowStepRow?, default: Int = 15): Int =
		(parseMap(step?.uiOptions)?.get("intervalMinutes") as? Number)?.toInt()?.takeIf { it > 0 } ?: default

	/** 是否强制满时长（缺省 true）。 */
	fun enforceInterval(step: BedsideFlowStepRow?): Boolean =
		parseMap(step?.uiOptions)?.get("enforceInterval") as? Boolean ?: true

	/** 文书码，仅 RECORD 步骤可配置。 */
	fun sheetCode(step: BedsideFlowStepRow?): String? =
		parseMap(step?.uiOptions)?.get("sheetCode")?.toString()?.trim()?.takeIf { it.isNotEmpty() }

	/** 文书抽数脚本（归档联动在 HIS 出站前求值）。 */
	fun extractJsonata(step: BedsideFlowStepRow?): String? =
		parseMap(step?.uiOptions)?.get("extractJsonata")?.toString()?.trim()?.takeIf { it.isNotEmpty() }

	/** 输液开始是否弹滴速/泵速。 */
	fun promptRates(step: BedsideFlowStepRow?): Boolean =
		parseMap(step?.uiOptions)?.get("promptRates") as? Boolean ?: false

	/** 结果步（如皮试结果）：ui_options.resultStep；步骤身份与回写开关解耦，回写开关只决定推不推 HIS。 */
	fun isResultStep(step: BedsideFlowStepRow?): Boolean =
		parseMap(step?.uiOptions)?.get("resultStep") as? Boolean ?: false

	/** 单步开关：开启则执行前必须取得 HIS 明确 ACK，否则只记 LOCAL。 */
	fun outboundEnabled(step: BedsideFlowStepRow?): Boolean = step?.hisWriteback == true

	private fun requireFlow(raw: String): String =
		BedsideWorkKinds.normalize(raw.trim()) ?: throw BizException.badRequest("流程仅支持床旁作业类型")

	// ---------------------------------------------------------------- 维护

	fun listForMaintain(category: String?, flowVersion: Int?): List<BedsideFlowStepVo> =
		repo.listForMaintain(category, flowVersion).map { toVo(it) }

	fun upsert(req: BedsideFlowStepUpsertRequest, actor: AuditActor): BedsideFlowStepVo {
		val flow = req.category?.trim()?.takeIf { it.isNotEmpty() }?.let {
			BedsideWorkKinds.normalize(it) ?: throw BizException.badRequest("流程仅支持床旁作业类型")
		} ?: throw BizException.badRequest("category 不能为空")
		val action = req.action.trim().uppercase()
		if (action.isEmpty()) throw BizException.badRequest("action 不能为空")
		if (action.length > 128) throw BizException.badRequest("action 不能超过 128 个字符")
		val stepType = BedsideStepTypes.normalize(req.stepType)
			?: throw BizException.badRequest("stepType 仅支持 EXEC / TOUR / RECORD；独立入口请勾选 isEntry")
		val actionName = req.actionName.trim().ifEmpty { throw BizException.badRequest("actionName 不能为空") }
		val version = req.flowVersion.takeIf { it > 0 } ?: DEFAULT_VERSION
		val required = req.required
		if (req.sortNo < 0 || req.sortNo > 9999) throw BizException.badRequest("排序须在 0–9999")
		val editId = req.id?.trim()?.takeIf { it.isNotEmpty() }
		if (editId != null) {
			val current = repo.findById(editId) ?: throw BizException.badRequest("步骤不存在")
			if (!current.category.equals(flow, ignoreCase = true)) {
				throw BizException.badRequest("流程不可修改：${current.category}")
			}
			val clash = repo.findByAction(flow, version, action)
			if (clash != null && clash.id != editId) {
				throw BizException.badRequest("动作编码已存在：$action")
			}
		}
		val uiOptions = req.uiOptions?.let { normalizeUiOptions(it) }
		val ui = parseMap(uiOptions)
		// RECORD 只能随文书归档完成；未配 sheetCode 会卡死主链，保存时直接拦截。
		if (stepType == BedsideStepTypes.RECORD &&
			ui?.get("sheetCode")?.toString()?.trim().isNullOrEmpty()
		) {
			throw BizException.badRequest("文书步骤必须配置 sheetCode")
		}
		if (stepType != BedsideStepTypes.RECORD && ui?.containsKey("sheetCode") == true) {
			throw BizException.badRequest("仅文书步骤（RECORD）可配置 sheetCode")
		}
		if (stepType != BedsideStepTypes.RECORD && ui?.containsKey("extractJsonata") == true) {
			throw BizException.badRequest("仅文书步骤（RECORD）可配置抽数 JSONata")
		}
		val resultStep = ui?.get("resultStep") == true
		if (resultStep && (flow != BedsideWorkKinds.SKIN || stepType != BedsideStepTypes.RECORD)) {
			throw BizException.badRequest("皮试结果步仅适用于 SKIN 流程的文书步骤（RECORD）")
		}
		val extract = ui?.get("extractJsonata")?.toString()?.trim()
		if (resultStep && req.hisWriteback && extract.isNullOrEmpty()) {
			throw BizException.badRequest("皮试结果步开启 HIS 回写时必须配置抽数 JSONata")
		}
		if (!extract.isNullOrEmpty()) {
			try {
				jsonata.validate(extract)
			} catch (e: Exception) {
				throw BizException.badRequest("抽数 JSONata 语法错误：${e.message}")
			}
		}
		val id = repo.upsert(
			BedsideFlowStepJdbcRepository.Upsert(
				category = flow,
				flowVersion = version,
				action = action,
				actionName = actionName,
				stepType = stepType,
				isEntry = req.isEntry,
				sortNo = req.sortNo,
				required = required,
				enabled = req.enabled,
				scanJson = req.scan?.let { normalizeScan(it) },
				uiOptions = uiOptions,
				hisWriteback = req.hisWriteback,
				name = req.name,
				remark = req.remark,
				id = editId,
			),
			actor,
		)
		val row = repo.findById(id) ?: throw BizException.badRequest("步骤保存失败")
		return toVo(row)
	}

	fun delete(id: String) {
		val row = repo.findById(id) ?: throw BizException.badRequest("步骤不存在")
		repo.delete(row.id)
	}

	/** 仅保留已知键；空对象存 null。 */
	fun normalizeUiOptions(raw: Map<String, Any?>): String? {
		val out = linkedMapOf<String, Any?>()
		for (key in BOOL_KEYS) {
			val v = raw[key] ?: continue
			out[key] = when (v) {
				is Boolean -> v
				is String -> v.trim().equals("true", ignoreCase = true)
				is Number -> v.toInt() != 0
				else -> false
			}
		}
		(raw["intervalMinutes"] as? Number)?.toInt()?.takeIf { it > 0 }?.let { out["intervalMinutes"] = it }
		(raw["enforceInterval"] as? Boolean)?.let { out["enforceInterval"] = it }
		listOf("sheetCode", "extractJsonata").forEach { key ->
			(raw[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { out[key] = it }
		}
		if (out.isEmpty()) return null
		return mapper.writeValueAsString(out)
	}

	/** 库内存数组；用 TaskExecSpec 规范化后写回数组 JSON。 */
	fun normalizeScan(steps: List<Map<String, Any?>>): String {
		val wrapped = mapper.writeValueAsString(mapOf("beforeComplete" to steps))
		val normalized = TaskExecSpec.normalize(wrapped) ?: return "[]"
		val arr = mapper.readTree(normalized).path("beforeComplete")
		if (!arr.isArray) return "[]"
		return mapper.writeValueAsString(arr)
	}

	fun toVo(row: BedsideFlowStepRow): BedsideFlowStepVo = BedsideFlowStepVo(
		id = row.id,
		category = row.category,
		flowVersion = row.flowVersion,
		action = row.action,
		actionName = row.actionName,
		stepType = row.stepType,
		isEntry = row.isEntry,
		sortNo = row.sortNo,
		required = row.required,
		enabled = row.enabled,
		scan = parseList(row.scanJson),
		uiOptions = parseMap(row.uiOptions).orEmpty(),
		hisWriteback = row.hisWriteback,
		name = row.name,
		remark = row.remark,
		updateTime = row.updateTime,
	)

	fun parseList(raw: String?): List<Map<String, Any?>> {
		if (raw.isNullOrBlank()) return emptyList()
		return try {
			mapper.readValue(raw, object : TypeReference<List<Map<String, Any?>>>() {})
		} catch (_: Exception) {
			emptyList()
		}
	}

	fun parseMap(raw: String?): Map<String, Any?>? {
		if (raw.isNullOrBlank()) return null
		return try {
			mapper.readValue(raw, object : TypeReference<Map<String, Any?>>() {})
		} catch (_: Exception) {
			null
		}
	}

	private val BOOL_KEYS = setOf(
		"requireSecondCheck",
		"promptRates",
		"resultStep",
	)
}
