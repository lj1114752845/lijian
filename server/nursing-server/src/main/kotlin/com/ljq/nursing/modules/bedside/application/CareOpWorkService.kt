package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkVo
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

/**
 * 护理治疗两类（CARE_OP / CARE_OP_SCAN）作业列表（只读）。
 * 类别由 adapter 入站定；执行统一走 [BedsideStepService]，业务差异由 [CareOpStepHandler] 承担。
 */
@Service
class CareOpWorkService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val voMapper: BedsideWorkVoMapper,
) {
	private val kinds = setOf(BedsideWorkKinds.CARE_OP, BedsideWorkKinds.CARE_OP_SCAN)

	fun listByWard(user: LoginUser, wardCode: String, status: String?, myPatients: Boolean = false): List<BedsideWorkVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return works.listByWard(
			scope.wardKeys(ward),
			status,
			kinds,
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		).map { voMapper.toVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, status: String?): List<BedsideWorkVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		return works.listByCureNo(cure, status, kinds).map { voMapper.toVo(it) }
	}
}
