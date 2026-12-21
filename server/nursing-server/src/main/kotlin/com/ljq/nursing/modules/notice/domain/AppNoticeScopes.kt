package com.ljq.nursing.modules.notice.domain

/** 院内通知受众范围。 */
object AppNoticeScopes {
	/** 全员（登录用户可见）。 */
	const val ALL = "ALL"

	/** 仅 [lmn_app_notice_recipient] 中的工号。 */
	const val LIST = "LIST"

	/** 病区：收件人 = 该病区护士，按 `ward_code` 实时匹配，不写 recipient 行。 */
	const val WARD = "WARD"

	val ALL_VALUES = setOf(ALL, LIST, WARD)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
		return if (v in ALL_VALUES) v else null
	}
}
