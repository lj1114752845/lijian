package com.ljq.nursing.modules.lab.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideWorkVo
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.bedside.application.BedsideWorkVoMapper
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

/**
 * 标本采集作业列表（只读）。
 * 执行统一走 [com.ljq.nursing.modules.bedside.application.BedsideStepService]，业务差异由 [LabStepHandler] 承担。
 */
@Service
class LabWorkService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val voMapper: BedsideWorkVoMapper,
) {
	fun listByWard(user: LoginUser, wardCode: String, status: String?, myPatients: Boolean = false): List<BedsideWorkVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		scope.assertWardInScope(user, ward)
		return works.listByWard(
			scope.wardKeys(ward),
			status,
			setOf(BedsideWorkKinds.SPECIMEN),
			viewerEmpNo = user.empNo,
			myPatients = myPatients,
		).map { voMapper.toVo(it) }
	}

	fun listByCure(user: LoginUser, cureNo: String, status: String?): List<BedsideWorkVo> {
		val cure = cureNo.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		scope.assertCureInScope(user, cure)
		return works.listByCureNo(cure, status, setOf(BedsideWorkKinds.SPECIMEN)).map { voMapper.toVo(it) }
	}
}
