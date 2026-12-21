package com.ljq.nursing.modules.qc.application.adverse

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AdverseEventVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetItemVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetPreviewVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetVo
import com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog
import com.ljq.nursing.modules.qc.domain.AdverseEventStatus
import com.ljq.nursing.modules.qc.domain.AdverseOccurrenceKind
import com.ljq.nursing.modules.qc.infra.AdverseEventJdbcRepository
import com.ljq.nursing.modules.sheet.application.SheetService
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentVo
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentDetailsCodec
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.math.BigDecimal

@Service
class AdverseQueryService(
	private val repo: AdverseEventJdbcRepository,
	private val support: AdverseSupport,
	private val voMapper: AdverseVoMapper,
	private val eventTypes: AdverseEventTypeCatalog,
	private val detailsCodec: SheetAssessmentDetailsCodec,
	private val sheetRecords: SheetAssessmentJdbcRepository,
	private val sheets: SheetJdbcRepository,
	private val sheetService: SheetService,
) {
	fun list(
		user: LoginUser,
		status: String?,
		eventType: String?,
		occurrenceKind: String?,
		wardCode: String? = null,
		deptCode: String? = null,
	): List<AdverseEventVo> {
		val statusCode = status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			AdverseEventStatus.fromCode(it)?.code
				?: throw BizException.badRequest("状态不正确")
		}
		val typeCode = eventType?.trim()?.takeIf { it.isNotEmpty() }?.let {
			eventTypes.requireKnown(it)
		}
		val kindCode = occurrenceKind?.trim()?.takeIf { it.isNotEmpty() }?.let {
			AdverseOccurrenceKind.fromCode(it)?.code
				?: throw BizException.badRequest("发生分类不正确")
		}
		val scopeAll = user.dataScope.all || user.reserved
		val wardFilter = wardCode?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
		val deptFilter = deptCode?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
		val (wardCodes, deptCodes, narrowedAll) = resolveOrgListFilter(
			scopeAll = scopeAll,
			scopeWards = user.dataScope.wards,
			scopeDepts = user.dataScope.depts,
			wardFilter = wardFilter,
			deptFilter = deptFilter,
		)
		val deptCache = HashMap<String, DeptJdbcRepository.DeptRow?>()
		val visitCache = HashMap<String, BedJdbcRepository.VisitRow?>()
		return repo.list(
			status = statusCode,
			eventType = typeCode,
			occurrenceKind = kindCode,
			wardCodes = wardCodes,
			deptCodes = deptCodes,
			scopeAll = narrowedAll,
		).map { voMapper.toVo(it, deptCache, visitCache, includeDetail = false) }
	}

	/**
	 * 列表组织筛选：在权限数据范围内再收窄到指定病区/科室。
	 * wardFilter 优先于 deptFilter；越权筛选返回空集（不抛错，避免枚举探测）。
	 */
	private fun resolveOrgListFilter(
		scopeAll: Boolean,
		scopeWards: Collection<String>?,
		scopeDepts: Collection<String>?,
		wardFilter: String?,
		deptFilter: String?,
	): Triple<Collection<String>?, Collection<String>?, Boolean> {
		if (wardFilter != null) {
			if (!scopeAll && scopeWards.orEmpty().none { it.equals(wardFilter, ignoreCase = true) }) {
				return Triple(emptyList(), emptyList(), false)
			}
			return Triple(listOf(wardFilter), emptyList(), false)
		}
		if (deptFilter != null) {
			if (!scopeAll && scopeDepts.orEmpty().none { it.equals(deptFilter, ignoreCase = true) }) {
				return Triple(emptyList(), emptyList(), false)
			}
			return Triple(emptyList(), listOf(deptFilter), false)
		}
		return Triple(scopeWards, scopeDepts, scopeAll)
	}

	fun get(user: LoginUser, id: Long): AdverseEventVo {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		return voMapper.toVo(row, includeDetail = true)
	}

	/**
	 * 方案 A：台账仍存立案摘要；本接口只读拉取关联 AE 文书全量明细，供质控查看院内专项项。
	 */
	fun getSourceSheet(user: LoginUser, id: Long): AdverseSourceSheetVo {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val recordId = row.sourceRecordId?.trim()?.ifBlank { null }
		if (recordId == null) {
			return AdverseSourceSheetVo(
				available = false,
				message = "无关联发生报告文书（非文书立案或来源已缺失）",
				sheetCode = row.sourceSheetCode,
			)
		}
		val record = sheetRecords.findById(recordId)
			?: return AdverseSourceSheetVo(
				available = false,
				message = "关联文书记录不存在或已删除",
				recordId = recordId,
				sheetCode = row.sourceSheetCode ?: recordId,
			)
		val details = resolveSheetDetails(record)
		val itemRows = sheets.findItems(record.sheetCode)
		val itemMeta = itemRows.associateBy { it.code }
		val sheetName = sheets.findSheet(record.sheetCode)?.name
		val items = LinkedHashMap<String, AdverseSourceSheetItemVo>()
		for (meta in itemRows) {
			val cell = details[meta.code] ?: continue
			val display = displaySheetCell(cell)
			if (display.isBlank()) continue
			items[meta.code] = AdverseSourceSheetItemVo(
				itemCode = meta.code,
				caption = meta.caption.ifBlank { meta.code },
				displayValue = display,
				value = cell.value,
				text = cell.text,
				additionalText = cell.additionalText,
			)
		}
		for ((code, cell) in details) {
			if (items.containsKey(code)) continue
			val display = displaySheetCell(cell)
			if (display.isBlank()) continue
			val caption = itemMeta[code]?.caption?.ifBlank { null } ?: code
			items[code] = AdverseSourceSheetItemVo(
				itemCode = code,
				caption = caption,
				displayValue = display,
				value = cell.value,
				text = cell.text,
				additionalText = cell.additionalText,
			)
		}
		return AdverseSourceSheetVo(
			available = true,
			recordId = record.id,
			sheetCode = record.sheetCode,
			sheetName = sheetName,
			status = record.status,
			recordTime = record.recordTime,
			submitTime = record.submitTime,
			items = items.values.toList(),
		)
	}

	/** 原版 CE 预览：记录 + 当前模板配置。 */
	fun getSourceSheetPreview(user: LoginUser, id: Long): AdverseSourceSheetPreviewVo {
		val row = support.requireRow(id)
		support.assertReadable(user, row)
		val recordId = row.sourceRecordId?.trim()?.ifBlank { null }
		if (recordId == null) {
			return AdverseSourceSheetPreviewVo(
				available = false,
				message = "无关联发生报告文书（非文书立案或来源已缺失）",
			)
		}
		return previewSheetRecord(recordId)
	}

	private fun previewSheetRecord(recordId: String): AdverseSourceSheetPreviewVo {
		val record = sheetRecords.findById(recordId)
			?: return AdverseSourceSheetPreviewVo(
				available = false,
				message = "关联文书记录不存在或已删除",
			)
		val details = resolveSheetDetails(record)
		val config = try {
			sheetService.getConfig(record.sheetCode)
		} catch (_: Exception) {
			return AdverseSourceSheetPreviewVo(
				available = false,
				message = "文书模板不可用：${record.sheetCode}",
			)
		}
		val assessment = SheetAssessmentVo(
			id = record.id,
			sheetCode = record.sheetCode,
			sheetName = config.name,
			patientId = record.patientId,
			visitId = record.visitId,
			cureNo = record.cureNo,
			recordTime = record.recordTime,
			submitTime = record.submitTime,
			score = record.score,
			status = record.status,
			signerId = record.signerId,
			signerName = record.signerName,
			signTime = record.signTime,
			createTime = record.createTime,
			createBy = record.createBy,
			createName = record.createName,
			updateTime = record.updateTime,
			updateBy = record.updateBy,
			updateName = record.updateName,
			details = details,
		)
		return AdverseSourceSheetPreviewVo(
			available = true,
			record = assessment,
			config = config,
		)
	}

	private fun resolveSheetDetails(
		row: SheetAssessmentJdbcRepository.RecordRow,
	): Map<String, SheetAssessmentDetailCellVo> {
		return detailsCodec.parseOrEmpty(row.detailsJson)
	}

	private fun displaySheetCell(cell: SheetAssessmentDetailCellVo): String {
		val parts = listOfNotNull(
			cell.text?.trim()?.ifBlank { null },
			cell.value?.trim()?.ifBlank { null },
			cell.additionalText?.trim()?.ifBlank { null },
		).distinct()
		if (parts.isNotEmpty()) return parts.joinToString(" / ")
		val score = cell.score
		return if (score != null && score.compareTo(BigDecimal.ZERO) != 0) score.stripTrailingZeros().toPlainString() else ""
	}

	/** 上报人：本人上报列表（不要求 qc:adverse:view）。 */
	fun listMine(user: LoginUser, status: String?): List<AdverseEventVo> {
		val statusCode = status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			AdverseEventStatus.fromCode(it)?.code
				?: throw BizException.badRequest("状态不正确")
		}
		val deptCache = HashMap<String, DeptJdbcRepository.DeptRow?>()
		val visitCache = HashMap<String, BedJdbcRepository.VisitRow?>()
		return repo.listByReporter(user.empNo, statusCode).map {
			voMapper.toVo(it, deptCache, visitCache, includeDetail = false)
		}
	}

	fun getMine(user: LoginUser, id: Long): AdverseEventVo {
		val row = support.requireOwnReport(user, id)
		return voMapper.toVo(row, includeDetail = true)
	}
}