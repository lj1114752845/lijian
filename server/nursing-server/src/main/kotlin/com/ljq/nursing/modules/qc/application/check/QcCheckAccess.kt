package com.ljq.nursing.modules.qc.application.check

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/** 检查计划读取/数据范围校验与病区名解析（跨子服务共享）。 */
@Component
class QcCheckAccess(
	private val planRepo: QcCheckPlanJdbcRepository,
	private val depts: DeptJdbcRepository,
) {
	fun requirePlan(id: Long): QcCheckPlanJdbcRepository.PlanRow {
		return planRepo.findById(id) ?: throw BizException.badRequest("检查计划不存在")
	}

	fun assertReadable(user: LoginUser, row: QcCheckPlanJdbcRepository.PlanRow) {
		if (!isReadable(user, row)) {
			throw BizException.forbidden("无权查看该检查计划")
		}
	}

	fun isReadable(user: LoginUser, row: QcCheckPlanJdbcRepository.PlanRow): Boolean {
		if (user.reserved || user.dataScope.all) return true
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wards.isEmpty() && depts.isEmpty()) return false
		val wardOk = row.wardCode != null && row.wardCode.uppercase() in wards
		val deptOk = row.deptCode != null && row.deptCode.uppercase() in depts
		return wardOk || deptOk
	}

	fun assertWritableScope(user: LoginUser, ward: String?, dept: String?) {
		if (user.reserved || user.dataScope.all) return
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wards.isEmpty() && depts.isEmpty()) {
			throw BizException.forbidden("无权创建检查计划")
		}
		val wardOk = ward != null && ward.uppercase() in wards
		val deptOk = dept != null && dept.uppercase() in depts
		if (!wardOk && !deptOk) {
			throw BizException.forbidden("计划病区/科室须在数据范围内")
		}
	}

	fun resolveDeptName(code: String?, cache: MutableMap<String, String?>): String? {
		val c = code?.trim()?.ifBlank { null } ?: return null
		return cache.getOrPut(c.uppercase()) {
			depts.findByCode(c)?.name
		}
	}
}