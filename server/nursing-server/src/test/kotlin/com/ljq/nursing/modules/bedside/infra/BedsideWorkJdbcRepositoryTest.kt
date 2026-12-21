package com.ljq.nursing.modules.bedside.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

/**
 * 床旁作业 upsert 并发幂等（审查报告 一.10）：
 * HIS 重推并发撞 uk_bedside_work_source 时不得冒 500，开放态转更新、终态 SKIPPED。
 * 注意：插入参数含大量 null，须用 ArgumentMatchers.any()（匹配 null），
 * mockito-kotlin 的 any() 不匹配 null。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideWorkJdbcRepositoryTest {
	@Mock lateinit var jdbc: JdbcTemplate

	private val actor = AuditActor(empNo = "HIS", name = "HIS")

	private fun insert() = BedsideWorkJdbcRepository.WorkInsert(
		category = "MED_ORAL",
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "给药",
		barcode = null,
		sourceType = "HIS_EXEC",
		sourceRefId = "EP1",
		payload = null,
		planTime = null,
		dueTime = null,
	)

	@Test
	fun `upsert duplicate key on open row falls back to update`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenReturn(emptyList<BedsideWorkRow>(), listOf(workRow(BedsideWorkStatuses.PENDING)))
		// INSERT 20 个占位符：首次撞唯一键，回读后 UPDATE（15 个参数）命中 1 行
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenThrow(DuplicateKeyException("uk_bedside_work_source"))
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenReturn(1)

		val result = BedsideWorkJdbcRepository(jdbc).upsert(insert(), actor)

		assertEquals(BedsideWorkJdbcRepository.UpsertResult.UPDATED, result)
	}

	@Test
	fun `upsert duplicate key on done row is skipped`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenReturn(emptyList<BedsideWorkRow>(), listOf(workRow(BedsideWorkStatuses.DONE)))
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenThrow(DuplicateKeyException("uk_bedside_work_source"))

		val result = BedsideWorkJdbcRepository(jdbc).upsert(insert(), actor)

		assertEquals(BedsideWorkJdbcRepository.UpsertResult.SKIPPED, result)
	}

	@Test
	fun `advanceStep is a CAS on the stored pointer`() {
		var sql = ""
		var args: Array<Any?> = emptyArray()
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			args = inv.arguments.drop(1).toTypedArray()
			1
		}

		val rows = BedsideWorkJdbcRepository(jdbc).advanceStep("W1", "EXEC", "SEND", actor)

		assertEquals(1, rows)
		assertTrue(sql.contains("current_action <=> ?"), sql)
		assertEquals("W1", args[4])
		assertEquals("EXEC", args[5])
	}

	@Test
	fun `upsert update never overwrites frozen category`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenReturn(listOf(workRow(BedsideWorkStatuses.PENDING)))
		var updateSql = ""
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenAnswer { inv ->
			updateSql = inv.getArgument(0)
			1
		}

		val result = BedsideWorkJdbcRepository(jdbc).upsert(insert(), actor)

		assertEquals(BedsideWorkJdbcRepository.UpsertResult.UPDATED, result)
		assertTrue(!updateSql.contains("category ="), "UPDATE 不得改写 category：$updateSql")
	}

	@Test
	fun `upsert update preserves nursing progress keys in payload`() {
		// 01-H3：HIS 重推不得把输液/皮试在途进度冲回初始态
		val existingPayload = """
			{"hisOrderId":"O1","execPlanId":"EP1","itemName":"旧嘱","infusionPhase":"INFUSING",
			 "startedAt":"2026-03-21T08:05:00Z","dripRate":"40","startEmpNo":"N001","startEmpName":"护士甲",
			 "skinPhase":"RESULT","sheetCode":"SKIN_SHEET"}
		""".trimIndent()
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenReturn(listOf(workRow(BedsideWorkStatuses.PENDING, payload = existingPayload)))
		var updateSql = ""
		var updateArgs: Array<Any?> = emptyArray()
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenAnswer { inv ->
			updateSql = inv.getArgument(0)
			updateArgs = inv.arguments.drop(1).toTypedArray()
			1
		}
		val incoming = """
			{"hisOrderId":"O1","execPlanId":"EP1","itemName":"新嘱","infusionPhase":"PENDING_START","barcode":"BC9"}
		""".trimIndent()

		val result = BedsideWorkJdbcRepository(jdbc).upsert(insert().copy(payload = incoming), actor)

		assertEquals(BedsideWorkJdbcRepository.UpsertResult.UPDATED, result)
		val payloadArg = updateArgs.firstOrNull { it is String && it.contains("execPlanId") } as? String
		assertTrue(payloadArg != null, "UPDATE 未携带 payload：args=${updateArgs.toList()}")
		val merged = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().readTree(payloadArg!!)
		assertEquals("INFUSING", merged.path("infusionPhase").asText(), "输液进度被 HIS 重推重置")
		assertEquals("2026-03-21T08:05:00Z", merged.path("startedAt").asText())
		assertEquals("40", merged.path("dripRate").asText())
		assertEquals("N001", merged.path("startEmpNo").asText())
		assertEquals("RESULT", merged.path("skinPhase").asText(), "皮试进度被 HIS 重推重置")
		assertEquals("SKIN_SHEET", merged.path("sheetCode").asText())
		assertEquals("新嘱", merged.path("itemName").asText(), "HIS 来源键应覆盖")
		assertEquals("BC9", merged.path("barcode").asText())
	}

	@Test
	fun `upsert update keeps old payload when incoming payload absent`() {
		// 01-H3：入站不带 payload 时保留原载荷，不得清空
		val existingPayload = """{"execPlanId":"EP1","infusionPhase":"INFUSING"}"""
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenReturn(listOf(workRow(BedsideWorkStatuses.PENDING, payload = existingPayload)))
		var updateArgs: Array<Any?> = emptyArray()
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
				ArgumentMatchers.any(), ArgumentMatchers.any(),
			),
		).thenAnswer { inv ->
			updateArgs = inv.arguments.drop(1).toTypedArray()
			1
		}

		BedsideWorkJdbcRepository(jdbc).upsert(insert().copy(payload = null), actor)

		val payloadArg = updateArgs.firstOrNull { it is String && it.contains("execPlanId") } as? String
		assertTrue(payloadArg != null, "原 payload 被清空：args=${updateArgs.toList()}")
		val merged = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().readTree(payloadArg!!)
		assertEquals("INFUSING", merged.path("infusionPhase").asText())
	}

	@Test
	fun `cancelled filter includes executed-then-cancelled works`() {
		val sql = captureListQuery(status = "CANCELLED")

		// 已执行作废（4）须能在「已取消」筛选看到，与执行中作废（3）、未执行取消（2）同桶
		assertTrue(sql.contains("status IN (2,3,4)"), sql)
	}

	@Test
	fun `pending filter means no terminal status`() {
		val sql = captureListQuery(status = "PENDING")

		// 待执行 = 未完成（-1），输液在途也在这一个码里，不按类型拼状态集合
		assertTrue(sql.contains("status IN (-1)"), sql)
	}

	/** 捕获 listByCureNo 生成的 SQL。 */
	private fun captureListQuery(status: String): String {
		var sql = ""
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideWorkRow>>(), any(), any()))
			.thenAnswer { inv ->
				sql = inv.getArgument(0)
				emptyList<BedsideWorkRow>()
			}
		BedsideWorkJdbcRepository(jdbc).listByCureNo("C1", status = status)
		return sql
	}

	private fun workRow(status: Int, payload: String? = null) = BedsideWorkRow(
		id = "W1",
		category = "MED_ORAL",
		flowVersion = 1,
		status = status,
		currentAction = null,
		groupId = null,
		cureNo = "C1",
		patientId = "P1",
		visitId = "V1",
		wardCode = "W1",
		title = "给药",
		barcode = null,
		sourceType = "HIS_EXEC",
		sourceRefId = "EP1",
		payload = payload,
		planTime = null,
		dueTime = null,
		startedAt = null,
		endedAt = null,
		createTime = null,
		createBy = null,
		createName = null,
		updateTime = null,
		updateBy = null,
		updateName = null,
	)
}