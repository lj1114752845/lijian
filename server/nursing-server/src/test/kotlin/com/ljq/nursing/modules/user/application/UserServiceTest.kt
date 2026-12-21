package com.ljq.nursing.modules.user.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.auth.infra.RefreshTokenJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.user.api.dto.CreateUserRequest
import com.ljq.nursing.modules.user.api.dto.UpdateUserProfileRequest
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.modules.auth.application.LoginUserCache
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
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
 * UserService：账号创建/停用/资料范围校验/重置密码。测业务函数，不发 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceTest {

	@Mock
	lateinit var users: UserJdbcRepository

	@Mock
	lateinit var depts: DeptJdbcRepository

	@Mock
	lateinit var rbac: RbacJdbcRepository

	@Mock
	lateinit var passwordEncoder: PasswordEncoder

	@Mock
	lateinit var refreshTokens: RefreshTokenJdbcRepository

	@Mock
	lateinit var loginUserCache: LoginUserCache

	lateinit var service: UserService

	private val wardNk1 = dept(11, "NK1W", "WARD", null)
	private val wardNk2 = dept(12, "NK2W", "WARD", null)

	@BeforeEach
	fun setUp() {
		service = UserService(users, depts, rbac, passwordEncoder, refreshTokens, loginUserCache)
		whenever(passwordEncoder.encode(any())).thenReturn("hash")
		whenever(depts.findEnabled()).thenReturn(listOf(wardNk1, wardNk2))
		whenever(depts.findById(11)).thenReturn(wardNk1)
		whenever(depts.findById(12)).thenReturn(wardNk2)
	}

	@Test
	fun `create rejects duplicate empNo`() {
		whenever(users.existsByEmpNo("N001")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateUserRequest(
					empNo = "N001",
					name = "张三",
					accountRealm = "CLINICAL",
					roleIds = emptyList(),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		verify(users, never()).insert(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `create rejects granting roles beyond operator permissions`() {
		whenever(users.existsByEmpNo("N002")).thenReturn(false)
		whenever(users.countRoles(listOf(9L))).thenReturn(1L)
		whenever(rbac.permissionCodesByRole()).thenReturn(mapOf(9L to listOf("plat:access", "beds:view")))

		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage", "plat:access"),
			wards = listOf("NK1W"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateUserRequest(
					empNo = "N002",
					name = "李四",
					accountRealm = "CLINICAL",
					defaultDeptId = 11,
					roleIds = listOf(9L),
				),
				nurse,
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("不能授予"))
	}

	@Test
	fun `create clinical requires ward`() {
		whenever(users.existsByEmpNo("N010")).thenReturn(false)
		whenever(users.countRoles(emptyList())).thenReturn(0L)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateUserRequest(
					empNo = "N010",
					name = "无病区",
					accountRealm = "CLINICAL",
					defaultDeptId = null,
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("必须关联病区"))
		verify(users, never()).insert(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `create rejects ward outside operator scope`() {
		whenever(users.existsByEmpNo("N011")).thenReturn(false)
		whenever(users.countRoles(emptyList())).thenReturn(0L)
		whenever(depts.findEnabled()).thenReturn(listOf(wardNk1, wardNk2))
		whenever(depts.findById(12)).thenReturn(wardNk2)

		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage"),
			wards = listOf("NK1W"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateUserRequest(
					empNo = "N011",
					name = "越权",
					accountRealm = "CLINICAL",
					defaultDeptId = 12,
				),
				nurse,
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("本人所属病区"))
		verify(users, never()).insert(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `create succeeds for admin`() {
		whenever(users.existsByEmpNo("N003")).thenReturn(false)
		whenever(users.countRoles(emptyList())).thenReturn(0L)
		whenever(
			users.insert(any(), any(), any(), any(), any(), any(), any(), any()),
		).thenReturn(100L)

		val id = service.create(
			CreateUserRequest(
				empNo = "N003",
				name = "王五",
				accountRealm = "CLINICAL",
				defaultDeptId = 11,
			),
			admin(),
		)
		assertEquals(100L, id)
		verify(passwordEncoder).encode("N003@0315")
		verify(users).replaceRoles(eq(100L), eq(emptyList()), any())
		verify(users).replaceScopes(eq(100L), eq(listOf("WARD" to "NK1W")), any())
	}

	@Test
	fun `updateStatus rejects reserved admin`() {
		whenever(users.findById(1L)).thenReturn(
			userRow(1, "Admin", "系统管理员", reserved = 1),
		)

		val ex = assertThrows(BizException::class.java) {
			service.updateStatus(1L, 0, admin())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(users, never()).updateStatus(any(), any(), any(), any(), any())
	}

	@Test
	fun `updateStatus rejects invalid status`() {
		val ex = assertThrows(BizException::class.java) {
			service.updateStatus(2L, 3, admin())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `updateRoles rejects self modification`() {
		val op = admin().copy(id = 5L)
		val ex = assertThrows(BizException::class.java) {
			service.updateRoles(5L, listOf(1L), op)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("不能修改本人权限"))
	}

	@Test
	fun `updateProfile rejects default ward outside scopes`() {
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))
		whenever(users.userIntersectsDeptIds(eq(8L), any())).thenReturn(true)

		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage"),
			wards = listOf("NK1W", "NK2W"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.updateProfile(
				8L,
				UpdateUserProfileRequest(
					name = "赵六",
					defaultDeptId = 12,
					scopeDeptIds = listOf(11L),
				),
				nurse,
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("默认病区"))
	}

	@Test
	fun `updateProfile clinical rejects empty scopes`() {
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))
		whenever(users.userIntersectsDeptIds(eq(8L), any())).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.updateProfile(
				8L,
				UpdateUserProfileRequest(name = "赵六", defaultDeptId = null, scopeDeptIds = emptyList()),
				admin(),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("至少一个病区"))
	}

	@Test
	fun `updateProfile preserves unmanageable ward scopes`() {
		// 07a-H3：目标账号关联 NK1W(11)+NK2W(12)，操作者仅管 NK1W；
		// 提交 [11] 不得删掉不可管的 NK2W，最终应为 [12,11]（preserved+granted）。
		val wardNk3 = dept(13, "NK3W", "WARD", null)
		whenever(depts.findEnabled()).thenReturn(listOf(wardNk1, wardNk2, wardNk3))
		whenever(depts.findById(13)).thenReturn(wardNk3)
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))
		whenever(users.userIntersectsDeptIds(eq(8L), any())).thenReturn(true)
		whenever(users.scopeCodesByUserIds(listOf(8L))).thenReturn(mapOf(8L to listOf("NK1W", "NK2W")))
		whenever(users.scopeCodesByUser()).thenReturn(mapOf(8L to listOf("NK1W", "NK2W")))

		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage"),
			wards = listOf("NK1W"),
		)
		service.updateProfile(
			8L,
			UpdateUserProfileRequest(name = "赵六", defaultDeptId = 11, scopeDeptIds = listOf(11L)),
			nurse,
		)
		// replaceScopes 收到的最终关联须含不可管的 NK2W
		val captor = org.mockito.kotlin.argumentCaptor<List<Pair<String, String>>>()
		verify(users).replaceScopes(eq(8L), captor.capture(), any())
		val codes = captor.firstValue.map { it.second }
		assertTrue(codes.contains("NK2W"), "不可管病区 NK2W 被静默删除：$codes")
		assertTrue(codes.contains("NK1W"), "可管病区 NK1W 应保留：$codes")
	}

	@Test
	fun `list qc ignores ward filters`() {
		whenever(users.countAll(isNull(), isNull(), isNull(), eq("QC"), isNull(), eq(false), isNull())).thenReturn(0L)

		val page = service.list(
			"QC",
			deptId = 11L,
			wardId = 12L,
			name = null,
			pageQuery = PageQuery.of(1, 20),
			operator = admin(),
			noWardScope = true,
		)
		assertTrue(page.list.isEmpty())
		verify(users).countAll(isNull(), isNull(), isNull(), eq("QC"), isNull(), eq(false), isNull())
	}

	@Test
	fun `list with empty manageable scope returns empty`() {
		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage"),
			wards = emptyList(),
		)
		whenever(users.countAll(any(), any(), any(), any(), eq(emptySet()), any(), any())).thenReturn(0L)

		val page = service.list("CLINICAL", null, null, null, PageQuery.of(1, 20), nurse)
		assertTrue(page.list.isEmpty())
		assertEquals(0L, page.total)
	}

	@Test
	fun `updateRoles rejects reserved ADMIN role`() {
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))
		whenever(users.userIntersectsDeptIds(eq(8L), any())).thenReturn(true)
		whenever(users.countRoles(listOf(1L))).thenReturn(1L)
		whenever(rbac.findRoleById(1L)).thenReturn(adminRoleRow())

		val ex = assertThrows(BizException::class.java) {
			service.updateRoles(8L, listOf(1L), admin())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("不允许绑定系统管理员角色"))
		verify(users, never()).replaceRoles(any(), any(), any())
	}

	@Test
	fun `create rejects reserved ADMIN role`() {
		whenever(users.existsByEmpNo("N009")).thenReturn(false)
		whenever(users.countRoles(listOf(1L))).thenReturn(1L)
		whenever(rbac.findRoleById(1L)).thenReturn(adminRoleRow())

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateUserRequest(
					empNo = "N009",
					name = "钱七",
					accountRealm = "CLINICAL",
					defaultDeptId = 11,
					roleIds = listOf(1L),
				),
				admin(),
			)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertTrue(ex.message!!.contains("不允许绑定系统管理员角色"))
		verify(users, never()).insert(any(), any(), any(), any(), any(), any(), any(), any())
	}

	@Test
	fun `resetPassword succeeds and revokes refresh tokens`() {
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))

		service.resetPassword(8L, admin())

		verify(passwordEncoder).encode("N008@0315")
		verify(users).updatePasswordHash(eq(8L), eq("hash"), any())
		verify(refreshTokens).revokeAllForUser(eq(8L), any())
	}

	@Test
	fun `resetPassword rejects reserved admin`() {
		whenever(users.findById(1L)).thenReturn(userRow(1, "Admin", "系统管理员", reserved = 1))

		val ex = assertThrows(BizException::class.java) {
			service.resetPassword(1L, admin())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(users, never()).updatePasswordHash(any(), any(), any())
		verify(refreshTokens, never()).revokeAllForUser(any(), any())
	}

	@Test
	fun `resetPassword rejects out of scope operator`() {
		whenever(users.findById(8L)).thenReturn(userRow(8, "N008", "赵六", reserved = 0))
		whenever(users.userIntersectsDeptIds(eq(8L), any())).thenReturn(false)

		val nurse = operator(
			reserved = false,
			permissions = listOf("clinical:user:manage"),
			wards = listOf("NK1W"),
		)
		val ex = assertThrows(BizException::class.java) {
			service.resetPassword(8L, nurse)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(users, never()).updatePasswordHash(any(), any(), any())
	}

	private fun adminRoleRow() =
		RbacJdbcRepository.RoleRow(
			id = 1,
			code = "ADMIN",
			name = "系统管理员",
			domain = "PLAT",
			enabled = 1,
			reserved = 1,
			sortOrder = 90,
			remark = null,
			createTime = null,
			createName = null,
			updateTime = null,
			updateName = null,
		)

	private fun admin() = LoginUser(
		id = 1,
		empNo = "Admin",
		name = "超管",
		reserved = true,
		roles = listOf("ADMIN"),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun operator(
		reserved: Boolean,
		permissions: List<String>,
		wards: List<String>,
	) = LoginUser(
		id = 2,
		empNo = "HN001",
		name = "护士长",
		reserved = reserved,
		roles = listOf("HEAD"),
		permissions = permissions,
		dataScope = DataScope(all = false, wards = wards, depts = emptyList()),
		defaultDeptId = 11,
		defaultDeptName = "内科一病区",
	)

	private fun dept(id: Long, code: String, type: String, parentId: Long?) =
		DeptJdbcRepository.DeptRow(
			id = id,
			code = code,
			hisCode = null,
			name = code,
			type = type,
			parentId = parentId,
			enabled = 1,
			sortOrder = 10,
			remark = null,
			createTime = null,
			createBy = null,
			createName = null,
			updateTime = null,
			updateBy = null,
			updateName = null,
		)

	private fun userRow(id: Long, empNo: String, name: String, reserved: Int) =
		UserJdbcRepository.UserRow(
			id = id,
			empNo = empNo,
			name = name,
			status = 1,
			reserved = reserved,
			accountRealm = "CLINICAL",
			defaultDeptId = 11,
			defaultDeptName = "内科一病区",
			lastLoginTime = null,
			createTime = Instant.parse("2026-01-01T00:00:00Z"),
			createName = "系统",
			updateTime = null,
			updateName = null,
		)
}
