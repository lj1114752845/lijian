package com.ljq.nursing.security

/**
 * 权限业务域，与 lmn_sys_permission.domain 一致。
 * CLINICAL：护理 PC + 护理大屏；QC：护理质控；PLAT：护理系统平台（实施配置）。
 */
object PermissionDomains {
	const val CLINICAL = "CLINICAL"
	const val QC = "QC"
	const val PLAT = "PLAT"

	val ALL: Set<String> = setOf(CLINICAL, QC, PLAT)

	fun normalizeOrNull(raw: String?): String? {
		if (raw.isNullOrBlank()) return null
		val d = raw.trim().uppercase()
		return if (d in ALL) d else null
	}
}
