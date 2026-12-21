package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.jdbc.core.JdbcTemplate

/**
 * 转科病区归属改造（方案 B）：列表病区过滤改用「病人当前病区」lmn_visit.ward_code，
 * 不再用单据落单快照 ward_code。断言生成 SQL 口径，防漏改/丢条件。
 * 用 defaultAnswer 捕获 query 的 SQL（绕开 vararg 匹配）。
 */
class WardScopeCurrentVisitTest {
	private fun captureSql(repoFactory: (JdbcTemplate) -> Any, call: (Any) -> Unit): String {
		var sql = ""
		val jdbc = Mockito.mock(
			JdbcTemplate::class.java,
			Mockito.withSettings().defaultAnswer { inv ->
				if (inv.method.name == "query" && inv.arguments.isNotEmpty() && inv.arguments[0] is String) {
					sql = inv.arguments[0] as String
				}
				emptyList<Any>()
			},
		)
		call(repoFactory(jdbc))
		return sql
	}

	private fun assertCurrentWardScope(sql: String) {
		assertTrue(sql.contains("EXISTS"), sql)
		assertTrue(sql.contains("v.ward_code IN"), sql)
		assertTrue(sql.contains("COLLATE utf8mb4_unicode_ci"), sql)
		assertFalse(Regex("WHERE\\s+(\\w+\\.)?ward_code\\s+IN", RegexOption.IGNORE_CASE).containsMatchIn(sql), "仍按落单快照过滤: $sql")
	}

	@Test
	fun `bedside listByWard filters by current visit ward`() {
		val sql = captureSql({ BedsideWorkJdbcRepository(it) }) { (it as BedsideWorkJdbcRepository).listByWard(listOf("W01")) }
		assertCurrentWardScope(sql)
		assertTrue(sql.contains("v.status IN"), "床旁须保留在院条件: $sql")
	}

	@Test
	fun `bedside listOverdue with ward uses current visit ward`() {
		val sql = captureSql({ BedsideWorkJdbcRepository(it) }) { (it as BedsideWorkJdbcRepository).listOverdue(listOf("W01")) }
		assertTrue(sql.contains("v.ward_code IN"), sql)
		assertFalse(sql.contains("AND ward_code IN"), sql)
	}

	@Test
	fun `bedside listOverdue without ward has no ward condition`() {
		val sql = captureSql({ BedsideWorkJdbcRepository(it) }) { (it as BedsideWorkJdbcRepository).listOverdue(null) }
		assertFalse(sql.contains("ward_code IN"), sql)
	}

	@Test
	fun `transfusion listByWard filters by current visit ward without on-bed`() {
		val sql = captureSql({ TransfusionJdbcRepository(it) }) { (it as TransfusionJdbcRepository).listByWard(listOf("W01"), null) }
		assertCurrentWardScope(sql)
		assertFalse(sql.contains("v.status IN"), "输血单保持不限在院: $sql")
	}

	@Test
	fun `blood bag listByWard filters by current visit ward with on-bed`() {
		val sql = captureSql({ BloodBagJdbcRepository(it) }) { (it as BloodBagJdbcRepository).listByWard(listOf("W01"), null) }
		assertCurrentWardScope(sql)
		assertTrue(sql.contains("v.status IN"), "血袋须保留在院条件: $sql")
	}

	@Test
	fun `blood check listByWard keeps on-bed and drops dead RETURN filter`() {
		val sql = captureSql({ BloodCheckJdbcRepository(it) }) { (it as BloodCheckJdbcRepository).listByWard(listOf("W01"), null, null) }
		assertCurrentWardScope(sql)
		// RETURN 退血已下线（CHECK 仅 ISSUE/BEDSIDE），死过滤已删
		assertFalse(sql.contains("check_type <> 'RETURN'"), "RETURN死过滤应已删除: $sql")
		assertTrue(sql.contains("v.status IN"), "核对单须保留在院条件: $sql")
	}
}
