package com.ljq.nursing.modules.logretain.application
import com.ljq.nursing.modules.logretain.infra.LogRetainJdbcRepository
import com.ljq.nursing.config.NightJobProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant
import java.time.temporal.ChronoUnit

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LogRetainServiceTest {

	@Mock
	lateinit var repo: LogRetainJdbcRepository

	private lateinit var service: LogRetainService

	@BeforeEach
	fun setUp() {
		service = LogRetainService(
			NightJobProperties(
				logRetain = NightJobProperties.LogRetainTask(retainDays = 30),
				loginLog = NightJobProperties.LoginLogTask(retainDays = 90),
				refreshToken = NightJobProperties.RefreshTokenTask(retainDays = 7),
			),
			repo,
		)
		whenever(repo.deleteInboundOlderThan(any())).thenReturn(0)
		whenever(repo.deleteOutboundOlderThan(any())).thenReturn(0)
		whenever(repo.deleteLoginOlderThan(any())).thenReturn(0)
		whenever(repo.deleteRefreshTokenOlderThan(any())).thenReturn(0)
	}

	@Test
	fun `log retain deletes inbound outbound by same cutoff`() {
		val now = Instant.parse("2026-09-27T10:00:00Z")
		val cutoff = now.minus(30, ChronoUnit.DAYS)
		whenever(repo.deleteInboundOlderThan(eq(cutoff))).thenReturn(5)
		whenever(repo.deleteOutboundOlderThan(eq(cutoff))).thenReturn(4)

		val r = service.retainNow(now)
		assertEquals(5, r.inboundDeleted)
		assertEquals(4, r.outboundDeleted)
	}

	@Test
	fun `login log purges by 90 days not his retainDays`() {
		val now = Instant.parse("2026-09-26T10:00:00Z")
		val cutoff = now.minus(90, ChronoUnit.DAYS)
		whenever(repo.deleteLoginOlderThan(eq(cutoff))).thenReturn(4)

		val r = service.retainNow(now)
		assertEquals(4, r.loginDeleted)
		assertEquals(0, r.inboundDeleted)
	}

	@Test
	fun `disabled login task is skipped`() {
		service = LogRetainService(
			NightJobProperties(loginLog = NightJobProperties.LoginLogTask(enabled = false)),
			repo,
		)
		val r = service.retainNow()
		assertEquals(0, r.loginDeleted)
		verify(repo, never()).deleteLoginOlderThan(any())
	}

	@Test
	fun `refresh token purges by 7 days not login retainDays`() {
		val now = Instant.parse("2026-09-26T10:00:00Z")
		val cutoff = now.minus(7, ChronoUnit.DAYS)
		whenever(repo.deleteRefreshTokenOlderThan(eq(cutoff))).thenReturn(3)

		val r = service.retainNow(now)
		assertEquals(3, r.refreshDeleted)
		assertEquals(0, r.loginDeleted)
	}

	@Test
	fun `disabled refresh token task is skipped`() {
		service = LogRetainService(
			NightJobProperties(refreshToken = NightJobProperties.RefreshTokenTask(enabled = false)),
			repo,
		)
		val r = service.retainNow()
		assertEquals(0, r.refreshDeleted)
		verify(repo, never()).deleteRefreshTokenOlderThan(any())
	}
}
