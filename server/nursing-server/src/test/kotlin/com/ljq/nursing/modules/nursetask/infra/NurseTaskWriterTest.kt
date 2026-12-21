package com.ljq.nursing.modules.nursetask.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.Mockito
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.Timestamp
import java.time.Instant

/**
 * 取消待办任务必须同步维护 list_open/list_rank_time（对齐 NurseTaskStatusOps 各取消方法），
 * 否则已取消任务在 ORDER BY list_open DESC 的任务列表置顶。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NurseTaskWriterTest {

	@Mock lateinit var jdbc: JdbcTemplate

	@Mock lateinit var reader: NurseTaskReader

	@Test
	fun `cancelPendingByCareItemIds closes list and refreshes rank time`() {
		val at = Instant.parse("2026-11-24T01:00:00Z")
		val actor = AuditActor("N01", "护士", at)
		val repo = NurseTaskWriter(jdbc, reader)

		repo.cancelPendingByCareItemIds(listOf("I1", "I2"), actor)

		val invocation = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }
		val sql = invocation.arguments[0] as String
		val args = invocation.arguments.drop(1).flatMap { arg ->
			if (arg is Array<*>) arg.toList() else listOf(arg)
		}
		assertTrue(sql.contains("list_open = 0"), sql)
		assertTrue(sql.contains("list_rank_time = ?"), sql)
		assertTrue(sql.contains("WHERE status IN (-1, 5)"), sql)
		assertTrue(sql.contains("AND care_item_id IN"), sql)
		assertEquals(NurseTaskStatus.CANCELLED, args[0])
		// list_rank_time 与 update_time 同取取消时刻
		assertEquals(Timestamp.from(at), args[1])
		assertEquals(Timestamp.from(at), args[2])
		assertEquals("N01", args[3])
		assertEquals("护士", args[4])
		assertEquals("I1", args[5])
		assertEquals("I2", args[6])
	}

	@Test
	fun `cancelPendingByCareItemIds empty ids skips update`() {
		val repo = NurseTaskWriter(jdbc, reader)

		repo.cancelPendingByCareItemIds(emptyList(), AuditActor("N01", "护士"))

		verifyNoInteractions(jdbc)
	}
}
