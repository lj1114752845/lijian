package com.ljq.nursing.modules.medteam.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class MedTeamVo(
	val id: Long,
	val code: String,
	val name: String,
	val wardCode: String,
	val wardName: String?,
	val enabled: Int,
	val remark: String?,
	val memberCount: Int,
	val createTime: String?,
	val createName: String?,
	val updateTime: String?,
	val updateName: String?,
)

data class MedTeamMemberVo(
	val id: Long,
	val userId: Long,
	val empNo: String,
	val name: String,
)

data class CreateMedTeamRequest(
	@field:NotBlank(message = "请输入编码")
	@field:Size(max = 64, message = "编码过长")
	val code: String,
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String,
	@field:NotBlank(message = "请选择病区")
	@field:Size(max = 64, message = "病区编码过长")
	val wardCode: String,
	@field:Size(max = 500, message = "备注过长")
	val remark: String? = null,
	val enabled: Int = 1,
)

data class UpdateMedTeamRequest(
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String,
	@field:Size(max = 500, message = "备注过长")
	val remark: String? = null,
)

data class UpdateMedTeamStatusRequest(
	@field:NotNull(message = "请指定状态")
	val enabled: Int,
)

data class ReplaceMedTeamMembersRequest(
	val userIds: List<Long> = emptyList(),
)
