package com.ljq.nursing.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.sql.DriverManager
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Properties
import java.util.TimeZone

/**
 * 验证医院部署用的时区三件套：JVM 默认区、JDBC serverTimezone、会话 SET time_zone。
 * 需要本机可连 application-mysql.properties 中的库；连不上则跳过（不挡无库 CI）。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BusinessTimeZoneIT {
	private lateinit var jdbcUrl: String
	private lateinit var user: String
	private lateinit var password: String

	@BeforeAll
	fun loadMysqlProps() {
		TimeZone.setDefault(TimeZone.getTimeZone(AppTimeZone.ZONE))
		val props = Properties()
		val stream = javaClass.classLoader.getResourceAsStream("application-mysql.properties")
		assumeTrue(stream != null, "缺少 application-mysql.properties")
		stream!!.use { props.load(it) }
		jdbcUrl = props.getProperty("spring.datasource.url").orEmpty()
		user = props.getProperty("spring.datasource.username").orEmpty()
		password = props.getProperty("spring.datasource.password").orEmpty()
		assumeTrue(jdbcUrl.contains("serverTimezone=Asia/Shanghai"), "连接串须含 serverTimezone=Asia/Shanghai")
		assumeTrue(
			props.getProperty("spring.datasource.hikari.connection-init-sql")
				?.contains("time_zone") == true,
			"须配置 connection-init-sql SET time_zone",
		)
		assumeTrue(canConnect(), "本机 MySQL 不可连，跳过时区联调")
	}

	private fun canConnect(): Boolean =
		runCatching {
			openConnection().use { it.isValid(3) }
		}.getOrDefault(false)

	/** 模拟 Hikari connection-init-sql。 */
	private fun openConnection() =
		DriverManager.getConnection(jdbcUrl, user, password).also { c ->
			c.createStatement().use { it.execute("SET time_zone = '+08:00'") }
		}

	/** 部分 OceanBase/OBProxy 不支持 TEMPORARY TABLE；连得上也不挡其余用例。 */
	private fun assumeTemporaryTableSupported(c: java.sql.Connection) {
		val ok = runCatching {
			c.createStatement().use { it.execute("CREATE TEMPORARY TABLE tz_cap_check(t DATETIME(3) NOT NULL)") }
			c.createStatement().use { it.execute("DROP TEMPORARY TABLE tz_cap_check") }
			true
		}.getOrDefault(false)
		assumeTrue(ok, "当前库不支持 TEMPORARY TABLE，跳过墙钟落库探针")
	}

	@Test
	fun `JVM default zone is Asia Shanghai after bootstrap`() {
		assertEquals("Asia/Shanghai", TimeZone.getDefault().id)
		val jvmLocal = LocalDateTime.now()
		val shanghaiLocal = LocalDateTime.now(AppTimeZone.ZONE)
		assertTrue(
			Duration.between(jvmLocal, shanghaiLocal).abs().seconds < 2,
			"LocalDateTime.now() 应与 Asia/Shanghai 墙钟一致",
		)
	}

	@Test
	fun `session time_zone is plus 08 and NOW matches Shanghai wall`() {
		openConnection().use { c ->
			c.createStatement().use { st ->
				st.executeQuery(
					"""
					SELECT @@session.time_zone,
						DATE_FORMAT(NOW(0), '%Y-%m-%d %H:%i:%s'),
						TIMESTAMPDIFF(HOUR, UTC_TIMESTAMP(), NOW()),
						CAST(NOW(0) AS CHAR(19))
					""".trimIndent(),
				).use { rs ->
					rs.next()
					assertEquals("+08:00", rs.getString(1))
					val nowText = rs.getString(2)
					val lagHours = rs.getLong(3)
					assertEquals(8L, lagHours, "会话 NOW 相对 UTC_TIMESTAMP 应差 8 小时，实际=$lagHours now=$nowText")
					val nowWall = LocalDateTime.parse(nowText.replace(' ', 'T'))
					val shanghai = LocalDateTime.now(AppTimeZone.ZONE).withNano(0)
					assertTrue(
						Duration.between(nowWall, shanghai).abs().seconds < 3,
						"NOW()=$nowWall 应接近上海墙钟 $shanghai",
					)
				}
			}
		}
	}

	@Test
	fun `Instant roundtrip stores Shanghai wall not UTC wall and no double offset`() {
		val instant = Instant.parse("2026-09-20T01:25:52Z") // 北京 09:25:52
		val expectedWall = LocalDateTime.of(2026, 9, 20, 9, 25, 52)

		openConnection().use { c ->
			assumeTemporaryTableSupported(c)
			c.createStatement().use { it.execute("CREATE TEMPORARY TABLE tz_probe(t DATETIME(3) NOT NULL)") }
			c.prepareStatement("INSERT INTO tz_probe(t) VALUES (?)").use { ps ->
				ps.setTimestamp(1, Timestamp.from(instant))
				ps.executeUpdate()
			}
			c.createStatement().use { st ->
				st.executeQuery("SELECT t, CAST(t AS CHAR(26)) FROM tz_probe").use { rs ->
					rs.next()
					val stored = rs.getString(2)
					val readBack = rs.getTimestamp(1).toInstant()
					assertTrue(
						stored.startsWith("2026-09-20 09:25:52"),
						"库内墙钟应为上海 09:25，实际=$stored（若为 01:25 则仍按 UTC 误写）",
					)
					assertEquals(instant, readBack)
					assertEquals(expectedWall, readBack.atZone(AppTimeZone.ZONE).toLocalDateTime().withNano(0))
					// 反证：不是「上海再 +8」写成 17:25
					assertTrue(!stored.startsWith("2026-09-20 17:25"), "出现 17:25 说明双重加 8 小时")
				}
			}
		}
	}

	@Test
	fun `UTC connection without session fix would store 01-25 — our config must not`() {
		// 对照：故意用 UTC 连接且不 SET，复现历史 bug 形态
		val buggyUrl = jdbcUrl
			.replace("serverTimezone=Asia/Shanghai", "serverTimezone=UTC")
		val instant = Instant.parse("2026-09-20T01:25:52Z")
		DriverManager.getConnection(buggyUrl, user, password).use { c ->
			assumeTemporaryTableSupported(c)
			c.createStatement().use { it.execute("CREATE TEMPORARY TABLE tz_bug(t DATETIME(3) NOT NULL)") }
			c.prepareStatement("INSERT INTO tz_bug(t) VALUES (?)").use { ps ->
				ps.setTimestamp(1, Timestamp.from(instant))
				ps.executeUpdate()
			}
			c.createStatement().use { st ->
				st.executeQuery("SELECT CAST(t AS CHAR(26)) FROM tz_bug").use { rs ->
					rs.next()
					val stored = rs.getString(1)
					assertTrue(
						stored.startsWith("2026-09-20 01:25:52"),
						"对照用例应写出 UTC 墙钟 01:25，实际=$stored",
					)
				}
			}
		}
	}

	@Test
	fun `API formatInstant of stored instant shows 09-25 not 01-25`() {
		val instant = Instant.parse("2026-09-20T01:25:52Z")
		assertEquals("2026-09-20T09:25:52+08:00", AppTimeZone.formatInstant(instant))
		assertEquals(
			instant,
			Timestamp.from(instant).toInstant().atZone(ZoneOffset.UTC).toInstant(),
		)
	}
}
