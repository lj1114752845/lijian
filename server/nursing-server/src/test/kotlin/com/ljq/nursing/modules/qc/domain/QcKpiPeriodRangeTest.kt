package com.ljq.nursing.modules.qc.domain

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

class QcKpiPeriodRangeTest {

	@Test
	fun `parses month quarter year week`() {
		val m = QcKpiPeriodRange.parse("MONTH", "2026-10")
		assertEquals(LocalDate.of(2026, 10, 1), m.from)
		assertEquals(LocalDate.of(2026, 11, 1), m.to)

		val q = QcKpiPeriodRange.parse("QUARTER", "2026-Q4")
		assertEquals(LocalDate.of(2026, 10, 1), q.from)
		assertEquals(LocalDate.of(2027, 1, 1), q.to)

		val y = QcKpiPeriodRange.parse("YEAR", "2026")
		assertEquals(LocalDate.of(2026, 1, 1), y.from)
		assertEquals(LocalDate.of(2027, 1, 1), y.to)

		val w = QcKpiPeriodRange.parse("WEEK", "2026-W01")
		assertEquals(LocalDate.of(2025, 12, 29), w.from)
		assertEquals(LocalDate.of(2026, 1, 5), w.to)
	}

	@Test
	fun `rejects bad type`() {
		assertThrows(BizException::class.java) {
			QcKpiPeriodRange.parse("DAY", "2026-10-01")
		}
	}

	@Test
	fun `rejects week 53 in a 52-week year instead of rolling to next year`() {
		// 2025 只有 52 个 ISO 周：W53 不得静默滚成 2026-W01（键与区间不一致）
		val ex = assertThrows(BizException::class.java) {
			QcKpiPeriodRange.parse("WEEK", "2025-W53")
		}
		assertEquals(com.ljq.nursing.common.api.ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `accepts week 53 in a 53-week year`() {
		// 2026 有 53 个 ISO 周：W53 合法
		val w = QcKpiPeriodRange.parse("WEEK", "2026-W53")
		assertEquals("2026-W53", w.key)
		assertEquals(LocalDate.of(2026, 12, 28), w.from)
		assertEquals(LocalDate.of(2027, 1, 4), w.to)
	}
}
