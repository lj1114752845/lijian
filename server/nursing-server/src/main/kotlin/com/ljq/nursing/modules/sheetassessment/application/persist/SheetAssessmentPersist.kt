package com.ljq.nursing.modules.sheetassessment.application.persist

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.bedside.application.BedsideStepService
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.care.application.toVo
import com.ljq.nursing.modules.nursetask.application.NurseTaskService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheet.infra.SheetUsageJdbcRepository
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentDetailCellVo
import com.ljq.nursing.modules.sheetassessment.api.dto.SheetAssessmentIdVo
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentSubSheetPersist
import com.ljq.nursing.modules.sheetassessment.application.access.SheetAssessmentAccess
import com.ljq.nursing.modules.sheetassessment.application.SheetAssessmentRequiredFields
import com.ljq.nursing.modules.sheetassessment.application.details.SheetAssessmentDetails
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.modules.transfusion.application.TransfusionExecService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.time.Instant

@Service
class SheetAssessmentPersist(
	private val records: SheetAssessmentJdbcRepository,
	private val sheets: SheetJdbcRepository,
	private val objectMapper: ObjectMapper,
	private val details: SheetAssessmentDetails,
	private val requiredFields: SheetAssessmentRequiredFields,
	private val careRuleEngine: CareRuleEngine,
	private val careMeasures: CareMeasureSelectionService,
	private val realtime: RealtimePublisher,
	private val nurseTasks: NurseTaskService,
	private val bedsideSteps: BedsideStepService,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val transfusions: TransfusionExecService,
	private val sheetUsage: SheetUsageJdbcRepository,
	private val access: SheetAssessmentAccess,
	private val subSheetPersist: SheetAssessmentSubSheetPersist,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager).apply {
		isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
	}

	internal fun persist(cmd: PersistCommand, operator: LoginUser): SheetAssessmentIdVo {
		val actor = AuditActor.of(operator)
		val now = Instant.now()
		val existingId = cmd.id?.trim()?.ifBlank { null }
		val existing = existingId?.let { records.findById(it) }
		val requestedPatientId = cmd.patientId?.trim()?.ifBlank { null }
		val requestedCureNo = cmd.cureNo?.trim()?.ifBlank { null }
		val requestedSheetCode = cmd.sheetCode?.trim()?.ifBlank { null }
		val requestedVisitId = cmd.visitId?.trim()?.ifBlank { null }

		if (existing == null) {
			if (requestedCureNo.isNullOrEmpty() || requestedSheetCode.isNullOrEmpty()) {
				val tip = if (cmd.mode == PersistMode.DRAFT) {
					"首次暂存必须提供 cureNo、sheetCode"
				} else {
					"直接归档必须提供 cureNo、sheetCode"
				}
				throw BizException.badRequest(tip)
			}
		} else if (existing.status != 1) {
			throw BizException.conflict(
				if (cmd.mode == PersistMode.DRAFT) "已归档评估单不能修改" else "已归档评估单不能再提交",
			)
		} else if (requestedPatientId?.let { it != existing.patientId } == true ||
			requestedCureNo?.let { !it.equals(existing.cureNo, ignoreCase = true) } == true ||
			requestedSheetCode?.let { !it.equals(existing.sheetCode, ignoreCase = true) } == true ||
			requestedVisitId?.let { it != existing.visitId } == true
		) {
			throw BizException.badRequest("文书不属于该就诊，不能修改")
		}

		val resolvedSheetCode = (requestedSheetCode ?: existing?.sheetCode)!!
		access.assertCanAccessSheet(operator, existing?.sheetCode ?: resolvedSheetCode)
		val visitContext = access.assertCureInScope(operator, (requestedCureNo ?: existing?.cureNo)!!)
		val resolvedPatientId = visitContext.patientId
		val resolvedVisitId = visitContext.visitId.toString()
		val resolvedCureNo = visitContext.cureNo
		if (requestedPatientId != null && requestedPatientId != resolvedPatientId ||
			requestedVisitId != null && requestedVisitId != resolvedVisitId ||
			existing != null && (
				existing.patientId != resolvedPatientId ||
					existing.visitId != resolvedVisitId ||
					!existing.cureNo.equals(resolvedCureNo, ignoreCase = true)
				)
		) {
			throw BizException.badRequest("文书患者/就诊与诊疗号不一致")
		}

		val linked = cmd.nurseTaskId?.trim()?.takeIf { it.isNotEmpty() }
		val bloodBagId = cmd.bloodBagId?.trim()?.takeIf { it.isNotEmpty() }
		val bloodAction = cmd.bloodAction?.trim()?.takeIf { it.isNotEmpty() }
		if ((bloodBagId == null) != (bloodAction == null)) {
			throw BizException.badRequest("输血联动必须同时提供 bloodBagId 和 bloodAction")
		}
		if (bloodBagId != null && linked != null) {
			throw BizException.badRequest("一次归档只能联动护理任务或输血步骤")
		}
		if (bloodBagId != null && cmd.mode != PersistMode.ARCHIVE) {
			throw BizException.badRequest("输血联动只允许归档提交")
		}
		val preparedChildren = subSheetPersist.prepare(
			subSheets = cmd.subSheets,
			parentSheetCode = resolvedSheetCode,
			mode = cmd.mode,
			patientId = resolvedPatientId,
			cureNo = resolvedCureNo,
		)
		if (cmd.mode == PersistMode.ARCHIVE) {
			val populatedTableItems = cmd.subSheets.orEmpty()
				.filterValues { it.isNotEmpty() }
				.keys
				.map { it.trim() }
				.toSet()
			requiredFields.assertSatisfied(
				resolvedSheetCode,
				details.resolveForPersist(cmd, existing),
				populatedTableItems,
			)
		}
		val linkage = if (cmd.mode == PersistMode.ARCHIVE && bloodBagId != null) {
			prepareBloodArchiveLinkage(
				bloodBagId, requireNotNull(bloodAction), existingId, existing, cmd, operator, resolvedSheetCode, resolvedCureNo,
			)
		} else if (cmd.mode == PersistMode.ARCHIVE && linked != null) {
			prepareArchiveLinkage(linked, existingId, existing, cmd, operator, resolvedSheetCode, resolvedCureNo)
		} else {
			null
		}

		val result = tx.execute {
			preparedChildren?.let { children ->
				subSheetPersist.persist(
					prepared = children,
					mode = cmd.mode,
					visitId = resolvedVisitId,
					operator = operator,
					actor = actor,
					now = now,
					upsertOne = { c, op, act, t -> upsertOne(c, op, act, t) },
				)
			}
			val saved = upsertOne(
				UpsertOneCommand(
					id = linkage?.recordId ?: existingId,
					existing = existing,
					mode = cmd.mode,
					sheetCode = resolvedSheetCode,
					patientId = resolvedPatientId,
					cureNo = resolvedCureNo,
					visitId = resolvedVisitId,
					score = cmd.score,
					recordTime = cmd.recordTime,
					details = cmd.details,
					detailsProvided = cmd.detailsProvided,
					detailsMerge = cmd.detailsMerge,
					signerId = cmd.signerId,
					signerName = cmd.signerName,
					fireSideEffects = true,
					nurseTaskId = cmd.nurseTaskId,
				),
				operator,
				actor,
				now,
			)
			linkage?.applyInTx()
			saved
		}
		linkage?.publishChanged()

		val prompt = if (result.archived && cmd.mode == PersistMode.ARCHIVE) {
			val detailsPayload = result.detailsMap.mapValues { (_, cell) ->
				mapOf(
					"value" to cell.value,
					"text" to cell.text,
					"additionalText" to cell.additionalText,
					"score" to cell.score,
					"mappingCode" to cell.mappingCode,
				)
			}
			try {
				val sheetMeta = sheets.findSheet(result.sheetCode)
				careMeasures.peekMeasurePrompt(
					recordId = result.id,
					sheetCode = result.sheetCode,
					patientId = result.patientId,
					visitId = result.visitId,
					cureNo = result.cureNo,
					score = result.score,
					details = detailsPayload,
					operator = operator,
					sheetName = sheetMeta?.name,
					sheetCategory = sheetMeta?.category,
				)?.toVo()
			} catch (_: Exception) {
				null
			}
		} else {
			null
		}
		val ruleFails = careRuleEngine.consumeRuleFailures()
		val failures = if (result.archived && cmd.mode == PersistMode.ARCHIVE) ruleFails.ifEmpty { null } else null
		return SheetAssessmentIdVo(id = result.id, measurePrompt = prompt, ruleRunFailures = failures)
	}

	private data class UpsertResult(
		val id: String,
		val sheetCode: String,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val score: BigDecimal,
		val detailsMap: Map<String, SheetAssessmentDetailCellVo>,
		val archived: Boolean,
	)

	private fun upsertOne(
		cmd: UpsertOneCommand,
		operator: LoginUser,
		actor: AuditActor,
		now: Instant,
	): UpsertResult {
		val archived = cmd.mode == PersistMode.ARCHIVE
		if (cmd.existing == null) {
			val sheetMeta = sheets.findSheet(cmd.sheetCode)
				?: throw BizException.badRequest("文书模板不存在: ${cmd.sheetCode}")
			val detailWrites = details.toWrites(cmd.details)
			val detailsMap = details.writesToCells(detailWrites)
			val score = cmd.score ?: detailWrites.fold(BigDecimal.ZERO) { acc, detail -> acc + detail.score }
			val id = cmd.id?.trim()?.ifBlank { null } ?: TimeOrderedUuid.next()
			val signerId = if (archived) cmd.signerId?.trim()?.ifBlank { null } ?: operator.empNo else null
			val signerName = if (archived) cmd.signerName?.trim()?.ifBlank { null } ?: operator.name else null
			records.insertRecord(
				id = id,
				sheetCode = cmd.sheetCode,
				patientId = cmd.patientId,
				visitId = cmd.visitId,
				cureNo = cmd.cureNo,
				recordTime = cmd.recordTime ?: now,
				submitTime = if (archived) now else null,
				score = score,
				status = if (archived) 2 else 1,
				signerId = signerId,
				signerName = signerName,
				signTime = if (archived) now else null,
				detailsJson = details.serialize(detailsMap),
				actor = actor,
			)
			records.replaceDetails(id, detailWrites, actor)
			if (cmd.fireSideEffects) sheetUsage.bump(operator.empNo, cmd.sheetCode)
			if (archived && cmd.fireSideEffects) {
				publishSheetArchived(
					recordId = id,
					sheetCode = cmd.sheetCode,
					patientId = cmd.patientId,
					visitId = cmd.visitId,
					cureNo = cmd.cureNo,
					score = score,
					details = detailsMap,
					operator = operator,
					sheetName = sheetMeta.name,
					sheetCategory = sheetMeta.category,
					recordTime = cmd.recordTime ?: now,
					submitTime = now,
					signTime = now,
					status = 2,
					signerId = signerId,
					signerName = signerName,
				)
				realtime.assessChanged(cmd.cureNo, op = "ARCHIVE")
			}
			return UpsertResult(id, cmd.sheetCode, cmd.patientId, cmd.visitId, cmd.cureNo, score, detailsMap, archived)
		}

		val row = cmd.existing
		val detailWrites: List<SheetAssessmentJdbcRepository.DetailWrite>
		val detailsMap: Map<String, SheetAssessmentDetailCellVo>
		if (cmd.detailsProvided) {
			if (cmd.detailsMerge) {
				detailsMap = details.mergePatch(details.forOpen(row), cmd.details)
				detailWrites = details.toWrites(detailsMap)
			} else {
				detailWrites = details.toWrites(cmd.details)
				detailsMap = details.writesToCells(detailWrites)
			}
		} else {
			detailsMap = details.forOpen(row)
			detailWrites = details.toWrites(detailsMap)
		}
		val score = cmd.score ?: detailWrites.fold(BigDecimal.ZERO) { acc, detail -> acc + detail.score }
		val recordTime = cmd.recordTime ?: row.recordTime ?: now
		when (cmd.mode) {
			PersistMode.DRAFT -> {
				val updated = records.updateDraft(
					id = row.id,
					score = score,
					recordTime = recordTime,
					detailsJson = details.serialize(detailsMap),
					actor = actor,
				)
				if (updated == 0) throw BizException.conflict("草稿状态已变化，请刷新后重试")
			}
			PersistMode.ARCHIVE -> {
				val signerId = cmd.signerId?.trim()?.ifBlank { null } ?: operator.empNo
				val signerName = cmd.signerName?.trim()?.ifBlank { null } ?: operator.name
				val updated = records.archive(
					id = row.id,
					score = score,
					recordTime = recordTime,
					submitTime = now,
					signerId = signerId,
					signerName = signerName,
					signTime = now,
					detailsJson = details.serialize(detailsMap),
					actor = actor,
				)
				if (updated == 0) throw BizException.conflict("已归档评估单不能再提交")
				if (cmd.fireSideEffects) {
					val sheetMeta = sheets.findSheet(row.sheetCode)
					publishSheetArchived(
						recordId = row.id,
						sheetCode = row.sheetCode,
						patientId = row.patientId,
						visitId = row.visitId,
						cureNo = row.cureNo,
						score = score,
						details = detailsMap,
						operator = operator,
						sheetName = sheetMeta?.name,
						sheetCategory = sheetMeta?.category,
						recordTime = recordTime,
						submitTime = now,
						signTime = now,
						status = 2,
						signerId = signerId,
						signerName = signerName,
					)
					realtime.assessChanged(row.cureNo, op = "ARCHIVE")
				}
			}
		}
		if (cmd.detailsProvided) records.replaceDetails(row.id, detailWrites, actor)
		return UpsertResult(row.id, row.sheetCode, row.patientId, row.visitId, row.cureNo, score, detailsMap, archived)
	}

	private fun publishSheetArchived(
		recordId: String,
		sheetCode: String,
		patientId: String,
		visitId: String?,
		cureNo: String,
		score: BigDecimal,
		details: Map<String, SheetAssessmentDetailCellVo>,
		operator: LoginUser,
		sheetName: String? = null,
		sheetCategory: String? = null,
		recordTime: Instant? = null,
		submitTime: Instant? = null,
		signTime: Instant? = null,
		status: Int? = null,
		signerId: String? = null,
		signerName: String? = null,
	) {
		val detailsPayload = details.mapValues { (_, cell) ->
			mapOf(
				"value" to cell.value,
				"text" to cell.text,
				"additionalText" to cell.additionalText,
				"score" to cell.score,
				"mappingCode" to cell.mappingCode,
			)
		}
		careRuleEngine.publishSheetArchived(
			recordId = recordId,
			sheetCode = sheetCode,
			patientId = patientId,
			visitId = visitId,
			cureNo = cureNo,
			score = score,
			details = detailsPayload,
			operator = operator,
			sheetName = sheetName,
			sheetCategory = sheetCategory,
			recordTime = recordTime,
			submitTime = submitTime,
			signTime = signTime,
			status = status,
			signerId = signerId,
			signerName = signerName,
		)
	}

	private class ArchiveLinkage(
		val recordId: String,
		val applyInTx: () -> Unit,
		val publishChanged: () -> Unit,
	)

	private fun prepareBloodArchiveLinkage(
		bagId: String,
		action: String,
		existingId: String?,
		existing: SheetAssessmentJdbcRepository.RecordRow?,
		cmd: PersistCommand,
		operator: LoginUser,
		sheetCode: String,
		expectedCureNo: String,
	): ArchiveLinkage {
		val recordId = existingId ?: TimeOrderedUuid.next()
		val resolvedDetails = details.resolveForPersist(cmd, existing)
		val cells = resolvedDetails.mapValues { (_, cell) ->
			SheetFillCell(value = cell.value, text = cell.text, mappingCode = cell.mappingCode)
		}
		val score = cmd.score ?: resolvedDetails.values.fold(BigDecimal.ZERO) { acc, cell ->
			acc.add(cell.score ?: BigDecimal.ZERO)
		}
		val prepared = transfusions.prepareLinkedSheetStep(
			bagId = bagId,
			action = action,
			operator = operator,
			recordId = recordId,
			sheetCode = sheetCode,
			details = cells,
			score = score,
			proofs = cmd.bloodProofs.orEmpty(),
			remark = cmd.bloodRemark,
			expectedCureNo = expectedCureNo,
		)
		return ArchiveLinkage(recordId, prepared::applyInTx, prepared::publishChanged)
	}

	private fun prepareArchiveLinkage(
		linked: String,
		existingId: String?,
		existing: SheetAssessmentJdbcRepository.RecordRow?,
		cmd: PersistCommand,
		operator: LoginUser,
		sheetCode: String,
		expectedCureNo: String,
	): ArchiveLinkage {
		val recordId = existingId ?: TimeOrderedUuid.next()
		val resolvedDetails = details.resolveForPersist(cmd, existing)
		val cells = resolvedDetails.mapValues { (_, cell) ->
			SheetFillCell(value = cell.value, text = cell.text, mappingCode = cell.mappingCode)
		}
		val score = cmd.score ?: resolvedDetails.values.fold(BigDecimal.ZERO) { acc, cell ->
			acc.add(cell.score ?: BigDecimal.ZERO)
		}
		val prepared = bedsideSteps.prepareLinkedSheetWork(
			workId = linked,
			operator = operator,
			sheetRecordId = recordId,
			details = cells,
			score = score,
			archivedSheetCode = sheetCode,
			expectedCureNo = expectedCureNo,
		)
		if (prepared != null) return ArchiveLinkage(recordId, prepared::applyInTx, prepared::publishChanged)
		val work = bedsideWorks.findById(linked)
		val nurseTaskId = if (work != null) parentTaskIdOf(work) else linked
		if (nurseTaskId == null) return ArchiveLinkage(recordId, {}, {})
		return ArchiveLinkage(
			recordId,
			{ nurseTasks.completeSheetFillTask(nurseTaskId, operator, recordId, cells) },
			{},
		)
	}

	private fun parentTaskIdOf(work: BedsideWorkRow): String? {
		val raw = work.payload?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return try {
			objectMapper.readTree(raw).get("parentTaskId")?.asText()?.trim()?.takeIf { it.isNotEmpty() }
		} catch (_: Exception) {
			null
		}
	}
}
