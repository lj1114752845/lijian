package com.ljq.nursing.modules.bedside.infra

import java.time.Instant

data class BedsideWorkRow(
	val id: String,
	val category: String,
	val flowVersion: Int,
	val status: Int,
	val currentAction: String?,
	val groupId: String?,
	val cureNo: String,
	val patientId: String,
	val visitId: String?,
	val wardCode: String?,
	val title: String,
	val barcode: String?,
	val sourceType: String,
	val sourceRefId: String,
	val payload: String?,
	val planTime: Instant?,
	val dueTime: Instant?,
	val startedAt: Instant?,
	val endedAt: Instant?,
	val createTime: Instant?,
	val createBy: String?,
	val createName: String?,
	val updateTime: Instant?,
	val updateBy: String?,
	val updateName: String?,
)
