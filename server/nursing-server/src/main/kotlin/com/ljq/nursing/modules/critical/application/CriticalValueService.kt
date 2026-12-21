package com.ljq.nursing.modules.critical.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.critical.api.dto.CriticalValueSignVo
import com.ljq.nursing.modules.critical.api.dto.CriticalValueVo
import com.ljq.nursing.modules.critical.infra.CriticalValueJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant

/**
 * 危急值：HIS 入站后唯一数据源在 lmn_critical_value。
 * 强制弹窗查询 / 签收 / 病人记录均走本服务；不再读写 lmn_nurse_task。
 */
@Service
class CriticalValueService(
	private val criticals: CriticalValueJdbcRepository,
	private val wards: WardScope,
	private val wardDataScope: WardDataScope,
	private val visits: CoreVisitJdbcRepository,
	private val realtime: RealtimePublisher,
) {
	/**
	 * 强制弹窗：当前护士在本病区应签收的开放危急值。
	 * 归属：责护=本人；病人无责护 → 兜底病区全员（谁先签收算谁的，留痕记签收人）。
	 */
	fun alerts(user: LoginUser, wardCode: String): List<CriticalValueVo> {
		val wardKey = wardCode.trim()
		if (wardKey.isEmpty()) throw BizException.badRequest("病区不能为空")
		val focus = wards.allowedWards(user).find {
			it.code.equals(wardKey, ignoreCase = true) || it.hisCode.equals(wardKey, ignoreCase = true)
		} ?: return emptyList()
		val keys = listOfNotNull(focus.code, focus.hisCode?.takeIf { it.isNotBlank() }).distinct()
		val me = user.empNo.trim()
		val now = Instant.now()
		return criticals.findOpenAlertsByWardKeys(keys)
			.filter { it.status == WorkStatus.PENDING }
			.filter { row ->
				val duty = row.dutyNurseEmpNo?.trim()?.takeIf { it.isNotEmpty() }
				duty == null || duty.equals(me, ignoreCase = true)
			}
			.map { toVo(it, now) }
	}

	/**
	 * 签收：校验病区数据范围与归属，仅开放态可签；并发已被他端签收/ HIS 作废时 409。
	 * 成功后发 TASK_CHANGED(op=COMPLETE, taskId=危急值行 id)，多端弹窗按 id 出队。
	 */
	fun sign(user: LoginUser, id: String): CriticalValueSignVo {
		val key = id.trim()
		if (key.isEmpty()) throw BizException.badRequest("危急值 id 不能为空")
		val row = criticals.findById(key) ?: throw BizException.badRequest("危急值不存在")
		// 入站快照的 wardCode 可能已因转科过期；以就诊当前病区判定数据范围。
		wardDataScope.assertVisitWardInScope(user, visits.findWardCodeByCureNo(row.cureNo))
		val me = user.empNo.trim()
		val duty = row.dutyNurseEmpNo?.trim()?.takeIf { it.isNotEmpty() }
		if (duty != null && !duty.equals(me, ignoreCase = true)) {
			throw BizException.forbidden("该危急值由责任护士签收")
		}
		if (row.status != WorkStatus.PENDING) {
			throw BizException.conflict("该危急值已签收或已作废")
		}
		val n = criticals.signOff(row.id, AuditActor.of(user))
		if (n == 0) throw BizException.conflict("该危急值状态已变化")
		realtime.taskChanged(row.cureNo, op = "COMPLETE", taskId = row.id, status = WorkStatus.DONE)
		return CriticalValueSignVo(id = row.id, status = WorkStatus.DONE)
	}

	/** 病人危急值记录（只读，报告时间倒序）。 */
	fun records(cureNo: String, limit: Int = CRITICAL_HISTORY_LIMIT): List<CriticalValueVo> {
		val key = cureNo.trim()
		if (key.isEmpty()) return emptyList()
		val now = Instant.now()
		return criticals.findByCureNo(key, limit).map { toVo(it, now) }
	}

	private fun toVo(row: CriticalValueJdbcRepository.CriticalValueRow, now: Instant): CriticalValueVo {
		val signed = row.status == WorkStatus.DONE
		return CriticalValueVo(
			id = row.id,
			criticalId = row.criticalId,
			kind = row.kind,
			status = row.status,
			cureNo = row.cureNo,
			patientId = row.patientId,
			visitId = row.visitId,
			wardCode = row.wardCode,
			bedNo = row.bedNo,
			patientName = row.patientName,
			dutyNurseEmpNo = row.dutyNurseEmpNo,
			itemCode = row.itemCode,
			itemName = row.itemName,
			resultValue = row.resultValue,
			resultUnit = row.resultUnit,
			criticalLevel = row.criticalLevel,
			applyNo = row.applyNo,
			notifyRemark = row.notifyRemark,
			reportTime = row.reportTime,
			dueTime = row.dueTime,
			signOffAt = row.signOffAt,
			signOffBy = row.signOffBy,
			signOffName = row.signOffName,
			responseMinutes = if (signed && row.reportTime != null && row.signOffAt != null) {
				Duration.between(row.reportTime, row.signOffAt).toMinutes().coerceAtLeast(0)
			} else {
				null
			},
			overdue = row.status == WorkStatus.PENDING && row.dueTime?.let { it < now } == true,
		)
	}

	companion object {
		/** 单个病人危急值历史上限：记录页只用于回看，不做全量。 */
		const val CRITICAL_HISTORY_LIMIT = 50
	}
}
