package com.ljq.nursing.modules.his.application

/**
 * 检验/检查申请与标本入站：现行字段名（禁止别名互备）。
 * 由 [HisClinicalSyncService] 调用。
 */
object LabExamRequestFields {
	const val REQUEST_ID = "requestId"
	const val SPECIMEN_ID = "specimenId"
	const val STATUS = "status"
	const val ITEM_CODE = "itemCode"
}

object LabExamRequestStatuses {
	const val PENDING = "PENDING"
	const val CANCELLED = "CANCELLED"

	/** 取消态只有 adapter 归一后的标准值；不接受 CANCEL/VOID 之类厂家写法（adapter 负责归一）。 */
	fun isCancel(raw: String?): Boolean = raw?.trim()?.uppercase() == CANCELLED
}
