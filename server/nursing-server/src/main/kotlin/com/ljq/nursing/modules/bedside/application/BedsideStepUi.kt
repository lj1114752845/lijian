package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.modules.bedside.api.dto.BedsideEntryVo
import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import org.springframework.stereotype.Component

/** 列表/详情：当前动作、扫码项与独立入口（给 PDA/PC）。 */
@Component
class BedsideStepUi(
	private val flow: BedsideFlowConfigService,
) {
	fun currentAction(row: BedsideWorkRow): String? =
		row.currentAction?.trim()?.takeIf { it.isNotEmpty() } ?: flow.resolveCurrent(row)?.action

	fun currentActionRow(row: BedsideWorkRow): BedsideFlowStepRow? = flow.resolveCurrent(row)

	/** 当前动作名称。 */
	fun currentActionName(row: BedsideWorkRow): String? = flow.resolveCurrent(row)?.actionName

	/** 当前动作挂的文书码（RECORD 动作 / 皮试结果单）。 */
	fun currentSheetCode(row: BedsideWorkRow): String? = flow.sheetCode(flow.resolveCurrent(row))

	/** 当前动作扫码项（已剔除 staff.*）。 */
	fun beforeCompleteSteps(row: BedsideWorkRow): List<Map<String, Any?>> =
		flow.scanSteps(flow.resolveCurrent(row))

	/** 当前动作是否要求双人核对。 */
	fun requireSecondCheck(row: BedsideWorkRow): Boolean =
		flow.secondCheck(flow.resolveCurrent(row))

	/** 输液开始是否弹滴速/泵速。 */
	fun promptRates(row: BedsideWorkRow): Boolean = flow.promptRates(flow.resolveCurrent(row))

	/** 可用独立入口：不推进主链，页面单独按钮。 */
	fun entries(row: BedsideWorkRow): List<BedsideEntryVo> {
		if (!BedsideWorkStatuses.canExecute(row.status)) return emptyList()
		return flow.entries(row.category, row.flowVersion).map { toEntry(it) }
	}

	/** 详情展示：启用入口，以及已执行但停用的历史入口；不代表可执行。 */
	fun detailEntries(row: BedsideWorkRow, executedActions: Set<String>): List<BedsideEntryVo> =
		flow.allSteps(row.category, row.flowVersion)
			.filter { it.isEntry && (it.enabled || actionKey(it.action) in executedActions) }
			.sortedBy { it.sortNo }
			.map { toEntry(it) }

	private fun toEntry(step: BedsideFlowStepRow) = BedsideEntryVo(
		action = step.action,
		actionName = step.actionName,
		sheetCode = flow.sheetCode(step),
		sortNo = step.sortNo,
		enabled = step.enabled,
	)

	private fun actionKey(action: String): String = action.trim().uppercase()
}
