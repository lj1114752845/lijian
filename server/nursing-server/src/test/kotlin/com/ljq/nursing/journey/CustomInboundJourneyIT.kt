package com.ljq.nursing.journey

import com.ljq.his.api.integration.CustomActions
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.his.application.HisInboundService
import com.ljq.nursing.modules.nursetask.application.NurseTaskService
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate

/**
 * CUSTOM 入站通道全旅程（真实库 + Service，不走 HTTP）：
 * CUSTOM 开放动作 + 配规则 → 入站无业务 handler → RULE_ONLY → 规则开包生成护理任务；
 * 同帧重推幂等、缺 visitNo 模型边界拒收。
 *
 * 运行：`gradlew journeyTest --tests com.ljq.nursing.journey.CustomInboundJourneyIT`
 */
@SpringBootTest
@Tag("journey")
class CustomInboundJourneyIT @Autowired constructor(
	private val cleanup: JourneyCleanup,
	private val inbound: HisInboundService,
	private val beds: BedService,
	private val tasks: NurseTaskService,
	private val careRules: CareRuleJdbcRepository,
	private val jdbc: JdbcTemplate,
) {
	private val admin = JourneySupport.admin()
	private val actionCode = "CUSTOM_JOURNEY_REHAB"
	private val ruleCode = "J_CUSTOM_REHAB"

	@BeforeEach
	fun setup() {
		cleanup.clearBusinessData()
		// 规则：CUSTOM 事件 obj.needRehab=true → 开术前准备包（含自动巡视措施→生成任务）
		jdbc.update(
			"""
			INSERT INTO lmn_care_rule (code,name,source_type,source_code,enabled,priority,ward_scope,branches_json,create_time,create_by,create_name)
			VALUES (?,?,?,?,1,100,'*',?,NOW(),'SYSTEM','旅程测')
			""".trimIndent(),
			ruleCode, "CUSTOM康复计划→开包", "HIS", actionCode,
			"""[{"when":"obj.needRehab = true","then":[{"type":"applyTpl","tpl":"PRE_OP_CARE","reason":"CUSTOM康复计划"}]}]""",
		)
	}

	@AfterEach
	fun teardown() {
		jdbc.update("DELETE FROM lmn_care_rule WHERE code=?", ruleCode)
	}

	@Test
	fun customEvent_ruleOnly_opensTplAndCreatesTask_idempotentOnRepush() {
		val ctx = admitFresh()
		val message = JourneySupport.message(
			category = IntegrationCategories.CUSTOM,
			action = actionCode,
			data = CustomEventData(
				sourceRefId = "REHAB-${ctx.cureNo}",
				visitNo = ctx.cureNo,
				planName = "术后康复计划",
				facts = mapOf("needRehab" to true),
			),
			messageId = JourneySupport.uid("JC_"),
		)
		val r1 = inbound.dispatch(message, requestId = JourneySupport.uid("req_"))
		assertEquals(InboundStatus.RULE_ONLY, r1.status)

		// 规则命中开包：PRE_OP_CARE 自动巡视措施生成待办任务
		val pending = tasks.list(admin, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.CARE_RULE)
		assertTrue(pending.isNotEmpty()) { "CUSTOM 规则开包应生成护理任务" }
		assertTrue(pending.all { it.status == NurseTaskStatus.PENDING })
		assertTrue(careRules.findActivePlanId(ctx.cureNo, "PRE_OP_CARE") != null) { "应开 PRE_OP_CARE 计划" }

		// 同帧重推：eventId 终态幂等，不重复开包/加任务
		val r2 = inbound.dispatch(message, requestId = JourneySupport.uid("req_"))
		assertTrue(r2.duplicate)
		assertEquals(InboundStatus.DUPLICATE, r2.status)
		val after = tasks.list(admin, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.CARE_RULE)
		assertEquals(pending.size, after.size) { "重推不得叠加任务" }
	}

	/**
	 * 种子链路：NI0002 康复通知（adapter 映射 CUSTOM_REHAB_NOTICE）→ 种子规则 CUSTOM_REHAB_NOTICE
	 * （when obj.planName 存在）→ 开 REHAB_CARE 包生成任务。依赖 seedCareRules 已落库。
	 */
	@Test
	fun seededRehabNotice_opensRehabTpl_andCreatesTasks() {
		val ctx = admitFresh()
		val message = JourneySupport.message(
			category = IntegrationCategories.CUSTOM,
			action = CustomActions.REHAB_NOTICE,
			data = CustomEventData(
				sourceRefId = "RN-${ctx.cureNo}",
				visitNo = ctx.cureNo,
				planName = "术后康复计划",
				content = "术后康复训练通知",
			),
			messageId = JourneySupport.uid("JR_"),
		)
		val r = inbound.dispatch(message, requestId = JourneySupport.uid("req_"))
		assertEquals(InboundStatus.RULE_ONLY, r.status)
		assertTrue(careRules.findActivePlanId(ctx.cureNo, "REHAB_CARE") != null) { "种子规则应开 REHAB_CARE 计划" }
		val pending = tasks.list(admin, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.CARE_RULE)
		assertTrue(pending.isNotEmpty()) { "REHAB_CARE 自动措施应生成护理任务" }
		assertTrue(pending.all { it.status == NurseTaskStatus.PENDING })
	}

	@Test
	fun customEvent_missingVisitNo_rejectedAtModelBoundary() {
		val result = inbound.dispatch(
			JourneySupport.message(
				category = IntegrationCategories.CUSTOM,
				action = actionCode,
				data = CustomEventData(
					sourceRefId = JourneySupport.uid("REHAB-"),
					facts = mapOf("needRehab" to true),
				),
			),
			requestId = null,
		)
		assertEquals(InboundStatus.REJECTED, result.status)
		assertEquals(ApiCodes.BAD_REQUEST.toString(), result.error?.code)
	}

	@Test
	fun customEvent_unknownVisit_is400() {
		val result = inbound.dispatch(
			JourneySupport.message(
				category = IntegrationCategories.CUSTOM,
				action = actionCode,
				data = CustomEventData(
					sourceRefId = JourneySupport.uid("REHAB-"),
					visitNo = "ZY-NOT-EXIST-J",
					facts = mapOf("needRehab" to true),
				),
			),
			requestId = null,
		)
		assertEquals(InboundStatus.REJECTED, result.status)
		assertEquals(ApiCodes.BAD_REQUEST.toString(), result.error?.code)
	}

	private fun admitFresh(): AdmitCtx {
		val ward = beds.listWards(admin).also {
			assumeTrue(it.isNotEmpty()) { "本机 nursing 库无启用病区，请先 DICT_SYNC / seed 科室" }
		}.first()
		val patientId = JourneySupport.uid("P")
		val cureNo = JourneySupport.uid("C")
		JourneySupport.push(
			inbound,
			category = IntegrationCategories.VISIT,
			action = VisitActions.ADMITTED,
			data = JourneySupport.admitBody(
				patientId = patientId, cureNo = cureNo,
				wardCode = ward.code, wardName = ward.name, bedNo = "J${(1..98).random()}",
			),
		)
		return AdmitCtx(cureNo = cureNo, wardCode = ward.code)
	}

	private data class AdmitCtx(val cureNo: String, val wardCode: String)
}
