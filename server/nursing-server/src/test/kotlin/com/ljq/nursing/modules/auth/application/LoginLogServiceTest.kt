package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.modules.auth.api.dto.LoginLogRowVo
import com.ljq.nursing.modules.auth.infra.LoginLogJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant

class LoginLogServiceTest {
	private val repo = mock<LoginLogJdbcRepository>()
	private val service = LoginLogService(repo)

	@Test
	fun `empty total returns empty page without page query`() {
		whenever(
			repo.count(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull()),
		).thenReturn(0L)
		val page = service.page(null, null, null, null, null, null, PageQuery.of(1, 20))
		assertEquals(0, page.total)
		assertEquals(0, page.list.size)
	}

	@Test
	fun `passes filters and page bounds to repository`() {
		val row = LoginLogRowVo(
			id = 1,
			userId = 2,
			empNo = "ZK001",
			userName = "质控",
			loginTime = Instant.parse("2026-11-02T06:00:00Z"),
			clientIp = "127.0.0.1",
			clientChannel = "QC_APP",
			deviceType = "ANDROID",
			osName = "Android",
			browserName = "Flutter",
			deviceName = null,
			userAgent = "Dart",
		)
		whenever(
			repo.count(eq("ZK"), eq(null), eq("QC_APP"), eq(null), anyOrNull(), anyOrNull()),
		).thenReturn(1L)
		whenever(
			repo.page(eq("ZK"), eq(null), eq("QC_APP"), eq(null), anyOrNull(), anyOrNull(), eq(0), eq(20)),
		).thenReturn(listOf(row))

		val page = service.page("ZK", null, "QC_APP", null, null, null, PageQuery.of(1, 20))
		assertEquals(1, page.total)
		assertEquals("ZK001", page.list.single().empNo)
		verify(repo).page(eq("ZK"), eq(null), eq("QC_APP"), eq(null), anyOrNull(), anyOrNull(), eq(0), eq(20))
	}
}
