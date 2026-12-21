package com.ljq.nursing.modules.bedside.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 床旁状态：未完成（-1）+ 终态（1/2/3/4），码值来自 WorkStatus。
 * 「有没有终态」是列表筛选的唯一判据，进度看 current_step。
 */
class BedsideWorkStatusesTest {
	@Test
	fun `only pending is not terminal`() {
		assertFalse(BedsideWorkStatuses.isTerminal(BedsideWorkStatuses.PENDING))
		assertTrue(BedsideWorkStatuses.isPending(BedsideWorkStatuses.PENDING))
		assertTrue(BedsideWorkStatuses.canExecute(BedsideWorkStatuses.PENDING))
		assertEquals(-1, BedsideWorkStatuses.PENDING)
	}

	@Test
	fun `terminal codes cover done and aborted`() {
		assertEquals(1, BedsideWorkStatuses.DONE)
		assertEquals(2, BedsideWorkStatuses.CANCELLED)
		assertEquals(3, BedsideWorkStatuses.VOIDED)
		assertEquals(4, BedsideWorkStatuses.DONE_CANCELLED)
		for (status in listOf(
			BedsideWorkStatuses.DONE,
			BedsideWorkStatuses.CANCELLED,
			BedsideWorkStatuses.VOIDED,
			BedsideWorkStatuses.DONE_CANCELLED,
		)) {
			assertTrue(BedsideWorkStatuses.isTerminal(status))
			assertFalse(BedsideWorkStatuses.isPending(status))
			assertFalse(BedsideWorkStatuses.canExecute(status))
		}
	}

	@Test
	fun `unknown status is neither pending nor terminal`() {
		assertFalse(BedsideWorkStatuses.isTerminal(null))
		assertFalse(BedsideWorkStatuses.isTerminal(0))
		assertFalse(BedsideWorkStatuses.isTerminal(9))
		assertFalse(BedsideWorkStatuses.isPending(null))
		assertFalse(BedsideWorkStatuses.isPending(0))
	}
}
