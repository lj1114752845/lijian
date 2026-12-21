package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest
import com.ljq.nursing.modules.auth.api.dto.CurrentUserVo
import com.ljq.nursing.modules.auth.api.dto.LoginRequest
import com.ljq.nursing.modules.auth.api.dto.LoginResponse
import com.ljq.nursing.modules.auth.api.dto.UpdateProfileRequest
import com.ljq.nursing.modules.auth.api.dto.UserScopeOptionVo
import com.ljq.nursing.modules.auth.domain.AuthUser
import com.ljq.nursing.modules.auth.domain.LoginClientInfo
import com.ljq.nursing.modules.auth.infra.AuthUserJdbcRepository
import com.ljq.nursing.modules.auth.infra.LoginLogJdbcRepository
import com.ljq.nursing.modules.auth.infra.RefreshTokenJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.upload.application.UploadResourceService
import com.ljq.nursing.security.AccountRealms
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.ReservedAdmin
import com.ljq.nursing.security.crypto.LoginPasswordCrypto
import com.ljq.nursing.security.crypto.PasswordPublicKeyVo
import com.ljq.nursing.security.crypto.TokenHashes
import com.ljq.nursing.security.jwt.JwtService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.springframework.context.annotation.Lazy
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 登录业务：RSA 解密口令 → BCrypt 校验 → 发 Token、按角色查出权限码。
 * reserved 超管不走角色挂载，权限快照为 [PermissionCodes.ALL] 中**仍启用**的码；
 * 接口鉴权走 `@PreAuthorize("@authz.allow")` → [LoginUser.hasPermission]。
 */
@Service
class AuthService(
	private val users: AuthUserJdbcRepository,
	private val depts: DeptJdbcRepository,
	private val refreshTokens: RefreshTokenJdbcRepository,
	private val loginLogs: LoginLogJdbcRepository,
	private val passwordEncoder: PasswordEncoder,
	private val jwtService: JwtService,
	private val loginPasswordCrypto: LoginPasswordCrypto,
	private val uploadResources: UploadResourceService,
	private val loginCaptcha: LoginCaptchaService,
	private val sysConfig: SysConfigService,
	@Lazy private val loginUserCache: LoginUserCache,
) {
	/** 账号不存在时也走一次 BCrypt，避免「有没有这个工号」被计时差出来。 */
	private val dummyHash: String = passwordEncoder.encode("nursing-dummy-not-a-user")!!

	fun passwordPublicKey(): PasswordPublicKeyVo = loginPasswordCrypto.publicKeyPayload()

	@Transactional
	fun login(
		request: LoginRequest,
		client: LoginClientInfo = LoginClientInfo.EMPTY,
		clientTimeHeader: String? = null,
	): LoginResponse {
		ClientClockSkew.requireValid(clientTimeHeader)
		if (sysConfig.getBool(SysConfigGroups.AUTH, SysConfigKeys.CAPTCHA_ENABLED, true)) {
			loginCaptcha.consume(request.captchaId, request.captchaCode)
		}
		val empNo = request.empNo.trim()
		val plainPassword = loginPasswordCrypto.decryptPassword(request.password)
		val user = users.findByEmpNo(empNo)
		val hash = user?.passwordHash ?: dummyHash
		val passwordOk = passwordEncoder.matches(plainPassword, hash)
		if (user == null || !passwordOk) {
			throw BizException.unauthorized("账号或密码错误")
		}
		val reserved = ReservedAdmin.isReserved(user.empNo, user.reserved)
		if (!user.enabled && !reserved) {
			throw BizException.forbidden("账号已停用")
		}
		assertLoginChannelAllowed(user.accountRealm, reserved, client.clientChannel)
		val actor = AuditActor(empNo = user.empNo, name = user.name)
		users.touchLastLogin(user.id, actor)
		val session = issueSession(user, reserved, actor)
		loginLogs.insert(user.id, user.empNo, user.name, actor.at, client)
		return session
	}

	/** reserved 可登任意端；其余必须 account_realm 与渠道匹配。 */
	private fun assertLoginChannelAllowed(accountRealm: String, reserved: Boolean, clientChannel: String) {
		if (reserved) return
		val required = AccountRealms.requiredForChannel(clientChannel)
			?: throw BizException.forbidden("请从对应业务端登录")
		val realm = AccountRealms.normalizeOrNull(accountRealm) ?: AccountRealms.CLINICAL
		if (realm != required) {
			val tip = when (required) {
				AccountRealms.CLINICAL -> "护理端"
				AccountRealms.QC -> "质控端"
				AccountRealms.PLAT -> "系统平台"
				else -> "对应业务端"
			}
			throw BizException.forbidden("本账号不能登录${tip}，请使用归属端登录")
		}
	}

	@Transactional
	fun refresh(refreshToken: String): LoginResponse {
		val subject = jwtService.parseRefreshToken(refreshToken)
		val hash = TokenHashes.sha256Hex(refreshToken)
		val ownerId = refreshTokens.findActiveUserId(hash, Instant.now())
			?: throw BizException.unauthorized("登录已过期，请重新登录")
		if (ownerId != subject.userId) {
			throw BizException.unauthorized("登录已过期，请重新登录")
		}
		val user = users.findById(subject.userId) ?: throw BizException.unauthorized()
		if (user.empNo != subject.empNo) {
			throw BizException.unauthorized()
		}
		val reserved = ReservedAdmin.isReserved(user.empNo, user.reserved)
		val actor = AuditActor(empNo = user.empNo, name = user.name)
		if (!user.enabled && !reserved) {
			refreshTokens.revokeAllForUser(user.id, actor)
			throw BizException.unauthorized("账号已停用")
		}
		// 条件撤销（WHERE revoked=0）的影响行数作原子认领：并发刷新只有一个请求能命中，
		// 其余命中 0 行即拒，避免同一 refresh 轮换出多个新会话。
		if (refreshTokens.revokeHash(hash, actor) == 0) {
			throw BizException.unauthorized("登录已过期，请重新登录")
		}
		return issueSession(user, reserved, actor)
	}

	@Transactional
	fun logout(operator: LoginUser, refreshToken: String?) {
		val actor = AuditActor.of(operator)
		if (!refreshToken.isNullOrBlank()) {
			refreshTokens.revokeHash(TokenHashes.sha256Hex(refreshToken.trim()), actor)
		} else {
			refreshTokens.revokeAllForUser(operator.id, actor)
		}
	}

	/** 过滤器每次请求调用：按 Token 里的 id 重新加载权限（改角色立即生效）。 */
	fun loadLoginUser(userId: Long, empNo: String): LoginUser {
		val user = users.findById(userId) ?: throw BizException.unauthorized()
		if (user.empNo != empNo) {
			throw BizException.unauthorized()
		}
		val reserved = ReservedAdmin.isReserved(user.empNo, user.reserved)
		if (!user.enabled && !reserved) {
			throw BizException.unauthorized("账号已停用")
		}
		return toLoginUser(user, reserved)
	}

	fun current(principal: LoginUser): CurrentUserVo {
		// 资料可能刚改过，优先读库；读不到再退回 Token 会话快照
		val user = users.findById(principal.id) ?: return principal.toVo()
		return toLoginUser(user, ReservedAdmin.isReserved(user.empNo, user.reserved)).toVo()
	}

	@Transactional
	fun updateProfile(principal: LoginUser, request: UpdateProfileRequest): CurrentUserVo {
		if (principal.reserved) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		val phone = request.phone?.trim()?.takeIf { it.isNotEmpty() }
		val jobTitle = request.jobTitle?.trim()?.takeIf { it.isNotEmpty() }
		val email = request.email?.trim()?.takeIf { it.isNotEmpty() }
		if (email != null && !EMAIL_RE.matches(email)) {
			throw BizException.badRequest("邮箱格式不正确")
		}
		val actor = AuditActor(empNo = principal.empNo, name = principal.name)
		users.updateProfile(
			userId = principal.id,
			phone = phone,
			jobTitle = jobTitle,
			email = email,
			actor = actor,
		)
		loginUserCache.invalidate(principal.id)
		val user = users.findById(principal.id) ?: throw BizException.unauthorized()
		return toLoginUser(user, ReservedAdmin.isReserved(user.empNo, user.reserved)).toVo()
	}

	/**
	 * 本人改密：RSA 解密旧/新口令 → 校验旧密 → BCrypt 写新哈希。
	 * 成功后作废全部 refresh（其它端需重新登录；当前 access 仍可用至过期）。
	 * 内置超管不允许改密。
	 */
	@Transactional
	fun changePassword(principal: LoginUser, request: ChangePasswordRequest) {
		if (ReservedAdmin.isReserved(principal.empNo, if (principal.reserved) 1 else 0)) {
			throw BizException.forbidden("内置超管不允许修改密码")
		}
		val oldPlain = loginPasswordCrypto.decryptPassword(request.oldPassword)
		val newPlain = loginPasswordCrypto.decryptPassword(request.newPassword)
		if (newPlain.length < MIN_PASSWORD_LEN || newPlain.length > MAX_PASSWORD_LEN) {
			throw BizException.badRequest("新密码长度 ${MIN_PASSWORD_LEN}-${MAX_PASSWORD_LEN} 位")
		}
		if (oldPlain == newPlain) {
			throw BizException.badRequest("新密码不能与旧密码相同")
		}
		val user = users.findById(principal.id) ?: throw BizException.unauthorized()
		if (!passwordEncoder.matches(oldPlain, user.passwordHash)) {
			throw BizException.badRequest("旧密码不正确")
		}
		val actor = AuditActor.of(principal)
		users.updatePasswordHash(principal.id, passwordEncoder.encode(newPlain)!!, actor)
		refreshTokens.revokeAllForUser(principal.id, actor)
	}

	/**
	 * 绑定本人头像 URL（文件须先走 POST /upload-resources?category=USER_AVATAR）。
	 * [avatarUrl] 为 null/空白则清除；非空须为 /uploads/... 路径。旧文件按 URL 删除。
	 */
	@Transactional
	fun setAvatar(principal: LoginUser, avatarUrl: String?): CurrentUserVo {
		if (principal.reserved) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		val current = users.findById(principal.id) ?: throw BizException.unauthorized()
		val next = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
		if (next != null && !next.startsWith("/uploads/")) {
			throw BizException.badRequest("头像地址无效")
		}
		// 只允许绑定本人上传的头像资源：防止把他人整改材料/APK 的 URL 设为头像后再借换头像删除。
		if (next != null && uploadResources.findAvatarResourceOrNull(principal.empNo, next) == null) {
			throw BizException.badRequest("头像资源不存在或不属于当前账号")
		}
		val actor = AuditActor.of(principal)
		users.updateAvatar(principal.id, next, actor)
		if (current.avatar != null && current.avatar != next) {
			uploadResources.deleteOwnedAvatarByUrl(principal.empNo, current.avatar)
		}
		val user = users.findById(principal.id) ?: throw BizException.unauthorized()
		return toLoginUser(user, ReservedAdmin.isReserved(user.empNo, user.reserved)).toVo()
	}

	@Transactional
	fun clearAvatar(principal: LoginUser): CurrentUserVo = setAvatar(principal, null)

	/**
	 * 切换当前默认科室或病区（须在可切换范围内；超管 / 质控·平台可选全部启用项）。
	 * [defaultDeptId] 为 null 表示「全院」（仅 [LoginUser.dataScope].all 账号）。
	 */
	@Transactional
	fun updateDefaultDept(principal: LoginUser, defaultDeptId: Long?): CurrentUserVo {
		val actor = AuditActor.of(principal)
		if (defaultDeptId == null) {
			if (!principal.dataScope.all) {
				throw BizException.badRequest("当前账号不能切换到全院")
			}
			users.updateDefaultDept(principal.id, null, actor)
		} else {
			val options = resolveScopeOptions(
				principal.id,
				hospitalWide = principal.reserved || principal.dataScope.all,
			)
			val hit = options.firstOrNull { it.id == defaultDeptId }
				?: throw BizException.badRequest("所选科室/病区不在可切换范围内")
			users.updateDefaultDept(principal.id, hit.id, actor)
		}
		val user = users.findById(principal.id) ?: throw BizException.unauthorized()
		return toLoginUser(user, ReservedAdmin.isReserved(user.empNo, user.reserved)).toVo()
	}

	/** 签发一对 Token，并把 refresh 的哈希写入 lmn_sys_refresh_token。 */
	private fun issueSession(user: AuthUser, reserved: Boolean, actor: AuditActor): LoginResponse {
		val now = Instant.now()
		val access = jwtService.issueAccessToken(user.id, user.empNo)
		val refresh = jwtService.issueRefreshToken(user.id, user.empNo)
		refreshTokens.insert(
			userId = user.id,
			tokenHash = TokenHashes.sha256Hex(refresh),
			expiresAt = jwtService.refreshExpiresAt(now),
			actor = actor,
		)
		return LoginResponse(
			accessToken = access,
			refreshToken = refresh,
			expiresIn = jwtService.accessExpiresInSeconds(),
			user = toLoginUser(user, reserved).toVo(),
		)
	}

	private fun toLoginUser(user: AuthUser, reserved: Boolean): LoginUser {
		val roles = users.roleCodes(user.id)
		val scopes = users.scopes(user.id)
		val permissions = if (reserved) {
			val enabled = users.allPermissionCodes().toSet()
			PermissionCodes.ALL.filter { it in enabled }
		} else {
			users.permissionCodes(user.id)
		}
		// 质控/平台账号不挂病区 scope，按归属全院；护理必须挂病区（空则无范围）
		val hospitalWide = reserved || isHospitalWideRealm(user.accountRealm)
		return LoginUser(
			id = user.id,
			empNo = user.empNo,
			name = user.name,
			reserved = reserved,
			roles = roles,
			permissions = permissions,
			dataScope = DataScope(
				all = hospitalWide,
				wards = scopes.filter { it.type.equals("WARD", ignoreCase = true) }.map { it.code },
				depts = scopes.filter { it.type.equals("DEPT", ignoreCase = true) }.map { it.code },
			),
			defaultDeptId = user.defaultDeptId,
			defaultDeptName = user.defaultDeptName,
			phone = user.phone,
			jobTitle = user.jobTitle,
			email = user.email,
			avatar = user.avatar,
		)
	}

	private fun LoginUser.toVo(): CurrentUserVo {
		val scopeOptions = resolveScopeOptions(id, hospitalWide = reserved || dataScope.all)
		return CurrentUserVo(
			id = id,
			empNo = empNo,
			name = name,
			reserved = reserved,
			roles = roles,
			permissions = permissions,
			dataScope = dataScope,
			defaultDeptId = defaultDeptId,
			defaultDeptName = defaultDeptName,
			scopes = scopeOptions,
			phone = phone,
			jobTitle = jobTitle,
			email = email,
			avatar = avatar,
		)
	}

	/**
	 * 顶栏可切换范围：超管 / 质控·平台（dataScope.all）看全部启用科室病区；护理仅账号绑定病区。
	 */
	private fun resolveScopeOptions(
		userId: Long,
		hospitalWide: Boolean,
	): List<UserScopeOptionVo> {
		val enabled = depts.findEnabled()
		if (hospitalWide) {
			return enabled.map { it.toScopeOption() }
		}
		val bound = users.scopes(userId)
		if (bound.isEmpty()) return emptyList()
		val byCode = enabled.associateBy { it.code.uppercase() }
		val byId = enabled.associateBy { it.id }
		val seen = LinkedHashSet<Long>()
		val out = ArrayList<UserScopeOptionVo>()
		for (s in bound) {
			val row = byCode[s.code.uppercase()] ?: continue
			if (!seen.add(row.id)) continue
			out.add(row.toScopeOption())
			// 带上上级科室仅供顶栏/筛选分组展示，不可当作默认工作单元
			var parentId = row.parentId
			while (parentId != null) {
				val parent = byId[parentId] ?: break
				if (!seen.add(parent.id)) break
				out.add(parent.toScopeOption())
				parentId = parent.parentId
			}
		}
		return out.sortedWith(compareBy({ it.type.uppercase() != "DEPT" }, { it.name }))
	}

	/** 质控 / 平台：不绑病区，台账与下发按全院。 */
	private fun isHospitalWideRealm(accountRealm: String): Boolean =
		accountRealm == AccountRealms.QC || accountRealm == AccountRealms.PLAT

	private fun DeptJdbcRepository.DeptRow.toScopeOption() = UserScopeOptionVo(
		id = id,
		code = code,
		name = name,
		type = type,
		parentId = parentId,
	)

	companion object {
		private val EMAIL_RE = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
		private const val MIN_PASSWORD_LEN = 6
		private const val MAX_PASSWORD_LEN = 64
	}
}
