package com.ljq.nursing.modules.care.infra

import com.ljq.nursing.modules.care.infra.roll.CareRollJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Timestamp
import java.time.Instant
import java.util.Properties
import java.util.UUID

/**
 * 校验现行 care 模板表含 exec_limit / evidence_reqs，且列表 SQL 可执行。
 * 连不上本机 MySQL 则跳过（不挡无库 CI）。缺列时失败——须先 `gradlew createSheetTables`。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CareTplSchemaIT {
	private lateinit var jdbcUrl: String
	private lateinit var user: String
	private lateinit var password: String

	@BeforeAll
	fun loadMysqlProps() {
		val props = Properties()
		val stream = javaClass.classLoader.getResourceAsStream("application-mysql.properties")
		assumeTrue(stream != null, "缺少 application-mysql.properties")
		stream!!.use { props.load(it) }
		jdbcUrl = props.getProperty("spring.datasource.url").orEmpty()
		user = props.getProperty("spring.datasource.username").orEmpty()
		password = props.getProperty("spring.datasource.password").orEmpty()
		assumeTrue(jdbcUrl.isNotBlank(), "datasource.url 为空")
		assumeTrue(canConnect(), "本机 MySQL 不可连，跳过 care 表结构校验")
	}

	private fun canConnect(): Boolean =
		runCatching {
			DriverManager.getConnection(jdbcUrl, user, password).use { it.isValid(3) }
		}.getOrDefault(false)

	@Test
	fun `lmn_care_tpl_item has exec_limit and evidence_reqs`() {
		DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
			val cols = linkedSetOf<String>()
			conn.metaData.getColumns(null, null, "lmn_care_tpl_item", null).use { rs ->
				while (rs.next()) {
					cols += rs.getString("COLUMN_NAME").lowercase()
				}
			}
			assumeTrue(cols.isNotEmpty(), "表 lmn_care_tpl_item 不存在；请 createSheetTables")
			assertTrue("exec_limit" in cols, "缺列 exec_limit：请 gradlew createSheetTables")
			assertTrue("evidence_reqs" in cols, "缺列 evidence_reqs：请 gradlew createSheetTables")
		}
	}

	@Test
	fun `care item snapshots and open event primary key match current schema`() {
		DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
			val itemCols = linkedSetOf<String>()
			conn.metaData.getColumns(null, null, "lmn_care_item", null).use { rs ->
				while (rs.next()) itemCols += rs.getString("COLUMN_NAME").lowercase()
			}
			assertTrue(
				setOf("freq", "exec_limit", "open_event_id", "source_record_id", "next_plan_time").all { it in itemCols },
				"lmn_care_item 缺少开立快照字段：请 gradlew createSheetTables",
			)
			assertTrue(
				columnSize(conn, "lmn_care_item", "open_event_id") >= CareOpenEventJdbcRepository.MAX_OPEN_EVENT_ID_LENGTH,
				"lmn_care_item.open_event_id 长度不足，HIS 长事件 ID 会被截断：请 createSheetTables 或手动扩列",
			)

			val eventCols = linkedSetOf<String>()
			conn.metaData.getColumns(null, null, "lmn_care_open_event", null).use { rs ->
				while (rs.next()) eventCols += rs.getString("COLUMN_NAME").lowercase()
			}
			assertTrue(
				setOf("open_event_id", "event_kind", "cure_no", "tpl_code", "plan_id").all { it in eventCols },
				"lmn_care_open_event 表结构不完整：请 gradlew createSheetTables",
			)
			assertTrue(
				columnSize(conn, "lmn_care_open_event", "open_event_id") >= CareOpenEventJdbcRepository.MAX_OPEN_EVENT_ID_LENGTH,
				"lmn_care_open_event.open_event_id 长度不足，HIS 长事件 ID 会被截断：请 createSheetTables 或手动扩列",
			)
			val primaryKey = linkedSetOf<String>()
			conn.metaData.getPrimaryKeys(null, null, "lmn_care_open_event").use { rs ->
				while (rs.next()) primaryKey += rs.getString("COLUMN_NAME").lowercase()
			}
			assertTrue(
				primaryKey == setOf("open_event_id", "event_kind", "tpl_code"),
				"lmn_care_open_event 主键与开立事件契约不一致",
			)
		}
	}

	@Test
	fun `care and risk snapshot unique keys match current schema`() {
		DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
			val itemIndex = indexColumns(conn, "lmn_care_item", "uk_lmn_care_item_open_event")
			assertTrue(
				!itemIndex.nonUnique && itemIndex.columns == setOf("open_event_id", "plan_id", "item_code"),
				"lmn_care_item 开立事件唯一键与契约不一致",
			)
			val planIndex = indexColumns(conn, "lmn_care_plan", "uk_lmn_care_plan_cure_tpl")
			assertTrue(
				!planIndex.nonUnique && planIndex.columns == setOf("cure_no", "tpl_code"),
				"lmn_care_plan 就诊+模板唯一键与契约不一致",
			)
			val caseCols = columnNames(conn, "lmn_qc_risk_case")
			assertTrue(
				setOf("latest_assess_record_id", "latest_assess_at", "latest_assess_submitted_at").all { it in caseCols },
				"lmn_qc_risk_case 缺少最新评估批次字段",
			)
			val measureCols = columnNames(conn, "lmn_qc_risk_measure")
			assertTrue("source_record_id" in measureCols, "lmn_qc_risk_measure 缺少评估批次来源字段")
		}
	}

	@Test
	fun `rr snapshot requires rc boundary for committed event lookup`() {
		val eventId = UUID.randomUUID().toString().replace("-", "")
		val cureNo = "RR_TEST"
		val tplCode = "RR_TEST"
		val at = Instant.now()
		try {
			DriverManager.getConnection(jdbcUrl, user, password).use { first ->
				first.autoCommit = false
				first.transactionIsolation = Connection.TRANSACTION_REPEATABLE_READ
				first.createStatement().use { stmt ->
					stmt.executeQuery("SELECT code FROM lmn_care_tpl LIMIT 1").close()
				}
				DriverManager.getConnection(jdbcUrl, user, password).use { second ->
					second.autoCommit = false
					second.prepareStatement(
						"""
							INSERT INTO lmn_care_open_event
								(open_event_id, event_kind, cure_no, tpl_code, create_time)
							VALUES (?, 'AUTO', ?, ?, ?)
						""".trimIndent(),
					).use { ps ->
						ps.setString(1, eventId)
						ps.setString(2, cureNo)
						ps.setString(3, tplCode)
						ps.setTimestamp(4, Timestamp.from(at))
						assertEquals(1, ps.executeUpdate())
					}
					second.commit()
				}
				try {
					val repo = CareOpenEventJdbcRepository(JdbcTemplate(SingleConnectionDataSource(first, true)))
					assertEquals(null, repo.find(eventId, CareOpenEventJdbcRepository.Kind.AUTO, cureNo, tplCode))
				} finally {
					first.rollback()
				}
			}
			DriverManager.getConnection(jdbcUrl, user, password).use { rc ->
				rc.autoCommit = false
				rc.transactionIsolation = Connection.TRANSACTION_READ_COMMITTED
				try {
					val repo = CareOpenEventJdbcRepository(JdbcTemplate(SingleConnectionDataSource(rc, true)))
					assertEquals(eventId, repo.find(eventId, CareOpenEventJdbcRepository.Kind.AUTO, cureNo, tplCode)?.openEventId)
					val current = repo.findForUpdate(eventId, CareOpenEventJdbcRepository.Kind.AUTO, cureNo, tplCode)
					assertEquals(eventId, current?.openEventId)
					assertEquals(cureNo, current?.cureNo)
					assertEquals(tplCode, current?.tplCode)
				} finally {
					rc.rollback()
				}
			}
		} finally {
			DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
				conn.autoCommit = false
				conn.prepareStatement(
					"DELETE FROM lmn_care_open_event WHERE open_event_id=? AND event_kind='AUTO' AND cure_no=? AND tpl_code=?",
				).use { ps ->
					ps.setString(1, eventId)
					ps.setString(2, cureNo)
					ps.setString(3, tplCode)
					ps.executeUpdate()
				}
				conn.commit()
			}
		}
	}

	private fun indexColumns(conn: java.sql.Connection, table: String, index: String): IndexColumns {
		val columns = linkedSetOf<String>()
		var nonUnique = true
		conn.metaData.getIndexInfo(null, null, table, false, false).use { rs ->
			while (rs.next()) {
				if (rs.getString("INDEX_NAME") == index) {
					nonUnique = rs.getBoolean("NON_UNIQUE")
					rs.getString("COLUMN_NAME")?.lowercase()?.let(columns::add)
				}
			}
		}
		return IndexColumns(nonUnique, columns)
	}

	private fun columnNames(conn: java.sql.Connection, table: String): Set<String> =
		conn.metaData.getColumns(null, null, table, null).use { rs ->
			val columns = linkedSetOf<String>()
			while (rs.next()) columns += rs.getString("COLUMN_NAME").lowercase()
			columns
		}

	private fun columnSize(conn: java.sql.Connection, table: String, column: String): Int =
		conn.metaData.getColumns(null, null, table, null).use { rs ->
			while (rs.next()) {
				if (rs.getString("COLUMN_NAME").equals(column, ignoreCase = true)) return@use rs.getInt("COLUMN_SIZE")
			}
			0
		}

	private data class IndexColumns(val nonUnique: Boolean, val columns: Set<String>)

	@Test
	fun `list items select including new columns runs`() {
		DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
			conn.prepareStatement(
				"""
				SELECT id, tpl_code, item_code, item_name, freq, exec_type, exec_ref, exec_action, auto_exec,
					exec_limit, evidence_reqs, enabled, sort_no
				FROM lmn_care_tpl_item WHERE tpl_code=?
				ORDER BY sort_no, item_code
				""".trimIndent(),
			).use { ps ->
				ps.setString(1, "BEDFALL_CARE")
				ps.executeQuery().use { rs ->
					var n = 0
					while (rs.next()) n++
					assertTrue(n >= 0)
				}
			}
		}
	}

	@Test
	fun `production roll due items query runs`() {
		DriverManager.getConnection(jdbcUrl, user, password).use { conn ->
			val dataSource = SingleConnectionDataSource(conn, true)
			val repository = CareRollJdbcRepository(JdbcTemplate(dataSource))
			val rows = repository.findDueItems(Instant.now(), null, 1)
			assertTrue(rows.size <= 1)
		}
	}
}
