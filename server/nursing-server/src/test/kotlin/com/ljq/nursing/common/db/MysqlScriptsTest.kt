package com.ljq.nursing.common.db

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MysqlScriptsTest {

	@Test
	fun `CASE END alone does not terminate CREATE PROCEDURE`() {
		val raw = """
			DROP PROCEDURE IF EXISTS usp_demo;
			CREATE PROCEDURE usp_demo()
			BEGIN
				SELECT CASE WHEN 1=1 THEN 'a' ELSE 'b' END AS x;
			END;
		""".trimIndent()
		val parts = MysqlScripts.splitProcedures(raw)
		assertEquals(2, parts.size)
		assertTrue(parts[0].startsWith("DROP PROCEDURE", ignoreCase = true))
		assertTrue(parts[1].startsWith("CREATE PROCEDURE", ignoreCase = true))
		assertTrue(parts[1].contains("CASE WHEN"))
		assertTrue(parts[1].contains("END AS x"))
	}

	@Test
	fun `GROUP_CONCAT CASE END ORDER BY stays inside procedure`() {
		val raw = """
			CREATE PROCEDURE usp_demo()
			BEGIN
				SELECT GROUP_CONCAT(
					CASE WHEN 1=1 THEN 'a' ELSE NULL END ORDER BY 1 SEPARATOR ','
				) AS x;
			END;
		""".trimIndent()
		val parts = MysqlScripts.splitProcedures(raw)
		assertEquals(1, parts.size)
		assertTrue(parts[0].contains("END ORDER BY"))
		assertTrue(parts[0].contains("CREATE PROCEDURE"))
	}

	@Test
	fun `strip DEFINER from CREATE PROCEDURE header`() {
		val raw = """
			CREATE DEFINER=`root`@`localhost` PROCEDURE usp_demo()
			BEGIN
				SELECT 1;
			END;
		""".trimIndent()
		val parts = MysqlScripts.splitProcedures(raw)
		assertEquals(1, parts.size)
		assertTrue(parts[0].startsWith("CREATE", ignoreCase = true))
		assertTrue(parts[0].contains("PROCEDURE usp_demo", ignoreCase = true))
		assertTrue(!parts[0].contains("DEFINER", ignoreCase = true))
		assertEquals(
			"CREATE PROCEDURE usp_demo()",
			MysqlScripts.stripDefiner("CREATE DEFINER=`root`@`localhost` PROCEDURE usp_demo()").replace(Regex("\\s+"), " ").trim(),
		)
	}
}
