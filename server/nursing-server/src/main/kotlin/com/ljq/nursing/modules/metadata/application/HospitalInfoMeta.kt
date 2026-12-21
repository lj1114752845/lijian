package com.ljq.nursing.modules.metadata.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService

/**
 * 医院信息（系统配置 [SysConfigGroups.HOSPITAL]）。
 * - [SysConfigKeys.HOSPITAL_NAME]：显示名称
 * - [SysConfigKeys.HOSPITAL_LOGO]：Logo 仅 URL（http(s) 或 `/` 开头）
 */
object HospitalInfoMeta {
	data class Branding(
		val hospitalName: String = "",
		val hospitalLogo: String = "",
	)

	fun branding(config: SysConfigService): Branding =
		Branding(
			hospitalName = config.getString(SysConfigGroups.HOSPITAL, SysConfigKeys.HOSPITAL_NAME).trim(),
			hospitalLogo = normalizeLogoUrl(config.getString(SysConfigGroups.HOSPITAL, SysConfigKeys.HOSPITAL_LOGO)),
		)

	fun hospitalName(config: SysConfigService): String = branding(config).hospitalName

	fun hospitalLogo(config: SysConfigService): String = branding(config).hospitalLogo

	internal fun normalizeLogoUrl(raw: String?): String {
		val s = raw?.trim().orEmpty()
		if (s.isEmpty()) return ""
		if (s.startsWith("https://", ignoreCase = true)) return s
		if (s.startsWith("http://", ignoreCase = true)) return s
		if (s.startsWith("/")) return s
		return ""
	}
}
