package com.ljq.nursing.modules.auth.api.dto

import com.ljq.nursing.security.web.DataScope
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** 登录入参。password 为 RSA-OAEP 密文的 Base64（先拉 /auth/password-key）。 */
data class LoginRequest(
	@field:NotBlank(message = "请输入账号")
	@field:Size(max = 64, message = "账号过长")
	val empNo: String = "",
	@field:NotBlank(message = "请输入密码")
	@field:Size(max = 1024, message = "密码过长")
	val password: String = "",
	/** 验证码开启时必填；关闭时（AUTH.CAPTCHA_ENABLED=false）可空。 */
	@field:Size(max = 64, message = "验证码标识过长")
	val captchaId: String = "",
	@field:Size(max = 16, message = "验证码过长")
	val captchaCode: String = "",
)

/** GET /api/auth/captcha。imageBase64 为 PNG 裸 Base64（不含 data: 前缀）。 */
data class CaptchaChallengeVo(
	val captchaId: String,
	val imageBase64: String,
)

/** 登录/刷新成功。APP 响应含 Token；PC（WEB）Token 走会话 Cookie，JSON 内为空。 */
data class LoginResponse(
	val accessToken: String,
	val refreshToken: String,
	val tokenType: String = "Bearer",
	val expiresIn: Long,
	val user: CurrentUserVo,
)

data class RefreshRequest(
	val refreshToken: String? = null,
)

data class LogoutRequest(
	val refreshToken: String? = null,
)

/** 给前端的用户快照。permissions 是权限码列表，例如 `beds:view`、`plat:access`。 */
data class CurrentUserVo(
	val id: Long,
	val empNo: String,
	val name: String,
	val reserved: Boolean,
	val roles: List<String>,
	val permissions: List<String>,
	val dataScope: DataScope,
	val defaultDeptId: Long?,
	val defaultDeptName: String?,
	/** 当前账号可切换的科室/病区（绑定范围；超管为全部启用项） */
	val scopes: List<UserScopeOptionVo> = emptyList(),
	val phone: String? = null,
	val jobTitle: String? = null,
	val email: String? = null,
	val avatar: String? = null,
)

/** 顶栏切换用的科室/病区选项 */
data class UserScopeOptionVo(
	val id: Long,
	val code: String,
	val name: String,
	val type: String,
	val parentId: Long?,
)

data class UpdateDefaultDeptRequest(
	/** null=全院（仅 dataScope.all 账号，如超管 / 护理部质控） */
	val defaultDeptId: Long? = null,
)

/** 本人维护资料；姓名/工号不可改（姓名由账号维护改）；手机/职称/邮箱均可空。 */
data class UpdateProfileRequest(
	@field:Size(max = 32, message = "手机号过长")
	val phone: String? = null,
	@field:Size(max = 64, message = "职称过长")
	val jobTitle: String? = null,
	@field:Size(max = 128, message = "邮箱过长")
	val email: String? = null,
)

/**
 * 本人修改密码。oldPassword / newPassword 均为 RSA-OAEP 密文 Base64（与登录相同，先拉 /auth/password-key）。
 * 明文新密码长度在服务端解密后校验为 6–64。
 */
data class ChangePasswordRequest(
	@field:NotBlank(message = "请输入旧密码")
	@field:Size(max = 1024, message = "密码过长")
	val oldPassword: String = "",
	@field:NotBlank(message = "请输入新密码")
	@field:Size(max = 1024, message = "密码过长")
	val newPassword: String = "",
)

/** 绑定本人头像 URL（须为 /uploads/...）；null 或空串清除。文件本身走 POST /upload-resources。 */
data class SetAvatarRequest(
	val avatar: String? = null,
)
