package com.ljq.nursing.modules.sheet.application

import com.ljq.nursing.common.exception.BizException

/**
 * 文书下拉的场景过滤（`lmn_sheet.allowed_scopes` 已删除，不再有「可用于」配置）。
 *
 * - `RECORD`：只取 `record_visible = 1` 的文书；
 * - `ASSESS`：排除 `assess_hidden = 1` 的文书；
 * - 空：全部启用模板。
 */
object SheetKinds {
	const val ASSESS = "ASSESS"
	const val RECORD = "RECORD"

	/** 场景入参只接受 ASSESS / RECORD；空 = 不限。 */
	fun normalizeScope(raw: String?): String? {
		val v = raw?.trim()?.uppercase().orEmpty()
		if (v.isEmpty()) return null
		if (v != ASSESS && v != RECORD) throw BizException.badRequest("文书场景仅为 ASSESS / RECORD")
		return v
	}
}
