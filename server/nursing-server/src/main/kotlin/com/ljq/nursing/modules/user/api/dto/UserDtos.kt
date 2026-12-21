package com.ljq.nursing.modules.user.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

/** 账号列表行。password 不会出现在这里。 */
data class UserRowVo(
	val id: Long,
	val empNo: String,
	val name: String,
	val status: Int,
	val reserved: Boolean,
	/** CLINICAL / QC / PLAT */
	val accountRealm: String,
	val defaultDeptId: Long?,
	val defaultDeptName: String?,
	/** 数据范围对应的科室/病区 id（可多选） */
	val scopeDeptIds: List<Long> = emptyList(),
	/** 数据范围名称，便于列表展示 */
	val scopeDeptNames: List<String> = emptyList(),
	val lastLoginTime: Instant?,
	val roles: List<String>,
	/** LOCAL / HIS */
	val source: String = "LOCAL",
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreateUserRequest(
	@field:NotBlank(message = "请输入工号")
	@field:Size(max = 64, message = "工号过长")
	val empNo: String = "",
	@field:NotBlank(message = "请输入姓名")
	@field:Size(max = 100, message = "姓名过长")
	val name: String = "",
	/** CLINICAL / QC / PLAT；须与操作端维护权一致 */
	@field:NotBlank(message = "请指定账号归属")
	@field:Size(max = 16, message = "账号归属过长")
	val accountRealm: String = "",
	val defaultDeptId: Long? = null,
	val roleIds: List<Long> = emptyList(),
)

data class UpdateStatusRequest(
	val status: Int = 1,
)

data class UpdateRolesRequest(
	val roleIds: List<Long> = emptyList(),
)

/** 管理员维护账户信息：姓名、默认科室、多科室/病区数据范围 */
data class UpdateUserProfileRequest(
	@field:NotBlank(message = "请输入姓名")
	@field:Size(max = 100, message = "姓名过长")
	val name: String = "",
	/** 登录后默认展示的科室/病区；应属于 scopeDeptIds */
	val defaultDeptId: Long? = null,
	/** 可跨多个科室/病区 */
	val scopeDeptIds: List<Long> = emptyList(),
)
