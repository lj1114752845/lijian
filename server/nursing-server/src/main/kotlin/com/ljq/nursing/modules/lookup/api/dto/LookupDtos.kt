package com.ljq.nursing.modules.lookup.api.dto

/** 账号下拉：仅启用账号，不含密码与维护字段。 */
data class UserLookupVo(
	val id: Long,
	val empNo: String,
	val name: String,
	val defaultDeptId: Long?,
	/** 启用中的角色名称（展示用，可多角色） */
	val roles: List<String> = emptyList(),
	/** 启用中的角色编码（与 roles 一一对应，筛选用） */
	val roleCodes: List<String> = emptyList(),
)

/** 角色下拉：仅启用角色；permissionCodes 供勾选时只读展示。 */
data class RoleLookupVo(
	val id: Long,
	val code: String,
	val name: String,
	val domain: String,
	val permissionCodes: List<String> = emptyList(),
)

/** 权限点下拉/树：仅启用项，给勾选与展示用。 */
data class PermissionLookupVo(
	val id: Long,
	val code: String,
	val name: String,
	val domain: String,
	val type: Int,
	val parentId: Long?,
	val path: String?,
	val icon: String?,
	val sortOrder: Int,
)
