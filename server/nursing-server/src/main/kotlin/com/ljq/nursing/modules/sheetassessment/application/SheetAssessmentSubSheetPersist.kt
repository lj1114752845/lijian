package com.ljq.nursing.modules.sheetassessment.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentChildRecordRequest
import com.ljq.nursing.modules.sheetassessment.application.details.SheetAssessmentDetails
import com.ljq.nursing.modules.sheetassessment.application.persist.PersistMode
import com.ljq.nursing.modules.sheetassessment.application.persist.UpsertOneCommand
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component
import java.time.Instant

/**
 * TableSheet 子行同事务落库。
 * 从 [SheetAssessmentService] 按子单域拆出；单条 upsert 仍由门面注入，避免复制写路径。
 */
@Component
class SheetAssessmentSubSheetPersist(
	private val records: SheetAssessmentJdbcRepository,
	private val sheets: SheetJdbcRepository,
	private val objectMapper: ObjectMapper,
	private val details: SheetAssessmentDetails,
	private val requiredFields: SheetAssessmentRequiredFields,
) {
	internal data class ChildWrite(
		val id: String,
		val sheetCode: String,
		val request: SheetAssessmentChildRecordRequest,
	)

	internal data class PreparedChildren(
		val writes: List<ChildWrite>,
		val existingById: Map<String, SheetAssessmentJdbcRepository.RecordRow>,
		val patientId: String,
		val cureNo: String,
	)

	internal fun prepare(
		subSheets: Map<String, List<SheetAssessmentChildRecordRequest>>?,
		parentSheetCode: String,
		mode: PersistMode,
		patientId: String,
		cureNo: String,
	): PreparedChildren? {
		if (subSheets.isNullOrEmpty()) return null
		val childCodeByItem = TableSheetChildMapping.codesByItem(
			sheets.findItems(parentSheetCode),
			objectMapper,
		)
		val writes = subSheets.flatMap { (rawItemCode, children) ->
			val itemCode = rawItemCode.trim()
			val expectedChildCode = childCodeByItem[itemCode]
				?: throw BizException.badRequest("父模板不存在可写子表的 TableSheet 项: $rawItemCode")
			children.map { child ->
				val childId = child.id.trim()
				if (childId.isEmpty()) throw BizException.badRequest("子文书 id 不能为空")
				val childCode = child.sheetCode.trim()
				if (childCode.isEmpty()) throw BizException.badRequest("子文书 sheetCode 不能为空")
				if (!childCode.equals(expectedChildCode, ignoreCase = true)) {
					throw BizException.badRequest("子文书 sheetCode 与父项 $itemCode 配置不匹配")
				}
				ChildWrite(childId, childCode, child)
			}
		}
		val allChildIds = writes.map { it.id }.distinct()
		val existingById =
			if (allChildIds.isEmpty()) emptyMap() else records.findByIds(allChildIds).associateBy { it.id }
		for (write in writes) {
			val existingChild = existingById[write.id]
			if (existingChild != null && existingChild.status != 1) {
				throw BizException.conflict("子文书已归档不能修改: ${write.id}")
			}
			if (existingChild != null &&
				(existingChild.patientId != patientId || !existingChild.cureNo.equals(cureNo, ignoreCase = true))
			) {
				throw BizException.badRequest("子文书不属于该就诊: ${write.id}")
			}
			if (existingChild != null && !existingChild.sheetCode.equals(write.sheetCode, ignoreCase = true)) {
				throw BizException.badRequest("子文书模板与父项配置不匹配: ${write.id}")
			}
			if (mode == PersistMode.ARCHIVE) {
				val finalDetails = if (write.request.detailsMerge && existingChild != null) {
					details.mergePatch(details.forOpen(existingChild), write.request.details)
				} else {
					details.writesToCells(details.toWrites(write.request.details))
				}
				requiredFields.assertSatisfied(write.sheetCode, finalDetails)
			}
		}
		return PreparedChildren(writes, existingById, patientId, cureNo)
	}

	internal fun persist(
		prepared: PreparedChildren,
		mode: PersistMode,
		visitId: String?,
		operator: LoginUser,
		actor: AuditActor,
		now: Instant,
		upsertOne: (
			UpsertOneCommand,
			LoginUser,
			AuditActor,
			Instant,
		) -> Unit,
	) {
		for (write in prepared.writes) {
			val child = write.request
			upsertOne(
				UpsertOneCommand(
					id = write.id,
					existing = prepared.existingById[write.id],
					mode = mode,
					sheetCode = write.sheetCode,
					patientId = prepared.patientId,
					cureNo = prepared.cureNo,
					visitId = visitId,
					score = child.score,
					recordTime = child.recordTime,
					details = child.details,
					detailsProvided = true,
					detailsMerge = child.detailsMerge && prepared.existingById.containsKey(write.id),
					signerId = null,
					signerName = null,
					fireSideEffects = false,
					nurseTaskId = null,
				),
				operator,
				actor,
				now,
			)
		}
	}
}

/** 保存与删除级联共用的父项映射，避免两处对 TableSheet 配置各解释一套。 */
internal object TableSheetChildMapping {
	fun codesByItem(
		items: List<SheetJdbcRepository.ItemRow>,
		objectMapper: ObjectMapper,
	): Map<String, String> = items
		.filter { it.controlType.equals("TableSheet", ignoreCase = true) }
		.mapNotNull { item ->
			val itemCode = item.code.trim().takeIf { code -> code.isNotEmpty() } ?: return@mapNotNull null
			val childCode = childSheetCodeOf(item.extProperties, objectMapper) ?: return@mapNotNull null
			itemCode to childCode
		}
		.toMap()

	fun childSheetCodeOf(extRaw: String?, objectMapper: ObjectMapper): String? {
		val text = extRaw?.trim()?.ifBlank { null } ?: return null
		return try {
			objectMapper.readTree(text).path("childSheetCode").asText("").trim().ifBlank { null }
		} catch (_: Exception) {
			null
		}
	}
}
