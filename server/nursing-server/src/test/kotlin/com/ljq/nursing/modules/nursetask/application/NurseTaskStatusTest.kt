package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.common.status.WorkStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class NurseTaskStatusTest {
	@Test
	fun `codes are the shared work status codes`() {
		assertEquals(-1, NurseTaskStatus.PENDING)
		assertEquals(1, NurseTaskStatus.DONE)
		assertEquals(2, NurseTaskStatus.CANCELLED)
		assertEquals(4, NurseTaskStatus.DONE_CANCELLED)
		assertEquals(5, NurseTaskStatus.SKIP)
		assertFalse(NurseTaskStatus.PENDING in WorkStatus.ABORTED)
	}

	@Test
	fun `only pending can complete`() {
		assertTrue(NurseTaskStatus.canComplete(NurseTaskStatus.PENDING))
		assertFalse(NurseTaskStatus.canComplete(NurseTaskStatus.DONE))
		assertFalse(NurseTaskStatus.canComplete(NurseTaskStatus.CANCELLED))
		assertFalse(NurseTaskStatus.canComplete(NurseTaskStatus.DONE_CANCELLED))
		assertFalse(NurseTaskStatus.canComplete(NurseTaskStatus.SKIP))
		assertFalse(NurseTaskStatus.canComplete(null))
	}

	@Test
	fun `done-like is exactly DONE`() {
		assertTrue(NurseTaskStatus.isDoneLike(NurseTaskStatus.DONE))
		assertFalse(NurseTaskStatus.isDoneLike(NurseTaskStatus.DONE_CANCELLED))
		assertFalse(NurseTaskStatus.isDoneLike(NurseTaskStatus.PENDING))
	}

	@Test
	fun `past due is derived from due_time not from status`() {
		val now = Instant.parse("2026-11-01T08:00:00Z")
		val due = Instant.parse("2026-11-01T07:00:00Z")
		val later = Instant.parse("2026-11-01T09:00:00Z")
		assertTrue(NurseTaskStatus.isPastDue(NurseTaskStatus.PENDING, due, now))
		assertFalse(NurseTaskStatus.isPastDue(NurseTaskStatus.PENDING, later, now))
		assertFalse(NurseTaskStatus.isPastDue(NurseTaskStatus.PENDING, null, now))
		assertFalse(NurseTaskStatus.isPastDue(NurseTaskStatus.DONE, due, now))
	}

	@Test
	fun `done late is derived from complete_time vs due_time`() {
		val due = Instant.parse("2026-11-01T07:00:00Z")
		val late = Instant.parse("2026-11-01T09:00:00Z")
		val onTime = Instant.parse("2026-11-01T06:00:00Z")
		assertTrue(NurseTaskStatus.isDoneLate(NurseTaskStatus.DONE, due, late))
		assertFalse(NurseTaskStatus.isDoneLate(NurseTaskStatus.DONE, due, onTime))
		assertFalse(NurseTaskStatus.isDoneLate(NurseTaskStatus.DONE, null, late))
		assertFalse(NurseTaskStatus.isDoneLate(NurseTaskStatus.PENDING, due, late))
	}

	@Test
	fun `list open flag only follows pending`() {
		assertEquals(1, NurseTaskStatus.listOpenFlag(NurseTaskStatus.PENDING))
		assertEquals(0, NurseTaskStatus.listOpenFlag(NurseTaskStatus.DONE))
		assertEquals(0, NurseTaskStatus.listOpenFlag(NurseTaskStatus.SKIP))
		assertEquals(0, NurseTaskStatus.listOpenFlag(NurseTaskStatus.CANCELLED))
		assertEquals(0, NurseTaskStatus.listOpenFlag(NurseTaskStatus.DONE_CANCELLED))
	}

	@Test
	fun `cancellable sql covers open and done states only`() {
		assertEquals("-1, 1, 5", NurseTaskStatus.CANCELLABLE_SQL_IN)
	}
}
