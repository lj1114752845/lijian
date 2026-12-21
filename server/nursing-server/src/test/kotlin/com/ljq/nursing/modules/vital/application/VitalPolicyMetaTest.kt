package com.ljq.nursing.modules.vital.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class VitalPolicyMetaTest {

	@Test
	fun `slot editable within window`() {
		val now = Instant.parse("2026-09-30T09:00:00Z")
		val recent = now.minus(11, ChronoUnit.HOURS)
		val old = now.minus(13, ChronoUnit.HOURS)
		assertTrue(VitalPolicyMeta.isSlotEditable(recent, now, 12))
		assertFalse(VitalPolicyMeta.isSlotEditable(old, now, 12))
		assertTrue(VitalPolicyMeta.isSlotEditable(now, now, 12))
		assertFalse(VitalPolicyMeta.isSlotEditable(now.plus(1, ChronoUnit.HOURS), now, 12))
	}

	@Test
	fun `day editable by local date boundary`() {
		val notBefore = LocalDate.of(2026, 9, 29)
		val today = LocalDate.of(2026, 9, 30)
		assertTrue(VitalPolicyMeta.isDayEditable(LocalDate.of(2026, 9, 29), notBefore, today))
		assertTrue(VitalPolicyMeta.isDayEditable(LocalDate.of(2026, 9, 30), notBefore, today))
		assertFalse(VitalPolicyMeta.isDayEditable(LocalDate.of(2026, 9, 28), notBefore, today))
		assertFalse(VitalPolicyMeta.isDayEditable(LocalDate.of(2026, 10, 1), notBefore, today))
	}

	@Test
	fun `default window hours constant`() {
		assertEquals(12, VitalPolicyMeta.DEFAULT_EDIT_WINDOW_HOURS)
	}

	@Test
	fun `bp follows curve hours`() {
		assertEquals(2, VitalPolicyMeta.bpTimesPerDay())
		assertEquals(listOf(0, 12), VitalPolicyMeta.bpHours())
	}
}
