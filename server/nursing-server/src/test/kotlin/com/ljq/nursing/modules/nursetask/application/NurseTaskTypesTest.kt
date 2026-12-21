package com.ljq.nursing.modules.nursetask.application

import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * his_care / his_surgery 退役：护理治疗由床旁两类承担；术前动作由规则 PRE_OP_CARE 护理包派生；
 * 旧类型进废弃清单（完成拒绝、配置清理、存量待办取消）。
 */
class NurseTaskTypesTest {

	@Test
	fun `his_care 不再是现行任务类型`() {
		assertFalse(NurseTaskTypes.ALL.contains("his_care"))
		assertTrue(TaskScanDefaults.obsoleteKeys.contains("his_care"))
	}

	@Test
	fun `完成 his_care 任务被拒绝并提示已迁床旁`() {
		val ex = assertThrows(BizException::class.java) { NurseTaskTypes.assertCompletable("his_care") }
		assertTrue(ex.message!!.contains("床旁"), ex.message)
	}

	@Test
	fun `his_surgery 不再是现行任务类型`() {
		assertFalse(NurseTaskTypes.ALL.contains("his_surgery"))
		assertTrue(TaskScanDefaults.obsoleteKeys.contains("his_surgery"))
	}

	@Test
	fun `完成 his_surgery 任务被拒绝`() {
		assertThrows(BizException::class.java) { NurseTaskTypes.assertCompletable("his_surgery") }
	}

	@Test
	fun `退役类型不再要求扫码`() {
		assertFalse(NurseTaskTypes.requiresScanBeforeComplete("his_surgery"))
		assertFalse(NurseTaskTypes.requiresScanBeforeComplete("his_care"))
	}
}
