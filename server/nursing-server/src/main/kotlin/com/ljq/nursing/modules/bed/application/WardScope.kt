package com.ljq.nursing.modules.bed.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 按病区操作的统一数据权限校验：先按用户数据范围（全院 / 病区 / 科室）求可用病区，再匹配病区 code 或 hisCode。
 * 交班、医疗组等按病区落库的业务共用，避免各自拷贝一份范围过滤。
 */
@Component
class WardScope(
	private val beds: BedJdbcRepository,
) {
	/** 当前用户可操作的病区；数据范围为全院时返回全部启用病区 */
	fun allowedWards(user: LoginUser): List<BedJdbcRepository.WardRow> {
		val all = beds.findEnabledWards()
		if (user.dataScope.all) return all
		val wardCodes = user.dataScope.wards.map { it.uppercase() }.toSet()
		val deptCodes = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wardCodes.isEmpty() && deptCodes.isEmpty()) return emptyList()
		return all.filter { ward ->
			ward.code.uppercase() in wardCodes ||
				(ward.parentCode != null && ward.parentCode.uppercase() in deptCodes)
		}
	}

	/**
	 * 校验并返回病区；无权抛 403。
	 * @param business 业务名，用于提示文案（如「交班」「医疗组」）
	 */
	fun requireWardAccess(user: LoginUser, wardCodeRaw: String, business: String): BedJdbcRepository.WardRow {
		val code = wardCodeRaw.trim()
		if (code.isEmpty()) throw BizException.badRequest("请选择病区")
		return allowedWards(user).firstOrNull {
			it.code.equals(code, ignoreCase = true) || it.hisCode.equals(code, ignoreCase = true)
		} ?: throw BizException.forbidden("无权操作该病区$business")
	}
}
