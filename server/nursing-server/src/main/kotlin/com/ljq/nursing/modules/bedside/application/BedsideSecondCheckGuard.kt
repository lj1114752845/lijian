package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideVerifierCandidateVo
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 床旁双人核对闸门：复核人必须是另一个在职账号，且属于本病区。
 * 与扫码项里的「复核人工牌」不同，这里做真实校验，不用客户端回传值自证。
 */
@Component
class BedsideSecondCheckGuard(
	private val users: UserJdbcRepository,
) {
	fun assertDualVerifier(operator: LoginUser, wardCode: String?, otherEmpNo: String?) {
		val second = otherEmpNo?.trim().orEmpty()
		if (second.isEmpty()) throw BizException.badRequest("双人核对须填写复核人")
		if (second.equals(operator.empNo.trim(), ignoreCase = true)) {
			throw BizException.badRequest("复核人须与操作人不同账号")
		}
		val user = users.findByEmpNo(second) ?: throw BizException.badRequest("复核人工牌无法识别")
		if (user.status != 1) throw BizException.badRequest("复核人账号已停用")
		val ward = wardCode?.trim().orEmpty()
		if (ward.isNotEmpty() && !users.empIntersectsWardCode(second, ward)) {
			throw BizException.badRequest("复核人须为本病区护士")
		}
	}

	/** 复核人姓名（留痕用）；查不到返回 null。 */
	fun nameOf(empNo: String?): String? =
		empNo?.trim()?.takeIf { it.isNotEmpty() }?.let { users.findByEmpNo(it)?.name }

	/** 可选复核人：本病区在职账号，排除本人。 */
	fun candidates(operator: LoginUser, wardCode: String): List<BedsideVerifierCandidateVo> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
		val me = operator.empNo.trim()
		return users.findEnabledByWardCode(ward)
			.asSequence()
			.filter { !it.empNo.equals(me, ignoreCase = true) }
			.map { BedsideVerifierCandidateVo(empNo = it.empNo, name = it.name) }
			.sortedBy { it.name }
			.toList()
	}
}
