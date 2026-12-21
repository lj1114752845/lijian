package com.ljq.nursing.modules.care.api.dto

import tools.jackson.databind.annotation.JsonDeserialize

data class CareTplRowVo(
	val code: String,
	val name: String,
	val memo: String?,
	val wardScope: String,
	val enabled: Int,
	val sortNo: Int,
)

data class CareTplPayload(
	val code: String? = null,
	val name: String = "",
	val memo: String? = null,
	val wardScope: String = "*",
	val enabled: Int = 1,
	val sortNo: Int = 0,
)

data class CareTplItemRowVo(
	val id: String,
	val tplCode: String,
	val itemCode: String,
	val itemName: String,
	val freq: String?,
	val execType: String,
	val execRef: String?,
	val execAction: String?,
	val autoExec: Int,
	/** 仅间隔措施：null/-1=不限；N≥1=本就诊累计生成 N 次；ST 忽略 */
	val execLimit: Int? = null,
	/** 证据要求；空数组/null=不挂证 */
	val evidenceReqs: List<CareEvidenceReqItemVo> = emptyList(),
	/** 完成前置扫码；空=开任务快照为空（不强制扫码） */
	val beforeComplete: List<CareScanStepVo> = emptyList(),
	val enabled: Int,
	val sortNo: Int,
)

data class CareEvidenceReqItemVo(
	val name: String = "完成证据",
	val requireNote: Boolean = false,
	val requirePhoto: Boolean = false,
	val requireVideo: Boolean = false,
	val requireFile: Boolean = false,
)

data class CareScanStepVo(
	val op: String = "scan",
	val label: String = "",
	val expect: String = "",
	val scope: String = "patient",
)

data class CareTplItemPayload(
	val itemCode: String = "",
	val itemName: String = "",
	val freq: String? = null,
	val execType: String = "patrol",
	val execRef: String? = null,
	val execAction: String? = null,
	val autoExec: Int = 0,
	@param:JsonDeserialize(using = StrictIntegerDeserializer::class)
	val execLimit: Int? = null,
	val evidenceReqs: List<CareEvidenceReqItemVo> = emptyList(),
	val beforeComplete: List<CareScanStepVo> = emptyList(),
	val enabled: Int = 1,
	val sortNo: Int = 0,
)
