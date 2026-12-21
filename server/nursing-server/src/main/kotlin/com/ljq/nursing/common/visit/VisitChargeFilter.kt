package com.ljq.nursing.common.visit

/**
 * 「我的管辖」服务端过滤：责任护士=本人，或病人暂无责任护士（兜底可见，避免漏执行）。
 * 适用于已关联 `lmn_visit` 的列表查询；[visitAlias] 为该表在 SQL 中的别名。
 */
object VisitChargeFilter {
	fun appendDutyNurse(
		sql: StringBuilder,
		args: MutableList<Any>,
		visitAlias: String,
		viewerEmpNo: String?,
	) {
		val viewer = viewerEmpNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		sql.append(
			" AND (UPPER($visitAlias.duty_nurse_emp_no) = UPPER(?)" +
				" OR NULLIF(TRIM($visitAlias.duty_nurse_emp_no), '') IS NULL)",
		)
		args.add(viewer)
	}
}
