package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/** 床旁模块共用：病区/诊疗号数据范围校验。 */
@Component
class BedsideWorkScope(
	private val beds: BedJdbcRepository,
	private val wardScope: WardDataScope,
	private val visits: CoreVisitJdbcRepository,
) {
	data class VisitSnap(
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
	)

	fun visitSnap(cureNo: String): VisitSnap? =
		visits.findSnapshotByCureNo(cureNo)?.let {
			VisitSnap(
				patientId = it.patientId,
				visitId = it.visitId.toString(),
				wardCode = it.wardCode,
			)
		}

	fun wardKeys(wardCode: String): List<String> {
		val focus = beds.findEnabledWards().firstOrNull {
			it.code.equals(wardCode, ignoreCase = true) || it.hisCode.equals(wardCode, ignoreCase = true)
		}
		return listOfNotNull(focus?.code, focus?.hisCode, wardCode).distinct()
	}

	fun assertWardInScope(user: LoginUser, wardCode: String) {
		wardScope.assertWardInScope(user, wardCode)
	}

	fun assertCureInScope(user: LoginUser, cureNo: String) {
		val snap = visitSnap(cureNo) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, snap.wardCode)
	}

	/** 病人扫码期望值（床号/诊疗号等）。 */
	fun findPatientValues(cureNo: String): Map<String, String> {
		val values = visits.findPatientScanValues(cureNo) ?: return emptyMap()
		return linkedMapOf(
			"cureNo" to values.cureNo,
			"bedNo" to values.bedNo.orEmpty(),
			"patientId" to values.patientId,
			"patientName" to values.patientName.orEmpty(),
			"medicalRecordNo" to values.medicalRecordNo.orEmpty(),
		)
	}
}
