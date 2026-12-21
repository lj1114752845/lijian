package com.ljq.nursing.modules.auth.domain

/** 登录用的用户行。passwordHash 是 BCrypt，永远不要当明文返回给前端。 */
data class AuthUser(
	val id: Long,
	val empNo: String,
	val name: String,
	val passwordHash: String,
	val status: Int,
	val reserved: Int,
	/** CLINICAL / QC / PLAT；reserved 超管登录不受此限制 */
	val accountRealm: String,
	val phone: String?,
	val jobTitle: String?,
	val email: String?,
	val avatar: String?,
	val defaultDeptId: Long?,
	val defaultDeptName: String?,
) {
	val enabled: Boolean
		get() = status == 1
}

/** 账号能看哪些科室/病区，对应表 lmn_sys_user_scope。 */
data class UserScope(
	val type: String,
	val code: String,
)
