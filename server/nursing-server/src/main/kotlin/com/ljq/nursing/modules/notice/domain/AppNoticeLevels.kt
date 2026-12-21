package com.ljq.nursing.modules.notice.domain

/**
 * 通知级别。
 *
 * - [NORMAL]：进通知列表，未读红点，点开即已读。
 * - [IMPORTANT]：进列表 + 客户端**强制弹窗**，必须调 `/ack` 确认；未确认则重连/重登继续弹。
 *
 * 重要性只能由发送人显式指定，不会因标题含"紧急"等字样自动升级。
 */
object AppNoticeLevels {
	const val NORMAL = "NORMAL"
	const val IMPORTANT = "IMPORTANT"

	val ALL_VALUES = setOf(NORMAL, IMPORTANT)

	fun normalize(raw: String?): String? {
		val v = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: null
		return when {
			v == null -> null
			v in ALL_VALUES -> v
			else -> null
		}
	}

	fun isImportant(raw: String?): Boolean =
		raw?.trim()?.equals(IMPORTANT, ignoreCase = true) == true
}
