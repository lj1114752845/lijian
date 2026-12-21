package com.ljq.nursing.seed

/**
 * 系统配置种子行（与 `restore/lmn_sys_config.sql` 契约一致；TASK.{taskType} 由 [com.ljq.nursing.modules.nursetask.application.TaskScanDefaults] 另灌）。
 * 缺行 upsert 用，不替代整库 restore。
 */
internal data class SysConfigSeedRow(
	val group: String,
	val key: String,
	val value: String?,
	val name: String,
	val remark: String,
	val sortNo: Int,
)

internal object SysConfigBaselineRows {
	/** 非任务类型固定键（AUTH / MED_EXEC / HOSPITAL / SHEET / VITAL / TASK 全局键；EXTRACT/QC 由其它种子灌） */
	val fixed: List<SysConfigSeedRow> = listOf(
		SysConfigSeedRow("AUTH", "CAPTCHA_ENABLED", "true", "登录验证码", "true=登录须图形验证码；false=关闭；缺行同 true", 10),
		SysConfigSeedRow(
			"MED_EXEC",
			"ROUTE_MODE_MAP",
			"""{"PO":"ORAL","ORAL":"ORAL","IM":"INJECT","SC":"INJECT","ID":"INJECT","IVP":"INJECT","IVPUSH":"INJECT","IV":"INFUSION","IVD":"INFUSION","IVGTT":"INFUSION","PUMP":"INFUSION"}""",
			"途径码→用药形态",
			"JSON：途径码→ORAL|INJECT|INFUSION；用药执行入站缺码或未映射直接报错",
			10,
		),
		SysConfigSeedRow("TASK", "ST_DUE_MINUTES", "60", "单次(ST)超时分钟", "due=计划时间+该分钟；0=生成后即可能超时", 10),
		SysConfigSeedRow("VITAL", "EDIT_WINDOW_HOURS", "12", "体温单可编辑时限(小时)", "滑动窗；范围 1–168", 10),
		SysConfigSeedRow("VITAL", "IO_SHEET_CODE", "IO_RECORD", "出入量文书码", "体温单从哪张文书抽合计", 20),
		SysConfigSeedRow("VITAL", "IO_MAP_REC_TIME", "REC_TIME", "出入量时间项码", "按 field_code 关联明细；默认 REC_TIME；项内日期时间否则归档时间", 21),
		SysConfigSeedRow("HOSPITAL", "HOSPITAL_NAME", "立健示范医院", "医院名称", "登录页/页眉展示名", 10),
		SysConfigSeedRow("HOSPITAL", "HOSPITAL_LOGO", null, "医院 Logo URL", "仅 http(s) 或以 / 开头的路径", 20),
		SysConfigSeedRow("SHEET", "PAGE_MARGINS", "100,120,100,120", "文书页边距", "CE 纸张 margins：[上,右,下,左] px；逗号分隔；与 canvas-editor 默认一致", 10),
	)

	/**
	 * 已废弃固定键：sync / 还原后从库删除（不取消护理任务）。
	 * - TX.REQUIRE_DUAL_ACCOUNT：双核改床旁阶段 beforeComplete（staff.empNo）
	 * - TX.VITAL_REMIND_BEFORE_START：输注前体征提醒未做产品，去掉闸门
	 * - TASK.PC_ALLOW_COMPLETE：WEB 门禁写死在 PcTaskCompleteGuard，改值不生效
	 * - TASK.patrol / TASK.sheet：扫码改措施 beforeComplete 快照，不再走类型级配置
	 * - MED_EXEC.PHARM_BARCODE_MODE / REQUIRE_PHARM_REVIEW：无读路径
	 * - MED_EXEC.REQUIRE_DISPENSE_BEFORE_EXEC：改由「有 OPEN SEND 才拦、无行放行」
	 * - TX.PATROL_MINUTES / REQUIRE_BAG_RETURN / REQUIRE_PICKUP：无读路径（巡视走 HIS_TX_START→TX_CARE）
	 */
	val obsoleteFixed: List<Pair<String, String>> = listOf(
		"TX" to "REQUIRE_DUAL_ACCOUNT",
		"TX" to "PATROL_MINUTES",
		"TX" to "REQUIRE_BAG_RETURN",
		"TX" to "REQUIRE_PICKUP",
		"TX" to "VITAL_REMIND_BEFORE_START",
		"MED_EXEC" to "PHARM_BARCODE_MODE",
		"MED_EXEC" to "REQUIRE_PHARM_REVIEW",
		"MED_EXEC" to "REQUIRE_DISPENSE_BEFORE_EXEC",
		"TASK" to "PC_ALLOW_COMPLETE",
		"TASK" to "patrol",
		"TASK" to "sheet",
	)
}
