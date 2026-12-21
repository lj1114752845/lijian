package com.ljq.nursing.modules.metadata.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.metadata.api.dto.CreateMetadataRequest
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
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
 * MetadataService：创建/按类别列表/启停边界。直接测 Service，不启 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MetadataServiceTest {

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	lateinit var service: MetadataService

	@BeforeEach
	fun setUp() {
		service = MetadataService(metadata, JsonataEval(ObjectMapper()))
	}

	@Test
	fun `create rejects duplicate category and code`() {
		whenever(metadata.existsByCategoryAndCode("NURSE_LEVEL", "I")).thenReturn(true)

		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateMetadataRequest(category = "NURSE_LEVEL", code = "I", name = "一级护理"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("同类别下代码已存在", ex.message)
		verify(metadata, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `create rejects chinese category`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateMetadataRequest(category = "护理等级", code = "I", name = "一级护理"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("类别只能是英文编码（字母/数字/_./-）", ex.message)
		verify(metadata, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `create rejects invalid enabled flag`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateMetadataRequest(enabled = 2, category = "NURSE_LEVEL", code = "I", name = "一级"),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("是否有效不正确", ex.message)
	}

	@Test
	fun `create succeeds`() {
		whenever(metadata.existsByCategoryAndCode("NURSE_LEVEL", "I")).thenReturn(false)
		whenever(
			metadata.insert(any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any()),
		).thenReturn(11L)

		val id = service.create(
			CreateMetadataRequest(
				enabled = 1,
				category = "NURSE_LEVEL",
				code = "I",
				name = "一级护理",
				unit = "级",
				sortOrder = 1,
				remark = "  ",
			),
			adminUser(),
		)

		assertEquals(11L, id)
		verify(metadata).insert(
			eq(1),
			eq("NURSE_LEVEL"),
			eq("I"),
			eq("一级护理"),
			eq("级"),
			eq(1),
			eq(null),
			eq(null),
			eq(null),
			any(),
		)
	}

	@Test
	fun `create rejects broken adverse extract script`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateMetadataRequest(
					category = "ADVERSE_EVENT_TYPE",
					code = "FALL",
					name = "跌倒",
					reserved1 = "{ \"occurredAt\": Item.OCCUR_TIME.Value",
				),
				adminUser(),
			)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals(true, ex.message!!.contains("抽数脚本"))
		verify(metadata, never()).insert(
			any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `create accepts valid adverse extract script`() {
		whenever(metadata.existsByCategoryAndCode("ADVERSE_EVENT_TYPE", "FALL")).thenReturn(false)
		whenever(
			metadata.insert(any(), any(), any(), any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any()),
		).thenReturn(12L)

		val id = service.create(
			CreateMetadataRequest(
				category = "ADVERSE_EVENT_TYPE",
				code = "FALL",
				name = "跌倒",
				reserved1 = "{ \"occurredAt\": Item.OCCUR_TIME.Value }",
			),
			adminUser(),
		)

		assertEquals(12L, id)
	}

	@Test
	fun `listLookup returns enabled rows for category`() {
		whenever(metadata.findEnabled("NURSE_LEVEL")).thenReturn(
			listOf(metaRow(1, "NURSE_LEVEL", "I", "一级护理", sortOrder = 1)),
		)

		val list = service.listLookup("NURSE_LEVEL")

		assertEquals(1, list.size)
		assertEquals(1L, list[0].id)
		assertEquals("NURSE_LEVEL", list[0].category)
		assertEquals("I", list[0].code)
		assertEquals("一级护理", list[0].name)
		assertEquals(1, list[0].sortOrder)
	}

	@Test
	fun `listCategories returns only distinct categories from db`() {
		whenever(metadata.findDistinctCategories()).thenReturn(
			listOf("CUSTOM_WARD_FLAG", "NURSE_LEVEL", "  ", "NURSE_LEVEL"),
		)

		val list = service.listCategories()

		assertEquals(listOf("CUSTOM_WARD_FLAG", "NURSE_LEVEL"), list)
		assertEquals(false, "VITAL_METRIC" in list)
	}

	@Test
	fun `updateStatus rejects missing row`() {
		whenever(metadata.findById(404)).thenReturn(null)

		val ex = assertThrows(BizException::class.java) {
			service.updateStatus(404, 0, adminUser())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("元数据不存在", ex.message)
		verify(metadata, never()).updateStatus(any(), any(), any())
	}

	@Test
	fun `updateStatus rejects invalid enabled`() {
		whenever(metadata.findById(1)).thenReturn(metaRow(1, "NURSE_LEVEL", "I", "一级护理"))

		val ex = assertThrows(BizException::class.java) {
			service.updateStatus(1, 9, adminUser())
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("是否有效不正确", ex.message)
		verify(metadata, never()).updateStatus(any(), any(), any())
	}

	@Test
	fun `updateStatus disables successfully`() {
		whenever(metadata.findById(1)).thenReturn(metaRow(1, "NURSE_LEVEL", "I", "一级护理"))

		service.updateStatus(1, 0, adminUser())

		verify(metadata).updateStatus(eq(1L), eq(0), any())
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

	private fun metaRow(
		id: Long,
		category: String,
		code: String,
		name: String,
		sortOrder: Int = 0,
	) = MetadataJdbcRepository.MetadataRow(
		id = id,
		enabled = 1,
		category = category,
		code = code,
		name = name,
		unit = null,
		sortOrder = sortOrder,
		reserved1 = null,
		reserved2 = null,
		remark = null,
		createTime = Instant.parse("2026-01-01T00:00:00Z"),
		createBy = "Admin",
		createName = "超管",
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}
