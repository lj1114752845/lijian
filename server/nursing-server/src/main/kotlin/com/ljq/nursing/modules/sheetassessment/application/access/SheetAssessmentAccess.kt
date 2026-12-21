package com.ljq.nursing.modules.sheetassessment.application.access

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sheetassessment.application.FlowSheetReference
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component

/**
 * 文书访问按 `record_visible` 判定（`assess_hidden` 只控制目录/历史展示）：
 * - 流程挂载文书 → `clinical:bedside`；
 * - 记录可见 → `clinical:records`；
 * - 记录不可见 → `clinical:assess` / `clinical:tasks`。
 */
@Component
class SheetAssessmentAccess(
	private val sheets: SheetJdbcRepository,
	private val visits: AllergyJdbcRepository,
	private val wardScope: WardDataScope,
	private val flowSheets: FlowSheetReference,
) {
	data class SheetVisibility(val recordVisible: Boolean, val assessHidden: Boolean)

	fun assertCanAccessSheet(user: LoginUser, sheetCode: String) {
		if (canAccessSheet(user, sheetCode)) return
		val visibility = sheetVisibilityOf(sheetCode)
		val message = when {
			visibility == null -> "没有文书权限"
			visibility.recordVisible -> "没有护理记录权限"
			else -> "没有评估/任务文书权限"
		}
		throw BizException.forbidden(message)
	}

	/** 护理记录页按 `scope=RECORD` 查询历史时要求记录权限。 */
	fun assertCanUseRecordsScope(user: LoginUser) {
		if (user.reserved || user.hasPermission(PermissionCodes.CLINICAL_RECORDS)) return
		throw BizException.forbidden("没有护理记录权限")
	}

	fun canAccessSheet(
		user: LoginUser,
		sheetCode: String,
		visibilityOf: (String) -> SheetVisibility? = ::sheetVisibilityOf,
		isFlowSheet: (String) -> Boolean = { flowSheets.referenced(it) },
	): Boolean {
		if (user.reserved) return true
		if (isFlowSheet(sheetCode)) return user.hasPermission(PermissionCodes.CLINICAL_BEDSIDE)
		val visibility = visibilityOf(sheetCode) ?: return false
		if (visibility.recordVisible) return user.hasPermission(PermissionCodes.CLINICAL_RECORDS)
		return user.hasPermission(PermissionCodes.CLINICAL_ASSESS) ||
			user.hasPermission(PermissionCodes.CLINICAL_TASKS)
	}

	private fun sheetVisibilityOf(sheetCode: String): SheetVisibility? {
		val key = sheetCode.trim()
		if (key.isEmpty()) return null
		val row = sheets.findLookupEnabled().find { it.code.equals(key, ignoreCase = true) }
			?: sheets.findSheetsByCodes(listOf(key)).firstOrNull()
			?: return null
		return SheetVisibility(recordVisible = row.recordVisible == 1, assessHidden = row.assessHidden == 1)
	}

	fun assertCureInScope(user: LoginUser, cureNo: String): AllergyJdbcRepository.VisitContext {
		val cure = cureNo.trim().ifBlank { throw BizException.badRequest("诊疗号不能为空") }
		val visit = visits.findVisitByCureNo(cure) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, visit.wardCode)
		return visit
	}
}
