package com.ljq.nursing.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ErrorTipTest {
	@Test
	fun `uses class and message without stack`() {
		val tip = RuntimeException("disk full").errorTip()
		assertEquals("RuntimeException: disk full", tip)
		assertTrue(!tip.contains("\tat "))
	}

	@Test
	fun `truncates long message`() {
		val tip = RuntimeException("x".repeat(1000)).errorTip(40)
		assertEquals(40, tip.length)
	}
}
