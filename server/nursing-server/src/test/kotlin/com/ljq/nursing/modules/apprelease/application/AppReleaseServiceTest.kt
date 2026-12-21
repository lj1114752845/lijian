package com.ljq.nursing.modules.apprelease.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.apprelease.api.dto.UpsertAppReleaseRequest
import com.ljq.nursing.modules.apprelease.domain.AppReleaseIds
import com.ljq.nursing.modules.apprelease.infra.AppReleaseJdbcRepository
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.dao.DuplicateKeyException
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppReleaseServiceTest {

	@Mock
	lateinit var repo: AppReleaseJdbcRepository

	lateinit var service: AppReleaseService

	@BeforeEach
	fun setUp() {
		service = AppReleaseService(repo)
	}

	@Test
	fun `list requires plat access`() {
		val ex = assertThrows(BizException::class.java) {
			service.list(nurse())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(repo, never()).listAll()
	}

	@Test
	fun `latest returns published vo`() {
		whenever(repo.findLatestPublished(AppReleaseIds.MOBILE_NURSING, AppReleaseIds.PLATFORM_ANDROID))
			.thenReturn(row(published = 1))

		val vo = service.latest(AppReleaseIds.MOBILE_NURSING, "android")!!
		assertEquals("1.0.0", vo.versionName)
		assertEquals(10, vo.versionCode)
		assertEquals("/uploads/app/a.apk", vo.apkUrl)
	}

	@Test
	fun `latest null when no published`() {
		whenever(repo.findLatestPublished(any(), any())).thenReturn(null)
		assertNull(service.latest(AppReleaseIds.MOB_NUR_QC, null))
	}

	@Test
	fun `latest rejects bad appId`() {
		val ex = assertThrows(BizException::class.java) {
			service.latest("unknown_app", "ANDROID")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `create inserts when plat user`() {
		whenever(
			repo.insert(any(), any(), any(), any(), any(), any(), anyOrNull(), any(), any()),
		).thenReturn(99L)

		val id = service.create(
			plat(),
			UpsertAppReleaseRequest(
				appId = AppReleaseIds.MOBILE_NURSING,
				platform = "ANDROID",
				versionName = "1.0.1",
				versionCode = 11,
				apkUrl = "/uploads/app/b.apk",
				publish = false,
			),
		)
		assertEquals(99L, id)
	}

	@Test
	fun `create maps duplicate key to conflict`() {
		whenever(
			repo.insert(any(), any(), any(), any(), any(), any(), anyOrNull(), any(), any()),
		).thenThrow(DuplicateKeyException("dup"))

		val ex = assertThrows(BizException::class.java) {
			service.create(
				plat(),
				UpsertAppReleaseRequest(
					appId = AppReleaseIds.MOBILE_NURSING,
					versionName = "1.0.1",
					versionCode = 11,
					apkUrl = "/uploads/app/b.apk",
				),
			)
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
	}

	@Test
	fun `create rejects apk outside uploads`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(
				plat(),
				UpsertAppReleaseRequest(
					appId = AppReleaseIds.MOBILE_NURSING,
					versionName = "1.0.1",
					versionCode = 11,
					apkUrl = "https://evil/a.apk",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).insert(any(), any(), any(), any(), any(), any(), anyOrNull(), any(), any())
	}

	@Test
	fun `publish rejects blank apk`() {
		whenever(repo.findById(1L)).thenReturn(row(apkUrl = "", published = 0))
		val ex = assertThrows(BizException::class.java) {
			service.publish(plat(), 1L, true)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(repo, never()).setPublished(any(), any(), any())
	}

	@Test
	fun `update rejects versionCode change`() {
		whenever(repo.findById(1L)).thenReturn(row(versionCode = 10))
		val ex = assertThrows(BizException::class.java) {
			service.update(
				plat(),
				1L,
				UpsertAppReleaseRequest(
					appId = AppReleaseIds.MOBILE_NURSING,
					versionName = "1.0.1",
					versionCode = 12,
					apkUrl = "/uploads/app/a.apk",
				),
			)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `delete removes existing row`() {
		whenever(repo.findById(1L)).thenReturn(row())
		service.delete(plat(), 1L)
		verify(repo).delete(eq(1L))
	}

	private fun plat() = LoginUser(
		id = 1L,
		empNo = "P01",
		name = "平台",
		reserved = false,
		roles = listOf("PLAT"),
		permissions = listOf(PermissionCodes.PLAT_ACCESS),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun nurse() = LoginUser(
		id = 2L,
		empNo = "N01",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = emptyList(),
		dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	private fun row(
		versionCode: Int = 10,
		apkUrl: String = "/uploads/app/a.apk",
		published: Int = 1,
	) = AppReleaseJdbcRepository.Row(
		id = 1L,
		appId = AppReleaseIds.MOBILE_NURSING,
		platform = AppReleaseIds.PLATFORM_ANDROID,
		versionName = "1.0.0",
		versionCode = versionCode,
		forceUpdate = 0,
		apkUrl = apkUrl,
		changelog = "fix",
		published = published,
		publishedAt = Instant.parse("2026-10-20T08:00:00Z"),
		createTime = Instant.parse("2026-10-20T08:00:00Z"),
		createBy = "P01",
		createName = "平台",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
