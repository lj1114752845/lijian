package com.ljq.nursing.modules.sysconfig.domain

import com.ljq.nursing.common.exception.BizException

/** 系统配置分组 / 键（程序只认这些内置键；院方可改 value）。 */
object SysConfigGroups {
	const val HOSPITAL = "HOSPITAL"
	/** 登录 / 鉴权相关开关 */
	const val AUTH = "AUTH"
	const val TASK = "TASK"
	/**
	 * 用药执行形态：途径码 → medExecMode（ORAL/INJECT/INFUSION）。
	 * 键 [SysConfigKeys.ROUTE_MODE_MAP]，值为 JSON 对象。
	 */
	const val MED_EXEC = "MED_EXEC"
	/** 输血床旁闭环院配 */
	const val TX = "TX"
	const val VITAL = "VITAL"
	const val QC = "QC"
	/** 不良事件鱼骨：一行一个分类（键=分类码，值=常见因素，备注=颜色） */
	const val QC_CATEGORY = "QC_CATEGORY"
	/** 文书抽数 JSONata：一键一出口（皮试/不良事件/出入量…） */
	const val EXTRACT = "EXTRACT"
	/** 文书 CE 纸张等全局参数 */
	const val SHEET = "SHEET"
}

object SysConfigKeys {
	/** 与 restore/lmn_sys_config.sql 键名一致 */
	const val HOSPITAL_NAME = "HOSPITAL_NAME"
	const val HOSPITAL_LOGO = "HOSPITAL_LOGO"
	/**
	 * AUTH 组：登录是否校验图形验证码。
	 * 默认 true；缺行同 true。false 时登录页隐藏验证码且服务端跳过校验。
	 */
	const val CAPTCHA_ENABLED = "CAPTCHA_ENABLED"
	const val ST_DUE_MINUTES = "ST_DUE_MINUTES"
	/**
	 * MED_EXEC 组：途径码 → medExecMode 映射 JSON。
	 * 例 `{"PO":"ORAL","IM":"INJECT","IV":"INFUSION"}`；键大小写不敏感。
	 */
	const val ROUTE_MODE_MAP = "ROUTE_MODE_MAP"
	const val EDIT_WINDOW_HOURS = "EDIT_WINDOW_HOURS"
	const val IO_SHEET_CODE = "IO_SHEET_CODE"
	const val IO_MAP_REC_TIME = "IO_MAP_REC_TIME"

	/** 出入量行抽数 JSONata（cfg_group=EXTRACT）；床旁/输血步骤脚本存各自流程配置。 */
	const val EXTRACT_IO_LINE = "IO_LINE"

	/** 不良事件整改措施快捷项：一行一条，也可用 ； 分隔。 */
	const val ADVERSE_ACTION_PRESETS = "ADVERSE_ACTION_PRESETS"

	/** 不良事件整改责任人角色编码：一行一个，也可用 ； 分隔；顺序即下拉排序。空=不限制。 */
	const val ADVERSE_ASSIGNEE_ROLES = "ADVERSE_ASSIGNEE_ROLES"

	/** 质控检查计划执行人角色编码：同上；空=该病区全部启用账号。 */
	const val CHECK_ASSIGNEE_ROLES = "CHECK_ASSIGNEE_ROLES"

	/** 高危风险加码措施责任人角色编码：同上；空=该病区全部启用账号。 */
	const val RISK_ASSIGNEE_ROLES = "RISK_ASSIGNEE_ROLES"

	/**
	 * 文书 CE 页边距（cfg_group=SHEET）：`上,右,下,左` px，与 canvas-editor margins 一致。
	 * 例：`100,120,100,120`。
	 */
	const val PAGE_MARGINS = "PAGE_MARGINS"

	/** VITAL 分组现行键；字段映射在 lmn_vital_day_item.mapping。 */
	val VITAL_KEYS: Set<String> = setOf(
		EDIT_WINDOW_HOURS,
		IO_SHEET_CODE,
		IO_MAP_REC_TIME,
	)

	/**
	 * 任务类型配置键 = 任务类型本身（如 his_med_admin / his_skin_result）。
	 * value 为 JSON：可含 beforeComplete、sheetCode 等。
	 */
	fun taskTypeKey(taskType: String): String = taskType.trim()
}

/** 分组 / 键格式校验；增删由维护人员自行把关（专业维护）。 */
object SysConfigRowPolicy {
	private val TOKEN = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")

	fun requireGroup(group: String) {
		if (!TOKEN.matches(group)) {
			throw BizException.badRequest("分组须以字母开头，仅含字母、数字、下划线")
		}
	}

	fun requireKey(key: String) {
		if (!TOKEN.matches(key)) {
			throw BizException.badRequest("键须以字母开头，仅含字母、数字、下划线")
		}
	}
}
