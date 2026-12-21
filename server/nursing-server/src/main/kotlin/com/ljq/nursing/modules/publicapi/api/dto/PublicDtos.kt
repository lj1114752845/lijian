package com.ljq.nursing.modules.publicapi.api.dto

/** 匿名可访问的品牌/院方展示信息（登录页、顶栏等）。 */
data class PublicBrandingVo(
	val hospitalName: String = "",
	/** 医院 Logo，仅 URL（`http(s)://…` 或 `/…`）；未配置为空串 */
	val hospitalLogo: String = "",
	/** 登录是否启用图形验证码；缺省 true（AUTH.CAPTCHA_ENABLED）。 */
	val captchaEnabled: Boolean = true,
)
