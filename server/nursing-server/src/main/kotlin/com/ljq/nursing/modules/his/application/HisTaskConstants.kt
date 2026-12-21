package com.ljq.nursing.modules.his.application

/**
 * HIS 入站 payload 键：护理任务与危急值记录（lmn_critical_value.payload）共用。
 * source_type + source_ref_id 幂等；payload JSON 约定字段见各 apply* 注释。
 */
object HisTaskPayloadKeys {
	const val HIS_ORDER_ID = "hisOrderId"
	const val EXEC_PLAN_ID = "execPlanId"
	const val BARCODE = "barcode"
	const val ITEM_NAME = "itemName"
	const val SKIN_TEST_REQUIRED = "skinTestRequired"
	/** 给药途径码（用药执行任务必有） */
	const val ROUTE_CODE = "routeCode"
	/** 用药形态：ORAL | INJECT | INFUSION（仅 his_med_admin） */
	const val MED_EXEC_MODE = "medExecMode"
	/** 长临：LONG | TEMP（用药执行任务必有） */
	const val LONG_TEMP_FLAG = "longTempFlag"
	/** 输液过程态：PENDING_START | INFUSING | ENDED（仅 INFUSION） */
	const val INFUSION_PHASE = "infusionPhase"
	/** 皮试阶段：VERIFY | RESULT（床旁 SKIN 作业） */
	const val SKIN_PHASE = "skinPhase"
	const val INFUSION_STARTED_AT = "startedAt"
	const val INFUSION_ENDED_AT = "endedAt"
	const val INFUSION_DRIP_RATE = "dripRate"
	const val INFUSION_PUMP_RATE = "pumpRate"
	const val INFUSION_START_EMP_NO = "startEmpNo"
	const val INFUSION_START_EMP_NAME = "startEmpName"
	const val INFUSION_END_EMP_NO = "endEmpNo"
	const val INFUSION_END_EMP_NAME = "endEmpName"
	/** 成组药组号（用药执行；与医嘱 comboId 对齐） */
	const val COMBO_ID = "comboId"
	/**
	 * 成组输液成员（数组）：[{execPlanId,hisOrderId,itemName,comboSeq?}, ...]。
	 * 同 combo 合成一条 INFUSION 作业时写入；出站按成员逐条回写。
	 */
	const val COMBO_MEMBERS = "comboMembers"
	/** 加急/ST 等优先级码（plans[].priorityCode；非长临） */
	const val PRIORITY_CODE = "priorityCode"
	/** 静配/包药条码来源：PLAN | DISPENSE */
	const val BARCODE_SOURCE = "barcodeSource"
	/** 拒药/挂起原因 */
	const val REJECT_REASON = "rejectReason"
	/** 输血案卷 id */
	const val TX_CASE_ID = "txCaseId"
	const val TX_BAG_NO = "bagNo"
	const val TX_PRODUCT_NAME = "productName"
	const val TX_BLOOD_TYPE = "bloodType"
	const val TX_RH = "rh"
	const val TX_VOLUME_TEXT = "volumeText"
	const val SURGERY_ID = "surgeryId"
	const val SURGERY_NAME = "surgeryName"
	const val CRITICAL_ID = "criticalId"
	const val CRITICAL_KIND = "criticalKind"
	const val APPLY_NO = "applyNo"
	const val RESULT_VALUE = "resultValue"
	const val RESULT_UNIT = "resultUnit"
	const val CRITICAL_LEVEL = "criticalLevel"
	const val NOTIFY_REMARK = "notifyRemark"
	/**
	 * 前置扫码步骤数组：adapter 定义，护理写入任务 payload 快照。
	 * 键名与 [com.ljq.nursing.modules.care.application.CareBeforeComplete.PAYLOAD_KEY] 同源，勿改。
	 */
	const val BEFORE_COMPLETE = "beforeComplete"
	/** 扫码配置来源标记：ADAPTER = 本次由 adapter 指定（覆盖系统配置）；便于事后追查谁定的核对要求 */
	const val SCAN_SOURCE = "scanSource"
	/** 任务性质：EXECUTE（默认，需执行）/ NOTICE（纯告知，落无需执行）。adapter 入站，落 payload 留痕 */
	const val EXEC_MODE = "execMode"
}

// SURGERY_PREP_STEPS 已退役：术前任务硬编码派生删除，术前动作由规则 PRE_OP_CARE 护理包派生
