package com.ljq.nursing.modules.qc.application.risk

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.care.application.CareRiskTagCatalog
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.domain.QcRiskCaseStatus
import com.ljq.nursing.modules.qc.domain.QcRiskClearReason
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 高危个案生命周期（打标入册 / 出院转归 / 转科）。
 * 独立 bean：规则 dispatch 使用 REQUIRES_NEW，入册以 REQUIRED 加入；转科/出院加入 HIS 外层事务。
 */
@Service
class QcRiskLifecycleService(
	private val caseRepo: QcRiskCaseJdbcRepository,
	private val measureRepo: QcRiskMeasureJdbcRepository,
	private val taskSync: QcRiskTaskSync,
	private val riskTagCatalog: CareRiskTagCatalog,
	private val cases: QcRiskCaseService,
) {
	private val zone = ZoneId.of("Asia/Shanghai")

	/**
	 * 评估/规则打标后自动认定：
	 * - 已有 ACTIVE → 复用个案；有新评估批次时推进当前批次，旧措施与待办保持可追溯
	 * - 有 CLEARED → 再入监（同单号，reopen_count+1）；CANCELLED 不重开
	 * - 否则新建
	 * REQUIRED：与风险标同事务提交，入册失败时整条规则回滚，不留下已打标但漏入册的数据。
	 * [riskLevel] 缺省按中危入册，避免写死高危。
	 */
	@Transactional(propagation = Propagation.REQUIRED)
	fun ensureActiveFromTag(
		cureNo: String,
		riskCode: String,
		source: QcRiskSource,
		actor: AuditActor,
		riskLevel: QcRiskLevel? = null,
		sourceRecordId: String? = null,
		assessedAt: Instant? = null,
		submittedAt: Instant? = null,
	): Long? {
		val code = riskCode.trim().uppercase()
		if (!riskTagCatalog.isQcRisk(code)) return null
		val cure = cureNo.trim()
		if (cure.isEmpty()) return null
		val visitStatus = caseRepo.lockVisitStatus(cure) ?: return null
		if (visitStatus.equals(VisitStatuses.OUT, ignoreCase = true) ||
			visitStatus.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
		) {
			return null
		}
		val recordId = sourceRecordId?.trim()?.ifBlank { null }
		val batchAt = if (recordId == null) null else assessedAt
		val batchSubmittedAt = if (recordId == null) null else submittedAt
		caseRepo.findActive(cure, code)?.let { active ->
			if (recordId != null && batchAt != null && batchSubmittedAt != null) {
				advanceAssessment(active.id, recordId, batchAt, batchSubmittedAt, actor)
			}
			return active.id
		}
		val visit = caseRepo.findVisitSnapshot(cure) ?: return null
		val level = riskLevel ?: QcRiskLevel.MEDIUM
		val ownerEmpNo = visit.dutyNurseEmpNo?.trim()?.ifBlank { null }
		val ownerName = visit.dutyNurseName?.trim()?.ifBlank { null }
		val cleared = caseRepo.findLatestCleared(cure, code)
		if (cleared != null) {
			val n = try {
				caseRepo.reopenFromCleared(
					id = cleared.id,
					riskCode = code,
					riskLevel = level.code,
					source = source.code,
					visit = visit,
					ownerEmpNo = ownerEmpNo,
					ownerName = ownerName,
					actor = actor,
				)
			} catch (ex: DuplicateKeyException) {
				caseRepo.findActive(cure, code)?.let { active ->
					if (recordId != null && batchAt != null && batchSubmittedAt != null) advanceAssessment(active.id, recordId, batchAt, batchSubmittedAt, actor)
					return active.id
				}
				return null
			}
			if (n > 0) {
				if (recordId != null && batchAt != null && batchSubmittedAt != null) advanceAssessment(cleared.id, recordId, batchAt, batchSubmittedAt, actor)
				cases.notifyCase(cases.requireCase(cleared.id), "REOPEN")
				return cleared.id
			}
			caseRepo.findActive(cure, code)?.let { active ->
				if (recordId != null && batchAt != null && batchSubmittedAt != null) advanceAssessment(active.id, recordId, batchAt, batchSubmittedAt, actor)
				return active.id
			}
		}
		val id = try {
			insertActiveWithRetry(
				riskCode = code,
				riskLevel = level.code,
				source = source.code,
				cureNo = cure,
				visit = visit,
				ownerEmpNo = ownerEmpNo,
				ownerName = ownerName,
				remark = null,
				actor = actor,
			)
		} catch (ex: DuplicateKeyException) {
			val active = caseRepo.findActive(cure, code) ?: return null
			if (recordId != null && batchAt != null && batchSubmittedAt != null) advanceAssessment(active.id, recordId, batchAt, batchSubmittedAt, actor)
			return active.id
		}
		if (recordId != null && batchAt != null && batchSubmittedAt != null) advanceAssessment(id, recordId, batchAt, batchSubmittedAt, actor)
		val row = cases.requireCase(id)
		// 入册只建在监池；措施由质控追加（模板/自定义），不再自动播默认文案
		cases.notifyCase(row, "ENROLL")
		return id
	}

	private fun advanceAssessment(
		caseId: Long,
		recordId: String,
		assessedAt: Instant,
		submittedAt: Instant,
		actor: AuditActor,
	) {
		if (!caseRepo.lockById(caseId)) return
		val row = caseRepo.findById(caseId) ?: return
		if (row.status != QcRiskCaseStatus.ACTIVE.code) return
		if (row.latestAssessRecordId == recordId) return
		row.latestAssessAt?.let { currentAt ->
			val atOrder = assessedAt.compareTo(currentAt)
			if (atOrder < 0) return
			if (atOrder == 0) {
				val currentSubmittedAt = row.latestAssessSubmittedAt
				val submittedOrder = if (currentSubmittedAt == null) 1 else submittedAt.compareTo(currentSubmittedAt)
				if (submittedOrder < 0) return
				if (submittedOrder == 0 && recordId <= row.latestAssessRecordId.orEmpty()) return
			}
		}
		if (caseRepo.advanceAssessment(caseId, recordId, assessedAt, submittedAt, actor) == 0) return
		cases.notifyCase(caseRepo.findById(caseId) ?: row, "REASSESS")
	}

	/** 出院先锁就诊、全部在监个案及未完成措施，再让协调服务关闭护理任务。 */
	@Transactional(propagation = Propagation.REQUIRED)
	fun lockActiveForDischarge(cureNo: String) {
		lockActiveCasesAndMeasures(cureNo.trim())
	}

	private fun lockActiveCasesAndMeasures(cure: String): List<QcRiskCaseJdbcRepository.Row> {
		if (cure.isEmpty()) return emptyList()
		caseRepo.lockVisitStatus(cure)
		val rows = caseRepo.listActiveByCureNoForUpdate(cure)
		for (row in rows) {
			for (candidate in measureRepo.listByCaseForUpdate(row.id)) {
				if (candidate.status == WorkStatus.PENDING) measureRepo.findByIdForUpdate(candidate.id)
			}
		}
		return rows
	}

	/** HIS 出院：在监个案强制转归，与就诊及护理关闭同事务，失败可随原入站消息重放。 */
	@Transactional(propagation = Propagation.REQUIRED)
	fun clearActiveOnDischarge(cureNo: String, actor: AuditActor): Int {
		val cure = cureNo.trim()
		var n = 0
		for (current in lockActiveCasesAndMeasures(cure)) {
			for (candidate in measureRepo.listByCaseForUpdate(current.id)) {
				if (candidate.status != WorkStatus.PENDING) continue
				val measure = measureRepo.findByIdForUpdate(candidate.id) ?: continue
				if (measure.status != WorkStatus.PENDING) continue
				taskSync.cancel(measure.id, actor)
				measureRepo.cancelPendingByIds(listOf(measure.id), "出院自动转归", actor)
			}
			if (caseRepo.clear(current.id, QcRiskClearReason.DISCHARGE.code, "HIS出院自动转归", actor) > 0) {
				cases.notifyCase(cases.requireCase(current.id), "CLEARED")
				n++
			}
		}
		return n
	}

	/**
	 * HIS 转科：在监不转归；个案病区跟就诊；清空 OPEN 措施责任人与未完成任务指派，
	 * 避免旧病区责任人锁死、新病区看不到/做不了待办。
	 * 用 REQUIRED 加入就诊同步外层事务：REQUIRES_NEW 会读不到未提交的新 ward_code，
	 * 把个案写回旧病区。领域副作用失败回滚入站，可按原 messageId 重放。
	 */
	@Transactional(propagation = Propagation.REQUIRED)
	fun onPatientTransfer(cureNo: String, actor: AuditActor): Int {
		val cure = cureNo.trim()
		if (cure.isEmpty()) return 0
		val activeCases = lockActiveCasesAndMeasures(cure)
		// 无论有无高危个案：未完成任务指派必须清，否则新病区看不到旧责任人任务
		taskSync.clearAssigneesByCureNo(cure, actor)
		val visit = caseRepo.findVisitSnapshot(cure) ?: return 0
		val patientValues = taskSync.loadPatientValues(cure)
		var n = 0
		for (row in activeCases) {
			caseRepo.updatePlace(
				id = row.id,
				wardCode = visit.wardCode,
				deptCode = visit.deptCode,
				actor = actor,
			)
			measureRepo.clearOwnerOpenByCase(row.id, actor)
			val caseAfter = cases.requireCase(row.id)
			for (m in measureRepo.listByCaseForUpdate(row.id)) {
				if (m.status != WorkStatus.PENDING) continue
				// listByCase 在 clearOwner 之后读取，已是最新责任人，无需再 findById
				taskSync.syncOpen(caseAfter, m, actor, patientValues)
			}
			cases.notifyCase(caseAfter, "TRANSFER")
			n++
		}
		return n
	}

	private fun insertActiveWithRetry(
		riskCode: String,
		riskLevel: String,
		source: String,
		cureNo: String,
		visit: QcRiskCaseJdbcRepository.VisitSnapshot,
		ownerEmpNo: String?,
		ownerName: String?,
		remark: String?,
		actor: AuditActor,
	): Long {
		val dayPrefix = "RK" + LocalDate.now(zone).format(DateTimeFormatter.BASIC_ISO_DATE)
		var last: Exception? = null
		repeat(5) {
			caseRepo.findActive(cureNo, riskCode)?.let { return it.id }
			val caseNo = caseRepo.nextCaseNo(dayPrefix)
			try {
				return caseRepo.insert(
					caseNo = caseNo,
					riskCode = riskCode,
					riskName = riskTagCatalog.qcDisplayName(riskCode),
					riskLevel = riskLevel,
					source = source,
					cureNo = cureNo,
					visitId = visit.visitId,
					wardCode = visit.wardCode,
					deptCode = visit.deptCode,
					ownerEmpNo = ownerEmpNo,
					ownerName = ownerName,
					remark = remark,
					actor = actor,
				)
			} catch (ex: DuplicateKeyException) {
				last = ex
				caseRepo.findActive(cureNo, riskCode)?.id?.let { return it }
			}
		}
		throw last ?: BizException.conflict("高危入册冲突，请重试")
	}
}