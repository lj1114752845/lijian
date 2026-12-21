package com.ljq.nursing.modules.nursetask.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NurseTaskJdbcRepositoryTest {

	@Mock
	lateinit var jdbc: JdbcTemplate

	@Test
	fun `findByWardKeys empty keys skips query`() {
		val repo = NurseTaskJdbcRepository(jdbc)
		assertTrue(repo.findByWardKeys(emptyList()).isEmpty())
		verify(jdbc, never()).query(any(String::class.java), any(RowMapper::class.java), any())
	}

	@Test
	fun `findByWardKeys with viewer only restricts assigned tasks`() {
		var sql = ""
		// 病人段 keys + viewer + 病区段 keys + viewer + limit = 5
		whenever(
			jdbc.query(
				any(String::class.java),
				any(RowMapper::class.java),
				any(), any(), any(), any(), any(),
			),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByWardKeys(listOf("NK1W"), viewerEmpNo = "N01", limit = 100)

		assertTrue(sql.contains("UNION ALL"), sql)
		assertTrue(sql.contains("UPPER(t.assignee_emp_no) = UPPER(?)"), sql)
		assertTrue(sql.contains("NULLIF(TRIM(t.assignee_emp_no), '') IS NULL"), sql)
		// 加急/ST 纳入 SQL 排序，LIMIT 截断前与展示序同口径
		assertTrue(Regex("""(?i)ORDER BY\s+list_open\s+DESC\s*,\s*CASE WHEN UPPER\(IFNULL\(JSON_UNQUOTE\(JSON_EXTRACT\(payload,\s*'\$\.priorityCode'\)\),\s*''\)\) IN \('ST','STAT','IMMEDIATE','URGENT','立即'\) THEN 1 ELSE 0 END DESC\s*,\s*list_rank_time\s+DESC""").containsMatchIn(sql), sql)
		assertFalse(sql.contains("duty_nurse_emp_no"), sql)
	}

	@Test
	fun `findByWardKeys myPatients filters duty nurse for unassigned`() {
		var sql = ""
		// 病人段 keys + viewer×2 + 病区段 keys + viewer + limit = 6
		whenever(
			jdbc.query(
				any(String::class.java),
				any(RowMapper::class.java),
				any(), any(), any(), any(), any(), any(),
			),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByWardKeys(
			listOf("NK1W"),
			viewerEmpNo = "N01",
			myPatients = true,
			limit = 100,
		)

		assertTrue(sql.contains("UNION ALL"), sql)
		assertTrue(sql.contains("UPPER(t.assignee_emp_no) = UPPER(?)"), sql)
		assertTrue(sql.contains("UPPER(v.duty_nurse_emp_no) = UPPER(?)"), sql)
		assertTrue(Regex("""(?i)ORDER BY\s+list_open\s+DESC\s*,\s*CASE WHEN UPPER\(IFNULL\(JSON_UNQUOTE\(JSON_EXTRACT\(payload,\s*'\$\.priorityCode'\)\),\s*''\)\) IN \('ST','STAT','IMMEDIATE','URGENT','立即'\) THEN 1 ELSE 0 END DESC\s*,\s*list_rank_time\s+DESC""").containsMatchIn(sql), sql)
	}

	@Test
	fun `findByWardKeys without viewer omits visibility filter`() {
		var sql = ""
		// 病人段 keys + 病区段 keys + limit = 3
		whenever(
			jdbc.query(
				any(String::class.java),
				any(RowMapper::class.java),
				any(), any(), any(),
			),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByWardKeys(listOf("NK1W"), limit = 100)

		assertTrue(sql.contains("UNION ALL"), sql)
		assertFalse(sql.contains("UPPER(t.assignee_emp_no)"), sql)
		assertFalse(sql.contains("duty_nurse_emp_no"), sql)
		assertTrue(Regex("""(?i)ORDER BY\s+list_open\s+DESC\s*,\s*CASE WHEN UPPER\(IFNULL\(JSON_UNQUOTE\(JSON_EXTRACT\(payload,\s*'\$\.priorityCode'\)\),\s*''\)\) IN \('ST','STAT','IMMEDIATE','URGENT','立即'\) THEN 1 ELSE 0 END DESC\s*,\s*list_rank_time\s+DESC""").containsMatchIn(sql), sql)
	}

	@Test
	fun `findByCureNo without viewer omits assignee filter`() {
		var sql = ""
		whenever(
			jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any()),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByCureNo("C1", limit = 500)

		assertTrue(sql.contains("t.cure_no = ?"), sql)
		assertTrue(sql.contains("FROM lmn_nurse_task t"), sql)
		assertTrue(Regex("""(?i)ORDER BY\s+t\.list_open\s+DESC\s*,\s*CASE WHEN UPPER\(IFNULL\(JSON_UNQUOTE\(JSON_EXTRACT\(t\.payload,\s*'\$\.priorityCode'\)\),\s*''\)\) IN \('ST','STAT','IMMEDIATE','URGENT','立即'\) THEN 1 ELSE 0 END DESC\s*,\s*t\.list_rank_time\s+DESC""").containsMatchIn(sql), sql)
		assertFalse(sql.contains("UPPER(t.assignee_emp_no)"), sql)
		assertFalse(sql.contains("duty_nurse"), sql)
	}

	@Test
	fun `findByCureNo with viewer filters assigned tasks`() {
		var sql = ""
		whenever(
			jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByCureNo("C1", viewerEmpNo = "N01", limit = 500)

		assertTrue(sql.contains("t.cure_no = ?"), sql)
		assertTrue(sql.contains("UPPER(t.assignee_emp_no)"), sql)
		assertFalse(sql.contains("duty_nurse"), sql)
	}

	@Test
	fun `cancelBySourceExact covers SKIP status`() {
		var sql = ""
		whenever(
			jdbc.update(
				any<String>(),
				any<Any>(), any<Any>(), any<Any>(), any<Any>(), any<Any>(), any<Any>(),
			),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			1
		}

		NurseTaskJdbcRepository(jdbc).cancelBySourceExact(
			"HIS_EXEC",
			"EP1",
			com.ljq.nursing.common.audit.AuditActor(empNo = "HIS", name = "HIS"),
		)

		// SKIP(5) 的任务也要能被 HIS 停嘱/作废覆盖，不留僵尸待办
		assertTrue(sql.contains("status IN (-1, 1, 5)"), sql)
		assertTrue(sql.contains("THEN 4 ELSE 2 END"), sql)
	}

	@Test
	fun `upsertExternal update keeps assignee and sheet when incoming absent`() {
		// 01-H3：HIS 重推不带指派/文书时不得清空护士指派与已绑文书
		val existing = taskRow(assigneeEmpNo = "N001", assigneeName = "护士甲", sheetCode = "SHEET_A", payload = null)
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any()))
			.thenReturn(listOf(existing))
		// 开放态守卫命中：UPDATE 影响 1 行
		whenever(jdbc.update(any(String::class.java), ArgumentMatchers.any(Array<Any>::class.java)))
			.thenAnswer { 1 }
		val result = NurseTaskJdbcRepository(jdbc).upsertExternal(externalInsert(), actor())

		assertEquals(NurseTaskJdbcRepository.UpsertResult.UPDATED, result)
		val sql = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }.arguments[0] as String
		assertTrue(sql.contains("assignee_emp_no = COALESCE(?, assignee_emp_no)"), sql)
		assertTrue(sql.contains("assignee_name = COALESCE(?, assignee_name)"), sql)
		assertTrue(sql.contains("sheet_code = COALESCE(?, sheet_code)"), sql)
	}

	@Test
	fun `upsertExternal update preserves nursing progress keys`() {
		// 01-H3：已交证据 evidenceForms、高危 measureId、衍生任务 parentTaskId 不得被 HIS 重推抹掉
		val existing = taskRow(
			payload = """{"criticalId":"CR1","evidenceForms":[{"key":"1","done":true}],"measureId":88,"parentTaskId":"T-PARENT"}""",
		)
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any()))
			.thenReturn(listOf(existing))
		val incoming = externalInsert(payload = """{"criticalId":"CR1","resultValue":"7.2"}""")

		NurseTaskJdbcRepository(jdbc).upsertExternal(incoming, actor())

		val args = Mockito.mockingDetails(jdbc).invocations
			.first { it.method.name == "update" }.arguments.drop(1)
		val payloadArg = args.firstOrNull { it is String && it.contains("criticalId") } as? String
		assertTrue(payloadArg != null, "UPDATE 未携带 payload")
		val merged = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().readTree(payloadArg!!)
		assertTrue(merged.path("evidenceForms").isArray && merged.path("evidenceForms").size() == 1, "已交证据 evidenceForms 被重推清空")
		assertEquals(88, merged.path("measureId").asInt(), "高危 measureId 被重推清空")
		assertEquals("T-PARENT", merged.path("parentTaskId").asText(), "parentTaskId 被重推清空")
		assertEquals("7.2", merged.path("resultValue").asText(), "HIS 来源键应覆盖")
	}

	private fun actor() = com.ljq.nursing.common.audit.AuditActor(empNo = "HIS", name = "HIS")

	private fun externalInsert(payload: String? = null) = NurseTaskJdbcRepository.ExternalTaskInsert(
		taskType = "his_task",
		title = "HIS 下发",
		content = null,
		usageText = null,
		freq = null,
		patientId = "P1",
		visitId = "101",
		cureNo = "C1",
		wardCode = "W1",
		planTime = null,
		dueTime = null,
		sourceType = "HIS_TASK",
		sourceRefId = "CR1",
		sourceEvent = "CRITICAL_RAISED",
		payload = payload,
	)

	private fun taskRow(
		assigneeEmpNo: String? = null,
		assigneeName: String? = null,
		sheetCode: String? = null,
		payload: String? = null,
	) = NurseTaskJdbcRepository.TaskRow(
		id = "T1",
		careItemId = null,
		taskType = "his_task",
		title = "HIS 下发",
		content = null,
		usageText = null,
		freq = null,
		status = NurseTaskStatus.PENDING,
		patientId = "P1",
		visitId = "101",
		cureNo = "C1",
		planTime = null,
		dueTime = null,
		assigneeEmpNo = assigneeEmpNo,
		assigneeName = assigneeName,
		executorEmpNo = null,
		executorName = null,
		sourceType = "HIS_TASK",
		sourceRefId = "CR1",
		sourceEvent = null,
		sourceRecordId = null,
		sourceSubCode = null,
		sheetCode = sheetCode,
		payload = payload,
		completeTime = null,
		completeBy = null,
		completeName = null,
		createTime = null,
		createBy = null,
		createName = null,
		updateTime = null,
		updateBy = null,
		updateName = null,
	)

	@Test
	fun `findByCureNo filters status by plain equality`() {
		var sql = ""
		var args: Array<Any?> = emptyArray()
		whenever(
			jdbc.query(any(String::class.java), any(RowMapper::class.java), any(), any(), any()),
		).thenAnswer { inv ->
			sql = inv.getArgument(0)
			args = inv.arguments.drop(2).toTypedArray()
			emptyList<NurseTaskJdbcRepository.TaskRow>()
		}

		NurseTaskJdbcRepository(jdbc).findByCureNo("C1", status = NurseTaskStatus.PENDING, limit = 500)

		// 逾期不再是状态码：筛选只做等值比较，不再拼 due_time 分支
		assertTrue(sql.contains("AND t.status = ?"), sql)
		assertFalse(sql.contains("due_time <"), sql)
		assertTrue(args.any { it == -1 }, "args=$args")
	}
}
