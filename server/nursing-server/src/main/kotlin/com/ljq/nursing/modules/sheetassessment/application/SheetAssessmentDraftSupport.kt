package com.ljq.nursing.modules.sheetassessment.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import org.springframework.stereotype.Component

/**
 * 草稿删除与 TableSheet 子行解析。
 * 从 [SheetAssessmentService] 按生命周期拆出，避免门面堆叠。
 */
@Component
class SheetAssessmentDraftSupport(
	private val records: SheetAssessmentJdbcRepository,
	private val sheets: SheetJdbcRepository,
	private val detailsCodec: SheetAssessmentDetailsCodec,
	private val objectMapper: ObjectMapper,
) {
	/**
	 * 删除草稿及同就诊、白名单内的草稿子行（同事务由调用方包）。
	 * @return 父单 cureNo（供 realtime）
	 */
	fun deleteDraftCascade(row: SheetAssessmentJdbcRepository.RecordRow) {
		if (row.status != 1) throw BizException.conflict("已归档评估单不能删除")
		val items = sheets.findItems(row.sheetCode)
		val childCodeByItem = TableSheetChildMapping.codesByItem(items, objectMapper)
		val childIdsByItem = tableSheetChildIdsByItem(row, items, childCodeByItem.keys)
		val childIds = childIdsByItem.values.flatten().distinct()
		if (childIds.isNotEmpty()) {
			val children = records.findByIds(childIds).associateBy { it.id }
			val deleted = HashSet<String>()
			for ((itemCode, ids) in childIdsByItem) {
				val expectedChildCode = childCodeByItem[itemCode] ?: continue
				for (childId in ids) {
					if (!deleted.add(childId)) continue
					val child = children[childId] ?: continue
					if (child.status == 1 &&
						child.patientId == row.patientId &&
						child.cureNo.equals(row.cureNo, ignoreCase = true) &&
						child.sheetCode.equals(expectedChildCode, ignoreCase = true)
					) {
						records.deleteDraft(childId)
					}
				}
			}
		}
		val n = records.deleteDraft(row.id)
		if (n == 0) throw BizException.conflict("评估单状态已变化，请刷新后重试")
	}

	/** 从父单 details_json 按父项 key 解析子行 id；未配置 TableSheet 的项不参与级联。 */
	private fun tableSheetChildIdsByItem(
		row: SheetAssessmentJdbcRepository.RecordRow,
		items: List<SheetJdbcRepository.ItemRow>,
		tableSheetItemCodes: Set<String>,
	): Map<String, List<String>> {
		val details = detailsCodec.parseOrEmpty(row.detailsJson)
		if (details.isEmpty()) return emptyMap()
		return items
			.mapNotNull { item ->
				val itemCode = item.code.trim()
				if (itemCode !in tableSheetItemCodes) return@mapNotNull null
				val raw = details[itemCode]?.value?.trim().orEmpty()
				if (raw.isEmpty()) return@mapNotNull null
				itemCode to raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
			}
			.toMap()
	}
}
