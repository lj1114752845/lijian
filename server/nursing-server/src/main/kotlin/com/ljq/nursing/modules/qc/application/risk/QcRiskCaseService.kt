package com.ljq.nursing.modules.qc.application.risk

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.ClearQcRiskCaseRequest
import com.ljq.nursing.modules.qc.api.dto.QcRiskCaseVo
import com.ljq.nursing.modules.qc.application.QcRiskCareTplCodes
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.domain.QcRiskCaseStatus
import com.ljq.nursing.modules.qc.domain.QcRiskClearReason
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Service
class QcRiskCaseService(
	private val caseRepo: QcRiskCaseJdbcRepository,
	private val measureRepo: QcRiskMeasureJdbcRepository,
	private val taskSync: QcRiskTaskSync,
	private val realtime: RealtimePublisher,
	private val careRules: CareRuleJdbcRepository,
	private val voMapper: QcRiskVoMapper,
) {
	fun list(user: LoginUser, status: String?, riskCode: String?): List<QcRiskCaseVo> {
		val rows = caseRepo.list(
			status = status,
			riskCode = riskCode,
			wardCodes = user.dataScope.wards,
			deptCodes = user.dataScope.depts,
			scopeAll = user.dataScope.all || user.reserved,
		)
		return rows.map { toCaseVo(it, includeMeasures = false) }
	}

	fun get(user: LoginUser, id: Long): QcRiskCaseVo {
		val row = requireCase(id)
		assertReadable(user, row)
		return toCaseVo(row, includeMeasures = true, includeClinical = true)
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun clear(user: LoginUser, id: Long, request: ClearQcRiskCaseRequest) {
		val row = requireCase(id)
		assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可转归")
		}
		val reasonCode = request.clearReason.trim().uppercase()
		if (reasonCode !in QcRiskClearReason.manualCodes()) {
			throw BizException.badRequest("转归原因无效（出院由系统自动转归；转科不结束在监）")
		}
		val reason = QcRiskClearReason.fromCode(reasonCode)?.code
			?: throw BizException.badRequest("转归原因无效")
		lockVisitBeforeCase(row)
		if (!caseRepo.lockById(id)) throw BizException.conflict("个案状态已变更，请刷新")
		val open = measureRepo.countOpenByCase(id)
		if (open > 0) {
			throw BizException.conflict("尚有 $open 条防护措施未完成，请先完成或删除")
		}
		val actor = AuditActor.of(user)
		if (caseRepo.clear(id, reason, request.clearNote?.trim()?.ifBlank { null }, actor) == 0) {
			throw BizException.conflict("个案状态已变更，请刷新")
		}
		notifyCase(requireCase(id), "CLEARED")
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	fun cancel(user: LoginUser, id: Long) {
		val row = requireCase(id)
		assertReadable(user, row)
		if (QcRiskCaseStatus.fromCode(row.status) != QcRiskCaseStatus.ACTIVE) {
			throw BizException.conflict("仅在监个案可取消")
		}
		lockVisitBeforeCase(row)
		if (!caseRepo.lockById(id)) throw BizException.conflict("个案状态已变更，请刷新")
		val actor = AuditActor.of(user)
		for (candidate in measureRepo.listByCaseForUpdate(id)) {
			if (candidate.status != WorkStatus.PENDING) continue
			val measure = measureRepo.findByIdForUpdate(candidate.id) ?: continue
			if (measure.status != WorkStatus.PENDING) continue
			taskSync.cancel(measure.id, actor)
			measureRepo.cancelPendingByIds(listOf(measure.id), "个案已取消", actor)
		}
		if (caseRepo.cancel(id, actor) == 0) {
			throw BizException.conflict("个案状态已变更，请刷新")
		}
		notifyCase(requireCase(id), "CANCELLED")
	}

	fun requireCase(id: Long): QcRiskCaseJdbcRepository.Row =
		caseRepo.findById(id) ?: throw BizException.badRequest("高危个案不存在")

	private fun lockVisitBeforeCase(row: QcRiskCaseJdbcRepository.Row) {
		val status = caseRepo.lockVisitStatus(row.cureNo)
		if (status.equals(VisitStatuses.OUT, ignoreCase = true) ||
			status.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
		) {
			throw BizException.conflict("就诊已出院，不能变更高危个案")
		}
	}

	fun assertReadable(user: LoginUser, row: QcRiskCaseJdbcRepository.Row) {
		assertReadableWard(user, row.wardCode, row.deptCode)
	}

	private fun assertReadableWard(user: LoginUser, wardCode: String?, deptCode: String?) {
		if (user.reserved || user.dataScope.all) return
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wards.isEmpty() && depts.isEmpty()) throw BizException.forbidden("无权查看该高危个案")
		val wardOk = wardCode != null && wardCode.uppercase() in wards
		val deptOk = deptCode != null && deptCode.uppercase() in depts
		if (!wardOk && !deptOk) throw BizException.forbidden("无权查看该高危个案")
	}

	fun notifyCase(row: QcRiskCaseJdbcRepository.Row, op: String) {
		try {
			realtime.riskChanged(
				wardCode = row.wardCode,
				cureNo = row.cureNo,
				op = op,
				caseId = row.id,
				caseNo = row.caseNo,
				measureId = null,
				ownerEmpNo = row.ownerEmpNo,
			)
		} catch (_: Exception) {
			// ignore
		}
	}

	fun toCaseVo(
		row: QcRiskCaseJdbcRepository.Row,
		includeMeasures: Boolean,
		includeClinical: Boolean = false,
	): QcRiskCaseVo {
		val measures = if (includeMeasures) {
			measureRepo.listByCase(row.id).map { voMapper.toMeasureVo(it) }
		} else {
			emptyList()
		}
		val openCount = if (includeMeasures) {
			measures.count { it.status == WorkStatus.PENDING }
		} else {
			measureRepo.countOpenByCase(row.id)
		}
		val clinical = if (includeClinical) {
			val caseActive = QcRiskCaseStatus.fromCode(row.status) == QcRiskCaseStatus.ACTIVE
			val fromPlan = careRules.listClinicalPlanItems(row.cureNo, QcRiskCareTplCodes.tplCodesFor(row.riskCode))
				.map { voMapper.toClinicalVo(it, caseActive) }
			listOfNotNull(voMapper.riskTagClinicalVo(row)) + fromPlan
		} else {
			emptyList()
		}
		val st = QcRiskCaseStatus.fromCode(row.status)
		val lv = QcRiskLevel.fromCode(row.riskLevel)
		val src = QcRiskSource.fromCode(row.source)
		val clr = QcRiskClearReason.fromCode(row.clearReason)
		return QcRiskCaseVo(
			id = row.id,
			caseNo = row.caseNo,
			riskCode = row.riskCode,
			riskName = row.riskName,
			riskLevel = row.riskLevel,
			riskLevelLabel = lv?.label ?: row.riskLevel,
			status = row.status,
			statusLabel = st?.label ?: row.status,
			source = row.source,
			sourceLabel = src?.label ?: row.source,
			cureNo = row.cureNo,
			wardCode = row.wardCode,
			deptCode = row.deptCode,
			patientName = row.patientName,
			bedNo = row.bedNo,
			ownerEmpNo = row.ownerEmpNo,
			ownerName = row.ownerName,
			enrolledAt = voMapper.fmt(row.enrolledAt),
			clearedAt = voMapper.fmt(row.clearedAt),
			clearReason = row.clearReason,
			clearReasonLabel = clr?.label,
			clearNote = row.clearNote,
			remark = row.remark,
			reopenCount = row.reopenCount,
			lastReopenedAt = voMapper.fmt(row.lastReopenedAt),
			openMeasureCount = openCount,
			measures = measures,
			clinicalMeasures = clinical,
		)
	}
}