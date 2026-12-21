package com.ljq.nursing.modules.realtime.application

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WardRealtimeHubTest {
	@Test
	fun `shouldSend when no exclude`() {
		assertTrue(WardRealtimeHub.shouldSend("a", null))
		assertTrue(WardRealtimeHub.shouldSend("a", "  "))
		assertTrue(WardRealtimeHub.shouldSend(null, null))
	}

	@Test
	fun `shouldSend when subscriber has no connectionId`() {
		assertTrue(WardRealtimeHub.shouldSend(null, "jti-1"))
		assertTrue(WardRealtimeHub.shouldSend("  ", "jti-1"))
	}

	@Test
	fun `shouldSend skips only exact connectionId`() {
		assertFalse(WardRealtimeHub.shouldSend("jti-1", "jti-1"))
		assertFalse(WardRealtimeHub.shouldSend(" jti-1 ", "jti-1"))
		assertTrue(WardRealtimeHub.shouldSend("jti-2", "jti-1"))
	}
}
