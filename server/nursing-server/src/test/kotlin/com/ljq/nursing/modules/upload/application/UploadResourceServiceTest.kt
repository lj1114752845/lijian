package com.ljq.nursing.modules.upload.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.UploadProperties
import com.ljq.nursing.modules.upload.domain.UploadCategories
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile
import java.nio.file.Path
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UploadResourceServiceTest {

	@Mock
	lateinit var resources: UploadResourceJdbcRepository

	@TempDir
	lateinit var tempDir: Path

	lateinit var service: UploadResourceService

	@BeforeEach
	fun setUp() {
		val props = UploadProperties(dir = tempDir.toString())
		service = UploadResourceService(resources, props)
	}

	@Test
	fun `upload rejects unknown category`() {
		val ex = assertThrows(BizException::class.java) {
			service.upload(nurse(), "QC_ATTACH", tinyJpeg())
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(resources, never()).insert(
			any(), any(), any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `upload dash edu forbidden without edu manage`() {
		val ex = assertThrows(BizException::class.java) {
			service.upload(nurse(permissions = listOf(PermissionCodes.DASH_VIEW)), UploadCategories.DASH_EDU, tinyJpeg())
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `upload avatar success writes file and inserts row`() {
		val file = tinyJpeg()
		whenever(resources.findById(any())).thenAnswer { inv ->
			val id = inv.getArgument<String>(0)
			UploadResourceJdbcRepository.ResourceRow(
				id = id,
				category = UploadCategories.USER_AVATAR,
				fileName = "a.jpg",
				contentType = "image/jpeg",
				sizeBytes = file.size,
				storagePath = "user_avatar/x/$id.jpg",
				url = "/uploads/user_avatar/x/$id.jpg",
				wardCode = null,
				sha256 = "abc",
				createBy = "NNK1W1",
				createTime = Instant.now(),
			)
		}

		val vo = service.upload(nurse(), UploadCategories.USER_AVATAR, file)

		assertEquals(UploadCategories.USER_AVATAR, vo.category)
		verify(resources).insert(
			any(),
			eq(UploadCategories.USER_AVATAR),
			eq("a.jpg"),
			eq("image/jpeg"),
			eq(file.size),
			argThat { matches(Regex("""\d{8}/\d{14}[0-9a-f]{6}\.jpg""")) },
			argThat { matches(Regex("""/uploads/\d{8}/\d{14}[0-9a-f]{6}\.jpg""")) },
			anyOrNull(),
			anyOrNull(),
			any(),
		)
	}

	@Test
	fun `delete avatar by other user is forbidden`() {
		whenever(resources.findById("rid1")).thenReturn(
			UploadResourceJdbcRepository.ResourceRow(
				id = "rid1",
				category = UploadCategories.USER_AVATAR,
				fileName = "a.jpg",
				contentType = "image/jpeg",
				sizeBytes = 10,
				storagePath = "user_avatar/a.jpg",
				url = "/uploads/user_avatar/a.jpg",
				wardCode = null,
				sha256 = null,
				createBy = "OTHER",
				createTime = Instant.now(),
			),
		)

		val ex = assertThrows(BizException::class.java) {
			service.delete(nurse(), "rid1")
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
		verify(resources, never()).deleteById(any())
	}

	@Test
	fun `list dash edu forbidden without permission`() {
		val ex = assertThrows(BizException::class.java) {
			service.list(nurse(permissions = listOf("beds:view")), UploadCategories.DASH_EDU, null)
		}
		assertEquals(ApiCodes.FORBIDDEN, ex.code)
	}

	@Test
	fun `list dash edu ok with dash view`() {
		whenever(resources.listByCategory(UploadCategories.DASH_EDU, null)).thenReturn(emptyList())
		val list = service.list(
			nurse(permissions = listOf(PermissionCodes.DASH_VIEW)),
			UploadCategories.DASH_EDU,
			null,
		)
		assertTrue(list.isEmpty())
	}

	@Test
	fun `list dash edu ok with edu manage`() {
		whenever(resources.listByCategory(UploadCategories.DASH_EDU, null)).thenReturn(emptyList())
		val list = service.list(
			nurse(permissions = listOf(PermissionCodes.EDU_MANAGE)),
			UploadCategories.DASH_EDU,
			null,
		)
		assertTrue(list.isEmpty())
	}

	@Test
	fun `deleteOwnedAvatarByUrl removes own avatar row and file`() {
		val file = tempDir.resolve("user_avatar/old.jpg")
		java.nio.file.Files.createDirectories(file.parent)
		java.nio.file.Files.write(file, ByteArray(4) { 1 })
		whenever(resources.findByUrl("/uploads/user_avatar/old.jpg")).thenReturn(
			resourceRow(url = "/uploads/user_avatar/old.jpg", storagePath = "user_avatar/old.jpg", createBy = "NNK1W1"),
		)

		service.deleteOwnedAvatarByUrl("NNK1W1", "/uploads/user_avatar/old.jpg")

		verify(resources).deleteById("rid1")
		assertTrue(!java.nio.file.Files.exists(file))
	}

	@Test
	fun `deleteOwnedAvatarByUrl keeps resource of another user`() {
		whenever(resources.findByUrl("/uploads/user_avatar/old.jpg")).thenReturn(
			resourceRow(url = "/uploads/user_avatar/old.jpg", storagePath = "user_avatar/old.jpg", createBy = "OTHER"),
		)

		service.deleteOwnedAvatarByUrl("NNK1W1", "/uploads/user_avatar/old.jpg")

		verify(resources, never()).deleteById(any())
	}

	@Test
	fun `deleteOwnedAvatarByUrl keeps non avatar resource`() {
		whenever(resources.findByUrl("/uploads/qc_adverse_photo/e.jpg")).thenReturn(
			resourceRow(
				url = "/uploads/qc_adverse_photo/e.jpg",
				storagePath = "qc_adverse_photo/e.jpg",
				createBy = "NNK1W1",
				category = UploadCategories.QC_ADVERSE_PHOTO,
			),
		)

		service.deleteOwnedAvatarByUrl("NNK1W1", "/uploads/qc_adverse_photo/e.jpg")

		verify(resources, never()).deleteById(any())
	}

	@Test
	fun `findAvatarResourceOrNull returns only own avatar`() {
		whenever(resources.findByUrl("/uploads/user_avatar/a.jpg")).thenReturn(
			resourceRow(url = "/uploads/user_avatar/a.jpg", storagePath = "user_avatar/a.jpg", createBy = "NNK1W1"),
		)
		assertTrue(service.findAvatarResourceOrNull("NNK1W1", "/uploads/user_avatar/a.jpg") != null)
		assertTrue(service.findAvatarResourceOrNull("OTHER", "/uploads/user_avatar/a.jpg") == null)
	}

	@Test
	fun `findAvatarResourceOrNull rejects non avatar category`() {
		whenever(resources.findByUrl("/uploads/qc_adverse_photo/e.jpg")).thenReturn(
			resourceRow(
				url = "/uploads/qc_adverse_photo/e.jpg",
				storagePath = "qc_adverse_photo/e.jpg",
				createBy = "NNK1W1",
				category = UploadCategories.QC_ADVERSE_PHOTO,
			),
		)
		assertTrue(service.findAvatarResourceOrNull("NNK1W1", "/uploads/qc_adverse_photo/e.jpg") == null)
	}

	private fun resourceRow(
		url: String,
		storagePath: String,
		createBy: String,
		category: String = UploadCategories.USER_AVATAR,
	) = UploadResourceJdbcRepository.ResourceRow(
		id = "rid1",
		category = category,
		fileName = "a.jpg",
		contentType = "image/jpeg",
		sizeBytes = 10,
		storagePath = storagePath,
		url = url,
		wardCode = null,
		sha256 = null,
		createBy = createBy,
		createTime = Instant.now(),
	)

	private fun tinyJpeg() = MockMultipartFile(
		"file",
		"a.jpg",
		"image/jpeg",
		ByteArray(32) { 1 },
	)

	private fun nurse(permissions: List<String> = listOf("beds:view")) = LoginUser(
		id = 2,
		empNo = "NNK1W1",
		name = "护士",
		reserved = false,
		roles = listOf("NURSE"),
		permissions = permissions,
		dataScope = DataScope(all = false, wards = listOf("NK1W"), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)
}
