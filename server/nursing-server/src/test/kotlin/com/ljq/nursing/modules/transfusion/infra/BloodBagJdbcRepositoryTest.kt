package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant

/**
 * 血袋推进 SQL 守卫须真实生效（复审回归）：用真实 SQL 字符串断言，避免打桩掩盖缺条件。
 * 这里不逐参数打桩（vararg 里带 null 的取值容易匹配不上），
 * 直接给 JdbcTemplate 一个记录型 Answer：把最近一次 update 的 SQL 与参数抓下来。
 */
class BloodBagJdbcRepositoryTest {
	private val actor = AuditActor(empNo = "N1", name = "护士", at = Instant.parse("2026-01-01T00:00:00Z"))

	private var lastSql: String = ""
	private var lastArgs: List<Any?> = emptyList()

	private fun repo(): BloodBagJdbcRepository {
		val jdbc = Mockito.mock(JdbcTemplate::class.java) { inv ->
			if (inv.method.name == "update") {
				lastSql = inv.arguments[0] as String
				lastArgs = inv.arguments.drop(1).flatMap { arg ->
					if (arg is Array<*>) arg.toList() else listOf(arg)
				}
				1
			} else {
				when (inv.method.returnType) {
					Int::class.javaPrimitiveType, Int::class.javaObjectType -> 0
					else -> null
				}
			}
		}
		return BloodBagJdbcRepository(jdbc)
	}

	@Test
	fun `advance action only guards pending bags so repeated tours pass`() {
		repo().advanceAction("B1", "OBSERVE", "OBSERVE2", actor)

		assertTrue(lastSql.isNotEmpty(), "update 未被记录")
		val where = lastSql.substringAfter("WHERE", "")
		// 观察不改时间戳：END 前可配置多条巡视，守卫只认「还没结论」
		assertTrue(where.contains("status = ${BloodBagStatuses.PENDING}"), "WHERE 须只放行未走完：$lastSql")
		assertTrue(!where.contains("STARTED"), "WHERE 不应再按环节拦：$lastSql")
		assertTrue(where.contains("current_action = ?"), "WHERE 必须校验当前动作，防止迟到 ACK 回写旧指针")
		assertEquals(BloodBagStatuses.PENDING, lastArgs[0])
		assertEquals("OBSERVE2", lastArgs[1])
		assertEquals("OBSERVE", lastArgs.last())
	}

	@Test
	fun `advance action appends done conclusion when no next step`() {
		repo().advanceAction("B1", "RECORD", null, actor)

		assertTrue(lastSql.isNotEmpty(), "update 未被记录")
		assertEquals(BloodBagStatuses.DONE, lastArgs[0])
	}

	@Test
	fun `mark ended only accepts started and unfinished bags`() {
		repo().markEnded("B1", Instant.now(), "RECYCLE", actor)

		assertTrue(lastSql.isNotEmpty(), "update 未被记录")
		val where = lastSql.substringAfter("WHERE", "")
		assertTrue(where.contains("status = ${BloodBagStatuses.PENDING}"), lastSql)
		assertTrue(where.contains("started_at IS NOT NULL"), "未开始的袋不得结束：$lastSql")
		assertTrue(where.contains("ended_at IS NULL"), "重复结束须命中 0 行：$lastSql")
		// 有后续步骤 → 仍为未走完
		assertEquals(BloodBagStatuses.PENDING, lastArgs[0])
	}

	@Test
	fun `mark returned accepts unstarted or ended bags`() {
		repo().markReturned("B1", Instant.now(), null, actor)

		assertTrue(lastSql.isNotEmpty(), "update 未被记录")
		val where = lastSql.substringAfter("WHERE", "")
		assertTrue(where.contains("returned_at IS NULL"), "重复回收须命中 0 行：$where")
		assertTrue(where.contains("started_at IS NULL OR ended_at IS NOT NULL"), "只允许未输注或已结束退回：$where")
		// 末步回收 → 直接补结论 1
		assertEquals(BloodBagStatuses.DONE, lastArgs[0])
	}

	@Test
	fun `cancel open only touches unstarted bags`() {
		repo().cancelOpen("B1", actor)

		assertTrue(lastSql.isNotEmpty(), "update 未被记录")
		assertTrue(lastSql.contains("started_at IS NULL"), "已开始输注的袋不得取消：$lastSql")
		assertTrue(lastSql.contains("status = ${BloodBagStatuses.PENDING}"), lastSql)
		assertTrue(lastSql.contains("status = ${BloodBagStatuses.CANCELLED}"), "取消须落未执行取消码：$lastSql")
	}
}
