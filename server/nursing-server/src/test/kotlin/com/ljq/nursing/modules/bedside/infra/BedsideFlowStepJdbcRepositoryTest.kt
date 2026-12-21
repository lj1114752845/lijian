package com.ljq.nursing.modules.bedside.infra

import com.ljq.nursing.common.audit.AuditActor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

/**
 * 流程步骤 upsert 的行定位：传 id 时按行更新（支持改动作编码），不传走 category+version+action。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BedsideFlowStepJdbcRepositoryTest {
	@Mock lateinit var jdbc: JdbcTemplate

	private val actor = AuditActor(empNo = "N001", name = "护士甲")

	private class Captured {
		var sql: String = ""
		var args: Array<Any?> = emptyArray()
	}

	private fun upsert(id: String? = null, action: String = "START", flowVersion: Int = 1) =
		BedsideFlowStepJdbcRepository.Upsert(
			category = "INFUSION",
			flowVersion = flowVersion,
			action = action,
			actionName = "开始",
			stepType = "EXEC",
			sortNo = 10,
			required = false,
			enabled = true,
			scanJson = null,
			uiOptions = null,
			id = id,
		)

	private fun row(id: String = "R1", action: String = "START") = BedsideFlowStepRow(
		id = id,
		category = "INFUSION",
		flowVersion = 1,
		action = action,
		actionName = "开始",
		stepType = "EXEC",
		isEntry = false,
		sortNo = 10,
		required = false,
		enabled = true,
		scanJson = null,
		uiOptions = null,
		hisWriteback = false,
		name = null,
		remark = null,
		createTime = null,
		updateTime = null,
	)

	private fun captureUpdate(out: Captured) = stubUpdate(out, argCount = 17)

	private fun captureInsert(out: Captured) = stubUpdate(out, argCount = 18)

	/** 按实际占位符数量生成匹配器：用循环避免手数错位。 */
	private fun stubUpdate(out: Captured, argCount: Int) {
		whenever(
			jdbc.update(
				ArgumentMatchers.any(String::class.java),
				*Array<Any?>(argCount) { ArgumentMatchers.any() },
			),
		).thenAnswer { inv ->
			out.sql = inv.getArgument(0)
			out.args = inv.arguments.drop(1).toTypedArray()
			1
		}
	}

	@Test
	fun `upsert with id updates row by id and rewrites action`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideFlowStepRow>>(), any()))
			.thenReturn(listOf(row("R1")))
		val update = Captured()
		captureUpdate(update)

		val returned = BedsideFlowStepJdbcRepository(jdbc)
			.upsert(upsert(id = "R1", action = "start_new", flowVersion = 2), actor)

		assertEquals("R1", returned)
		assertFalse(update.sql.contains("INSERT"), update.sql)
		assertTrue(update.sql.contains("action = ?"), update.sql)
		assertTrue(update.sql.contains("WHERE id = ?"), update.sql)
		assertEquals(2, update.args[0], "flow_version 应随行更新")
		assertEquals("START_NEW", update.args[1], "动作编码应随行更新")
		assertEquals("R1", update.args[16], "UPDATE 必须按 id 定位")
	}

	@Test
	fun `upsert without id inserts a new row`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideFlowStepRow>>(), any(), any(), any()))
			.thenReturn(emptyList())
		val insert = Captured()
		captureInsert(insert)

		val returned = BedsideFlowStepJdbcRepository(jdbc).upsert(upsert(), actor)

		assertTrue(returned.isNotBlank())
		assertTrue(insert.sql.contains("INSERT INTO lmn_bedside_flow_step"), insert.sql)
		assertEquals(returned, insert.args[0])
		assertEquals("INFUSION", insert.args[1])
		assertEquals("START", insert.args[3])
	}

	@Test
	fun `upsert with unknown id falls back to action lookup`() {
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideFlowStepRow>>(), any()))
			.thenReturn(emptyList())
		whenever(jdbc.query(any<String>(), any<RowMapper<BedsideFlowStepRow>>(), any(), any(), any()))
			.thenReturn(listOf(row("R9")))
		val update = Captured()
		captureUpdate(update)

		val returned = BedsideFlowStepJdbcRepository(jdbc)
			.upsert(upsert(id = "MISSING", action = "START"), actor)

		assertEquals("R9", returned)
		assertEquals("R9", update.args[16])
	}
}
