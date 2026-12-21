package com.ljq.nursing.modules.sysconfig.application

import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sysconfig.api.dto.CreateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.api.dto.UpdateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.infra.SysConfigJdbcRepository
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
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SysConfigServiceTest {

	@Mock
	lateinit var repo: SysConfigJdbcRepository

	lateinit var service: SysConfigService

	@BeforeEach
	fun setUp() {
		service = SysConfigService(repo)
	}

	@Test
	fun `getString and getInt read enabled cache`() {
		whenever(repo.listAllEnabled()).thenReturn(
			listOf(
				row(1, "HOSPITAL", "HOSPITAL_NAME", "立健示范医院"),
				row(2, "TASK", "ST_DUE_MINUTES", "90"),
			),
		)
		assertEquals("立健示范医院", service.getString("HOSPITAL", "HOSPITAL_NAME"))
		assertEquals(90, service.getInt("TASK", "ST_DUE_MINUTES", 60))
		assertEquals(60, service.getInt("TASK", "MISSING", 60))
		assertEquals("", service.getString("HOSPITAL", "MISSING"))
	}

	@Test
	fun `getInt falls back on illegal value`() {
		whenever(repo.listAllEnabled()).thenReturn(
			listOf(row(1, "TASK", "ST_DUE_MINUTES", "abc")),
		)
		assertEquals(60, service.getInt("TASK", "ST_DUE_MINUTES", 60))
	}

	@Test
	fun `getBool parses and defaults`() {
		whenever(repo.listAllEnabled()).thenReturn(
			listOf(
				row(1, "AUTH", "CAPTCHA_ENABLED", "true"),
				row(2, "TASK", "FLAG_OFF", "0"),
			),
		)
		assertEquals(true, service.getBool("AUTH", "CAPTCHA_ENABLED", false))
		assertEquals(false, service.getBool("TASK", "FLAG_OFF", true))
		assertEquals(false, service.getBool("TASK", "MISSING", false))
	}

	@Test
	fun `list returns page`() {
		whenever(repo.count("TASK")).thenReturn(1L)
		whenever(repo.list(eq("TASK"), eq(20), eq(0))).thenReturn(
			listOf(row(2, "TASK", "ST_DUE_MINUTES", "60")),
		)
		val page = service.list("TASK", PageQuery.of(1, 20))
		assertEquals(1, page.list.size)
		assertEquals("ST_DUE_MINUTES", page.list[0].cfgKey)
		assertEquals(1L, page.total)
	}

	@Test
	fun `listGroups returns distinct groups from db`() {
		whenever(repo.listGroups()).thenReturn(listOf("TASK", " CUSTOM ", "TASK", ""))
		val groups = service.listGroups()
		assertEquals(listOf("CUSTOM", "TASK"), groups)
	}

	@Test
	fun `update rejects missing id`() {
		whenever(repo.findById(404)).thenReturn(null)
		val ex = assertThrows(BizException::class.java) {
			service.update(404, UpdateSysConfigRequest(name = "x"), admin())
		}
		assertEquals(true, ex.message?.contains("不存在") == true)
		verify(repo, never()).updateValue(
			any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `update writes and invalidates cache`() {
		whenever(repo.findById(1)).thenReturn(row(1, "HOSPITAL", "HOSPITAL_NAME", "旧院"))
		whenever(repo.listAllEnabled()).thenReturn(
			listOf(row(1, "HOSPITAL", "HOSPITAL_NAME", "旧院")),
		)
		assertEquals("旧院", service.getString("HOSPITAL", "HOSPITAL_NAME"))

		service.update(
			1,
			UpdateSysConfigRequest(cfgValue = "新院", enabled = 1, name = "医院名称", sortNo = 10),
			admin(),
		)
		verify(repo).updateValue(
			eq(1L),
			eq("新院"),
			eq(1),
			eq("医院名称"),
			eq(null),
			eq(10),
			any(),
			eq("Admin"),
			eq("超管"),
		)

		whenever(repo.listAllEnabled()).thenReturn(
			listOf(row(1, "HOSPITAL", "HOSPITAL_NAME", "新院")),
		)
		assertEquals("新院", service.getString("HOSPITAL", "HOSPITAL_NAME"))
	}

	@Test
	fun `create accepts any valid group including HOSPITAL`() {
		whenever(repo.exists("HOSPITAL", "EXTRA")).thenReturn(false)
		service.create(
			CreateSysConfigRequest(
				cfgGroup = "HOSPITAL",
				cfgKey = "EXTRA",
				cfgValue = "v",
				name = "扩展",
			),
			admin(),
		)
		verify(repo).insert(
			eq(1), eq("HOSPITAL"), eq("EXTRA"), eq("v"),
			eq("扩展"), eq(null), eq(0), any(), eq("Admin"), eq("超管"),
		)
	}

	@Test
	fun `create rejects illegal group token`() {
		val ex = assertThrows(BizException::class.java) {
			service.create(
				CreateSysConfigRequest(cfgGroup = "坏分组", cfgKey = "K1", name = "x"),
				admin(),
			)
		}
		assertEquals(true, ex.message?.contains("分组") == true)
		verify(repo, never()).insert(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
		)
	}

	@Test
	fun `delete removes any existing row`() {
		whenever(repo.findById(2)).thenReturn(row(2, "TASK", "ST_DUE_MINUTES", "60"))
		service.delete(2)
		verify(repo).deleteById(2)
	}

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

	private fun row(
		id: Long,
		group: String,
		key: String,
		value: String?,
	) =
		SysConfigJdbcRepository.ConfigRow(
			id = id,
			enabled = 1,
			cfgGroup = group,
			cfgKey = key,
			cfgValue = value,
			name = key,
			remark = null,
			sortNo = 10,
			createTime = Instant.parse("2026-01-01T00:00:00Z"),
			createName = "系统",
			updateTime = null,
			updateName = null,
		)
}
