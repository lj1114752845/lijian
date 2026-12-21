package com.ljq.nursing.modules.user.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.account.UserAccountJdbcRepository
import com.ljq.nursing.modules.user.infra.his.UserHisSyncJdbcRepository
import com.ljq.nursing.modules.user.infra.rbac.UserRbacJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate
	private val at = Instant.parse("2026-11-01T00:00:00Z")
	private val actor = AuditActor("N1", "护士", at)

	@Test
	fun `findByEmpNos binds normalized distinct employee numbers once`() {
		assertTrue(repository(jdbc).findByEmpNos(listOf("N1", "", "N2", " N1 ")).isEmpty())

		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), org.mockito.ArgumentMatchers.any(RowMapper::class.java), eq("N1"), eq("N2"))
		assertTrue(sql.firstValue.contains("u.emp_no IN (?,?)"))
	}

	@Test
	fun `empty HIS user operations do not execute SQL`() {
		val repo = repository(jdbc)
		assertTrue(repo.findByEmpNos(listOf("", " ")).isEmpty())
		assertEquals(emptyMap<String, Long>(), repo.upsertHis(emptyList(), emptyList(), actor))
		repo.replaceWardScopesBatch(emptyMap(), actor)
		repo.replaceRolesBatch(emptyMap(), actor)
		verifyNoInteractions(jdbc)
	}

	@Test
	fun `upsertHis separates profile update and insert without changing passwords`() {
		val inserted = UserJdbcRepository.UserRow(
			id = 22, empNo = "N2", name = "李四", status = 1, reserved = 0,
			accountRealm = "CLINICAL", defaultDeptId = 2, defaultDeptName = null,
			lastLoginTime = null, createTime = null, createName = null,
			updateTime = null, updateName = null, source = "HIS",
		)
		whenever(jdbc.query(any<String>(), org.mockito.ArgumentMatchers.any(RowMapper::class.java), eq("N2"))).thenReturn(listOf(inserted))
		val update = UserJdbcRepository.HisProfileUpdate(11, "N1", "张三", 1, "13800000000", "护士", 1)
		val insert = UserJdbcRepository.HisInsert("N2", "李四", "new-password-hash", 2, null, "护士", 0)

		val ids = repository(jdbc).upsertHis(listOf(insert), listOf(update), actor)

		assertEquals(mapOf("N1" to 11L, "N2" to 22L), ids)
		val sql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc, times(2)).batchUpdate(sql.capture(), batches.capture())
		assertTrue(sql.firstValue.contains("UPDATE lmn_sys_user"))
		assertFalse(sql.firstValue.contains("password_hash"))
		assertTrue(sql.secondValue.contains("INSERT INTO lmn_sys_user"))
		assertTrue(sql.secondValue.contains("password_hash"))
		assertEquals(9, batches.firstValue.single().size)
		assertEquals(11L, batches.firstValue.single()[8])
		assertEquals(10, batches.secondValue.single().size)
		assertEquals("new-password-hash", batches.secondValue.single()[2])
		assertEquals(Timestamp.from(at), batches.secondValue.single()[7])
		verify(jdbc).query(any<String>(), org.mockito.ArgumentMatchers.any(RowMapper::class.java), eq("N2"))
	}

	@Test
	fun `replaceWardScopesBatch deletes target scopes once then inserts all rows`() {
		repository(jdbc).replaceWardScopesBatch(linkedMapOf(11L to "W1", 22L to "W2"), actor)

		val deleteSql = argumentCaptor<String>()
		verify(jdbc).update(deleteSql.capture(), eq(11L), eq(22L))
		assertTrue(deleteSql.firstValue.contains("DELETE FROM lmn_sys_user_scope"))
		assertTrue(deleteSql.firstValue.contains("user_id IN (?,?)"))
		val insertSql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc).batchUpdate(insertSql.capture(), batches.capture())
		assertTrue(insertSql.firstValue.contains("INSERT INTO lmn_sys_user_scope"))
		assertTrue(insertSql.firstValue.contains("'WARD'"))
		assertEquals(2, batches.firstValue.size)
		assertEquals(listOf(11L, "W1", Timestamp.from(at), "N1", "护士"), batches.firstValue[0].toList())
		assertEquals(listOf(22L, "W2", Timestamp.from(at), "N1", "护士"), batches.firstValue[1].toList())
	}

	@Test
	fun `replaceRolesBatch deletes target roles once then inserts all rows`() {
		repository(jdbc).replaceRolesBatch(linkedMapOf(11L to 3L, 22L to 4L), actor)

		val deleteSql = argumentCaptor<String>()
		verify(jdbc).update(deleteSql.capture(), eq(11L), eq(22L))
		assertTrue(deleteSql.firstValue.contains("DELETE FROM lmn_sys_user_role"))
		assertTrue(deleteSql.firstValue.contains("user_id IN (?,?)"))
		val insertSql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc).batchUpdate(insertSql.capture(), batches.capture())
		assertTrue(insertSql.firstValue.contains("INSERT INTO lmn_sys_user_role"))
		assertEquals(2, batches.firstValue.size)
		assertEquals(listOf(11L, 3L, Timestamp.from(at), "N1", "护士"), batches.firstValue[0].toList())
		assertEquals(listOf(22L, 4L, Timestamp.from(at), "N1", "护士"), batches.firstValue[1].toList())
	}

	private fun repository(jdbc: JdbcTemplate): UserJdbcRepository {
		val accounts = UserAccountJdbcRepository(jdbc)
		return UserJdbcRepository(
			accounts,
			UserHisSyncJdbcRepository(jdbc, accounts),
			UserRbacJdbcRepository(jdbc),
		)
	}
}
