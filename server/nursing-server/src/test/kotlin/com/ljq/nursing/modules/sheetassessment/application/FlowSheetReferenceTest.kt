package com.ljq.nursing.modules.sheetassessment.application

import com.ljq.nursing.modules.bedside.infra.BedsideFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FlowSheetReferenceTest {
	@Mock lateinit var bedsideSteps: BedsideFlowStepJdbcRepository
	@Mock lateinit var bloodSteps: BloodFlowStepJdbcRepository

	@Test
	fun `referenced sheet returns true from either flow owner`() {
		whenever(bedsideSteps.isSheetReferenced("SKIN_TEST")).thenReturn(false)
		whenever(bloodSteps.isSheetReferenced("SKIN_TEST")).thenReturn(true)

		assertTrue(FlowSheetReference(bedsideSteps, bloodSteps).referenced("SKIN_TEST"))
	}

	@Test
	fun `unreferenced sheet returns false`() {
		assertFalse(FlowSheetReference(bedsideSteps, bloodSteps).referenced("IO_RECORD"))
	}

	@Test
	fun `blank code skips owners`() {
		assertFalse(FlowSheetReference(bedsideSteps, bloodSteps).referenced("  "))
		verify(bedsideSteps, never()).isSheetReferenced(any())
		verify(bloodSteps, never()).isSheetReferenced(any())
	}

	@Test
	fun `referenced codes are normalized and merged`() {
		whenever(bedsideSteps.referencedSheetCodes()).thenReturn(setOf("SKIN_TEST"))
		whenever(bloodSteps.referencedSheetCodes()).thenReturn(setOf("TRANSFUSION_RECORD"))

		assertEquals(
			setOf("SKIN_TEST", "TRANSFUSION_RECORD"),
			FlowSheetReference(bedsideSteps, bloodSteps).referencedCodes(),
		)
	}
}
