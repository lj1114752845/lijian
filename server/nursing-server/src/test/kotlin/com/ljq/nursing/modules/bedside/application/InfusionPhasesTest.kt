package com.ljq.nursing.modules.bedside.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InfusionPhasesTest {
	@Test
	fun `normalize accepts known phases`() {
		assertEquals(InfusionPhases.PENDING_START, InfusionPhases.normalize("pending_start"))
		assertEquals(InfusionPhases.INFUSING, InfusionPhases.normalize("INFUSING"))
		assertEquals(InfusionPhases.ENDED, InfusionPhases.normalize("ENDED"))
		assertEquals(null, InfusionPhases.normalize("X"))
	}

	@Test
	fun `isInProgress only INFUSING`() {
		assertTrue(InfusionPhases.isInProgress(InfusionPhases.INFUSING))
		assertFalse(InfusionPhases.isInProgress(InfusionPhases.PENDING_START))
	}
}
