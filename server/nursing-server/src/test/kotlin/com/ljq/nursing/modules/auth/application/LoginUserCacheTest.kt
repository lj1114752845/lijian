package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
class LoginUserCacheTest {

	@Mock
	lateinit var authService: AuthService

	lateinit var cache: LoginUserCache

	@BeforeEach
	fun setUp() {
		cache = LoginUserCache(authService)
	}

	@Test
	fun `second get reuses cache without second loadLoginUser`() {
		whenever(authService.loadLoginUser(1L, "E01")).thenReturn(user(1L, "E01"))
		val a = cache.get(1L, "E01")
		val b = cache.get(1L, "E01")
		assertEquals("护士甲", a.name)
		assertEquals(a.name, b.name)
		assertEquals(1, cache.size())
		verify(authService, times(1)).loadLoginUser(1L, "E01")
	}

	@Test
	fun `invalidate forces reload on next get`() {
		whenever(authService.loadLoginUser(1L, "E01")).thenReturn(user(1L, "E01"))
		cache.get(1L, "E01")
		cache.invalidate(1L)
		assertEquals(0, cache.size())
		cache.get(1L, "E01")
		verify(authService, times(2)).loadLoginUser(1L, "E01")
	}

	@Test
	fun `empNo mismatch bypasses stale entry and reloads`() {
		whenever(authService.loadLoginUser(1L, "E01")).thenReturn(user(1L, "E01"))
		whenever(authService.loadLoginUser(1L, "E02")).thenReturn(user(1L, "E02", name = "乙"))
		cache.get(1L, "E01")
		val other = cache.get(1L, "E02")
		assertEquals("乙", other.name)
		verify(authService).loadLoginUser(1L, "E01")
		verify(authService).loadLoginUser(1L, "E02")
	}

	private fun user(id: Long, empNo: String, name: String = "护士甲") = LoginUser(
		id = id,
		empNo = empNo,
		name = name,
		reserved = false,
		roles = listOf("NURSE"),
		permissions = listOf("clinical:task"),
		dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
