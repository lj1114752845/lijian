package com.ljq.his.adapter.neusoftmock

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * 检查检验申请状态归一（HIRP012/003/011 → 护理标准5态）。
 * 约定：杂码只在 adapter 转换；标准5态 APPLIED/SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED；
 * 无法识别原样大写交下游（勿在护理再猜）；空返回 null。原始码由报文 applyStatusRaw 保留。
 */
class NeusoftMockCanonicalTest {

	@Test
	fun `examStatus HIRP012 归一为标准5态`() {
		assertNull(NeusoftMockCanonical.examStatus(null))
		assertNull(NeusoftMockCanonical.examStatus("  "))
		assertEquals("SCHEDULED", NeusoftMockCanonical.examStatus("004"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.examStatus("005"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.examStatus("063"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.examStatus("007"))
		assertEquals("COMPLETED", NeusoftMockCanonical.examStatus("023"))
		assertEquals("CANCELLED", NeusoftMockCanonical.examStatus("022"))
		assertEquals("SCHEDULED", NeusoftMockCanonical.examStatus("101"))
		assertEquals("SCHEDULED", NeusoftMockCanonical.examStatus("102"))
		// 显式标准码尊重之
		assertEquals("APPLIED", NeusoftMockCanonical.examStatus("APPLIED"))
		assertEquals("COMPLETED", NeusoftMockCanonical.examStatus("completed"))
		// 未知码原样大写交下游
		assertEquals("999", NeusoftMockCanonical.examStatus("999"))
	}

	@Test
	fun `labReportStatus HIRP003 归一`() {
		assertNull(NeusoftMockCanonical.labReportStatus(null))
		assertEquals("COMPLETED", NeusoftMockCanonical.labReportStatus("01"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.labReportStatus("02"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.labReportStatus("03"))
		assertEquals("COMPLETED", NeusoftMockCanonical.labReportStatus("COMPLETED"))
		assertEquals("XYZ", NeusoftMockCanonical.labReportStatus("xyz"))
	}

	@Test
	fun `specimenEventStatus HIRP011 归一`() {
		assertNull(NeusoftMockCanonical.specimenEventStatus(null))
		assertEquals("APPLIED", NeusoftMockCanonical.specimenEventStatus("012"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.specimenEventStatus("013"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.specimenEventStatus("014"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.specimenEventStatus("015"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.specimenEventStatus("016"))
		assertEquals("IN_PROGRESS", NeusoftMockCanonical.specimenEventStatus("017"))
		assertEquals("COMPLETED", NeusoftMockCanonical.specimenEventStatus("018"))
		assertEquals("CANCELLED", NeusoftMockCanonical.specimenEventStatus("019"))
		assertEquals("APPLIED", NeusoftMockCanonical.specimenEventStatus("020"))
		assertEquals("CANCELLED", NeusoftMockCanonical.specimenEventStatus("021"))
		assertEquals("099", NeusoftMockCanonical.specimenEventStatus("099"))
	}
}
