package com.ljq.nursing.modules.handover.infra

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.sql.Timestamp
import java.time.LocalDateTime

/** 交班状态机 CAS 守卫与在床状态 SQL 下推（H1/P5）。 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HandJdbcRepositoryTest {

	@Mock lateinit var jdbc: JdbcTemplate
	private val now = LocalDateTime.of(2026, 11, 1, 8, 0)

	@Test
	fun `markSubmitted guards draft status`() {
		val repo = HandJdbcRepository(jdbc)
		repo.markSubmitted(1L, "N1", "护士", now)
		val sql = argumentCaptor<String>()
		verify(jdbc).update(sql.capture(), any(), any(), any(), any(), any(), any(), any())
		assertTrue(sql.firstValue.contains("AND status = 'DRAFT'"), sql.firstValue)
	}

	@Test
	fun `markAccepted guards submitted status`() {
		val repo = HandJdbcRepository(jdbc)
		repo.markAccepted(1L, "N1", "护士", now)
		val sql = argumentCaptor<String>()
		verify(jdbc).update(sql.capture(), any(), any(), any(), any(), any(), any(), any())
		assertTrue(sql.firstValue.contains("AND status = 'SUBMITTED'"), sql.firstValue)
	}

	@Test
	fun `markCancelled guards not accepted`() {
		val repo = HandJdbcRepository(jdbc)
		repo.markCancelled(1L, "N1", "护士", now)
		val sql = argumentCaptor<String>()
		verify(jdbc).update(sql.capture(), any(), any(), any(), any())
		assertTrue(sql.firstValue.contains("AND status IN ('DRAFT', 'SUBMITTED')"), sql.firstValue)
	}

	@Test
	fun `updateShiftSummary guards cancelled`() {
		val repo = HandJdbcRepository(jdbc)
		repo.updateShiftSummary(1L, "综述", "N1", "护士", now)
		val sql = argumentCaptor<String>()
		verify(jdbc).update(sql.capture(), any(), any(), any(), any(), any())
		assertTrue(sql.firstValue.contains("AND status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')"), sql.firstValue)
	}

	@Test
	fun `updatePatientNotes guards shift status`() {
		val repo = HandJdbcRepository(jdbc)
		repo.updatePatientNotes(1L, 1, "f", null, null, null, null, null, "N1", "护士", now)
		val sql = argumentCaptor<String>()
		verify(jdbc).update(sql.capture(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
		assertTrue(sql.firstValue.contains("EXISTS"), sql.firstValue)
		assertTrue(sql.firstValue.contains("s.status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')"), sql.firstValue)
	}

	@Test
	fun `empty patient batches do not execute SQL`() {
		val repo = HandJdbcRepository(jdbc)
		repo.insertPatients(1L, emptyList(), now, "N1", "护士")
		repo.updatePatientNotesBatch(emptyList(), "N1", "护士", now)
		verifyNoInteractions(jdbc)
	}

	@Test
	fun `insertPatients binds every snapshot column in one batch`() {
		val repo = HandJdbcRepository(jdbc)
		val visit = HandJdbcRepository.VisitSnap(
			visitId = 101, patientId = "P1", hisVisitId = "H1", cureNo = "C1", bedNo = "01",
			name = "张三", sex = "男", ageText = "40岁", nurseLevel = "I", dangerLevel = null,
			diagnosis = "诊断", riskTags = null, status = "IN",
		)
		val row = HandJdbcRepository.PatientInsert(
			visit = visit, category = "IN_WARD", sortOrder = 2, modelCode = "SBAR",
			focusNote = "要点", situation = null, background = null, assessment = null,
			recommendation = null, todoText = null,
		)

		repo.insertPatients(10L, listOf(row), now, "N1", "护士")

		val sql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc).batchUpdate(sql.capture(), batches.capture())
		assertTrue(sql.firstValue.contains("INSERT INTO lmn_hand_patient"))
		val args = batches.firstValue.single()
		assertEquals(25, args.size)
		assertEquals(10L, args[0])
		assertEquals(101L, args[1])
		assertEquals(2, args[13])
		assertEquals("SBAR", args[14])
		assertNull(args[16])
		assertEquals(Timestamp.valueOf(now), args[22])
		assertEquals("N1", args[23])
		assertEquals("护士", args[24])
	}

	@Test
	fun `updatePatientNotesBatch keeps status guard and returns partial counts`() {
		whenever(
			jdbc.batchUpdate(any(String::class.java), org.mockito.ArgumentMatchers.any<List<Array<Any?>>>()),
		).thenReturn(intArrayOf(1, 0))
		val repo = HandJdbcRepository(jdbc)
		val rows = listOf(
			HandJdbcRepository.PatientNotesUpdate(3L, 1, "要点", null, null, null, null, null),
			HandJdbcRepository.PatientNotesUpdate(4L, 0, null, "现状", null, null, null, "待办"),
		)

		val counts = repo.updatePatientNotesBatch(rows, "N1", "护士", now)

		assertEquals(intArrayOf(1, 0).toList(), counts.toList())
		val sql = argumentCaptor<String>()
		val batches = argumentCaptor<List<Array<Any?>>>()
		verify(jdbc).batchUpdate(sql.capture(), batches.capture())
		assertTrue(sql.firstValue.contains("EXISTS"))
		assertTrue(sql.firstValue.contains("s.status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED')"))
		assertEquals(11, batches.firstValue[0].size)
		assertEquals(3L, batches.firstValue[0][10])
		assertEquals(0, batches.firstValue[1][0])
		assertEquals("待办", batches.firstValue[1][6])
		assertEquals(4L, batches.firstValue[1][10])
	}

	@Test
	fun `findVisitsForWard pushes on-bed status filter`() {
		whenever(jdbc.query(any(String::class.java), any(RowMapper::class.java), any()))
			.thenReturn(emptyList<HandJdbcRepository.VisitSnap>())
		val repo = HandJdbcRepository(jdbc)
		repo.findVisitsForWard(listOf("W1"))
		val sql = argumentCaptor<String>()
		verify(jdbc).query(sql.capture(), any(RowMapper::class.java), any())
		assertTrue(sql.firstValue.contains("v.status IN"), sql.firstValue)
		assertTrue(sql.firstValue.contains("'IN'"), sql.firstValue)
	}
}
