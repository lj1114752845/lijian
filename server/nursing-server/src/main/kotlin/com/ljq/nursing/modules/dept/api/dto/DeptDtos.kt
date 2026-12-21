package com.ljq.nursing.modules.dept.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

/** type：DEPT 科室，WARD 病区。hisCode 可空，对接 HIS 时填医院编码。 */
data class DeptVo(
	val id: Long,
	val code: String,
	val hisCode: String?,
	val name: String,
	val type: String,
	val parentId: Long?,
	val enabled: Int,
	val sortOrder: Int,
	val remark: String?,
	val userCount: Int,
	/** LOCAL / HIS */
	val source: String = "LOCAL",
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreateDeptRequest(
	@field:NotBlank(message = "请输入科室编码")
	@field:Size(max = 64, message = "科室编码过长")
	val code: String = "",
	@field:Size(max = 64, message = "HIS 编码过长")
	val hisCode: String? = null,
	@field:NotBlank(message = "请输入科室名称")
	@field:Size(max = 100, message = "科室名称过长")
	val name: String = "",
	val type: String = "DEPT",
	val parentId: Long? = null,
	val sortOrder: Int = 0,
	val remark: String? = null,
)

data class UpdateDeptRequest(
	@field:Size(max = 64, message = "HIS 编码过长")
	val hisCode: String? = null,
	@field:NotBlank(message = "请输入科室名称")
	@field:Size(max = 100, message = "科室名称过长")
	val name: String = "",
	val parentId: Long? = null,
	val sortOrder: Int = 0,
	val remark: String? = null,
)

data class UpdateDeptStatusRequest(
	val enabled: Int = 1,
)

/** 业务下拉用：不含停用项、人数、备注。 */
data class DeptLookupVo(
	val id: Long,
	val code: String,
	val name: String,
	val type: String,
	val parentId: Long?,
)
