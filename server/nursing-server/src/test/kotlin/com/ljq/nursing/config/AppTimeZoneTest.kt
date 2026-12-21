package com.ljq.nursing.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class AppTimeZoneTest {
	@Test
	fun `formatInstant writes Asia Shanghai offset not Z`() {
		val instant = Instant.parse("2026-09-16T07:35:00Z")
		val text = AppTimeZone.formatInstant(instant)
		assertEquals("2026-09-16T15:35:00+08:00", text)
		assertTrue(!text.endsWith("Z"))
	}

	@Test
	fun `parseInstant accepts Z offset and local wall clock`() {
		assertEquals(
			Instant.parse("2026-09-16T07:35:00Z"),
			AppTimeZone.parseInstant("2026-09-16T15:35:00+08:00"),
		)
		assertEquals(
			Instant.parse("2026-09-16T07:35:00Z"),
			AppTimeZone.parseInstant("2026-09-16T07:35:00Z"),
		)
		assertEquals(
			Instant.parse("2026-09-16T07:35:00Z"),
			AppTimeZone.parseInstant("2026-09-16 15:35:00"),
		)
	}
}
