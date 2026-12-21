package com.ljq.nursing.modules.apprelease.domain

/** 移动端发版：App 标识与平台（先仅 Android）。 */
object AppReleaseIds {
	const val MOB_NUR_QC = "mob_nur_qc"
	const val MOBILE_NURSING = "mobile_nursing"
	const val PLATFORM_ANDROID = "ANDROID"

	val APP_IDS: Set<String> = setOf(MOB_NUR_QC, MOBILE_NURSING)

	fun normalizeAppId(raw: String?): String {
		val id = raw?.trim().orEmpty()
		if (id !in APP_IDS) {
			throw IllegalArgumentException("appId 须为 ${APP_IDS.joinToString(" / ")}")
		}
		return id
	}

	fun normalizePlatform(raw: String?): String {
		val p = raw?.trim()?.uppercase().orEmpty().ifBlank { PLATFORM_ANDROID }
		if (p != PLATFORM_ANDROID) {
			throw IllegalArgumentException("platform 暂仅支持 ANDROID")
		}
		return p
	}
}
