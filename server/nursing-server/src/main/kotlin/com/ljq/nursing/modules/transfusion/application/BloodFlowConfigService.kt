package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepUpsertRequest
import com.ljq.nursing.modules.transfusion.api.dto.BloodFlowStepVo
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import org.springframework.stereotype.Service

@Service
class BloodFlowConfigService(
	private val repo: BloodFlowStepJdbcRepository,
	private val mapper: ObjectMapper,
	private val jsonata: JsonataEval,
) {
	companion object {
		const val CATEGORY = "BLOOD"
	}

	fun list(category: String = CATEGORY, flowVersion: Int = 1): List<BloodFlowStepVo> =
		repo.listAll(requireCategory(category), flowVersion).map { toVo(it) }

	/** 全部动作（含停用），用于按 currentAction 推导下一步时跳过停用动作。 */
	fun allSteps(category: String, flowVersion: Int): List<BloodFlowStepJdbcRepository.StepRow> =
		repo.list(requireCategory(category), flowVersion)

	/** 启用动作（含独立入口）；线性主链只取 EXEC/TOUR/RECORD。 */
	fun steps(category: String, flowVersion: Int): List<BloodFlowStepJdbcRepository.StepRow> =
		allSteps(category, flowVersion).filter { it.enabled }

	/** 线性主链：按 sortNo 推进；勾选「独立入口」的动作不参与。 */
	fun linearSteps(category: String, flowVersion: Int): List<BloodFlowStepJdbcRepository.StepRow> =
		steps(category, flowVersion).filter { !it.isEntry }

	/** 主链节点（独立入口不参与线性推进）。 */
	fun phaseSteps(category: String, flowVersion: Int): List<BloodFlowStepJdbcRepository.StepRow> =
		linearSteps(category, flowVersion)

	/** 独立入口（按 sortNo 排序，供 UI 渲染独立按钮）。 */
	fun entries(category: String, flowVersion: Int): List<BloodFlowStepJdbcRepository.StepRow> =
		steps(category, flowVersion)
			.filter { it.isEntry }
			.sortedBy { it.sortNo }

	fun phaseStep(category: String, flowVersion: Int, action: String): BloodFlowStepJdbcRepository.StepRow? =
		phaseSteps(category, flowVersion).firstOrNull {
			it.action.equals(action, ignoreCase = true)
		}

	/** 按动态动作取启用步骤（含独立入口），用于扫码配置与流程校验。 */
	fun stepByAction(category: String, flowVersion: Int, action: String): BloodFlowStepJdbcRepository.StepRow? =
		steps(category, flowVersion).firstOrNull {
			it.action.equals(action, ignoreCase = true)
		}

	/** 独立入口是否启用（如 REACTION）。 */
	fun entryEnabled(category: String, flowVersion: Int, action: String): Boolean =
		entries(category, flowVersion).any { it.action.equals(action, ignoreCase = true) }

	fun nextPhase(category: String, flowVersion: Int, afterAction: String?): BloodFlowStepJdbcRepository.StepRow? {
		val phases = phaseSteps(category, flowVersion)
		if (afterAction.isNullOrBlank()) return phases.firstOrNull()
		val current = allSteps(category, flowVersion).firstOrNull {
			it.action.equals(afterAction, ignoreCase = true)
		}
		val sortNo = current?.sortNo ?: return phases.firstOrNull()
		return phases.firstOrNull { it.sortNo > sortNo }
	}

	fun firstPhase(category: String, flowVersion: Int): BloodFlowStepJdbcRepository.StepRow? =
		phaseSteps(category, flowVersion).minByOrNull { it.sortNo }

	/** 动作 UI 时长（分钟），缺省 15；是否卡点由 [enforceInterval] 决定。 */
	fun intervalMinutes(step: BloodFlowStepJdbcRepository.StepRow?): Int =
		(parseMap(step?.uiOptions)?.get("intervalMinutes") as? Number)?.toInt()?.takeIf { it > 0 } ?: 15

	/** 是否强制满时长才允许执行（ui_options.enforceInterval），缺省强制。 */
	fun enforceInterval(step: BloodFlowStepJdbcRepository.StepRow?): Boolean =
		parseMap(step?.uiOptions)?.get("enforceInterval") as? Boolean ?: true

	/** 是否需要双人核对（只认 ui_options.requireSecondCheck）。 */
	fun secondCheck(
		step: BloodFlowStepJdbcRepository.StepRow?,
		defaultWhenAbsent: Boolean = false,
	): Boolean {
		if (step == null) return defaultWhenAbsent
		val ui = parseMap(step.uiOptions) ?: return defaultWhenAbsent
		return ui["requireSecondCheck"] as? Boolean ?: defaultWhenAbsent
	}

	/** RECORD 文书码。 */
	fun sheetCode(step: BloodFlowStepJdbcRepository.StepRow?): String? =
		parseMap(step?.uiOptions)?.get("sheetCode")?.toString()?.trim()?.takeIf { it.isNotEmpty() }

	/**
	 * 独立入口可用动作（`ui_options.availableStages`，主链动作多选）。
	 * 血袋当前待办动作命中时入口可用；空集合表示不限阶段。
	 */
	fun availableStages(step: BloodFlowStepJdbcRepository.StepRow?): Set<String> {
		val raw = parseMap(step?.uiOptions)?.get("availableStages") as? List<*> ?: return emptySet()
		return raw.mapNotNull { it?.toString()?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }.toSet()
	}

	/** 文书动作的抽数脚本（ui_options.extractJsonata）；空=不抽数。 */
	fun extractJsonata(step: BloodFlowStepJdbcRepository.StepRow?): String? =
		parseMap(step?.uiOptions)?.get("extractJsonata")?.toString()?.trim()?.takeIf { it.isNotEmpty() }

	/** 单步开关：开启则执行前必须取得 HIS 明确 ACK，否则只记 LOCAL。 */
	fun outboundEnabled(step: BloodFlowStepJdbcRepository.StepRow?): Boolean = step?.hisWriteback == true

	fun isEnabled(category: String, flowVersion: Int, action: String): Boolean =
		stepByAction(category, flowVersion, action) != null

	fun upsert(req: BloodFlowStepUpsertRequest, actor: AuditActor): BloodFlowStepVo {
		val category = requireCategory(req.category)
		val action = req.action.trim().uppercase()
		if (action.isEmpty()) throw BizException.badRequest("action 不能为空")
		if (action.length > 128) throw BizException.badRequest("action 不能超过 128 个字符")
		val type = req.stepType.trim().uppercase()
		if (type !in setOf("EXEC", "TOUR", "RECORD")) {
			throw BizException.badRequest("stepType 仅支持 EXEC/TOUR/RECORD；独立入口请勾选 isEntry")
		}
		if (req.actionName.isBlank()) throw BizException.badRequest("actionName 不能为空")
		// 独立入口只能随文书归档完成；配成 EXEC/TOUR 会永远无法完成，保存时直接拦截。
		if (req.isEntry && type != "RECORD") {
			throw BizException.badRequest("独立入口须为文书步骤（RECORD），由文书归档提交")
		}
		// RECORD 只能随文书归档完成；未配 sheetCode 会卡死主链，保存时直接拦截。
		if (type == "RECORD" && req.uiOptions?.get("sheetCode")?.toString()?.trim().isNullOrEmpty()) {
			throw BizException.badRequest("文书步骤必须配置 sheetCode")
		}
		val editId = req.id?.trim()?.takeIf { it.isNotEmpty() }
		if (editId != null) {
			if (repo.findById(editId) == null) throw BizException.badRequest("流程动作不存在")
			val clash = repo.findByAction(category, req.flowVersion, action)
			if (clash != null && clash.id != editId) {
				throw BizException.badRequest("动作编码已存在：$action")
			}
		}
		val scanJson = req.scan?.let { mapper.writeValueAsString(it) }
		val uiJson = req.uiOptions?.let { mapper.writeValueAsString(it) }
		// 文书抽数脚本只校验语法；求值失败在动作完成时按业务异常报出。
		val extract = req.uiOptions?.get("extractJsonata")?.toString()?.trim()
		if (!extract.isNullOrEmpty()) {
			try {
				jsonata.validate(extract)
			} catch (e: Exception) {
				throw BizException.badRequest("抽数 JSONata 语法错误：${e.message}")
			}
		}
		// 独立入口可用阶段：必须是当前流程里已存在的主链动作（不写死状态）。
		val stages = req.uiOptions?.get("availableStages")
		if (stages != null) {
			if (stages !is List<*>) throw BizException.badRequest("可用阶段须为动作数组")
			val actions = stages.mapNotNull { it?.toString()?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }
			if (actions.isNotEmpty()) {
				val known = repo.list(category, req.flowVersion)
					.filterNot { it.isEntry }
					.map { it.action.trim().uppercase() }
					.toSet()
				val invalid = actions.filter { it !in known }
				if (invalid.isNotEmpty()) {
					throw BizException.badRequest("可用阶段不在当前流程中：${invalid.joinToString(",")}")
				}
			}
		}
		val id = repo.upsert(
			BloodFlowStepJdbcRepository.Upsert(
				category = category,
				flowVersion = req.flowVersion,
				action = action,
				actionName = req.actionName.trim(),
				stepType = type,
				isEntry = req.isEntry,
				sortNo = req.sortNo,
				required = req.required,
				enabled = req.enabled,
				hisWriteback = req.hisWriteback,
				scanJson = scanJson,
				uiOptions = uiJson,
				name = req.name,
				remark = req.remark,
				id = editId,
			),
			actor,
		)
		val row = repo.findById(id) ?: throw BizException.badRequest("动作保存失败")
		return toVo(row)
	}

	/** 删除流程动作。 */
	fun delete(id: String) {
		val row = repo.findById(id) ?: throw BizException.badRequest("流程动作不存在")
		repo.deleteById(row.id)
	}

	fun toVo(row: BloodFlowStepJdbcRepository.StepRow): BloodFlowStepVo =
		BloodFlowStepVo(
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
			hisWriteback = row.hisWriteback,
			scan = parseList(row.scanJson),
			uiOptions = parseMap(row.uiOptions),
		)

	private fun requireCategory(raw: String): String {
		val category = raw.trim().uppercase()
		if (category != CATEGORY) throw BizException.badRequest("输血流程 category 仅支持 BLOOD")
		return category
	}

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
}
