package com.ljq.nursing.modules.bed.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 就诊病区数据范围校验（过敏 / 检验 / 体征 / 评估 / 医嘱等共用）。
 * 床旁模块 [com.ljq.nursing.modules.bedside.application.BedsideWorkScope] 亦委托本组件。
 */
@Component
class WardDataScope(
	private val beds: BedJdbcRepository,
) {
	/** 显式病区码是否在用户数据范围内。 */
	fun assertWardInScope(user: LoginUser, wardCode: String) {
		if (user.dataScope.all) return
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.forbidden("无权限")
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		val ok = wards.any { it.equals(ward, ignoreCase = true) } ||
			beds.findEnabledWards().any { w ->
				(w.code.equals(ward, ignoreCase = true) || w.hisCode.equals(ward, ignoreCase = true)) &&
					(w.code.uppercase() in wards || (w.parentCode != null && w.parentCode.uppercase() in depts))
			}
		if (!ok) throw BizException.forbidden("病区不在数据范围内")
	}

	/** 就诊上的 wardCode（可空）是否在范围内；空病区一律拒绝。 */
	fun assertVisitWardInScope(user: LoginUser, wardCode: String?) {
		if (user.dataScope.all) return
		val ward = wardCode?.trim().orEmpty()
		if (ward.isEmpty()) throw BizException.forbidden("无权限")
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		val depts = user.dataScope.depts.map { it.uppercase() }.toSet()
		val ok = wards.any { it.equals(ward, ignoreCase = true) } ||
			beds.findEnabledWards().any { w ->
				(w.code.equals(ward, ignoreCase = true) || w.hisCode.equals(ward, ignoreCase = true)) &&
					(w.code.uppercase() in wards || (w.parentCode != null && w.parentCode.uppercase() in depts))
			}
		if (!ok) throw BizException.forbidden("就诊不在数据范围内")
	}
}
