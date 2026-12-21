package com.ljq.nursing.security

/**
 * 内置超管：任何情况下权限全开，禁止删除、停用、降权，账户资料与密码一律不可改。
 * 登录鉴权以 lmn_sys_user.reserved=1 为准；[EMP_NO] 仅用于种子建号。
 */
object ReservedAdmin {
	const val EMP_NO = "Admin"
	const val DISPLAY_NAME = "系统管理员"

	/** 内置角色编码（种子 / 禁止挂到普通账号） */
	const val ROLE_CODE = "ADMIN"

	fun isReserved(empNo: String?, reserved: Int?): Boolean = reserved == 1

	/** 内置角色判定：reserved=1 或编码为 ADMIN */
	fun isReservedRole(code: String?, reserved: Int?): Boolean {
		if (reserved == 1) return true
		return code == ROLE_CODE
	}
}
