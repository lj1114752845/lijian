package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.modules.metadata.domain.MetadataCategories
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.whenever
import java.time.Instant

@ExtendWith(MockitoExtension::class)
class AdverseEventTypeCatalogTest {
	@Mock
	lateinit var metadata: MetadataJdbcRepository

	@Test
	fun `requireEnabled normalizes code to uppercase`() {
		whenever(metadata.findByCategoryAndCode(MetadataCategories.ADVERSE_EVENT_TYPE, "fall"))
			.thenReturn(row(code = "FALL", enabled = 1, name = "跌倒"))
		val catalog = AdverseEventTypeCatalog(metadata)
		val ref = catalog.requireEnabled("fall")
		assertEquals("FALL", ref.code)
		assertEquals("跌倒", ref.label)
	}

	@Test
	fun `findEnabled rejects disabled`() {
		whenever(metadata.findByCategoryAndCode(MetadataCategories.ADVERSE_EVENT_TYPE, "FALL"))
			.thenReturn(row(code = "FALL", enabled = 0, name = "跌倒"))
		val catalog = AdverseEventTypeCatalog(metadata)
		assertNull(catalog.findEnabled("FALL"))
		assertEquals("FALL", catalog.findAny("FALL")?.code)
	}

	private fun row(code: String, enabled: Int, name: String) =
		MetadataJdbcRepository.MetadataRow(
			id = 1L,
			enabled = enabled,
			category = MetadataCategories.ADVERSE_EVENT_TYPE,
			code = code,
			name = name,
			unit = null,
			sortOrder = 10,
			reserved1 = null,
			reserved2 = null,
			remark = null,
			createTime = Instant.parse("2026-10-16T08:00:00Z"),
			createBy = "SYS",
			createName = "系统",
			updateTime = null,
			updateBy = null,
			updateName = null,
		)
}
