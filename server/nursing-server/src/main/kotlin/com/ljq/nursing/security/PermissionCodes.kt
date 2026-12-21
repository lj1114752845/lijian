package com.ljq.nursing.security

/**
 * 功能权限码，与 lmn_sys_permission.code、@PreAuthorize 必须一致。
 * 业务域见 [PermissionDomains]（CLINICAL / QC / PLAT）；内置码按域分布。
 * 数据维护类只读查询统一走 /api/lookups（登录即可），不占权限码。
 * 文书/布局/计划/科室/元数据/系统配置/质量指标公式/平台账号与角色权限等写接口统一认 [PLAT_ACCESS]。
 * 护理/质控人员维护分别认 [CLINICAL_USER_MANAGE] / [QC_USER_MANAGE]。
 * 护理侧栏叶子一码；病人页模块与病区菜单同名同码。输血模块统一使用 [CLINICAL_BEDSIDE]，
 * 不再单独设置输血核对权限。
 */
object PermissionCodes {
	const val BEDS_VIEW = "beds:view"
	/** 评估（病人页；病区侧栏无独立入口） */
	const val CLINICAL_ASSESS = "clinical:assess"
	const val CLINICAL_TASKS = "clinical:tasks"
	const val CLINICAL_BEDSIDE = "clinical:bedside"
	/** 药品核对·发药/退药（病区 /dispense + 移动底栏；不进病人页） */
	const val CLINICAL_DISPENSE = "clinical:dispense"
	const val CLINICAL_RECORDS = "clinical:records"
	const val CLINICAL_VITALS = "clinical:vitals"
	const val CLINICAL_ORDERS = "clinical:orders"
	/** 过敏史（病人页） */
	const val CLINICAL_ALLERGY = "clinical:allergy"
	const val CLINICAL_REPORTS = "clinical:reports"
	const val CLINICAL_LABEL_WRIST = "clinical:label-wrist"
	const val CLINICAL_LABEL_BED_CARD = "clinical:label-bed-card"
	/** 质控任务汇总入口（自查/检查整改待办 + 不良措施待办） */
	const val CLINICAL_QC_TASKS = "clinical:qc-tasks"
	/**
	 * 护理端「质控记录」台账（domain=CLINICAL）。
	 * 与质控工作台 qc:* 分离：有护理台账权不等于能进 nurqctl。
	 */
	const val CLINICAL_QC_ADVERSE = "clinical:qc-adverse"
	/** 上报记录子权：本病区台账只读（type=2，挂在 clinical:qc-adverse 下） */
	const val CLINICAL_QC_ADVERSE_WARD = "clinical:qc-adverse-ward"
	const val CLINICAL_QC_CHECK = "clinical:qc-check"
	const val CLINICAL_QC_RISK = "clinical:qc-risk"
	const val CLINICAL_QC_KPI = "clinical:qc-kpi"
	/** 护理端人员管理（仅 account_realm=CLINICAL） */
	const val CLINICAL_USER_MANAGE = "clinical:user:manage"
	/** 护理大屏专用（nur_dash；护理 PC 无侧栏） */
	const val DASH_VIEW = "dash:view"
	/** 宣教资源管理（上传/删除图片与视频；大屏面板仅引用资源） */
	const val EDU_MANAGE = "edu:manage"
	const val HANDOVER_VIEW = "handover:view"
	const val HANDOVER_CONFIG = "handover:config"
	const val HANDOVER_EDIT_CONFIRMED = "handover:edit-confirmed"
	const val MED_TEAM_MANAGE = "med-team:manage"

	/** 发通知：仅限本人数据范围内的病区（护士长） */
	const val NOTICE_SEND = "notice:send"
	/** 发通知：可任选一个病区（质控） */
	const val NOTICE_SEND_WARD = "notice:send-ward"
	/** 发通知：全院群发（同时要求 dataScope.all=true） */
	const val NOTICE_SEND_ALL = "notice:send-all"

	/**
	 * 护理系统平台入口与通用配置维护（domain=PLAT）。
	 * 文书/布局/计划/质量指标公式/平台账号/角色/权限等写接口认本码。
	 */
	const val PLAT_ACCESS = "plat:access"

	/** 质控端入口（domain=QC） */
	const val QC_ACCESS = "qc:access"
	/** 质控首页看板编辑（拖拽/保存/另存/设默认）；挂在 qc:access 下 */
	const val QC_HOME_EDIT = "qc:home:edit"
	/** 质控端人员管理（仅 account_realm=QC） */
	const val QC_USER_MANAGE = "qc:user:manage"
	const val QC_ADVERSE_VIEW = "qc:adverse:view"
	const val QC_CHECK_VIEW = "qc:check:view"
	const val QC_RISK_VIEW = "qc:risk:view"
	const val QC_KPI_VIEW = "qc:kpi:view"
	/** 质量指标写操作（核算/确认/病区目标）；全院目标另需 reserved 或本码且无病区 */
	const val QC_KPI_MANAGE = "qc:kpi:manage"

	/** 病人临床模块（评估/任务/床旁/记录/体温/医嘱/过敏/检验）；不含发药核对、标签打印与质控台账 */
	val CLINICAL_MODULES: List<String> = listOf(
		CLINICAL_ASSESS,
		CLINICAL_TASKS,
		CLINICAL_BEDSIDE,
		CLINICAL_RECORDS,
		CLINICAL_VITALS,
		CLINICAL_ORDERS,
		CLINICAL_ALLERGY,
		CLINICAL_REPORTS,
	)

	/** 内置功能码全集；reserved 超管登录快照用（不读角色挂载） */
	val ALL: List<String> = listOf(
		BEDS_VIEW,
		CLINICAL_ASSESS,
		CLINICAL_TASKS,
		CLINICAL_BEDSIDE,
		CLINICAL_DISPENSE,
		CLINICAL_RECORDS,
		CLINICAL_VITALS,
		CLINICAL_ORDERS,
		CLINICAL_ALLERGY,
		CLINICAL_REPORTS,
		CLINICAL_LABEL_WRIST,
		CLINICAL_LABEL_BED_CARD,
		CLINICAL_QC_TASKS,
		CLINICAL_QC_ADVERSE,
		CLINICAL_QC_ADVERSE_WARD,
		CLINICAL_QC_CHECK,
		CLINICAL_QC_RISK,
		CLINICAL_QC_KPI,
		CLINICAL_USER_MANAGE,
		DASH_VIEW,
		EDU_MANAGE,
		HANDOVER_VIEW,
		HANDOVER_CONFIG,
		HANDOVER_EDIT_CONFIRMED,
		MED_TEAM_MANAGE,
		NOTICE_SEND,
		NOTICE_SEND_WARD,
		NOTICE_SEND_ALL,
		PLAT_ACCESS,
		QC_ACCESS,
		QC_HOME_EDIT,
		QC_USER_MANAGE,
		QC_ADVERSE_VIEW,
		QC_CHECK_VIEW,
		QC_RISK_VIEW,
		QC_KPI_VIEW,
		QC_KPI_MANAGE,
	)
}
