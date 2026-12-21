package com.ljq.nursing.modules.user.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.user.api.dto.CreatePermissionRequest
import com.ljq.nursing.modules.user.api.dto.CreateRoleRequest
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.auth.application.LoginUserCache
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.PermissionDomains
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

/**
 * RbacService：角色/权限关键校验（内置保护、越权授权、绑定约束）。
 * 直接测 Service，不启 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RbacServiceTest {

	@Mock
	lateinit var rbac: RbacJdbcRepository

	@Mock
	lateinit var loginUserCache: LoginUserCache

	lateinit var service: RbacService

	@BeforeEach
	fun setUp() {
		service = RbacService(rbac, loginUserCache)
	}

	@Test
	fun `createRole rejects duplicate code`() {
		whenever(rbac.roleExistsByCode("NURSE")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.createRole(CreateRoleRequest(code = "NURSE", name = "护士"), adminUser())
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("角色编码已存在", ex.message)
		verify(rbac, never()).insertRole(any(), any(), any(), any(), anyOrNull(), any())
	}

	@Test
	fun `createRole succeeds`() {
		whenever(rbac.roleExistsByCode("WARD_HEAD")).thenReturn(false)
		whenever(rbac.insertRole(any(), any(), any(), any(), anyOrNull(), any())).thenReturn(9L)

		val id = service.createRole(
			CreateRoleRequest(
				code = "WARD_HEAD",
				name = "护士长",
				domain = "CLINICAL",
				sortOrder = 2,
				remark = " ",
			),
			adminUser(),
		)

		assertEquals(9L, id)
		verify(rbac).insertRole(eq("WARD_HEAD"), eq("护士长"), eq("CLINICAL"), eq(2), eq(null), any())
	}

	@Test
	fun `updateRoleStatus rejects reserved ADMIN role`() {
		whenever(rbac.findRoleById(1)).thenReturn(roleRow(1, "ADMIN", "系统管理员", reserved = 1))

		val ex = assertThrows(BizException::class.java) {
			service.updateRoleStatus(1, 0, adminUser())
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("内置角色不允许此操作", ex.message)
		verify(rbac, never()).updateRoleStatus(any(), any(), any())
	}

	@Test
	fun `updateRolePermissions rejects granting codes operator lacks`() {
		whenever(rbac.findRoleById(5)).thenReturn(roleRow(5, "NURSE", "护士", reserved = 0))
		whenever(rbac.countPermissions(listOf(10L, 20L))).thenReturn(2L)
		whenever(rbac.permissionCodesByIds(listOf(10L, 20L))).thenReturn(
			listOf("beds:view", "plat:access"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.updateRolePermissions(5, listOf(10L, 20L), nurseManager())
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("不能授予本人没有的权限：plat:access", ex.message)
		verify(rbac, never()).replaceRolePermissions(any(), any(), any())
	}

	@Test
	fun `deleteRole rejects when users are bound`() {
		whenever(rbac.findRoleById(5)).thenReturn(roleRow(5, "NURSE", "护士", reserved = 0))
		whenever(rbac.roleUserCount(5)).thenReturn(3L)

		val ex = assertThrows(BizException::class.java) {
			service.deleteRole(5)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("角色已绑定账号，不能删除", ex.message)
		verify(rbac, never()).deleteRole(any())
	}

	@Test
	fun `createPermission rejects invalid type`() {
		whenever(rbac.permissionExistsByCode("custom:x")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.createPermission(
				CreatePermissionRequest(
					code = "custom:x",
					name = "自定义",
					domain = PermissionDomains.CLINICAL,
					type = 9,
				),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("权限类型不正确", ex.message)
		verify(rbac, never()).insertPermission(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
		)
	}

	@Test
	fun `createPermission rejects invalid domain`() {
		whenever(rbac.permissionExistsByCode("custom:x")).thenReturn(false)

		val ex = assertThrows(BizException::class.java) {
			service.createPermission(
				CreatePermissionRequest(code = "custom:x", name = "自定义", domain = "OTHER", type = 1),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("业务域不正确，应为 CLINICAL、QC 或 PLAT", ex.message)
		verify(rbac, never()).insertPermission(
			any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
		)
	}

	@Test
	fun `createPermission rejects parent from other domain`() {
		whenever(rbac.permissionExistsByCode("qc:x")).thenReturn(false)
		whenever(rbac.findPermissionById(10)).thenReturn(
			permRow(10, "beds:view", "床位卡", domain = PermissionDomains.CLINICAL),
		)

		val ex = assertThrows(BizException::class.java) {
			service.createPermission(
				CreatePermissionRequest(
					code = "qc:x",
					name = "质控项",
					domain = PermissionDomains.QC,
					type = 2,
					parentId = 10,
				),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("父权限业务域须一致", ex.message)
	}

	@Test
	fun `deletePermission rejects built-in permission code`() {
		whenever(rbac.findPermissionById(3)).thenReturn(
			permRow(3, PermissionCodes.BEDS_VIEW, "床位查看"),
		)

		val ex = assertThrows(BizException::class.java) {
			service.deletePermission(3)
		}

		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		assertEquals("内置权限点不允许删除", ex.message)
		verify(rbac, never()).deletePermission(any())
	}

	@Test
	fun `updatePermissionStatus allows disabling built-in permission`() {
		whenever(rbac.findPermissionById(3)).thenReturn(
			permRow(3, PermissionCodes.BEDS_VIEW, "床位卡"),
		)

		service.updatePermissionStatus(3, 0, adminUser())

		verify(rbac).updatePermissionStatus(eq(3L), eq(0), any())
		verify(loginUserCache).invalidateAll()
	}

	@Test
	fun `updateRolePermissions by admin replaces bindings`() {
		whenever(rbac.findRoleById(5)).thenReturn(roleRow(5, "NURSE", "护士", reserved = 0))
		whenever(rbac.countPermissions(listOf(10L))).thenReturn(1L)

		service.updateRolePermissions(5, listOf(10L), adminUser())

		verify(rbac).replaceRolePermissions(eq(5L), eq(listOf(10L)), any())
	}

	private fun adminUser() = LoginUser(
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

	private fun nurseManager() = LoginUser(
		id = 8,
		empNo = "NNK1W8",
		name = "护士长",
		reserved = false,
		roles = listOf("WARD_HEAD"),
		permissions = listOf("beds:view"),
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = 21,
		defaultDeptName = "内科一病区",
	)

	private fun roleRow(
		id: Long,
		code: String,
		name: String,
		reserved: Int,
	) = RbacJdbcRepository.RoleRow(
		id = id,
		code = code,
		name = name,
		domain = "CLINICAL",
		enabled = 1,
		reserved = reserved,
		sortOrder = 0,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createName = "超管",
		updateTime = null,
		updateName = null,
	)

	private fun permRow(
		id: Long,
		code: String,
		name: String,
		domain: String = PermissionDomains.CLINICAL,
	) = RbacJdbcRepository.PermRow(
		id = id,
		code = code,
		name = name,
		domain = domain,
		type = 2,
		parentId = null,
		path = null,
		icon = null,
		sortOrder = 0,
		enabled = 1,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createName = "超管",
		updateTime = null,
		updateName = null,
	)
}
