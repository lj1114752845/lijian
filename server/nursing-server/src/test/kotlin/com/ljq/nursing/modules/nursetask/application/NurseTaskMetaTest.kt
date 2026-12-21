package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.whenever

@ExtendWith(MockitoExtension::class)
class NurseTaskMetaTest {

	@Mock
	lateinit var config: SysConfigService

	@Test
	fun `stDueMinutes defaults to 60 when missing`() {
		whenever(config.getInt(SysConfigGroups.TASK, SysConfigKeys.ST_DUE_MINUTES, 60)).thenReturn(60)
		assertEquals(60, NurseTaskMeta.stDueMinutes(config))
	}

	@Test
	fun `stDueMinutes reads config int`() {
		whenever(config.getInt(SysConfigGroups.TASK, SysConfigKeys.ST_DUE_MINUTES, 60)).thenReturn(120)
		assertEquals(120, NurseTaskMeta.stDueMinutes(config))
	}

	@Test
	fun `stDueMinutes allows zero`() {
		whenever(config.getInt(SysConfigGroups.TASK, SysConfigKeys.ST_DUE_MINUTES, 60)).thenReturn(0)
		assertEquals(0, NurseTaskMeta.stDueMinutes(config))
	}

	@Test
	fun `stDueMinutes falls back on negative`() {
		whenever(config.getInt(SysConfigGroups.TASK, SysConfigKeys.ST_DUE_MINUTES, 60)).thenReturn(-1)
		assertEquals(60, NurseTaskMeta.stDueMinutes(config))
	}
}
