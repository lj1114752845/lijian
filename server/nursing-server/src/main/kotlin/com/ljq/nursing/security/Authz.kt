package com.ljq.nursing.security

import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.stereotype.Component

/**
 * 给 `@PreAuthorize("@authz.allow('…')")` 用。
 * 统一走 [com.ljq.nursing.security.web.LoginUser.hasPermission]：reserved 超管恒 true，普通账号比对权限码。
 */
@Component("authz")
class Authz {
	fun allow(code: String): Boolean {
		val user = SecurityUsers.current() ?: return false
		return user.hasPermission(code)
	}

	fun any(vararg codes: String): Boolean {
		val user = SecurityUsers.current() ?: return false
		if (user.reserved) return true
		return codes.any { it in user.permissions }
	}

	/** 任一病人临床模块码（评估/任务/床旁/记录/体温/医嘱/过敏/检验；不含发药核对） */
	fun anyClinicalModule(): Boolean {
		val user = SecurityUsers.current() ?: return false
		if (user.reserved) return true
		return PermissionCodes.CLINICAL_MODULES.any { it in user.permissions }
	}

	/**
	 * SSE 订阅：大屏 / 床位 / 临床模块 / 发药核对 / 交班 / 护理端质控台账 / 标签 / 质控入口 任一即可。
	 * 大屏仅持 dash:view 也放行，用于重要通知弹窗；避免仅有 handover:view 或 clinical:qc-* 时连不上实时通道。
	 */
	fun canSubscribeRealtime(): Boolean {
		val user = SecurityUsers.current() ?: return false
		if (user.reserved) return true
		val perms = user.permissions
		// 大屏只持 dash:view 也要能订阅，用于重要通知弹窗
		if (PermissionCodes.DASH_VIEW in perms) return true
		if (PermissionCodes.BEDS_VIEW in perms) return true
		if (PermissionCodes.QC_ACCESS in perms) return true
		if (PermissionCodes.HANDOVER_VIEW in perms) return true
		if (PermissionCodes.CLINICAL_DISPENSE in perms) return true
		if (PermissionCodes.CLINICAL_LABEL_WRIST in perms || PermissionCodes.CLINICAL_LABEL_BED_CARD in perms) {
			return true
		}
		if (PermissionCodes.CLINICAL_MODULES.any { it in perms }) return true
		return listOf(
			PermissionCodes.CLINICAL_QC_TASKS,
			PermissionCodes.CLINICAL_QC_ADVERSE,
			PermissionCodes.CLINICAL_QC_ADVERSE_WARD,
			PermissionCodes.CLINICAL_QC_CHECK,
			PermissionCodes.CLINICAL_QC_RISK,
			PermissionCodes.CLINICAL_QC_KPI,
		).any { it in perms }
	}
}
