package com.ljq.nursing.modules.metadata.api.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class MetadataVo(
	val id: Long,
	val enabled: Int,
	val category: String,
	val code: String,
	val name: String,
	val unit: String?,
	val sortOrder: Int,
	val reserved1: String?,
	val reserved2: String?,
	val remark: String?,
	val createTime: Instant?,
	val createName: String?,
	val updateTime: Instant?,
	val updateName: String?,
)

data class CreateMetadataRequest(
	val enabled: Int = 1,
	@field:NotBlank(message = "请选择类别")
	@field:Size(max = 64, message = "类别过长")
	val category: String = "",
	@field:NotBlank(message = "请输入代码")
	@field:Size(max = 64, message = "代码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String = "",
	@field:Size(max = 16, message = "单位过长")
	val unit: String? = null,
	val sortOrder: Int = 0,
	/** 保留1；ADVERSE_EVENT_TYPE 存抽数 JSONata（TEXT，不限 500） */
	val reserved1: String? = null,
	@field:Size(max = 500, message = "保留2过长")
	val reserved2: String? = null,
	@field:Size(max = 500, message = "备注过长")
	val remark: String? = null,
)

data class UpdateMetadataRequest(
	val enabled: Int = 1,
	@field:NotBlank(message = "请选择类别")
	@field:Size(max = 64, message = "类别过长")
	val category: String = "",
	@field:NotBlank(message = "请输入代码")
	@field:Size(max = 64, message = "代码过长")
	val code: String = "",
	@field:NotBlank(message = "请输入名称")
	@field:Size(max = 100, message = "名称过长")
	val name: String = "",
	@field:Size(max = 16, message = "单位过长")
	val unit: String? = null,
	val sortOrder: Int = 0,
	/** 保留1；ADVERSE_EVENT_TYPE 存抽数 JSONata（TEXT，不限 500） */
	val reserved1: String? = null,
	@field:Size(max = 500, message = "保留2过长")
	val reserved2: String? = null,
	@field:Size(max = 500, message = "备注过长")
	val remark: String? = null,
)

data class UpdateMetadataStatusRequest(
	val enabled: Int = 1,
)

/** 登录即可：仅启用元数据，供下拉/配置读取（含保留字段取值）。 */
data class MetadataLookupVo(
	val id: Long,
	val category: String,
	val code: String,
	val name: String,
	val unit: String? = null,
	val sortOrder: Int,
	val reserved1: String? = null,
	val reserved2: String? = null,
)
