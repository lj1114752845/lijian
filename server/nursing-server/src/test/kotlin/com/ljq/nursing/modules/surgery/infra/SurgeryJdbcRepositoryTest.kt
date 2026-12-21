package com.ljq.nursing.modules.surgery.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant

/**
 * 手术台账写入：结论码 + 时间戳只补不清 + 取消幂等。
 *
 * 不逐参数打桩（vararg 含大量 null 容易匹配不上），直接给 JdbcTemplate 一个记录型 Answer，
 * 抓最近一次 update 的 SQL 与参数，用真实 SQL 断言守卫条件没被漏掉。
 */
class SurgeryJdbcRepositoryTest {

	private val actor = AuditActor(empNo = "HIS", name = "HIS同步", at = Instant.parse("2026-01-01T08:00:00Z"))
	private val startedAt = Instant.parse("2026-01-01T02:00:00Z")
	private val endedAt = Instant.parse("2026-01-01T04:00:00Z")

	private var lastSql: String = ""
	private var lastArgs: List<Any?> = emptyList()

	private fun repo(existingId: Long? = 7L): SurgeryJdbcRepository {
		val jdbc = Mockito.mock(JdbcTemplate::class.java) { inv ->
			when (inv.method.name) {
				"update" -> {
					lastSql = inv.arguments[0] as String
					lastArgs = inv.arguments.drop(1).flatMap { arg ->
						if (arg is Array<*>) arg.toList() else listOf(arg)
					}
					1
				}
				// findId（UPDATE 未命中后的兜底查询）
				"query" -> if (existingId == null) emptyList<Long>() else listOf(existingId)
				// existsOpenByCureNo 走 queryForObject，同样把 SQL 抓下来
				"queryForObject" -> {
					lastSql = inv.arguments[0] as String
					0
				}
				else -> when (inv.method.returnType) {
					Int::class.javaPrimitiveType, Int::class.javaObjectType -> 0
					Long::class.javaPrimitiveType, Long::class.javaObjectType -> 0L
					else -> null
				}
			}
		}
		return SurgeryJdbcRepository(jdbc)
	}

	private fun upsert(
		status: Int = WorkStatus.PENDING,
		startedAt: Instant? = null,
		endedAt: Instant? = null,
		statusReason: String? = null,
		clearStatusReason: Boolean = false,
	) = SurgeryJdbcRepository.SurgeryUpsert(
		hisSurgeryId = "S1",
		cureNo = "ZY1",
		patientId = "P1",
		visitId = 10L,
		wardCode = "W1",
		surgeryName = "胆囊切除",
		scheduledTime = null,
		orName = null,
		surgeonName = null,
		preOpPrep = null,
		status = status,
		startedAt = startedAt,
		endedAt = endedAt,
		statusReason = statusReason,
		clearStatusReason = clearStatusReason,
	)

	@Test
	fun `reschedule update clears stale cancel reason`() {
		repo().upsert(upsert(clearStatusReason = true), actor)

		assertTrue(lastSql.contains("UPDATE lmn_surgery"), lastSql)
		// 状态离开取消态：原因列直接置 NULL，不再 COALESCE 保留旧值
		assertTrue(Regex("""status_reason\s*=\s*NULL""").containsMatchIn(lastSql), lastSql)
		assertTrue(!lastArgs.contains("病人拒绝"), "清原因分支不得再传旧原因参数：$lastArgs")
	}

	@Test
	fun `upsert keeps timestamps once written`() {
		repo().upsert(upsert(startedAt = startedAt, endedAt = endedAt), actor)

		assertTrue(lastSql.contains("actual_start_time = COALESCE(actual_start_time, ?)"), lastSql)
		assertTrue(lastSql.contains("actual_end_time = COALESCE(actual_end_time, ?)"), lastSql)
		// 仓储把 Instant 转 java.sql.Timestamp 再绑参
		assertEquals(Timestamp.from(startedAt), lastArgs[9])
		assertEquals(Timestamp.from(endedAt), lastArgs[10])
	}

	@Test
	fun `upsert without timestamps passes null so existing values survive`() {
		repo().upsert(upsert(), actor)

		// 只补不清：HIS 重推排期不带时间 → 传 null，SQL 的 COALESCE 保留库里的手术中/已结束时刻
		assertNull(lastArgs[9])
		assertNull(lastArgs[10])
	}

	@Test
	fun `upsert writes conclusion code not status enum string`() {
		repo().upsert(upsert(status = WorkStatus.DONE, endedAt = endedAt), actor)

		assertEquals(WorkStatus.DONE, lastArgs[8])
		assertNotNull(lastArgs[8])
	}

	@Test
	fun `completed surgery is not regressed by stale scheduled push`() {
		repo().upsert(upsert(status = WorkStatus.PENDING), actor)

		assertTrue(
			Regex("""status\s*=\s*CASE WHEN status = ${WorkStatus.DONE} THEN ${WorkStatus.DONE} ELSE \? END""")
				.containsMatchIn(lastSql),
			"已完成手术不得被旧排期回退：$lastSql",
		)
	}

	@Test
	fun `cancel update keeps reason coalesce and skips already cancelled`() {
		repo().cancel("ZY1", "S1", "病人拒绝", actor)

		assertTrue(lastSql.contains("status_reason = COALESCE(?, status_reason)"), lastSql)
		assertTrue(lastSql.contains("status = ${WorkStatus.CANCELLED}"), "取消须落结论码 2：$lastSql")
		assertTrue(lastSql.contains("status <> ${WorkStatus.CANCELLED}"), "已取消的重复推须命中 0 行：$lastSql")
		assertEquals("病人拒绝", lastArgs[0])
	}

	@Test
	fun `upsert returns existing id when update hits row`() {
		val id = repo(existingId = 7L).upsert(upsert(), actor)

		assertEquals(7L, id)
		assertTrue(lastSql.contains("UPDATE lmn_surgery"), lastSql)
	}

	@Test
	fun `exists open by cure no looks at pending conclusion code`() {
		repo().existsOpenByCureNo("ZY1")

		assertTrue(lastSql.contains("status = ${WorkStatus.PENDING}"), "术标/术前准备须以 -1 为准：$lastSql")
		assertTrue(lastSql.contains("lmn_surgery"), lastSql)
	}
}
