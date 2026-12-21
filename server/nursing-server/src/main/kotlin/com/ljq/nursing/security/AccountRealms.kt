package com.ljq.nursing.security

/**
 * 账号归属端，与 [PermissionDomains] 取值一致，落在 lmn_sys_user.account_realm。
 * 非 reserved：仅允许登录对应渠道（WEB/APP/DASH→CLINICAL，QC/QC_APP→QC，PLAT→PLAT）。
 */
object AccountRealms {
	const val CLINICAL = PermissionDomains.CLINICAL
	const val QC = PermissionDomains.QC
	const val PLAT = PermissionDomains.PLAT

	val ALL: Set<String> = PermissionDomains.ALL

	fun normalizeOrNull(raw: String?): String? = PermissionDomains.normalizeOrNull(raw)

	fun requireValid(raw: String?): String =
		normalizeOrNull(raw) ?: throw IllegalArgumentException("账号归属无效")

	/**
	 * 登录渠道 → 要求的归属。
	 * UNKNOWN 非超管拒登（须带 X-Client-Channel）。
	 * DASH 与护理 PC 同属 CLINICAL，仅 Cookie 名隔离。
	 * QC_APP：质控移动端（归属 QC，响应带 JSON Token，不写 Cookie）。
	 */
	fun requiredForChannel(clientChannel: String): String? {
		return when (clientChannel.trim().uppercase()) {
			"WEB", "APP", "PC", "MOBILE", "PDA", "DASH" -> CLINICAL
			"QC", "QC_APP" -> QC
			"PLAT" -> PLAT
			else -> null
		}
	}

	fun managePermission(realm: String): String = when (realm) {
		CLINICAL -> PermissionCodes.CLINICAL_USER_MANAGE
		QC -> PermissionCodes.QC_USER_MANAGE
		PLAT -> PermissionCodes.PLAT_ACCESS
		else -> PermissionCodes.PLAT_ACCESS
	}
}
