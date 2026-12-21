package com.ljq.nursing.security.web

/**
 * 病人/业务数据范围。
 * - reserved 超管、QC/PLAT 归属：all=true（全院；质控/平台不挂病区 scope）
 * - CLINICAL：只看 wards/depts（账号关联的病区）
 */
data class DataScope(
	val all: Boolean,
	val wards: List<String>,
	val depts: List<String>,
)

/** 当前请求的登录人，存在 SecurityContext 里，相当于「这次 HTTP 请求的用户对象」。 */
data class LoginUser(
	val id: Long,
	val empNo: String,
	val name: String,
	val reserved: Boolean,
	val roles: List<String>,
	val permissions: List<String>,
	val dataScope: DataScope,
	val defaultDeptId: Long?,
	val defaultDeptName: String?,
	val phone: String? = null,
	val jobTitle: String? = null,
	val email: String? = null,
	val avatar: String? = null,
	/** 当前 access JWT 的 jti；仅鉴权过滤器填入。SSE 排除连接使用独立 X-Realtime-Connection-Id。 */
	val accessTokenId: String? = null,
) {
	fun hasPermission(code: String): Boolean {
		if (reserved) return true
		return code in permissions
	}
}
