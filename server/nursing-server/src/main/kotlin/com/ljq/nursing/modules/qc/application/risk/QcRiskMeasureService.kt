package com.ljq.nursing.modules.qc.application.risk

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.CareEvidenceReqs
import com.ljq.nursing.modules.care.application.CareExecLimit
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareMeasureSelection
import com.ljq.nursing.modules.care.application.measure.CareClinicalMeasureService
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository

import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureResultVo
import com.ljq.nursing.modules.qc.api.dto.CompleteQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureCompleteVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskMeasureTodoVo
import com.ljq.nursing.modules.qc.api.dto.QcRiskTplItemVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.application.QcRiskCareTplCodes
import com.ljq.nursing.modules.qc.application.QcRiskTaskOrigin
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.domain.QcRiskCaseStatus
import com.ljq.nursing.modules.qc.domain.QcRiskMeasureSource
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
class QcRiskMeasureService(
	private val caseRepo: QcRiskCaseJdbcRepository,
	private val measureRepo: QcRiskMeasureJdbcRepository,
	private val taskSync: QcRiskTaskSync,
	private val userService: UserService,
	private val realtime: RealtimePublisher,
	private val careRules: CareRuleJdbcRepository,
	private val careClinical: CareClinicalMeasureService,
	private val careMeasures: CareMeasureSelectionService,
	private val cases: QcRiskCaseService,
	private val voMapper: QcRiskVoMapper,
	private val objectMapper: ObjectMapper,
	private val uploads: UploadResourceJdbcRepository,
) {
	/**
	 * 取消临床已开措施（护士勾选 / 质控开到计划的非默认项）。
	 * 默认执行（auto_exec）只读；已有完成任务不可取消。
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun cancelClinicalMeasure(user: LoginUser, caseId: Long, itemId: String) {
		val row = lockCaseForUpdate(caseId)
		cases.assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可取消临床措施")
		}
		val careItemId = itemId.trim()
		if (careItemId.isEmpty()) throw BizException.badRequest("措施 id 无效")
		if (careItemId.startsWith(QcRiskVoMapper.RISK_TAG_ITEM_PREFIX, ignoreCase = true)) {
			throw BizException.conflict("风险标为默认执行，不可取消")
		}
		val item = careRules.findClinicalPlanItem(careItemId)
			?: throw BizException.badRequest("措施不存在")
		if (!item.cureNo.equals(row.cureNo, ignoreCase = true)) {
			throw BizException.badRequest("措施不属于本个案患者")
		}
		val allowed = QcRiskCareTplCodes.tplCodesFor(row.riskCode).map { it.uppercase() }.toSet()
		if (item.tplCode.uppercase() !in allowed) {
			throw BizException.badRequest("措施不属于本风险类型护理模板")
		}
		if (item.autoExec) {
			throw BizException.conflict("默认执行措施不可取消")
		}
		if (item.itemStatus != 1) {
			throw BizException.conflict("措施已停止")
		}
		if (item.doneTaskCount > 0) {
			throw BizException.conflict("措施已有执行记录，不可取消")
		}
		val linkedMeasure = measureRepo.findOpenByTplItem(row.id, item.tplCode, item.itemCode)?.let {
			measureRepo.findByIdForUpdate(it.id) ?: throw BizException.conflict("措施状态已变更，请刷新")
		}
		val actor = AuditActor.of(user)
		careClinical.cancelUnexecuted(careItemId, actor)
		if (linkedMeasure != null &&
			measureRepo.cancelPendingByIds(listOf(linkedMeasure.id), "护理措施已停止", actor) == 0
		) {
			throw BizException.conflict("措施状态已变更，请刷新")
		}
		if (careRules.countActiveItems(item.planId) == 0) {
			careRules.stopPlan(item.planId, actor)
		}
		try {
			realtime.taskChanged(cureNo = row.cureNo, op = "CANCEL", wardCode = row.wardCode)
		} catch (_: Exception) {
			// ignore
		}
	}

	/** 可追加的护理巡视措施（护理生效中 / 台账 OPEN / 生效且达次数上限 → 禁用并给原因）。 */
	fun listAppendableTplItems(user: LoginUser, caseId: Long): List<QcRiskTplItemVo> {
		val row = cases.requireCase(caseId)
		cases.assertReadable(user, row)
		val tplCodes = QcRiskCareTplCodes.tplCodesFor(row.riskCode)
		val openCare = careRules.listActiveItemCodesByTpl(row.cureNo, tplCodes)
		val openLedger = measureRepo.listByCase(caseId)
			.filter { it.status == WorkStatus.PENDING }
			.mapNotNull { m ->
				val t = m.tplCode?.trim()?.ifBlank { null } ?: return@mapNotNull null
				val c = m.itemCode?.trim()?.ifBlank { null } ?: return@mapNotNull null
				tplItemKey(t, c)
			}
			.toSet()
		val tplNames = careRules.findTplNames(tplCodes)
		val itemsByTpl = careRules.listTplItemsByCodes(tplCodes)
		val out = ArrayList<QcRiskTplItemVo>()
		for (tpl in tplCodes) {
			val tplName = tplNames[tpl]
			val careItems = openCare[tpl.trim().uppercase()].orEmpty()
			for (item in itemsByTpl[tpl.trim().uppercase()].orEmpty()) {
				if (item.execType != CareMeasureExecTypes.PATROL) continue
				val oneShot = isOneShotFreq(item.freq)
				val key = tplItemKey(tpl, item.itemCode)
				val generatedCount = careRules.countGeneratedTasks(row.cureNo, tpl.trim(), item.itemCode.trim())
				val reason = appendBlockReason(
					item = item,
					careActive = item.itemCode.trim().uppercase() in careItems,
					ledgerOpen = key in openLedger,
					generatedCount = generatedCount,
				)
				out += QcRiskTplItemVo(
					tplCode = tpl,
					tplName = tplName,
					itemCode = item.itemCode,
					itemName = item.itemName,
					freq = item.freq,
					execType = item.execType,
					oneShot = oneShot,
					alreadyOpen = reason != null,
					blockReason = reason,
					hasEvidence = CareEvidenceReqs.parse(item.evidenceReqs, objectMapper).isNotEmpty(),
				)
			}
		}
		return out
	}

	/** 追加禁用原因：台账待办 / 护理仍生效 / 仍生效且达累计生成上限。 */
	private fun appendBlockReason(
		item: CareTplItemDef,
		careActive: Boolean,
		ledgerOpen: Boolean,
		generatedCount: Int,
	): String? {
		if (ledgerOpen) return "待办中"
		if (CareExecLimit.reached(item, generatedCount)) {
			return "已达执行上限"
		}
		if (careActive) return "已开立"
		return null
	}

	/** 提交侧校验：与 tpl-items 的 blockReason 同口径，冲突信息给人看。 */
	private fun assertCanAppendFromTpl(
		caseRow: QcRiskCaseJdbcRepository.Row,
		tplCode: String,
		item: CareTplItemDef,
	) {
		val ledgerOpen = measureRepo.findOpenByTplItem(caseRow.id, tplCode, item.itemCode) != null
		val latest = careRules.findLatestItem(caseRow.cureNo, tplCode, item.itemCode)
		val careActive = latest != null && latest.status == 1
		val generatedCount = careRules.countGeneratedTasks(caseRow.cureNo, tplCode, item.itemCode)
		val reason = appendBlockReason(
			item = item,
			careActive = careActive,
			ledgerOpen = ledgerOpen,
			generatedCount = generatedCount,
		) ?: return
		throw BizException.conflict(
			when (reason) {
				"待办中" -> "该措施已在待办中"
				"已达执行上限" -> "已达执行上限，无法追加"
				else -> "护理侧已开立该措施，无需重复追加"
			},
		)
	}

	private fun tplItemKey(tplCode: String, itemCode: String): String =
		"${tplCode.trim().uppercase()}::${itemCode.trim().uppercase()}"

	/**
	 * 从护理模板追加：一律开到护理计划（复用 before_complete / evidence_reqs），
	 * 任务打质控来源标；ST 台账保持 OPEN 至任务完成，定时台账开立即 DONE。
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun appendFromTpl(
		user: LoginUser,
		caseId: Long,
		request: AppendQcRiskTplMeasureRequest,
	): AppendQcRiskTplMeasureResultVo {
		val row = lockCaseForUpdate(caseId)
		cases.assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可添加措施")
		}
		val tplCode = request.tplCode.trim()
		val itemCode = request.itemCode.trim()
		if (tplCode.isEmpty() || itemCode.isEmpty()) {
			throw BizException.badRequest("请选择护理措施")
		}
		val allowed = QcRiskCareTplCodes.tplCodesFor(row.riskCode)
		if (tplCode.uppercase() !in allowed.map { it.uppercase() }) {
			throw BizException.badRequest("该措施不属于本风险类型可追加模板")
		}
		val item = careRules.listTplItems(tplCode).find { it.itemCode.equals(itemCode, ignoreCase = true) }
			?: throw BizException.badRequest("措施不存在或未启用")
		if (item.execType != CareMeasureExecTypes.PATROL) {
			throw BizException.badRequest("高危追加仅支持护理巡视措施")
		}
		assertCanAppendFromTpl(row, tplCode, item)
		val ownerEmpNo = request.ownerEmpNo?.trim()?.ifBlank { null }
			?: row.ownerEmpNo?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		val ownerName = request.ownerName?.trim()?.ifBlank { null }
			?: row.ownerName?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		assertOwnerInWard(row.wardCode, ownerEmpNo)
		val actor = AuditActor.of(user)
		val oneShot = isOneShotFreq(item.freq)
		val content = item.itemName.trim().ifBlank { item.itemCode }
		val visit = caseRepo.findVisitSnapshot(row.cureNo)
			?: throw BizException.badRequest("未找到在院就诊，无法开护理计划")
		val patientId = visit.patientId?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("就诊缺少患者号，无法开护理计划")
		careMeasures.applySelectedMeasures(
			tplCode = tplCode,
			selections = mapOf(item.itemCode to CareMeasureSelection(freq = item.freq)),
			patientId = patientId,
			visitId = visit.visitId.toString(),
			cureNo = row.cureNo,
			ruleCode = QcRiskTaskOrigin.RULE_CODE,
			reason = "高危在监追加",
			recordId = null,
			sheetCode = null,
			operator = user,
		)
		val careItemId = careRules.listClinicalPlanItems(row.cureNo, listOf(tplCode))
			.firstOrNull {
				it.itemCode.equals(item.itemCode, ignoreCase = true) && it.itemStatus == 1
			}
			?.itemId
			?: throw BizException.conflict("护理措施实例未创建，请刷新后重试")
		val evidenceForms = if (oneShot) QcRiskEvidence.encodeEvidenceFormsFromTpl(item.evidenceReqs, objectMapper) else null
		val measureId = measureRepo.insert(
			caseId = caseId,
			content = if (oneShot) content else "$content（${item.freq}）",
			ownerEmpNo = ownerEmpNo,
			ownerName = ownerName,
			dueDate = null,
			sortOrder = item.sortNo,
			actor = actor,
			source = QcRiskMeasureSource.CARE_TPL.code,
			tplCode = tplCode,
			itemCode = item.itemCode,
			freq = item.freq?.trim()?.ifBlank { null } ?: if (oneShot) CareFreq.ONCE else item.freq,
			evidenceForms = evidenceForms,
			sourceRecordId = row.latestAssessRecordId,
			careItemId = careItemId,
		)
		if (!oneShot) {
			measureRepo.markDone(measureId, "已开护理计划；定时关停随计划/转归/出院", actor)
		}
		val measure = measureRepo.findById(measureId) ?: throw BizException.badRequest("措施不存在")
		taskSync.syncOpen(
			caseRow = row,
			measure = measure,
			actor = actor,
			careItemId = careItemId,
			oneshot = oneShot,
		)
		return AppendQcRiskTplMeasureResultVo(
			measureId = measureId,
			mode = "CARE_PLAN",
			message = if (oneShot) {
				"已追加至护理计划并推送任务（质控加码）"
			} else {
				"已追加至护理计划（定时任务由护理计划滚动/关停；质控加码标识）"
			},
		)
	}

	/** 自定义一次性措施（禁止当作定时任务）。 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun addMeasure(user: LoginUser, caseId: Long, request: SaveQcRiskMeasureRequest): Long {
		val row = lockCaseForUpdate(caseId)
		cases.assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可添加措施")
		}
		val content = request.content.trim()
		if (content.isEmpty()) throw BizException.badRequest("请填写措施内容")
		val ownerEmpNo = request.ownerEmpNo?.trim()?.ifBlank { null }
			?: row.ownerEmpNo?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		val ownerName = request.ownerName?.trim()?.ifBlank { null }
			?: row.ownerName?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("请选择责任人")
		assertOwnerInWard(row.wardCode, ownerEmpNo)
		val actor = AuditActor.of(user)
		val measureId = measureRepo.insert(
			caseId = caseId,
			content = content,
			ownerEmpNo = ownerEmpNo,
			ownerName = ownerName,
			dueDate = parseOptionalDate(request.dueDate),
			sortOrder = request.sortOrder ?: 0,
			actor = actor,
			source = QcRiskMeasureSource.CUSTOM.code,
			tplCode = null,
			itemCode = null,
			freq = null,
			evidenceForms = QcRiskEvidence.encodeEvidenceFormsFromReqs(request.evidenceReqs, objectMapper),
			sourceRecordId = row.latestAssessRecordId,
		)
		val measure = measureRepo.findById(measureId) ?: throw BizException.badRequest("措施不存在")
		taskSync.syncOpen(row, measure, actor)
		return measureId
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun updateMeasure(user: LoginUser, caseId: Long, measureId: Long, request: SaveQcRiskMeasureRequest) {
		val row = lockCaseForUpdate(caseId)
		cases.assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可修改措施")
		}
		val measure = requireMeasure(measureId, caseId)
		if (measure.status != WorkStatus.PENDING) {
			throw BizException.conflict("已完成的措施不可改")
		}
		val content = request.content.trim()
		if (content.isEmpty()) throw BizException.badRequest("请填写措施内容")
		val ownerEmpNo = request.ownerEmpNo?.trim()?.ifBlank { null } ?: measure.ownerEmpNo
		val ownerName = request.ownerName?.trim()?.ifBlank { null } ?: measure.ownerName
		if (ownerEmpNo != null) assertOwnerInWard(row.wardCode, ownerEmpNo)
		val actor = AuditActor.of(user)
		// 模板快照不可改；自定义未传 evidenceReqs 保留原值；已有交证进度也保留，避免重建抹掉
		val evidenceForms = when {
			QcRiskMeasureSource.fromCode(measure.source) != QcRiskMeasureSource.CUSTOM -> measure.evidenceForms
			request.evidenceReqs == null -> measure.evidenceForms
			else -> QcRiskEvidence.resolveMeasureEvidenceForms(measure.evidenceForms, request.evidenceReqs, objectMapper)
		}
		measureRepo.updateMeta(
			id = measureId,
			content = content,
			ownerEmpNo = ownerEmpNo,
			ownerName = ownerName,
			dueDate = parseOptionalDate(request.dueDate) ?: measure.dueDate,
			sortOrder = request.sortOrder ?: measure.sortOrder,
			actor = actor,
			evidenceForms = evidenceForms,
		)
		val updated = measureRepo.findById(measureId) ?: throw BizException.badRequest("措施不存在")
		taskSync.syncOpen(row, updated, actor)
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun deleteMeasure(user: LoginUser, caseId: Long, measureId: Long) {
		val row = lockCaseForUpdate(caseId)
		cases.assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可删除措施")
		}
		val measure = requireMeasure(measureId, caseId)
		if (measure.status != WorkStatus.PENDING) {
			throw BizException.conflict("仅待办措施可删除")
		}
		val actor = AuditActor.of(user)
		if (measure.source == QcRiskMeasureSource.CARE_TPL.code &&
			!measure.tplCode.isNullOrBlank() && !measure.itemCode.isNullOrBlank()
		) {
			val careItem = careRules.listClinicalPlanItems(row.cureNo, listOf(measure.tplCode.trim()))
				.firstOrNull {
					it.itemCode.equals(measure.itemCode.trim(), ignoreCase = true) && it.itemStatus == 1
				}
			if (careItem != null) {
				careClinical.cancelUnexecuted(careItem.itemId, actor)
				if (careRules.countActiveItems(careItem.planId) == 0) {
					careRules.stopPlan(careItem.planId, actor)
				}
			}
		}
		taskSync.cancel(measureId, actor)
		if (measureRepo.cancelPendingByIds(listOf(measureId), "质控措施已删除", actor) == 0) {
			throw BizException.conflict("措施状态已变更，请刷新")
		}
	}

	fun listMyOpenMeasures(user: LoginUser): List<QcRiskMeasureTodoVo> =
		measureRepo.listOpenByOwner(user.empNo).map { voMapper.toTodoVo(it) }

	fun listPendingOpenMeasures(user: LoginUser): List<QcRiskMeasureTodoVo> =
		measureRepo.listOpenInScope(
			wardCodes = user.dataScope.wards,
			deptCodes = user.dataScope.depts,
			scopeAll = user.dataScope.all || user.reserved,
		).map { voMapper.toTodoVo(it) }

	/** 仅责任人可完成；质控不可代完成（可删 OPEN 措施）。有证据则交证，齐后完结。 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun completeMyMeasure(
		user: LoginUser,
		measureId: Long,
		request: CompleteQcRiskMeasureRequest,
	): QcRiskMeasureCompleteVo {
		val initial = measureRepo.findById(measureId) ?: throw BizException.badRequest("措施不存在")
		lockCaseForUpdate(initial.caseId)
		val measure = measureRepo.findByIdForUpdate(measureId) ?: throw BizException.badRequest("措施不存在")
		val owner = measure.ownerEmpNo?.trim()?.takeIf { it.isNotEmpty() }
		if (owner != null && !owner.equals(user.empNo, ignoreCase = true)) {
			throw BizException.forbidden("只能完成指派给自己的措施")
		}
		// 无责任人（如转科清空后）：本个案可读范围内的责任护士可完成
		if (owner == null) {
			cases.assertReadable(user, cases.requireCase(measure.caseId))
		}
		return markMeasureProgress(measure, request, AuditActor.of(user))
	}

	private fun markMeasureProgress(
		measure: QcRiskMeasureJdbcRepository.Row,
		request: CompleteQcRiskMeasureRequest,
		actor: AuditActor,
	): QcRiskMeasureCompleteVo {
		val caseRow = cases.requireCase(measure.caseId)
		if (QcRiskCaseStatus.fromCode(caseRow.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("个案已不在监，不可完成措施")
		}
		if (measure.status != WorkStatus.PENDING) {
			throw BizException.conflict("措施已完成")
		}
		val forms = EvidenceForms.read(measure.evidenceForms, objectMapper)
		val afterForms = if (forms.isEmpty()) {
			if (request.evidenceData != null) {
				throw BizException.badRequest("本措施无需填写证据")
			}
			forms
		} else {
			applyEvidence(measure, forms, request, actor)
		}
		// 用内存 afterForms 写回 payload，避免再读库时仍是交证前快照
		val refreshed =
			(measureRepo.findById(measure.id) ?: measure).let { row ->
				if (afterForms.isEmpty()) row
				else row.copy(evidenceForms = EvidenceForms.write(afterForms, objectMapper))
			}
		if (!EvidenceForms.ready(afterForms) && afterForms.isNotEmpty()) {
			// 多份未齐：写回任务 payload 进度
			taskSync.syncOpen(caseRow, refreshed, actor)
			return QcRiskMeasureCompleteVo(completed = false)
		}
		// 完结前先把已填证据刷进任务 payload（complete 后 upsert 不再改 payload，否则「查看证据」空白）
		if (afterForms.isNotEmpty()) {
			taskSync.syncOpen(caseRow, refreshed, actor)
		}
		if (measureRepo.markDone(measure.id, request.doneNote?.trim()?.ifBlank { null }, actor) == 0) {
			throw BizException.conflict("措施状态已变更，请刷新")
		}
		taskSync.complete(measure.id, actor)
		try {
			realtime.riskChanged(
				wardCode = caseRow.wardCode,
				cureNo = caseRow.cureNo,
				op = "MEASURE_DONE",
				caseId = caseRow.id,
				caseNo = caseRow.caseNo,
				measureId = measure.id,
				ownerEmpNo = measure.ownerEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
		return QcRiskMeasureCompleteVo(completed = true)
	}

	private fun applyEvidence(
		measure: QcRiskMeasureJdbcRepository.Row,
		forms: List<EvidenceForms.Form>,
		request: CompleteQcRiskMeasureRequest,
		actor: AuditActor,
	): List<EvidenceForms.Form> {
		val key = request.evidenceKey?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("该措施须提交完成证据")
		val idx = forms.indexOfFirst { it.key == key }
		if (idx < 0) throw BizException.badRequest("证据不存在")
		val form = forms[idx]
		val dataNode = QcRiskEvidence.evidenceDataToNode(request.evidenceData, objectMapper)
		val normalized = AdverseEvidenceForm.validateAndNormalizeData(
			form.config,
			dataNode,
			objectMapper,
		) { url ->
			uploads.findByUrl(url.trim())?.fileName?.trim()?.takeIf { it.isNotEmpty() }
		}
		val next = forms.toMutableList()
		next[idx] = form.copy(data = normalized, status = EvidenceForms.STATUS_DONE)
		measureRepo.saveEvidenceForms(measure.id, EvidenceForms.write(next, objectMapper), actor)
		return next
	}

	private fun lockCaseForUpdate(caseId: Long): QcRiskCaseJdbcRepository.Row {
		val initial = cases.requireCase(caseId)
		val visitStatus = careRules.lockVisitStatus(initial.cureNo)
		if (visitStatus.equals(VisitStatuses.OUT, ignoreCase = true) ||
			visitStatus.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
		) {
			throw BizException.conflict("就诊已出院，不能变更高危措施")
		}
		if (!caseRepo.lockById(caseId)) throw BizException.badRequest("高危个案不存在")
		return cases.requireCase(caseId)
	}

	private fun requireMeasure(measureId: Long, caseId: Long): QcRiskMeasureJdbcRepository.Row {
		val m = measureRepo.findByIdForUpdate(measureId) ?: throw BizException.badRequest("措施不存在")
		if (m.caseId != caseId) throw BizException.badRequest("措施不属于该个案")
		return m
	}

	private fun assertOwnerInWard(wardCode: String?, ownerEmpNo: String) {
		val ward = wardCode?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("个案未关联病区，无法指派责任人")
		if (!userService.empBelongsToWard(ownerEmpNo, ward)) {
			throw BizException.badRequest("责任人须为个案所在病区的账号")
		}
	}

	private fun parseOptionalDate(raw: String?): LocalDate? {
		val v = raw?.trim()?.ifBlank { null } ?: return null
		return try {
			LocalDate.parse(v.take(10))
		} catch (_: Exception) {
			throw BizException.badRequest("完成日期格式无效")
		}
	}

	/** 空频次或 ST → 高危台账一次性；其余定时 → 护理计划。 */
	private fun isOneShotFreq(freq: String?): Boolean {
		val v = freq?.trim().orEmpty()
		if (v.isEmpty()) return true
		return CareFreq.kind(v) == CareFreq.Kind.ONCE
	}
}