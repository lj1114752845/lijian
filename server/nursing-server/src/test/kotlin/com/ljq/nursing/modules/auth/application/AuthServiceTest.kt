package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.auth.api.dto.LoginRequest
import com.ljq.nursing.modules.auth.domain.AuthUser
import com.ljq.nursing.modules.auth.domain.LoginClientInfo
import com.ljq.nursing.modules.auth.domain.UserScope
import com.ljq.nursing.modules.auth.infra.AuthUserJdbcRepository
import com.ljq.nursing.modules.auth.infra.LoginLogJdbcRepository
import com.ljq.nursing.modules.auth.infra.RefreshTokenJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.upload.application.UploadResourceService
import com.ljq.nursing.security.crypto.LoginPasswordCrypto
import com.ljq.nursing.security.jwt.JwtService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.Instant

/**
 * AuthService：登录失败/成功、默认科室范围校验。直接测 Service，不启 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

	@Mock
	lateinit var users: AuthUserJdbcRepository

	@Mock
	lateinit var depts: DeptJdbcRepository

	@Mock
	lateinit var refreshTokens: RefreshTokenJdbcRepository

	@Mock
	lateinit var loginLogs: LoginLogJdbcRepository

	@Mock
	lateinit var passwordEncoder: PasswordEncoder

	@Mock
	lateinit var jwtService: JwtService

	@Mock
	lateinit var loginPasswordCrypto: LoginPasswordCrypto

	@Mock
	lateinit var uploadResources: UploadResourceService

	@Mock
	lateinit var loginCaptcha: LoginCaptchaService

	@Mock
	lateinit var sysConfig: SysConfigService

	@Mock
	lateinit var loginUserCache: LoginUserCache

	lateinit var service: AuthService

	@BeforeEach
	fun setUp() {
		whenever(passwordEncoder.encode(any())).thenReturn("\$2a\$dummy-hash")
		// 单测里 password 字段当作已解密明文；真实链路由前端 RSA 加密
		whenever(loginPasswordCrypto.decryptPassword(any())).thenAnswer { it.getArgument<String>(0) }
		whenever(sysConfig.getBool(eq(SysConfigGroups.AUTH), eq(SysConfigKeys.CAPTCHA_ENABLED), eq(true)))
			.thenReturn(true)
		service = AuthService(
			users,
			depts,
			refreshTokens,
			loginLogs,
			passwordEncoder,
			jwtService,
			loginPasswordCrypto,
			uploadResources,
			loginCaptcha,
			sysConfig,
			loginUserCache,
		)
	}

	private fun loginReq(empNo: String, password: String) =
		LoginRequest(empNo = empNo, password = password, captchaId = "cid", captchaCode = "ABCD")

	@Test
	fun `login unknown empNo is unauthorized`() {
		whenever(users.findByEmpNo("NOPE")).thenReturn(null)
		whenever(passwordEncoder.matches(eq("pwd"), any())).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NOPE", "pwd"), clientTimeHeader = validClientTime())
		}

		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
		assertEquals("账号或密码错误", ex.message)
		verify(users, never()).touchLastLogin(any(), any())
		verify(refreshTokens, never()).insert(any(), any(), any(), any())
		verify(loginLogs, never()).insert(any(), any(), any(), any(), any())
	}

	@Test
	fun `login wrong password is unauthorized`() {
		whenever(users.findByEmpNo("NNK1W1")).thenReturn(authUser(2, "NNK1W1", hash = "real-hash"))
		whenever(passwordEncoder.matches("bad", "real-hash")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NNK1W1", "bad"), clientTimeHeader = validClientTime())
		}

		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
		assertEquals("账号或密码错误", ex.message)
		verify(users, never()).touchLastLogin(any(), any())
		verify(loginLogs, never()).insert(any(), any(), any(), any(), any())
	}

	@Test
	fun `login disabled account is forbidden`() {
		whenever(users.findByEmpNo("NNK1W1")).thenReturn(
			authUser(2, "NNK1W1", hash = "real-hash", status = 0),
		)
		whenever(passwordEncoder.matches("ok", "real-hash")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NNK1W1", "ok"), clientTimeHeader = validClientTime())
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("账号已停用", ex.message)
		verify(users, never()).touchLastLogin(any(), any())
		verify(loginLogs, never()).insert(any(), any(), any(), any(), any())
	}

	@Test
	fun `login succeeds and issues session`() {
		val user = authUser(2, "NNK1W1", hash = "real-hash", defaultDeptId = 21)
		whenever(users.findByEmpNo("NNK1W1")).thenReturn(user)
		whenever(passwordEncoder.matches("ok", "real-hash")).thenReturn(true)
		whenever(jwtService.issueAccessToken(2, "NNK1W1")).thenReturn("access-token")
		whenever(jwtService.issueRefreshToken(2, "NNK1W1")).thenReturn("refresh-token")
		whenever(jwtService.accessExpiresInSeconds()).thenReturn(3600L)
		whenever(jwtService.refreshExpiresAt(any())).thenReturn(Instant.parse("2026-09-15T00:00:00Z"))
		whenever(users.roleCodes(2)).thenReturn(listOf("NURSE"))
		whenever(users.permissionCodes(2)).thenReturn(listOf("beds:view"))
		whenever(users.scopes(2)).thenReturn(listOf(UserScope("WARD", "NK1W")))
		whenever(depts.findEnabled()).thenReturn(listOf(wardRow(21, "NK1W", "内科一病区")))

		val resp = service.login(
			loginReq("  NNK1W1  ", "ok"),
			client = LoginClientInfo(clientChannel = "WEB"),
			clientTimeHeader = validClientTime(),
		)

		assertEquals("access-token", resp.accessToken)
		assertEquals("refresh-token", resp.refreshToken)
		assertEquals(3600L, resp.expiresIn)
		assertEquals(2L, resp.user.id)
		assertEquals("NNK1W1", resp.user.empNo)
		assertEquals(listOf("NURSE"), resp.user.roles)
		assertEquals(listOf("beds:view"), resp.user.permissions)
		assertFalse(resp.user.dataScope.all)
		assertEquals(listOf("NK1W"), resp.user.dataScope.wards)
		verify(users).touchLastLogin(eq(2L), any())
		verify(refreshTokens).insert(eq(2L), any(), any(), any())
		verify(loginLogs).insert(eq(2L), eq("NNK1W1"), eq("护士"), any(), any())
		verify(loginCaptcha).consume("cid", "ABCD")
	}

	@Test
	fun `login rejects bad captcha before looking up user`() {
		org.mockito.kotlin.doThrow(BizException.badRequest("验证码错误"))
			.whenever(loginCaptcha).consume(any(), any())

		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NNK1W1", "ok"), clientTimeHeader = validClientTime())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("验证码错误", ex.message)
		verify(users, never()).findByEmpNo(any())
		verify(loginPasswordCrypto, never()).decryptPassword(any())
	}

	@Test
	fun `login skips captcha when AUTH CAPTCHA_ENABLED is false`() {
		whenever(sysConfig.getBool(eq(SysConfigGroups.AUTH), eq(SysConfigKeys.CAPTCHA_ENABLED), eq(true)))
			.thenReturn(false)
		whenever(users.findByEmpNo("NOPE")).thenReturn(null)
		whenever(passwordEncoder.matches(eq("pwd"), any())).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.login(
				LoginRequest(empNo = "NOPE", password = "pwd"),
				clientTimeHeader = validClientTime(),
			)
		}
		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
		verify(loginCaptcha, never()).consume(any(), any())
	}

	@Test
	fun `login rejects when client time header missing`() {
		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NNK1W1", "ok"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals(ClientClockSkew.MESSAGE_MISSING, ex.message)
		verify(users, never()).findByEmpNo(any())
		verify(loginCaptcha, never()).consume(any(), any())
	}

	@Test
	fun `login rejects when client time skew over five minutes`() {
		val skewed = Instant.now().minusSeconds(6 * 60).toEpochMilli().toString()
		val ex = assertThrows(BizException::class.java) {
			service.login(loginReq("NNK1W1", "ok"), clientTimeHeader = skewed)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals(ClientClockSkew.MESSAGE_SKEW, ex.message)
		verify(users, never()).findByEmpNo(any())
		verify(loginCaptcha, never()).consume(any(), any())
	}

	@Test
	fun `updateDefaultDept rejects dept outside scope`() {
		whenever(users.scopes(2)).thenReturn(listOf(UserScope("WARD", "NK1W")))
		whenever(depts.findEnabled()).thenReturn(
			listOf(
				wardRow(21, "NK1W", "内科一病区"),
				wardRow(31, "FCK1W", "妇产科病区"),
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.updateDefaultDept(nurseUser(), 31)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("所选科室/病区不在可切换范围内", ex.message)
		verify(users, never()).updateDefaultDept(any(), any(), any())
	}

	@Test
	fun `updateDefaultDept succeeds within bound ward`() {
		whenever(users.scopes(2)).thenReturn(listOf(UserScope("WARD", "NK1W")))
		whenever(depts.findEnabled()).thenReturn(listOf(wardRow(21, "NK1W", "内科一病区")))
		whenever(users.findById(2)).thenReturn(
			authUser(2, "NNK1W1", hash = "h", defaultDeptId = 21, defaultDeptName = "内科一病区"),
		)
		whenever(users.roleCodes(2)).thenReturn(listOf("NURSE"))
		whenever(users.permissionCodes(2)).thenReturn(listOf("beds:view"))

		val vo = service.updateDefaultDept(nurseUser(), 21)

		assertEquals(21L, vo.defaultDeptId)
		assertEquals("内科一病区", vo.defaultDeptName)
		verify(users).updateDefaultDept(eq(2L), eq(21L), any())
	}

	@Test
	fun `updateDefaultDept to hospital-wide clears default for QC`() {
		whenever(users.findById(3)).thenReturn(
			authUser(3, "Q01", hash = "h", defaultDeptId = null, defaultDeptName = null, accountRealm = "QC"),
		)
		whenever(users.roleCodes(3)).thenReturn(listOf("QC_OFFICER"))
		whenever(users.permissionCodes(3)).thenReturn(listOf("qc:access"))
		whenever(users.scopes(3)).thenReturn(emptyList())
		whenever(depts.findEnabled()).thenReturn(listOf(wardRow(21, "NK1W", "内科一病区")))

		val vo = service.updateDefaultDept(qcOfficerUser(), null)

		assertEquals(null, vo.defaultDeptId)
		assertEquals(true, vo.dataScope.all)
		verify(users).updateDefaultDept(eq(3L), isNull(), any())
	}

	@Test
	fun `loadLoginUser QC realm is hospital-wide without ward scopes`() {
		whenever(users.findById(4)).thenReturn(
			authUser(4, "Q02", hash = "h", accountRealm = "QC"),
		)
		whenever(users.roleCodes(4)).thenReturn(listOf("SOME_QC_ROLE"))
		whenever(users.permissionCodes(4)).thenReturn(listOf("qc:access"))
		whenever(users.scopes(4)).thenReturn(emptyList())

		val login = service.loadLoginUser(4, "Q02")

		assertTrue(login.dataScope.all)
		assertEquals(emptyList<String>(), login.dataScope.wards)
	}

	@Test
	fun `loadLoginUser CLINICAL empty scopes is not hospital-wide`() {
		whenever(users.findById(5)).thenReturn(
			authUser(5, "N99", hash = "h", accountRealm = "CLINICAL"),
		)
		whenever(users.roleCodes(5)).thenReturn(listOf("NURSE"))
		whenever(users.permissionCodes(5)).thenReturn(listOf("beds:view"))
		whenever(users.scopes(5)).thenReturn(emptyList())

		val login = service.loadLoginUser(5, "N99")

		assertFalse(login.dataScope.all)
		assertEquals(emptyList<String>(), login.dataScope.wards)
	}

	@Test
	fun `updateDefaultDept rejects hospital-wide for ward-scoped nurse`() {
		val ex = assertThrows(BizException::class.java) {
			service.updateDefaultDept(nurseUser(), null)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(users, never()).updateDefaultDept(any(), any(), any())
	}

	@Test
	fun `reserved admin cannot update profile fields`() {
		val ex = assertThrows(BizException::class.java) {
			service.updateProfile(
				adminUser(),
				com.ljq.nursing.modules.auth.api.dto.UpdateProfileRequest(
					phone = null,
					jobTitle = null,
					email = null,
				),
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("内置超管账户信息不允许修改", ex.message)
		verify(users, never()).updateProfile(any(), any(), any(), any(), any())
	}

	@Test
	fun `reserved admin cannot set avatar`() {
		val ex = assertThrows(BizException::class.java) {
			service.setAvatar(adminUser(), "/uploads/user_avatar/a.jpg")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(users, never()).updateAvatar(any(), any(), any())
	}

	@Test
	fun `reserved admin cannot clear avatar`() {
		val ex = assertThrows(BizException::class.java) {
			service.clearAvatar(adminUser())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(users, never()).updateAvatar(any(), any(), any())
	}

	@Test
	fun `set avatar binds url and clears old file`() {
		val old = authUser(2, "NNK1W1", "hash").copy(avatar = "/uploads/old.jpg")
		val nextUrl = "/uploads/user_avatar/a.jpg"
		whenever(users.findById(2L))
			.thenReturn(old)
			.thenReturn(old.copy(avatar = nextUrl))
		whenever(users.roleCodes(2)).thenReturn(listOf("NURSE"))
		whenever(users.permissionCodes(2)).thenReturn(listOf("beds:view"))
		whenever(users.scopes(2)).thenReturn(listOf(UserScope("WARD", "NK1W")))
		whenever(depts.findEnabled()).thenReturn(listOf(wardRow(21, "NK1W", "内科一病区")))
		whenever(uploadResources.findAvatarResourceOrNull("NNK1W1", nextUrl))
			.thenReturn(avatarResource(nextUrl, createBy = "NNK1W1"))

		val vo = service.setAvatar(nurseUser(), nextUrl)

		assertEquals(nextUrl, vo.avatar)
		verify(users).updateAvatar(eq(2L), eq(nextUrl), any())
		verify(uploadResources).deleteOwnedAvatarByUrl(eq("NNK1W1"), eq("/uploads/old.jpg"))
	}

	@Test
	fun `set avatar rejects non uploads path`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "hash"))
		val ex = assertThrows(BizException::class.java) {
			service.setAvatar(nurseUser(), "https://evil.example/a.jpg")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(users, never()).updateAvatar(any(), any(), any())
	}

	@Test
	fun `changePassword rejects wrong old password`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "real-hash"))
		whenever(passwordEncoder.matches("old-wrong", "real-hash")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.changePassword(
				nurseUser(),
				com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest(
					oldPassword = "old-wrong",
					newPassword = "newpass1",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("旧密码不正确", ex.message)
		verify(users, never()).updatePasswordHash(any(), any(), any())
		verify(refreshTokens, never()).revokeAllForUser(any(), any())
	}

	@Test
	fun `changePassword rejects too short new password`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "real-hash"))
		whenever(passwordEncoder.matches("oldpass", "real-hash")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.changePassword(
				nurseUser(),
				com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest(
					oldPassword = "oldpass",
					newPassword = "12345",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("新密码长度 6-64 位", ex.message)
		verify(users, never()).updatePasswordHash(any(), any(), any())
	}

	@Test
	fun `changePassword rejects same as old`() {
		val ex = assertThrows(BizException::class.java) {
			service.changePassword(
				nurseUser(),
				com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest(
					oldPassword = "same123",
					newPassword = "same123",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("新密码不能与旧密码相同", ex.message)
		verify(users, never()).findById(any())
	}

	@Test
	fun `changePassword success updates hash and revokes refresh`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "real-hash"))
		whenever(passwordEncoder.matches("oldpass1", "real-hash")).thenReturn(true)
		whenever(passwordEncoder.encode("newpass1")).thenReturn("\$2a\$new-hash")

		service.changePassword(
			nurseUser(),
			com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest(
				oldPassword = "oldpass1",
				newPassword = "newpass1",
			),
		)

		verify(users).updatePasswordHash(eq(2L), eq("\$2a\$new-hash"), any())
		verify(refreshTokens).revokeAllForUser(eq(2L), any())
	}

	@Test
	fun `reserved admin cannot change password`() {
		val ex = assertThrows(BizException::class.java) {
			service.changePassword(
				adminUser(),
				com.ljq.nursing.modules.auth.api.dto.ChangePasswordRequest(
					oldPassword = "oldpass1",
					newPassword = "newpass1",
				),
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("内置超管不允许修改密码", ex.message)
		verify(users, never()).updatePasswordHash(any(), any(), any())
		verify(refreshTokens, never()).revokeAllForUser(any(), any())
	}

	@Test
	fun `set avatar rejects url of another users resource`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "hash"))
		whenever(uploadResources.findAvatarResourceOrNull("NNK1W1", "/uploads/user_avatar/other.jpg"))
			.thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.setAvatar(nurseUser(), "/uploads/user_avatar/other.jpg")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(users, never()).updateAvatar(any(), any(), any())
	}

	@Test
	fun `set avatar rejects non avatar resource url`() {
		whenever(users.findById(2L)).thenReturn(authUser(2, "NNK1W1", "hash"))
		whenever(uploadResources.findAvatarResourceOrNull("NNK1W1", "/uploads/qc_adverse_photo/evidence.jpg"))
			.thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.setAvatar(nurseUser(), "/uploads/qc_adverse_photo/evidence.jpg")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(users, never()).updateAvatar(any(), any(), any())
	}

	@Test
	fun `set avatar accepts own avatar resource and clears old owned file`() {
		val old = authUser(2, "NNK1W1", "hash").copy(avatar = "/uploads/old.jpg")
		val nextUrl = "/uploads/user_avatar/a.jpg"
		whenever(users.findById(2L))
			.thenReturn(old)
			.thenReturn(old.copy(avatar = nextUrl))
		whenever(users.roleCodes(2)).thenReturn(listOf("NURSE"))
		whenever(users.permissionCodes(2)).thenReturn(listOf("beds:view"))
		whenever(users.scopes(2)).thenReturn(listOf(UserScope("WARD", "NK1W")))
		whenever(depts.findEnabled()).thenReturn(listOf(wardRow(21, "NK1W", "内科一病区")))
		whenever(uploadResources.findAvatarResourceOrNull("NNK1W1", nextUrl))
			.thenReturn(avatarResource(nextUrl, createBy = "NNK1W1"))

		val vo = service.setAvatar(nurseUser(), nextUrl)

		assertEquals(nextUrl, vo.avatar)
		verify(uploadResources).deleteOwnedAvatarByUrl(eq("NNK1W1"), eq("/uploads/old.jpg"))
	}

	@Test
	fun `refresh rejects when token already revoked concurrently`() {
		whenever(jwtService.parseRefreshToken("some-refresh-token"))
			.thenReturn(com.ljq.nursing.security.jwt.TokenSubject(userId = 2L, empNo = "NNK1W1", tokenId = "T1"))
		whenever(refreshTokens.findActiveUserId(any(), any())).thenReturn(2L)
		whenever(refreshTokens.revokeHash(any(), any())).thenReturn(0)

		val ex = assertThrows(BizException::class.java) {
			service.refresh("some-refresh-token")
		}
		assertEquals(ApiCodes.UNAUTHORIZED, ex.code)
		verify(jwtService, never()).issueAccessToken(any(), any())
	}

	private fun avatarResource(url: String, createBy: String) =
		com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository.ResourceRow(
			id = "RES1",
			category = com.ljq.nursing.modules.upload.domain.UploadCategories.USER_AVATAR,
			fileName = "a.jpg",
			contentType = "image/jpeg",
			sizeBytes = 10,
			storagePath = "user_avatar/a.jpg",
			url = url,
			wardCode = null,
			sha256 = null,
			createBy = createBy,
			createTime = Instant.now(),
		)

	private fun validClientTime(): String = Instant.now().toEpochMilli().toString()

	private fun adminUser() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "系统管理员",
		reserved = true,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun nurseUser() = LoginUser(
		id = 2,
		empNo = "NNK1W1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("beds:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun qcOfficerUser() = LoginUser(
		id = 3,
		empNo = "Q01",
		name = "质控",
		reserved = false,
		roles = listOf("QC_OFFICER"),
		permissions = listOf("qc:access"),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = 21,
		defaultDeptName = "内科一病区",
	)

	private fun authUser(
		id: Long,
		empNo: String,
		hash: String,
		status: Int = 1,
		reserved: Int = 0,
		defaultDeptId: Long? = null,
		defaultDeptName: String? = null,
		accountRealm: String = "CLINICAL",
	) = AuthUser(
		id = id,
		empNo = empNo,
		name = "护士",
		passwordHash = hash,
		status = status,
		reserved = reserved,
		accountRealm = accountRealm,
		phone = null,
		jobTitle = null,
		email = null,
		avatar = null,
		defaultDeptId = defaultDeptId,
		defaultDeptName = defaultDeptName,
	)

	private fun wardRow(id: Long, code: String, name: String) = DeptJdbcRepository.DeptRow(
		id = id,
		code = code,
		hisCode = null,
		name = name,
		type = "WARD",
		parentId = 10,
		enabled = 1,
		sortOrder = 0,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "超管",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
