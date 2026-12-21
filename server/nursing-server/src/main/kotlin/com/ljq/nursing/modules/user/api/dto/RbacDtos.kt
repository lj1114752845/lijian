package com.ljq.nursing.modules.user.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class RoleVo(
	val id: Long,
	val code: String,
	val name: String,
	/** CLINICAL / QC / PLAT */
	val domain: String,
	val enabled: Int,
	val reserved: Boolean,
	val sortOrder: Int,
	val remark: String?,
	val userCount: Int,
	val permissionIds: List<Long>,
	val permissionCodes: List<String>,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreateRoleRequest(
	@field:NotBlank(message = "请输入角色编码")
	@field:Size(max = 64, message = "角色编码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入角色名称")
	@field:Size(max = 100, message = "角色名称过长")
	val name: String = "",
	@field:NotBlank(message = "请选择业务域")
	@field:Size(max = 16, message = "业务域过长")
	val domain: String = "",
	val sortOrder: Int = 0,
	val remark: String? = null,
)

data class UpdateRoleRequest(
	@field:NotBlank(message = "请输入角色名称")
	@field:Size(max = 100, message = "角色名称过长")
	val name: String = "",
	val sortOrder: Int = 0,
	val remark: String? = null,
)

data class UpdateRoleStatusRequest(
	val enabled: Int = 1,
)

data class UpdateRolePermissionsRequest(
	val permissionIds: List<Long> = emptyList(),
)

/* ---------------- 权限点 ---------------- */

/* type：1 菜单，2 按钮/接口码。domain：CLINICAL / QC / PLAT。code 必须和 @PreAuthorize 一致。 */
data class PermissionRowVo(
	val id: Long,
	val code: String,
	val name: String,
	val domain: String,
	val type: Int,
	val parentId: Long?,
	val path: String?,
	val icon: String?,
	val sortOrder: Int,
	val enabled: Int,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreatePermissionRequest(
	@field:NotBlank(message = "请输入权限编码")
	@field:Size(max = 64, message = "权限编码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入权限名称")
	@field:Size(max = 100, message = "权限名称过长")
	val name: String = "",
	@field:NotBlank(message = "请选择业务域")
	@field:Size(max = 16, message = "业务域过长")
	val domain: String = "",
	val type: Int = 1,
	val parentId: Long? = null,
	val path: String? = null,
	val icon: String? = null,
	val sortOrder: Int = 0,
)

data class UpdatePermissionRequest(
	@field:NotBlank(message = "请输入权限名称")
	@field:Size(max = 100, message = "权限名称过长")
	val name: String = "",
	@field:NotBlank(message = "请选择业务域")
	@field:Size(max = 16, message = "业务域过长")
	val domain: String = "",
	val type: Int = 1,
	val parentId: Long? = null,
	val path: String? = null,
	val icon: String? = null,
	val sortOrder: Int = 0,
)

data class UpdatePermissionStatusRequest(
	val enabled: Int = 1,
)
