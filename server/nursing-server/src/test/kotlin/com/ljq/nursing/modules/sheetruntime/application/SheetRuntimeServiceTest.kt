package com.ljq.nursing.modules.sheetruntime.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetHttpProxyRequest
import com.ljq.nursing.modules.sheetruntime.api.dto.SheetSqlRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.util.Locale

/**
 * SheetRuntimeService：只读 SQL 校验与占位符绑定。测业务函数，不发 HTTP。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SheetRuntimeServiceTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	lateinit var service: SheetRuntimeService

	@BeforeEach
	fun setUp() {
		service = SheetRuntimeService(jdbc, 8080)
	}

	@Test
	fun `execSql empty sql returns error without querying`() {
		val res = service.execSql(SheetSqlRequest(sql = "  "))
		assertEquals("sql 为空", res.error)
		verify(jdbc, never()).query(any<String>(), any<RowMapper<*>>())
	}

	@Test
	fun `execSql rejects non select`() {
		val res = service.execSql(SheetSqlRequest(sql = "DELETE FROM lmn_visit"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("SELECT"))
		verify(jdbc, never()).query(any<String>(), any<RowMapper<*>>())
	}

	@Test
	fun `execSql rejects multi statements`() {
		val res = service.execSql(SheetSqlRequest(sql = "SELECT 1; SELECT 2"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("多语句"))
	}

	@Test
	fun `execSql rejects banned verbs inside select`() {
		val res = service.execSql(SheetSqlRequest(sql = "SELECT * FROM t WHERE 1=1 DROP TABLE x"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("写操作") || res.error!!.contains("禁止"))
	}

	@Test
	fun `execSql rejects into outfile style`() {
		val res = service.execSql(SheetSqlRequest(sql = "SELECT * FROM t INTO OUTFILE '/tmp/x'"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("禁止"))
	}

	@Test
	fun `execSql binds params and returns rows`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<*>>(), any())).thenReturn(
			listOf(linkedMapOf<String, Any?>("id" to 1, "name" to "张三")),
		)
		val res = service.execSql(
			SheetSqlRequest(
				sql = "SELECT * FROM lmn_visit WHERE id = \$Param.id",
				params = mapOf("id" to 1),
			),
		)
		assertNull(res.error)
		assertEquals(1, res.rows.size)
		assertEquals(1, res.rows[0]["id"])
		verify(jdbc).query(
			org.mockito.kotlin.eq(
				"SELECT * FROM lmn_visit WHERE id = ? LIMIT ${SheetRuntimeService.MAX_RESULT_ROWS}",
			),
			any<RowMapper<*>>(),
			org.mockito.kotlin.eq(1),
		)
	}

	@Test
	fun `execSql rejects sys tables`() {
		val res = service.execSql(SheetSqlRequest(sql = "SELECT * FROM lmn_sys_user"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("系统表") || res.error!!.contains("白名单"))
		verify(jdbc, never()).query(any<String>(), any<RowMapper<*>>())
	}

	@Test
	fun `execSql rejects comma join hiding sys table`() {
		val res = service.execSql(
			SheetSqlRequest(sql = "SELECT * FROM lmn_visit, lmn_sys_user"),
		)
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("逗号 JOIN") || res.error!!.contains("JOIN"))
		verify(jdbc, never()).query(any<String>(), any<RowMapper<*>>())
	}

	@Test
	fun `execSql strips version comments so smuggled verbs never run`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<*>>())).thenReturn(emptyList())
		val res = service.execSql(
			SheetSqlRequest(sql = "SELECT 1 /*!50000 DROP TABLE lmn_visit */"),
		)
		assertNull(res.error)
		verify(jdbc).query(
			org.mockito.kotlin.argThat<String> { sql ->
				!sql.uppercase(Locale.ROOT).contains("DROP")
			},
			any<RowMapper<*>>(),
		)
	}

	@Test
	fun `ensureRowLimit appends when missing`() {
		assertEquals(
			"SELECT * FROM lmn_visit LIMIT ${SheetRuntimeService.MAX_RESULT_ROWS}",
			service.ensureRowLimit("SELECT * FROM lmn_visit"),
		)
		assertEquals(
			"SELECT * FROM lmn_visit LIMIT 10",
			service.ensureRowLimit("SELECT * FROM lmn_visit LIMIT 10"),
		)
	}

	@Test
	fun `execSql rejects unknown tables`() {
		val res = service.execSql(SheetSqlRequest(sql = "SELECT * FROM t"))
		assertNotNull(res.error)
		assertTrue(res.error!!.contains("白名单"))
		verify(jdbc, never()).query(any<String>(), any<RowMapper<*>>())
	}

	@Test
	fun `bindPlaceholders uses prepared placeholders`() {
		val bound = service.bindPlaceholders(
			"SELECT @Item.name AS n WHERE id = \$Param.id",
			params = mapOf("id" to 42),
			fields = mapOf("name" to "李四"),
			crossSheetData = emptyMap(),
		)
		assertEquals("SELECT ? AS n WHERE id = ?", bound.sql)
		assertEquals(listOf<Any?>("李四", 42), bound.args)
	}

	@Test
	fun `proxyHttp rejects unsupported method`() {
		val ex = assertThrows(BizException::class.java) {
			service.proxyHttp(SheetHttpProxyRequest(method = "PUT", url = "/api/beds"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `proxyHttp rejects url outside whitelist`() {
		val ex = assertThrows(BizException::class.java) {
			service.proxyHttp(SheetHttpProxyRequest(method = "GET", url = "https://evil.example.com/x"))
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("白名单"))
	}
}
