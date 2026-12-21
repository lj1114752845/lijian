package com.ljq.nursing.common.exception

import com.ljq.nursing.common.api.ApiCodes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import java.sql.SQLException

class UniqueConflictsTest {
	private val nurseTaskSqlSnippet = """
		PreparedStatementCallback; SQL [
		FROM lmn_nurse_task t
		LEFT JOIN lmn_sys_dept d ON UPPER(d.type) = 'WARD'
		AND (d.code = v.ward_code OR d.his_code = v.ward_code)
		WHERE d.code IN (?)
		]
	""".trimIndent()

	@Test
	fun `DuplicateKeyException is unique`() {
		assertTrue(UniqueConflicts.looksLikeUnique(DuplicateKeyException("dup")))
	}

	@Test
	fun `DataIntegrityViolation alone is not unique`() {
		assertFalse(
			UniqueConflicts.looksLikeUnique(
				DataIntegrityViolationException("FK fails on lmn_nurse_task"),
			),
		)
	}

	@Test
	fun `FK integrity with nurse-task JOIN text is not unique`() {
		val ex = DataIntegrityViolationException(
			"$nurseTaskSqlSnippet; Cannot add or update a child row: a foreign key constraint fails",
		)
		assertFalse(UniqueConflicts.looksLikeUnique(ex))
	}

	@Test
	fun `MySQL 1062 is unique`() {
		assertTrue(UniqueConflicts.looksLikeUnique(SQLException("Duplicate entry", "23000", 1062)))
	}

	@Test
	fun `DataIntegrity wrapping SQLException 1062 is unique`() {
		val root = SQLException("Duplicate entry 'x' for key 'PRIMARY'", "23000", 1062)
		val wrapped = DataIntegrityViolationException("integrity", root)
		assertTrue(UniqueConflicts.looksLikeUnique(wrapped))
	}

	@Test
	fun `nurse-task SQL JOIN must not map to dept conflict`() {
		val sqlish = Exception(
			"""
			$nurseTaskSqlSnippet
			; Duplicate entry 'W01' for key 'uk_lmn_nurse_task_source'
			""".trimIndent(),
		)
		assertTrue(UniqueConflicts.looksLikeUnique(sqlish))
		// 旧逻辑会因 lmn_sys_dept + code 误报「科室编码已存在」
		assertEquals("编码已存在", UniqueConflicts.resolveConflictMessage(sqlish))
	}

	@Test
	fun `JOIN text alone without duplicate must not look unique`() {
		assertFalse(UniqueConflicts.looksLikeUnique(Exception(nurseTaskSqlSnippet)))
	}

	@Test
	fun `real dept uk maps to 科室编码已存在`() {
		val ex = DuplicateKeyException("Duplicate entry 'NK' for key 'uk_lmn_sys_dept_code'")
		assertEquals("科室编码已存在", UniqueConflicts.resolveConflictMessage(ex))
	}

	@Test
	fun `dept his_code uk maps to 科室编码已存在`() {
		val ex = DuplicateKeyException("Duplicate entry 'H1' for key 'uk_lmn_sys_dept_his_code'")
		assertEquals("科室编码已存在", UniqueConflicts.resolveConflictMessage(ex))
	}

	@Test
	fun `emp_no uk maps to 工号已存在`() {
		val ex = DuplicateKeyException("Duplicate entry 'N01' for key 'uk_lmn_sys_user_emp_no'")
		assertEquals("工号已存在", UniqueConflicts.resolveConflictMessage(ex))
	}

	@Test
	fun `runOrConflict maps DuplicateKey to BizException`() {
		val ex = assertThrows(BizException::class.java) {
			UniqueConflicts.runOrConflict("工号已存在") {
				throw DuplicateKeyException("dup")
			}
		}
		assertEquals(ApiCodes.CONFLICT, ex.code)
		assertEquals("工号已存在", ex.message)
	}

	@Test
	fun `runOrConflict rethrows non-unique DataIntegrity`() {
		assertThrows(DataIntegrityViolationException::class.java) {
			UniqueConflicts.runOrConflict("工号已存在") {
				throw DataIntegrityViolationException("foreign key constraint fails")
			}
		}
	}
}
