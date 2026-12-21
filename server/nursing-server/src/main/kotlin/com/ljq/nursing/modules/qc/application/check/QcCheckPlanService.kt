package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.notice.application.AppNoticeService
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.CreateQcCheckPlanResult
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanTargetRequest
import com.ljq.nursing.modules.qc.api.dto.QcCheckPlanVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckPlanRequest
import com.ljq.nursing.modules.qc.api.dto.StartQcCheckResult
import com.ljq.nursing.modules.qc.domain.QcCheckIssueFollowupResult
import com.ljq.nursing.modules.qc.domain.QcCheckPlanStatus
import com.ljq.nursing.modules.qc.domain.QcCheckRecordStatus
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.LoginUser
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
class QcCheckPlanService(
	private val checklistRepo: QcChecklistJdbcRepository,
	private val planRepo: QcCheckPlanJdbcRepository,
	private val depts: DeptJdbcRepository,
	private val access: QcCheckAccess,
	private val voMapper: QcCheckVoMapper,
	private val realtime: RealtimePublisher,
	private val notices: AppNoticeService,
	private val objectMapper: ObjectMapper,
) {
	fun listPlans(user: LoginUser, status: String?): List<QcCheckPlanVo> {
		val st = status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			QcCheckPlanStatus.fromCode(it)?.code ?: throw BizException.badRequest("计划状态不正确")
		}
		val scopeAll = user.reserved || user.dataScope.all
		val rows = planRepo.list(
			status = st,
			wardCodes = user.dataScope.wards,
			deptCodes = user.dataScope.depts,
			scopeAll = scopeAll,
		)
		val deptCache = mutableMapOf<String, String?>()
		return voMapper.toPlanVos(rows, deptCache, includeRecord = false)
	}

	fun getPlan(user: LoginUser, id: Long): QcCheckPlanVo {
		val row = access.requirePlan(id)
		access.assertReadable(user, row)
		return voMapper.toPlanVo(row, mutableMapOf(), includeRecord = true)
	}

	@Transactional
	fun createPlan(user: LoginUser, request: CreateQcCheckPlanRequest): CreateQcCheckPlanResult {
		val checklist = checklistRepo.findById(request.checklistId)
			?: throw BizException.badRequest("检查表不存在")
		if (!checklist.enabled) throw BizException.badRequest("检查表已停用")
		if (checklistRepo.countItems(checklist.id) < 1) {
			throw BizException.badRequest("检查表无条目，无法排计划")
		}
		val title = request.title.trim()
		if (title.isEmpty()) throw BizException.badRequest("请填写计划标题")
		val plannedDate = QcCheckDates.parseDate(request.plannedDate)
		val targets = resolveCreateTargets(request.targets)
		val actor = AuditActor.of(user)
		val batchNo = planRepo.nextBatchNo(actor.at)
		val remark = request.remark?.trim()?.ifBlank { null }
		val planIds = mutableListOf<Long>()
		// 同批内只查一次 max 序号，本地递增，避免循环 nextPlanNo
		var nextPlanNo = planRepo.nextPlanNo(actor.at)
		for (t in targets) {
			val dept = resolveWardParentDeptCode(t.wardCode)
			access.assertWritableScope(user, t.wardCode, dept)
			val planNo = nextPlanNo
			nextPlanNo = incrementDailyNo(nextPlanNo)
			val id = insertPlanWithRetry(planNo, batchNo, checklist.id, title, t, dept, plannedDate, remark, actor)
			planIds += id
		}
		return CreateQcCheckPlanResult(batchNo = batchNo, planIds = planIds)
	}

	/** 发号读-改-写并发撞 plan_no 唯一键时，重取当日最大号再插一次（唯一键兜底）。 */
	private fun insertPlanWithRetry(
		planNo: String,
		batchNo: String?,
		checklistId: Long,
		title: String,
		target: CreateTarget,
		dept: String?,
		plannedDate: LocalDate,
		remark: String?,
		actor: AuditActor,
	): Long {
		val insert: (String) -> Long = { no ->
			planRepo.insert(
				planNo = no,
				batchNo = batchNo,
				checklistId = checklistId,
				title = title,
				wardCode = target.wardCode,
				deptCode = dept,
				plannedDate = plannedDate,
				assigneeEmpNo = target.assigneeEmpNo,
				assigneeName = target.assigneeName,
				status = QcCheckPlanStatus.PLANNED.code,
				remark = remark,
				actor = actor,
			)
		}
		return try {
			insert(planNo)
		} catch (ex: DuplicateKeyException) {
			insert(planRepo.nextPlanNo(actor.at))
		}
	}

	@Transactional
	fun updatePlan(user: LoginUser, id: Long, request: SaveQcCheckPlanRequest) {
		val row = access.requirePlan(id)
		access.assertReadable(user, row)
		if (QcCheckPlanStatus.fromCode(row.status) != QcCheckPlanStatus.PLANNED) {
			throw BizException.conflict("仅待执行计划可修改")
		}
		val checklist = checklistRepo.findById(request.checklistId)
			?: throw BizException.badRequest("检查表不存在")
		if (!checklist.enabled) throw BizException.badRequest("检查表已停用")
		val title = request.title.trim()
		if (title.isEmpty()) throw BizException.badRequest("请填写计划标题")
		val ward = request.wardCode?.trim()?.ifBlank { null }
		val dept = request.deptCode?.trim()?.ifBlank { null }
		access.assertWritableScope(user, ward, dept)
		planRepo.updateMeta(
			id = id,
			checklistId = checklist.id,
			title = title,
			wardCode = ward,
			deptCode = dept,
			plannedDate = QcCheckDates.parseDate(request.plannedDate),
			assigneeEmpNo = request.assigneeEmpNo?.trim()?.ifBlank { null },
			assigneeName = request.assigneeName?.trim()?.ifBlank { null },
			remark = request.remark?.trim()?.ifBlank { null },
			actor = AuditActor.of(user),
		)
	}

	@Transactional
	fun startPlan(user: LoginUser, id: Long, notifyAssignee: Boolean = false): StartQcCheckResult {
		val row = access.requirePlan(id)
		access.assertReadable(user, row)
		if (QcCheckPlanStatus.fromCode(row.status) != QcCheckPlanStatus.PLANNED) {
			throw BizException.conflict("仅待执行计划可开始检查")
		}
		doStartPlan(row, AuditActor.of(user), notifyAssignee)
		return StartQcCheckResult(
			batchNo = row.batchNo,
			startedPlanIds = listOf(row.id),
		)
	}

	/**
	 * 检查组（同一 [batchNo]）一并开始：仅处理权限内且仍为待执行的病区计划；
	 * 已开始/已结束的跳过。整改与完成检查仍各自推进。
	 */
	@Transactional
	fun startBatch(user: LoginUser, batchNo: String, notifyAssignee: Boolean = false): StartQcCheckResult {
		val key = batchNo.trim()
		if (key.isEmpty()) throw BizException.badRequest("请指定检查组批次号")
		val rows = planRepo.listByBatchNo(key)
		if (rows.isEmpty()) throw BizException.badRequest("检查组不存在")
		val readable = rows.filter { access.isReadable(user, it) }
		if (readable.isEmpty()) throw BizException.forbidden("无权操作该检查组")
		val planned = readable.filter { QcCheckPlanStatus.fromCode(it.status) == QcCheckPlanStatus.PLANNED }
		if (planned.isEmpty()) {
			throw BizException.conflict("该检查组没有待执行的病区计划")
		}
		val actor = AuditActor.of(user)
		val started = mutableListOf<Long>()
		for (row in planned) {
			doStartPlan(row, actor, notifyAssignee)
			started += row.id
		}
		val skipped = readable.map { it.id }.filter { it !in started }
		return StartQcCheckResult(
			batchNo = key,
			startedPlanIds = started,
			skippedPlanIds = skipped,
		)
	}

	private fun doStartPlan(
		row: QcCheckPlanJdbcRepository.PlanRow,
		actor: AuditActor,
		notifyAssignee: Boolean,
	) {
		val items = checklistRepo.listItems(row.checklistId)
		if (items.isEmpty()) throw BizException.badRequest("检查表无条目：${row.planNo}")
		val recordId = planRepo.insertRecord(
			planId = row.id,
			checklistId = row.checklistId,
			status = QcCheckRecordStatus.DRAFT.code,
			actor = actor,
		)
		for (item in items) {
			// 条目证据可选：无勾选项则不挂 evidence_forms，避免 encode 抛「至少勾选一项」
			val evidenceInputs = QcCheckEvidence.parseEvidenceReqs(item.evidenceReqs, objectMapper).mapNotNull { req ->
				val reqs = AdverseEvidenceForm.Reqs(
					note = req.requireNote,
					photo = req.requirePhoto,
					video = req.requireVideo,
					file = req.requireFile,
				)
				if (!reqs.any()) null
				else {
					EvidenceForms.Input(
						name = req.name.ifBlank { "现场证据" },
						reqs = reqs,
					)
				}
			}
			val evidenceForms = EvidenceForms.encode(evidenceInputs, objectMapper)
			planRepo.insertScore(recordId, item.id, evidenceForms, actor)
		}
		planRepo.updateStatus(row.id, QcCheckPlanStatus.IN_PROGRESS.code, actor)
		try {
			realtime.checkChanged(
				wardCode = row.wardCode,
				op = "START",
				planId = row.id,
				planNo = row.planNo,
				issueId = null,
				ownerEmpNo = row.assigneeEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
		if (notifyAssignee) {
			notifyPlanStarted(row, actor)
		}
	}

	/** 院内通知收件箱（护理顶栏）；不走 SSE。 */
	private fun notifyPlanStarted(row: QcCheckPlanJdbcRepository.PlanRow, actor: AuditActor) {
		try {
			notices.notifyQcCheckStart(
				planId = row.id,
				planNo = row.planNo,
				planTitle = row.title,
				wardCode = row.wardCode,
				assigneeEmpNo = row.assigneeEmpNo,
				actor = actor,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	@Transactional
	fun cancelPlan(user: LoginUser, id: Long) {
		val row = access.requirePlan(id)
		access.assertReadable(user, row)
		val st = QcCheckPlanStatus.fromCode(row.status)
		if (st != QcCheckPlanStatus.PLANNED && st != QcCheckPlanStatus.IN_PROGRESS) {
			throw BizException.conflict("当前状态不可取消")
		}
		val actor = AuditActor.of(user)
		planRepo.updateStatus(id, QcCheckPlanStatus.CANCELLED.code, actor)
	}

	/** 整改中：全部问题 DONE 且追踪为有效后，完成本次检查。 */
	@Transactional
	fun closePlan(user: LoginUser, planId: Long) {
		val plan = access.requirePlan(planId)
		access.assertReadable(user, plan)
		if (QcCheckPlanStatus.fromCode(plan.status) != QcCheckPlanStatus.IMPROVING) {
			throw BizException.conflict("仅整改中可完成检查")
		}
		val record = planRepo.findRecordByPlanId(planId)
			?: throw BizException.badRequest("检查记录不存在")
		if (planRepo.countOpenByRecord(record.id) > 0) {
			throw BizException.conflict("仍有问题未完成整改或已打回")
		}
		if (planRepo.countMissingFollowupByRecord(record.id) > 0) {
			throw BizException.conflict("仍有问题未评为有效")
		}
		assertNoIneffectiveDoneIssues(record.id)
		val actor = AuditActor.of(user)
		planRepo.updateStatus(planId, QcCheckPlanStatus.CLOSED.code, actor)
		try {
			realtime.checkChanged(
				wardCode = plan.wardCode,
				op = "CLOSED",
				planId = plan.id,
				planNo = plan.planNo,
				issueId = null,
				ownerEmpNo = null,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	/** 已完成但仍标无效：须先打回责任人修改。 */
	private fun assertNoIneffectiveDoneIssues(recordId: Long) {
		val pending = planRepo.listIssues(recordId).firstOrNull { issue ->
			if (issue.status != WorkStatus.DONE) return@firstOrNull false
			QcCheckIssueFollowupResult.fromCode(issue.followupResult) == QcCheckIssueFollowupResult.INEFFECTIVE
		} ?: return
		throw BizException.conflict("存在无效的整改，请打回责任人修改并重新评为有效后再完成检查")
	}

	private data class CreateTarget(
		val wardCode: String,
		val assigneeEmpNo: String,
		val assigneeName: String,
	)

	/** 创建入参 [targets]：病区去重、执行人必填。 */
	private fun resolveCreateTargets(raw: List<QcCheckPlanTargetRequest>): List<CreateTarget> {
		val seen = linkedSetOf<String>()
		val out = mutableListOf<CreateTarget>()
		for (item in raw) {
			val ward = item.wardCode.trim().uppercase()
			val emp = item.assigneeEmpNo.trim()
			val name = item.assigneeName.trim()
			if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
			if (emp.isEmpty() || name.isEmpty()) {
				throw BizException.badRequest("请为每个病区指定执行人")
			}
			if (!seen.add(ward)) throw BizException.badRequest("病区重复：$ward")
			out += CreateTarget(wardCode = ward, assigneeEmpNo = emp, assigneeName = name)
		}
		if (out.isEmpty()) throw BizException.badRequest("请至少添加一个病区执行人")
		return out
	}

	private fun resolveWardParentDeptCode(wardCode: String): String? {
		val ward = depts.findByCode(wardCode)
			?: throw BizException.badRequest("病区不存在：$wardCode")
		if (!ward.type.equals("WARD", ignoreCase = true)) {
			throw BizException.badRequest("须选择病区：$wardCode")
		}
		if (ward.enabled != 1) throw BizException.badRequest("病区已停用：$wardCode")
		val parentId = ward.parentId ?: return null
		return depts.findById(parentId)?.code
	}

	/** CP202610280001 → CP202610280002；解析失败则原样返回；满 9999 显式失败。 */
	private fun incrementDailyNo(planNo: String): String {
		if (planNo.length < 5) return planNo
		val prefix = planNo.dropLast(4)
		val seq = planNo.takeLast(4).toIntOrNull() ?: return planNo
		val next = seq + 1
		if (next > 9999) {
			throw BizException.badRequest("当日计划序号已满（超过 9999），请改发号机制后再试")
		}
		return prefix + next.toString().padStart(4, '0')
	}
}