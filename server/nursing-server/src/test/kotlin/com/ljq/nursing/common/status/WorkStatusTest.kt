package com.ljq.nursing.common.status

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 作业结论码：只有一个「未完成」，其余全是终态；桶名与码一一对得上。 */
class WorkStatusTest {
	@Test
	fun `only pending is not terminal`() {
		assertTrue(WorkStatus.isPending(WorkStatus.PENDING))
		assertFalse(WorkStatus.isTerminal(WorkStatus.PENDING))
		for (code in WorkStatus.ALL - WorkStatus.PENDING) {
			assertTrue(WorkStatus.isTerminal(code), "应视为终态：$code")
			assertFalse(WorkStatus.isPending(code), "不应再算未完成：$code")
		}
		assertFalse(WorkStatus.isTerminal(null))
		assertFalse(WorkStatus.isPending(null))
	}

	@Test
	fun `aborted bucket is exactly the three cancel codes`() {
		assertEquals(
			setOf(WorkStatus.CANCELLED, WorkStatus.VOIDED, WorkStatus.DONE_CANCELLED),
			WorkStatus.ABORTED,
		)
		assertFalse(WorkStatus.isAborted(WorkStatus.SKIPPED))
		assertFalse(WorkStatus.isAborted(WorkStatus.NOT_REQUIRED))
		assertFalse(WorkStatus.isAborted(WorkStatus.DONE))
	}

	@Test
	fun `bucket round trip`() {
		for (code in WorkStatus.ALL) {
			val bucket = WorkStatus.bucketOf(code)
			assertTrue(code in WorkStatus.bucketStatuses(bucket), "桶 $bucket 应含 $code")
		}
		assertEquals(setOf(WorkStatus.PENDING), WorkStatus.bucketStatuses("pending"))
		assertEquals(WorkStatus.ALL, WorkStatus.bucketStatuses(WorkStatus.BUCKET_ALL))
		assertTrue(WorkStatus.bucketStatuses("NOT_A_BUCKET").isEmpty())
	}

	@Test
	fun `parse accepts only declared codes`() {
		assertEquals(WorkStatus.PENDING, WorkStatus.parse("-1"))
		assertEquals(WorkStatus.DONE, WorkStatus.parse(" 1 "))
		assertEquals(WorkStatus.SKIPPED, WorkStatus.parse("5"))
		assertEquals(WorkStatus.NOT_REQUIRED, WorkStatus.parse("6"))
		assertNull(WorkStatus.parse("0"))
		assertNull(WorkStatus.parse("OPEN"))
		assertNull(WorkStatus.parse(null))
	}

	@Test
	fun `pending sql fragment stays in sync with code`() {
		assertEquals(WorkStatus.PENDING, WorkStatus.PENDING_SQL.trim().toInt())
	}
}
