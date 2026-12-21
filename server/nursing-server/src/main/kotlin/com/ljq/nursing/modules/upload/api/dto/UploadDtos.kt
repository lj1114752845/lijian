package com.ljq.nursing.modules.upload.api.dto

data class UploadResourceVo(
	val id: String,
	val category: String,
	val fileName: String,
	val contentType: String,
	val sizeBytes: Long,
	val url: String,
	val wardCode: String?,
	val createTime: String?,
)
