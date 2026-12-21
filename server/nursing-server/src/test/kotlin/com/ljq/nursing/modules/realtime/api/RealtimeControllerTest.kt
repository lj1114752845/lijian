package com.ljq.nursing.modules.realtime.api

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimeConnectionIds
import com.ljq.nursing.modules.realtime.application.WardRealtimeHub
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RealtimeControllerTest {

	@Mock lateinit var hub: WardRealtimeHub
	@Mock lateinit var beds: BedJdbcRepository
	@Mock lateinit var request: HttpServletRequest
	private lateinit var controller: RealtimeController

	@AfterEach
	fun clearSecurity() {
		SecurityContextHolder.clearContext()
	}

	@Test
	fun `multi ward stream queries enabled wards once and does not fall back to jti`() {
		login(user(wards = listOf("W1", "W2"), depts = listOf("D1"), jti = "shared-jti"))
		controller = RealtimeController(hub, beds)
		whenever(beds.findEnabledWards()).thenReturn(
			listOf(
				ward(1, "W1", "H1"),
				ward(2, "W2", "H2", parentCode = "D1"),
			),
		)

		val emitter = controller.stream(null, "H1,W2,h1", request)

		verify(beds, times(1)).findEnabledWards()
		verify(hub).subscribe(eq("W1"), eq(emitter), isNull())
		verify(hub).subscribe(eq("H1"), eq(emitter), isNull())
		verify(hub).subscribe(eq("W2"), eq(emitter), isNull())
		verify(hub).subscribe(eq("H2"), eq(emitter), isNull())
		verifyNoMoreInteractions(hub)
	}

	@Test
	fun `stream uses normalized request connection id when header exists`() {
		login(user(wards = listOf("W1"), depts = emptyList(), jti = "shared-jti"))
		controller = RealtimeController(hub, beds)
		whenever(beds.findEnabledWards()).thenReturn(listOf(ward(1, "W1", null)))
		whenever(request.getHeader(RealtimeConnectionIds.HEADER)).thenReturn("  tab-2  ")

		val emitter = controller.stream("W1", null, request)

		verify(hub).subscribe(eq("W1"), eq(emitter), eq("tab-2"))
	}

	@Test
	fun `out of scope ward is rejected before any subscription`() {
		login(user(wards = listOf("W1"), depts = emptyList(), jti = null))
		controller = RealtimeController(hub, beds)
		whenever(beds.findEnabledWards()).thenReturn(listOf(ward(1, "W1", null)))

		val error = assertThrows(BizException::class.java) {
			controller.stream("W9", null, request)
		}

		assertEquals(403, error.code)
		verify(beds, times(1)).findEnabledWards()
		verifyNoInteractions(hub)
	}

	private fun login(value: LoginUser) {
		val context = SecurityContextHolder.createEmptyContext()
		context.authentication = UsernamePasswordAuthenticationToken(value, null, emptyList())
		SecurityContextHolder.setContext(context)
	}

	private fun user(wards: List<String>, depts: List<String>, jti: String?) = LoginUser(
		id = 1, empNo = "N1", name = "护士", reserved = false, roles = emptyList(),
		permissions = emptyList(), dataScope = DataScope(false, wards, depts),
		defaultDeptId = null, defaultDeptName = null, accessTokenId = jti,
	)

	private fun ward(id: Long, code: String, hisCode: String?, parentCode: String? = null) =
		BedJdbcRepository.WardRow(
			id = id, code = code, hisCode = hisCode, name = code,
			parentId = null, parentCode = parentCode, parentName = null,
		)
}
