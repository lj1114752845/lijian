package com.ljq.nursing.modules.surgery.application

import com.ljq.nursing.common.status.WorkStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 手术台账：护理契约标准码 → 环节 / 结论码。
 * 厂家别名归一在 adapter，本对象只认 SCHEDULED / IN_PROGRESS / COMPLETED / CANCELLED。
 */
class SurgeryStatusesTest {

	@Test
	fun `phase maps canonical codes`() {
		assertEquals(SurgeryStatuses.Phase.CANCELLED, SurgeryStatuses.phaseOf("CANCELLED"))
		assertEquals(SurgeryStatuses.Phase.CANCELLED, SurgeryStatuses.phaseOf(" cancelled "))
		assertEquals(SurgeryStatuses.Phase.COMPLETED, SurgeryStatuses.phaseOf("COMPLETED"))
		assertEquals(SurgeryStatuses.Phase.IN_PROGRESS, SurgeryStatuses.phaseOf("IN_PROGRESS"))
		assertEquals(SurgeryStatuses.Phase.SCHEDULED, SurgeryStatuses.phaseOf("SCHEDULED"))
	}

	@Test
	fun `phase falls back to scheduled for blank only`() {
		assertEquals(SurgeryStatuses.Phase.SCHEDULED, SurgeryStatuses.phaseOf(null))
		assertEquals(SurgeryStatuses.Phase.SCHEDULED, SurgeryStatuses.phaseOf(""))
		assertEquals(SurgeryStatuses.Phase.SCHEDULED, SurgeryStatuses.phaseOf("  "))
	}

	@Test
	fun `phase folds into conclusion codes`() {
		assertEquals(WorkStatus.PENDING, SurgeryStatuses.codeOf(SurgeryStatuses.Phase.SCHEDULED))
		assertEquals(WorkStatus.PENDING, SurgeryStatuses.codeOf(SurgeryStatuses.Phase.IN_PROGRESS))
		assertEquals(WorkStatus.DONE, SurgeryStatuses.codeOf(SurgeryStatuses.Phase.COMPLETED))
		assertEquals(WorkStatus.CANCELLED, SurgeryStatuses.codeOf(SurgeryStatuses.Phase.CANCELLED))
	}

	@Test
	fun `isOpen only accepts pending code`() {
		assertTrue(SurgeryStatuses.isOpen(WorkStatus.PENDING))
		assertFalse(SurgeryStatuses.isOpen(WorkStatus.DONE))
		assertFalse(SurgeryStatuses.isOpen(WorkStatus.CANCELLED))
		assertFalse(SurgeryStatuses.isOpen(null))
	}

	@Test
	fun `isKnown accepts canonical and blank, rejects vendor aliases and misspell`() {
		assertTrue(SurgeryStatuses.isKnown(null))
		assertTrue(SurgeryStatuses.isKnown("  "))
		assertTrue(SurgeryStatuses.isKnown("SCHEDULED"))
		assertTrue(SurgeryStatuses.isKnown("COMPLETED"))
		assertTrue(SurgeryStatuses.isKnown("IN_PROGRESS"))
		assertTrue(SurgeryStatuses.isKnown("CANCELLED"))
		// 厂家别名须在 adapter 归一，护理侧拒绝
		assertFalse(SurgeryStatuses.isKnown("CANCEL"))
		assertFalse(SurgeryStatuses.isKnown("FINISHED"))
		assertFalse(SurgeryStatuses.isKnown("DONE"))
		assertFalse(SurgeryStatuses.isKnown("STARTED"))
		assertFalse(SurgeryStatuses.isKnown("OPERATING"))
		assertFalse(SurgeryStatuses.isKnown("IN_OPERATION"))
		assertFalse(SurgeryStatuses.isKnown("CANCELED"))
		assertFalse(SurgeryStatuses.isKnown("ABORTED"))
		assertFalse(SurgeryStatuses.isKnown("POSTPONED"))
		assertFalse(SurgeryStatuses.isKnown("END"))
	}
}
