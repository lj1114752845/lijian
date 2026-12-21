package com.ljq.nursing.modules.care.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CareExecLimitTest {

	@Test
	fun `ST ignores every configured count`() {
		for (raw in listOf(null, -1, 0, 1, 5)) {
			val item = CareTplItemDef("A", "宣教", "ST", 1, execLimit = raw)
			assertNull(CareExecLimit.effective(item), "ST 不应受 execLimit=$raw 影响")
			assertFalse(CareExecLimit.reached(item, 99), "ST 不按累计任务数限流")
		}
	}

	@Test
	fun `interval null and minus one mean unlimited`() {
		for (raw in listOf(null, -1)) {
			val item = CareTplItemDef("P", "巡视", "q2h", 1, execLimit = raw)
			assertNull(CareExecLimit.effective(item))
			assertFalse(CareExecLimit.reached(item, 99))
		}
	}

	@Test
	fun `interval positive N caps generated tasks`() {
		val item = CareTplItemDef("X", "措施", "q2h", 1, execLimit = 2)
		assertEquals(2, CareExecLimit.effective(item))
		assertFalse(CareExecLimit.reached(item, 1))
		assertTrue(CareExecLimit.reached(item, 2))
		assertTrue(CareExecLimit.reached(item, 3))
	}

	@Test
	fun `interval rejects zero and values below minus one`() {
		for (raw in listOf(0, -2)) {
			val ex = assertThrows(BizException::class.java) {
				CareExecLimit.effective("q2h", raw)
			}
			assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		}
	}
}
