package com.ljq.nursing.modules.sysconfig.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class SysConfigVo(
	val id: Long,
	val enabled: Int,
	val cfgGroup: String,
	val cfgKey: String,
	val cfgValue: String?,
	val name: String,
	val remark: String?,
	val sortNo: Int,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
	/** 是否允许删除（维护页统一可删）。 */
	val deletable: Boolean,
)

data class CreateSysConfigRequest(
	@field:NotBlank(message = "请选择分组")
	@field:Size(max = 64, message = "分组过长")
	val cfgGroup: String = "",
	@field:NotBlank(message = "请输入键")
	@field:Size(max = 64, message = "键过长")
	val cfgKey: String = "",
	@field:Size(max = 1024, message = "配置值过长")
	val cfgValue: String? = null,
	val enabled: Int = 1,
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String = "",
	@field:Size(max = 256, message = "备注过长")
	val remark: String? = null,
	val sortNo: Int = 0,
)

data class UpdateSysConfigRequest(
	@field:Size(max = 1024, message = "配置值过长")
	val cfgValue: String? = null,
	val enabled: Int = 1,
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String = "",
	@field:Size(max = 256, message = "备注过长")
	val remark: String? = null,
	val sortNo: Int = 0,
)
