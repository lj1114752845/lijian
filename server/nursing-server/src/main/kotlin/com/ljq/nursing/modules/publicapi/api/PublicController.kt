package com.ljq.nursing.modules.publicapi.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.apprelease.api.dto.AppReleaseLatestVo
import com.ljq.nursing.modules.apprelease.application.AppReleaseService
import com.ljq.nursing.modules.metadata.application.HospitalInfoMeta
import com.ljq.nursing.modules.publicapi.api.dto.PublicBrandingVo
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 公开接口：无需登录、不校验权限码。
 * 仅返回安全展示字段；敏感配置勿挂本路径。
 * 鉴权约定见 `docs/护理公开接口.md`（相对 nursing-server）。
 */
@RestController
@RequestMapping("/api/public")
class PublicController(
	private val sysConfig: SysConfigService,
	private val appReleases: AppReleaseService,
) {
	@GetMapping("/branding")
	fun branding(): ApiResult<PublicBrandingVo> {
		val b = HospitalInfoMeta.branding(sysConfig)
		return ApiResult.ok(
			PublicBrandingVo(
				hospitalName = b.hospitalName,
				hospitalLogo = b.hospitalLogo,
				captchaEnabled = sysConfig.getBool(
					SysConfigGroups.AUTH,
					SysConfigKeys.CAPTCHA_ENABLED,
					true,
				),
			),
		)
	}

	/**
	 * 移动端检查更新：已发布的最高 versionCode。
	 * 无记录时 data=null。
	 */
	@GetMapping("/app-releases/latest")
	fun latestAppRelease(
		@RequestParam appId: String,
		@RequestParam(required = false, defaultValue = "ANDROID") platform: String,
	): ApiResult<AppReleaseLatestVo?> =
		ApiResult.ok(appReleases.latest(appId, platform))
}
