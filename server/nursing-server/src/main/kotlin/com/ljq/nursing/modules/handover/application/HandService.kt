package com.ljq.nursing.modules.handover.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.bed.api.dto.BedWardVo
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.handover.api.dto.CreateHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.HandFocusVo
import com.ljq.nursing.modules.handover.api.dto.HandModelFieldVo
import com.ljq.nursing.modules.handover.api.dto.HandPatientVo
import com.ljq.nursing.modules.handover.api.dto.HandSaveAllResultVo
import com.ljq.nursing.modules.handover.api.dto.HandSaveResultVo
import com.ljq.nursing.modules.handover.api.dto.HandShiftDetailVo
import com.ljq.nursing.modules.handover.api.dto.HandShiftSummaryVo
import com.ljq.nursing.modules.handover.api.dto.SaveHandPatientItem
import com.ljq.nursing.modules.handover.api.dto.SaveHandShiftRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandPatientRequest
import com.ljq.nursing.modules.handover.api.dto.UpdateHandShiftRequest
import com.ljq.nursing.modules.handover.application.query.HandFocusQuerySupport
import com.ljq.nursing.modules.handover.application.template.HandShiftTemplateService
import com.ljq.nursing.modules.handover.application.validation.HandShiftValidator
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.modules.handover.infra.HandPatientModelJdbcRepository
import com.ljq.nursing.modules.metadata.domain.DangerLevelCodes
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class HandService(
	private val hands: HandJdbcRepository,
	private val models: HandPatientModelJdbcRepository,
	private val modelResolver: HandPatientModelResolver,
	private val templateService: HandShiftTemplateService,
	private val wardScope: WardScope,
	private val bedService: BedService,
	private val realtime: RealtimePublisher,
	private val focus: HandFocusAggregator,
	private val focusQuery: HandFocusQuerySupport,
) {
	fun listWards(user: LoginUser): List<BedWardVo> = bedService.listWards(user)

	fun listShifts(user: LoginUser, wardCode: String, dateText: String): List<HandShiftSummaryVo> {
		val ward = requireWardAccess(user, wardCode)
		val date = HandShiftValidator.parseDate(dateText)
		val codes = templateService.wardMatchCodes(ward)
		val nameMap = templateService.resolveTemplates(ward).associate { it.code to it.name }
		return codes.flatMap { code -> hands.findShifts(code, date) }
			.distinctBy { it.id }
			.sortedWith(compareBy({ nameMap[it.shiftType]?.let { n -> n } ?: it.shiftType }, { it.id }))
			.map { it.toSummaryVo(nameMap[it.shiftType]) }
	}

	fun getDetail(user: LoginUser, id: Long): HandShiftDetailVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		requireWardAccess(user, shift.wardCode)
		val fieldsByModel = modelFieldsByCode()
		val patients = hands.findPatients(id).map { row ->
			row.toVo(fieldsByModel[row.modelCode.orEmpty()] ?: HandShiftValidator.DEFAULT_MODEL_FIELDS)
		}
		val name = try {
			val ward = requireWardAccess(user, shift.wardCode)
			templateService.resolveTemplates(ward).firstOrNull { it.code == shift.shiftType }?.name
		} catch (_: Exception) {
			null
		}
		return HandShiftDetailVo(shift = shift.toSummaryVo(name), patients = patients)
	}

	@Transactional
	fun createDraft(user: LoginUser, req: CreateHandShiftRequest): HandShiftDetailVo {
		val ward = requireWardAccess(user, req.wardCode.trim())
		val date = HandShiftValidator.parseDate(req.shiftDate)
		val templates = templateService.resolveTemplates(ward)
		if (templates.isEmpty()) {
			throw BizException.badRequest("未配置交班班次，请先在「交班班次」维护全院默认或病区覆盖")
		}
		val shiftType = req.shiftType.trim().uppercase()
		val tpl = templates.firstOrNull { it.code.equals(shiftType, ignoreCase = true) }
			?: throw BizException.badRequest("班次不在本病区生效模板中：$shiftType")
		val matchCodes = templateService.wardMatchCodes(ward)
		for (code in matchCodes) {
			val existing = hands.findActiveShift(code, date, tpl.code)
			if (existing != null) {
				throw BizException.conflict("该病区本日该班次已有交班单，请直接打开编辑")
			}
		}

		val wardKey = ward.hisCode?.takeIf { it.isNotBlank() } ?: ward.code
		// 交班只纳入本病区当前在院（在床）病人，不带历史出院；无诊疗号无法业务关联，跳过
		val visits = hands.findVisitsForWard(matchCodes)
			.filter { VisitStatuses.isOnBed(it.status) }
			.filter { !it.cureNo.isNullOrBlank() }
		val critical = visits.count {
			DangerLevelCodes.isDanger(it.dangerLevel) || it.nurseLevel == "SPECIAL"
		}
		val summary =
			"${date} ${tpl.name}：在院${visits.size}人，重点关注${critical}人。"
		val now = LocalDateTime.now()
		val shiftId = UniqueConflicts.runOrConflict("该病区本日该班次已有交班单，请直接打开编辑") {
			hands.insertShift(
				wardCode = wardKey,
				wardName = ward.name,
				shiftDate = date,
				shiftType = tpl.code,
				fromEmpNo = user.empNo,
				fromName = user.name,
				summary = summary,
				inCount = visits.size,
				outCount = 0,
				criticalCount = critical,
				now = now,
				operatorEmp = user.empNo,
				operatorName = user.name,
			)
		}
		// 班次区间建单即定格，之后模板改动不影响本单
		focus.initWindow(
			shiftId = shiftId,
			shiftDate = date,
			startText = tpl.startTime,
			endText = tpl.endTime,
		)

		val modelByCode = models.findEnabledModels()
		val modelRules = models.findEnabledRules(matchCodes)
			.filter { it.modelCode in modelByCode }
		val patientRows = visits.mapIndexed { index, v ->
			val category = "IN_WARD"
			val resolved = modelResolver.resolve(
				rules = modelRules,
				models = modelByCode,
				ctx = HandPatientModelResolver.Context(
					category = category,
					visit = v,
				),
			)
			val defaults = resolved.defaults
			HandJdbcRepository.PatientInsert(
				visit = v,
				category = category,
				sortOrder = index + 1,
				modelCode = resolved.modelCode,
				// 文案完全由模型 default_json 决定，缺失/求值失败留空
				focusNote = defaults["focus_note"].orEmpty(),
				situation = defaults["situation"],
				background = defaults["background"],
				assessment = defaults["assessment"],
				recommendation = defaults["recommendation"],
				todoText = defaults["todo_text"],
			)
		}
		hands.insertPatients(shiftId, patientRows, now, user.empNo, user.name)
		realtime.handoverChanged(wardKey, "CREATE", shiftId)
		return getDetail(user, shiftId)
	}

	@Transactional
	fun updateSummary(user: LoginUser, id: Long, req: UpdateHandShiftRequest): HandSaveResultVo {
		val res = saveShift(user, id, SaveHandShiftRequest(summary = req.summary))
		return HandSaveResultVo(res.savedAt, res.updateName, res.created)
	}

	/** 保存本班：综述 + 改动过的病人行，同一事务提交。 */
	@Transactional
	fun saveShift(user: LoginUser, id: Long, req: SaveHandShiftRequest): HandSaveAllResultVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		val ward = requireWardAccess(user, shift.wardCode)
		assertContentEditable(user, shift.status)
		val summary = HandShiftValidator.validateSummary(req.summary)
		val firstSave = shift.updateTime == null
		val now = LocalDateTime.now()

		val summaryRows = hands.updateShiftSummary(id, summary, user.empNo, user.name, now)
		if (summaryRows == 0) throw BizException.conflict("交班单状态已变化，请刷新后重试")

		val existing = hands.findPatients(id).associateBy { it.id }
		val fieldsByModel = modelFieldsByCode()
		val patches = req.patients.associateBy { it.id }
		// 必填校验覆盖全部纳入交班的病人，不只改动的行
		for (row in existing.values) {
			val patch = patches[row.id]
			val included = patch?.included ?: (row.included == 1)
			if (!included) continue
			HandShiftValidator.validateRequiredFields(
				row = row,
				item = patch,
				fields = fieldsByModel[row.modelCode.orEmpty()] ?: HandShiftValidator.DEFAULT_MODEL_FIELDS,
			)
		}
		val updates = req.patients.map { item ->
			val row = existing[item.id]
				?: throw BizException.badRequest("交班病人行不存在：${item.id}")
			HandShiftValidator.validateNoteLengths(row, item)
			val included = item.included ?: (row.included == 1)
			HandJdbcRepository.PatientNotesUpdate(
				id = item.id,
				included = if (included) 1 else 0,
				focusNote = item.focusNote ?: row.focusNote,
				situation = item.situation ?: row.situation,
				background = item.background ?: row.background,
				assessment = item.assessment ?: row.assessment,
				recommendation = item.recommendation ?: row.recommendation,
				todoText = item.todoText ?: row.todoText,
			)
		}
		if (updates.isNotEmpty()) {
			val counts = hands.updatePatientNotesBatch(updates, user.empNo, user.name, now)
			if (counts.size != updates.size || counts.any { it == 0 }) {
				throw BizException.conflict("交班单状态已变化，请刷新后重试")
			}
		}
		val savedPatients = updates.size

		// 拟稿首次保存时固化关注项；建单后直接「交班确认」的由 submit 兜底补写（已有快照不覆盖）
		if (shift.status == "DRAFT" && firstSave) {
			val tpl = templateService.resolveTemplates(ward)
				.firstOrNull { it.code.equals(shift.shiftType, ignoreCase = true) }
			val window = focus.windowOfShift(shift, tpl?.startTime, tpl?.endTime)
			val agg = focus.aggregate(templateService.wardMatchCodes(ward), window)
			focus.writeSnapshot(shift, user, window, agg, now)
		}

		realtime.handoverChanged(shift.wardCode, "SAVE", id)
		return HandSaveAllResultVo(
			savedAt = now.toString(),
			updateName = user.name,
			created = firstSave,
			patientCount = savedPatients,
		)
	}

	/** 系统关注项：DRAFT 实时算；已交班/已接班只读快照。 */
	fun getFocus(user: LoginUser, id: Long): HandFocusVo = focusQuery.getFocus(user, id)

	/** 重新汇总：仅拟稿状态；写快照后返回。 */
	@Transactional
	fun refreshFocus(user: LoginUser, id: Long): HandFocusVo = focusQuery.refreshFocus(user, id)

	@Transactional
	fun updatePatient(user: LoginUser, shiftId: Long, patientId: Long, req: UpdateHandPatientRequest): HandSaveResultVo {
		val shift = hands.findShift(shiftId) ?: throw BizException.badRequest("交班单不存在")
		requireWardAccess(user, shift.wardCode)
		assertContentEditable(user, shift.status)
		val row = hands.findPatient(patientId) ?: throw BizException.badRequest("交班病人行不存在")
		if (row.shiftId != shiftId) throw BizException.badRequest("病人行不属于该交班单")
		HandShiftValidator.validateNoteLengths(
			row,
			SaveHandPatientItem(
				id = patientId,
				included = req.included,
				focusNote = req.focusNote,
				situation = req.situation,
				background = req.background,
				assessment = req.assessment,
				recommendation = req.recommendation,
				todoText = req.todoText,
			),
		)
		val firstSave = row.updateTime == null
		val now = LocalDateTime.now()
		val patientRows = hands.updatePatientNotes(
			id = patientId,
			included = req.included?.let { if (it) 1 else 0 } ?: row.included,
			focusNote = req.focusNote ?: row.focusNote,
			situation = req.situation ?: row.situation,
			background = req.background ?: row.background,
			assessment = req.assessment ?: row.assessment,
			recommendation = req.recommendation ?: row.recommendation,
			todoText = req.todoText ?: row.todoText,
			empNo = user.empNo,
			name = user.name,
			now = now,
		)
		if (patientRows == 0) throw BizException.conflict("交班单状态已变化，请刷新后重试")
		realtime.handoverChanged(shift.wardCode, "SAVE", shiftId)
		return HandSaveResultVo(
			savedAt = now.toString(),
			updateName = user.name,
			created = firstSave,
		)
	}

	@Transactional
	fun submit(user: LoginUser, id: Long): HandShiftDetailVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		val ward = requireWardAccess(user, shift.wardCode)
		if (shift.status != "DRAFT") throw BizException.badRequest("仅拟稿状态可交班确认")
		// 关注项定格下沉到交班确认：建单后未点「保存」直接确认也能拿到快照，
		// 已保存过的单据已有 focus 则不覆盖（幂等，保留拟稿时的定格结果）。
		if (!focus.hasSnapshot(shift)) {
			val tpl = templateService.resolveTemplates(ward)
				.firstOrNull { it.code.equals(shift.shiftType, ignoreCase = true) }
			val window = focus.windowOfShift(shift, tpl?.startTime, tpl?.endTime)
			val agg = focus.aggregate(templateService.wardMatchCodes(ward), window)
			focus.writeSnapshot(shift, user, window, agg, LocalDateTime.now())
		}
		val n = hands.markSubmitted(id, user.empNo, user.name, LocalDateTime.now())
		if (n == 0) throw BizException.conflict("交班单状态已变化，请刷新后重试")
		realtime.handoverChanged(shift.wardCode, "SUBMIT", id)
		return getDetail(user, id)
	}

	@Transactional
	fun accept(user: LoginUser, id: Long): HandShiftDetailVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		requireWardAccess(user, shift.wardCode)
		if (shift.status != "SUBMITTED") throw BizException.badRequest("仅已交班状态可接班确认")
		val n = hands.markAccepted(id, user.empNo, user.name, LocalDateTime.now())
		if (n == 0) throw BizException.conflict("交班单状态已变化，请刷新后重试")
		realtime.handoverChanged(shift.wardCode, "ACCEPT", id)
		return getDetail(user, id)
	}

	@Transactional
	fun cancel(user: LoginUser, id: Long) {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		requireWardAccess(user, shift.wardCode)
		if (shift.status == "ACCEPTED") throw BizException.badRequest("已接班单据不可作废")
		if (shift.status == "CANCELLED") return
		val n = hands.markCancelled(id, user.empNo, user.name, LocalDateTime.now())
		if (n == 0) throw BizException.conflict("交班单状态已变化，请刷新后重试")
		realtime.handoverChanged(shift.wardCode, "CANCEL", id)
	}

	private fun assertContentEditable(user: LoginUser, status: String) {
		when (status) {
			"DRAFT" -> return
			"SUBMITTED", "ACCEPTED" -> {
				if (!user.hasPermission(PermissionCodes.HANDOVER_EDIT_CONFIRMED)) {
					throw BizException.forbidden("交班/接班后修改需要权限 ${PermissionCodes.HANDOVER_EDIT_CONFIRMED}")
				}
			}
			else -> throw BizException.badRequest("当前状态不可修改交班内容")
		}
	}

	private fun requireWardAccess(user: LoginUser, wardCodeRaw: String): BedJdbcRepository.WardRow =
		wardScope.requireWardAccess(user, wardCodeRaw, "交班")

	/** 展示/校验字段：包含已停用模型，避免历史交班单字段丢失。 */
	private fun modelFieldsByCode(): Map<String, List<HandModelFieldVo>> =
		models.findAllModels().associate { it.code to HandShiftValidator.parseModelFields(it.fieldsJson) }

	private fun HandJdbcRepository.ShiftRow.toSummaryVo(typeName: String?) = HandShiftSummaryVo(
		id = id,
		wardCode = wardCode,
		wardName = wardName.orEmpty(),
		shiftDate = shiftDate.toString(),
		shiftType = shiftType,
		shiftTypeName = typeName ?: shiftType,
		status = status,
		fromEmpNo = fromEmpNo.orEmpty(),
		fromName = fromName.orEmpty(),
		toEmpNo = toEmpNo.orEmpty(),
		toName = toName.orEmpty(),
		submitTime = submitTime?.toString(),
		acceptTime = acceptTime?.toString(),
		summary = summary.orEmpty(),
		inCount = inCount,
		outCount = outCount,
		criticalCount = criticalCount,
		updateTime = updateTime?.toString(),
		updateName = updateName,
	)

	private fun HandJdbcRepository.PatientRow.toVo(fields: List<HandModelFieldVo>) = HandPatientVo(
		id = id,
		cureNo = cureNo.orEmpty(),
		bedNo = bedNo.orEmpty(),
		patientName = patientName.orEmpty(),
		sex = sex.orEmpty(),
		ageText = ageText.orEmpty(),
		nurseLevel = nurseLevel.orEmpty(),
		dangerLevel = DangerLevelCodes.label(dangerLevel).orEmpty(),
		diagnosis = diagnosis.orEmpty(),
		category = category,
		modelCode = modelCode.orEmpty(),
		modelFields = fields,
		sortOrder = sortOrder,
		included = included == 1,
		focusNote = focusNote.orEmpty(),
		situation = situation.orEmpty(),
		background = background.orEmpty(),
		assessment = assessment.orEmpty(),
		recommendation = recommendation.orEmpty(),
		todoText = todoText.orEmpty(),
		riskTags = riskTags.orEmpty(),
		updateTime = updateTime?.toString(),
		updateName = updateName,
	)
}
