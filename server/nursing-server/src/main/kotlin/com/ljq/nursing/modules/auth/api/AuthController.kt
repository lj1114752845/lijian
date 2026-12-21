package com.ljq.nursing.modules.auth.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.auth.api.dto.CaptchaChallengeVo
import com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest
import com.ljq.nursing.modules.auth.api.dto.CurrentUserVo
import com.ljq.nursing.modules.auth.api.dto.LoginRequest
import com.ljq.nursing.modules.auth.api.dto.LoginResponse
import com.ljq.nursing.modules.auth.api.dto.LogoutRequest
import com.ljq.nursing.modules.auth.api.dto.RefreshRequest
import com.ljq.nursing.modules.auth.api.dto.SetAvatarRequest
import com.ljq.nursing.modules.auth.api.dto.UpdateDefaultDeptRequest
import com.ljq.nursing.modules.auth.api.dto.UpdateProfileRequest
import com.ljq.nursing.modules.auth.application.AuthService
import com.ljq.nursing.modules.auth.application.ClientClockSkew
import com.ljq.nursing.modules.auth.application.LoginCaptchaService
import com.ljq.nursing.modules.auth.domain.LoginClientInfo
import com.ljq.nursing.security.crypto.PasswordPublicKeyVo
import com.ljq.nursing.security.web.AuthCookies
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 登录相关 HTTP 接口。路径前缀 `/api/auth`。
 * password-key / captcha / login / refresh 在 SecurityConfig 里匿名放行；logout / me 需要已带 access Token。
 */
@RestController
@RequestMapping("/api/auth")
class AuthController(
	private val authService: AuthService,
	private val loginCaptcha: LoginCaptchaService,
) {
	/** 登录口令加密用公钥（RSA-OAEP / SHA-256，SPKI Base64）。匿名可访问。 */
	@GetMapping("/password-key")
	fun passwordKey(): ApiResult<PasswordPublicKeyVo> {
		return ApiResult.ok(authService.passwordPublicKey())
	}

	/** 图形验证码票据。匿名可访问；登录时一次性消费。 */
	@GetMapping("/captcha")
	fun captcha(): ApiResult<CaptchaChallengeVo> {
		return ApiResult.ok(loginCaptcha.issue())
	}

	/** 工号 + RSA 密文口令 + 验证码换 Token。password 为公钥加密后的 Base64。 */
	@PostMapping("/login")
	fun login(
		@Valid @RequestBody request: LoginRequest,
		httpRequest: HttpServletRequest,
		httpResponse: HttpServletResponse,
	): ApiResult<LoginResponse> {
		val session = authService.login(
			request,
			LoginClientInfo.from(httpRequest),
			httpRequest.getHeader(ClientClockSkew.HEADER),
		)
		AuthCookies.write(httpRequest, httpResponse, session.accessToken, session.refreshToken)
		return ApiResult.ok(hideTokensForWeb(httpRequest, session))
	}

	/** access 过期后用 refresh 换新的一对 Token；PC 可只带刷新 Cookie。 */
	@PostMapping("/refresh")
	fun refresh(
		@RequestBody(required = false) request: RefreshRequest?,
		httpRequest: HttpServletRequest,
		httpResponse: HttpServletResponse,
	): ApiResult<LoginResponse> {
		val token = AuthCookies.refreshToken(httpRequest, request?.refreshToken)
			?: throw BizException.unauthorized("登录已过期，请重新登录")
		val session = authService.refresh(token)
		AuthCookies.write(httpRequest, httpResponse, session.accessToken, session.refreshToken)
		return ApiResult.ok(hideTokensForWeb(httpRequest, session))
	}

	/** 作废 refresh（登出）。 */
	@PostMapping("/logout")
	fun logout(
		@RequestBody(required = false) request: LogoutRequest?,
		httpRequest: HttpServletRequest,
		httpResponse: HttpServletResponse,
	): ApiResult<Unit> {
		val refresh = AuthCookies.refreshToken(httpRequest, request?.refreshToken)
		authService.logout(SecurityUsers.require(), refresh)
		AuthCookies.clear(httpRequest, httpResponse)
		return ApiResult.ok(message = "已退出")
	}

	/** 当前登录人资料（权限、数据范围），给前端画菜单用。 */
	@GetMapping("/me")
	fun me(): ApiResult<CurrentUserVo> {
		return ApiResult.ok(authService.current(SecurityUsers.require()))
	}

	/** 本人维护基础资料（非必填项可空）。 */
	@PatchMapping("/me")
	fun updateMe(@Valid @RequestBody request: UpdateProfileRequest): ApiResult<CurrentUserVo> {
		return ApiResult.ok(authService.updateProfile(SecurityUsers.require(), request))
	}

	/** 本人修改密码（旧/新均为 RSA 密文）。成功后其它端 refresh 失效。 */
	@PatchMapping("/me/password")
	fun changePassword(@Valid @RequestBody request: ChangePasswordRequest): ApiResult<Unit> {
		authService.changePassword(SecurityUsers.require(), request)
		return ApiResult.ok(message = "密码已修改")
	}

	/** 切换当前默认科室/病区。 */
	@PatchMapping("/me/default-dept")
	fun updateDefaultDept(@RequestBody request: UpdateDefaultDeptRequest): ApiResult<CurrentUserVo> {
		return ApiResult.ok(authService.updateDefaultDept(SecurityUsers.require(), request.defaultDeptId))
	}

	/**
	 * 绑定头像 URL（先 POST /upload-resources?category=USER_AVATAR 再传 url）。
	 * body.avatar 为 /uploads/...；null/空串等同清除。
	 */
	@PatchMapping("/me/avatar")
	fun setAvatar(@RequestBody request: SetAvatarRequest): ApiResult<CurrentUserVo> {
		return ApiResult.ok(authService.setAvatar(SecurityUsers.require(), request.avatar))
	}

	/** 清除头像。 */
	@DeleteMapping("/me/avatar")
	fun clearAvatar(): ApiResult<CurrentUserVo> {
		return ApiResult.ok(authService.clearAvatar(SecurityUsers.require()))
	}
}
