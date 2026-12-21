package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import java.time.Instant

/**
 * 规则触发上下文（内部模型）。
 *
 * 只承载引擎与 then 动作协作者需要的字段；**脚本可见的源数据全部在 [TriggerContextBuilder]
 * 产出的 `Data` 里**，本类字段不直接暴露给脚本。新增源字段只改 TriggerSource + builder。
 */
data class CareEventContext(
	val source: TriggerSource,
	val patientId: String,
	val visitId: String?,
	val cureNo: String,
	/** 病人当前病区码；用于 ward_scope 匹配（未知时仅 * 规则可命中） */
	val wardCode: String? = null,
	val operatorEmpNo: String,
	val operatorName: String,
	/** 病人快照（脚本 Patient.*）；事件处理完成后 */
	val patient: Map<String, Any?> = emptyMap(),
	/** 就诊快照（脚本 Visit.*） */
	val visit: Map<String, Any?> = emptyMap(),
) {
	val eventType: String get() = source.type
	val eventId: String get() = source.id
	val sourceType: String get() = source.sourceType
	val sourceCode: String get() = source.sourceCode

	/** 以下为引擎/动作内部读取，不进脚本上下文。 */
	val sheetCode: String get() = (source as? TriggerSource.Sheet)?.sheetCode.orEmpty()
	val recordId: String get() = (source as? TriggerSource.Sheet)?.recordId.orEmpty()
	val score: String?
		get() = (source as? TriggerSource.Sheet)?.score?.stripTrailingZeros()?.toPlainString()
	val details: Map<String, Map<String, Any?>>
		get() = (source as? TriggerSource.Sheet)?.details.orEmpty()
	val taskId: String? get() = (source as? TriggerSource.Task)?.row?.id
	val taskSourceRefId: String? get() = (source as? TriggerSource.Task)?.row?.sourceRefId
	val payloadJson: String?
		get() = when (val s = source) {
			is TriggerSource.Task -> s.row.payload
			is TriggerSource.HisInbound -> s.payloadJson
			else -> null
		}
	val hisEventCode: String get() = (source as? TriggerSource.HisInbound)?.eventCode.orEmpty()

	/** HIS 入站/出站的业务字段（供 then 动作读取，如手术名注入）；非 HIS 为空。 */
	val sourcePayload: Map<String, Any?>
		get() = when (val s = source) {
			is TriggerSource.HisInbound -> s.fields
			is TriggerSource.HisOutbound -> s.body
			else -> emptyMap()
		}
}

/** 任务完成上下文（本次提交的动作附带信息，非任务行本身）。 */
data class TaskCompletion(
	/** 完成时刻；缺省回落到任务行 complete_time。 */
	val at: Instant? = null,
	val by: String? = null,
	val name: String? = null,
	/** 本次提交的扫码证明（expect / value）。 */
	val proofs: List<Map<String, Any?>> = emptyList(),
	val evidenceKey: String? = null,
	val evidence: Map<String, Any?> = emptyMap(),
)

data class CareRiskTagAction(
	val code: String,
	val name: String? = null,
	val action: String, // set | clear
	/** HIGH / MEDIUM；规则 then 可显式给出，缺省由引擎按中危入册 */
	val level: String? = null,
)

data class CareThenAction(
	/** 计划糖衣字段；展开为 applyTpl */
	val addTpl: String? = null,
	val stopTpl: String? = null,
	/** "*" 或措施码列表；null 表示用全部启用措施 */
	val items: Any? = null,
	val riskTag: CareRiskTagAction? = null,
	val reason: String? = null,
)

/** 流程 then 白名单动作（由 JSONata 产出数组） */
data class CareFlowAction(
	val type: String,
	val sheets: List<String> = emptyList(),
	val copyPayload: Boolean = true,
	val raw: Map<String, Any?> = emptyMap(),
)

data class CareRuleDef(
	val code: String,
	val name: String,
	val sourceType: String,
	val sourceCode: String,
	val enabled: Int,
	val priority: Int,
	val wardScope: String,
	/**
	 * 有序分支数组：`[{"when":"<JSONata bool>","then":<动作>}, ...]`。
	 * 引擎按序短路：首个 when 为 true 的分支执行其 then；皆不命中则本规则空操作。
	 */
	val branchesJson: String,
)

/** 规则内一条 if / else-if 分支 */
data class CareRuleBranch(
	val whenExpr: String,
	val thenNode: JsonNode,
)

data class CareTplItemDef(
	val itemCode: String,
	val itemName: String,
	val freq: String?,
	val sortNo: Int,
	/** patrol | sheet | risk_tag */
	val execType: String = CareMeasureExecTypes.PATROL,
	/** sheet 码或风险标 code */
	val execRef: String? = null,
	/** risk_tag: set|clear；sheet: 空/sheet=普通文书任务，his_skin_result=皮试结果任务 */
	val execAction: String? = null,
	/** true：开模板时直接执行，不进勾选弹窗 */
	val autoExec: Boolean = false,
	/** 仅间隔措施：本就诊累计生成次数，-1=不限，N≥1=上限；ST 忽略。 */
	val execLimit: Int? = null,
	/** 可选证据要求 JSON（与质控 evidence_reqs 同形）；空=无需交证 */
	val evidenceReqs: String? = null,
	/** 完成前置扫码 JSON 数组；空=开任务 payload.beforeComplete=[] */
	val beforeComplete: String? = null,
)

object CareMeasureExecTypes {
	const val PATROL = "patrol"
	const val SHEET = "sheet"
	const val RISK_TAG = "risk_tag"

	val ALL = setOf(PATROL, SHEET, RISK_TAG)

	fun normalize(raw: String?): String {
		val t = raw?.trim()?.lowercase().orEmpty()
		return when (t) {
			"", PATROL, "巡视" -> PATROL
			SHEET, "文书" -> SHEET
			RISK_TAG, "riskTag", "risk", "风险标" -> RISK_TAG
			else -> throw IllegalArgumentException("未知执行类型: $raw，支持: $ALL")
		}
	}
}

object CareSourceTypes {
	const val SHEET = "SHEET"
	/** 任务域流程（如 TASK_COMPLETED） */
	const val TASK = "TASK"
	/** HIS 入站标准事件（source_code = 事件码，如 SURGERY_UPSERT） */
	const val HIS = "HIS"
	/** HIS 出站成功（source_code = intent） */
	const val HIS_OUT = "HIS_OUT"
}

object CareEventTypes {
	const val SHEET_ARCHIVED = "SHEET_ARCHIVED"
	const val TASK_COMPLETED = "TASK_COMPLETED"
	const val HIS_INBOUND = "HIS_INBOUND"
	const val HIS_OUTBOUND = "HIS_OUTBOUND"
}

/**
 * then 内置业务动作（白名单）。
 * 触发源（SHEET/TASK）只决定何时加载规则与上下文，**不**限制可调用的动作；
 * when 只做匹配，then 求值后按 type 分发执行。
 */
object CareFlowActionTypes {
	/**
	 * 打开措施模板：先执行 auto_exec 措施，非默认项由 peek → 前端勾选后再 applySelectedMeasures。
	 * 字段 tpl、reason。计划糖衣 addTpl 由 CareWhenEvaluator 展开为本动作并写入 tpl。
	 */
	const val APPLY_TPL = "applyTpl"
	/** 停护理计划模板；字段 tpl。计划糖衣 stopTpl 由 CareWhenEvaluator 展开为本动作并写入 tpl。 */
	const val STOP_TPL = "stopTpl"
	/** 就诊风险标（多用于低危清标）；字段 code、name、action=set|clear */
	const val RISK_TAG = "riskTag"
	/**
	 * 发生报告归档 → 质控不良事件（幂等：同 source_record_id）。
	 * 发生报告归档 → 质控不良事件；字段由 **该事件类型的抽数脚本**（`ADVERSE_EVENT_TYPE.reserved1`）抽取（occurredAt 必填）。
	 * 字段：eventType；可选 submit、title；正文由该类型抽数脚本抽取（occurredAt 必填）。
	 */
	const val CREATE_ADVERSE = "createAdverse"

	val ALL = setOf(
		APPLY_TPL,
		STOP_TPL,
		RISK_TAG,
		CREATE_ADVERSE,
	)
}

data class CareMeasureSelection(
	val freq: String? = null,
	val generateCount: Int? = null,
)

data class CareMeasureExecution(
	val exists: Boolean,
	val executed: Boolean,
	val active: Boolean,
	val activeFreq: String?,
	val activeExecLimit: Int?,
)

/** 归档命中 applyTpl 且存在非默认措施时返回勾选提示 */
data class CareMeasurePrompt(
	val ruleCode: String,
	val tplCode: String,
	val tplName: String,
	val reason: String?,
	val items: List<CareTplItemDef>,
	val executions: Map<String, CareMeasureExecution> = emptyMap(),
)
