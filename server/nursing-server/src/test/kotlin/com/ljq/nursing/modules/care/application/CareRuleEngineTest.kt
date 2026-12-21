package com.ljq.nursing.modules.care.application

import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.jsonata.JsonataEval
import com.ljq.nursing.modules.bedside.application.BedsideOrderKinds
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.care.infra.clinical.CareClinicalMeasureJdbcRepository
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.rule.CareRuleDefinitionJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.nursetask.application.NurseTaskMeta
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CareRuleEngineTest {

	@Mock
	lateinit var definitions: CareRuleDefinitionJdbcRepository

	@Mock
	lateinit var clinical: CareClinicalMeasureJdbcRepository

	@Mock
	lateinit var riskRepo: PatVisitRiskJdbcRepository

	@Mock
	lateinit var metadata: MetadataJdbcRepository

	@Mock
	lateinit var sysConfig: SysConfigService

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var tasks: NurseTaskJdbcRepository

	@Mock
	lateinit var templates: CareRuleTemplateJdbcRepository

	@Mock
	lateinit var plans: CarePlanJdbcRepository

	@Mock
	lateinit var items: CarePlanItemJdbcRepository

	@Mock
	lateinit var bedsideWorks: BedsideWorkJdbcRepository

	@Mock
	lateinit var bedsideFlow: BedsideFlowConfigService

	@Mock
	lateinit var sheets: com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository

	@Mock
	lateinit var adverseEvents: com.ljq.nursing.modules.qc.application.AdverseEventService

	@Mock
	lateinit var qcRisk: com.ljq.nursing.modules.qc.application.QcRiskService

	@Mock
	lateinit var sheetExtract: com.ljq.nursing.modules.sheet.application.extract.SheetExtractService

	@Mock
	lateinit var patientVisitSnap: CarePatientVisitSnapshot

	@Mock
	lateinit var openEvents: CareOpenEventJdbcRepository

	private val mapper = jacksonObjectMapper()
	private lateinit var rules: CareRuleJdbcRepository
	private lateinit var riskTags: CareRiskTagCatalog
	private lateinit var adverseEventTypes: com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog

	@BeforeEach
	fun stubMeta() {
		rules = CareRuleJdbcRepository(definitions, templates, plans, items, clinical)
		whenever(patientVisitSnap.load(any())).thenReturn(null)
		whenever(items.stopItem(any(), any())).thenReturn(true)
		whenever(openEvents.claim(any(), any(), any(), any(), any())).thenReturn(
			CareOpenEventJdbcRepository.Claim(
				created = true,
				row = CareOpenEventJdbcRepository.Row("EVENT", "AUTO", "TPL", "CURE", null),
			),
		)
		whenever(
			sysConfig.getInt(
				SysConfigGroups.TASK,
				SysConfigKeys.ST_DUE_MINUTES,
				NurseTaskMeta.DEFAULT_ST_DUE_MINUTES,
			),
		).thenReturn(NurseTaskMeta.DEFAULT_ST_DUE_MINUTES)
		whenever(metadata.findEnabled("RISK_TAG")).thenReturn(
			listOf(
				metaRow("FALL", "跌"),
				metaRow("PRESSURE", "压"),
			),
		)
		riskTags = CareRiskTagCatalog(metadata)
		adverseEventTypes = com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog(metadata)
		org.mockito.kotlin.whenever(
			sheetExtract.extractAdverse(org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull(), org.mockito.kotlin.any()),
		).thenReturn(
			mapOf(
				"occurredAt" to "2026-10-10 08:00:00",
				"severity" to "III",
				"title" to "跌倒发生报告",
				"description" to "患者跌倒",
				"immediateAction" to "已处置",
			),
		)
	}

	private fun engine(): CareRuleEngine {
		val whenEval = CareWhenEvaluator(mapper, JsonataEval(mapper), TriggerContextBuilder(mapper))
		return CareRuleEngine(
			rules,
			whenEval,
			riskRepo,
			riskTags,
			realtime,
			mapper,
			TriggerContextBuilder(mapper),
			patientVisitSnap,
			noopTxManager(),
			CareRuleEngine.Actions.build(
				rules, whenEval, riskRepo, riskTags, sysConfig, realtime, mapper,
				tasks, templates, plans, items, bedsideWorks, bedsideFlow, sheets,
				adverseEventTypes, adverseEvents, qcRisk, sheetExtract, openEvents,
			),
		)
	}

	/** 单测不启真实事务：execute 回调直接跑。 */
	private fun noopTxManager(): org.springframework.transaction.PlatformTransactionManager =
		object : org.springframework.transaction.PlatformTransactionManager {
			override fun getTransaction(
				definition: org.springframework.transaction.TransactionDefinition?,
			) = org.springframework.transaction.support.SimpleTransactionStatus()

			override fun commit(status: org.springframework.transaction.TransactionStatus) {}

			override fun rollback(status: org.springframework.transaction.TransactionStatus) {}
		}

	private fun metaRow(code: String, name: String) =
		MetadataJdbcRepository.MetadataRow(
			id = 1,
			enabled = 1,
			category = "RISK_TAG",
			code = code,
			name = name,
			unit = null,
			sortOrder = 0,
			reserved1 = null,
			reserved2 = null,
			remark = null,
			createTime = null,
			createBy = null,
			createName = null,
			updateTime = null,
			updateBy = null,
			updateName = null,
		)

	@Test
	fun `HIS inbound surgery sets SURGERY risk tag via rule`() {
		whenever(metadata.findEnabled("RISK_TAG")).thenReturn(
			listOf(metaRow("FALL", "跌"), metaRow("SURGERY", "术")),
		)
		riskTags = CareRiskTagCatalog(metadata)
		whenever(rules.findEnabledBySource("HIS", "SURGERY_UPSERT")).thenReturn(
			listOf(
				CareRuleDef(
					code = "HIS_SURGERY_TAG",
					name = "手术→术",
					sourceType = "HIS",
					sourceCode = "SURGERY_UPSERT",
					enabled = 1,
					priority = 100,
					wardScope = "*",
					branchesJson = """
						[
						  {"when":"Data.hasOpenSurgery = true","then":[{"type":"riskTag","code":"SURGERY","action":"set"}]},
						  {"when":"Data.hasOpenSurgery = false","then":[{"type":"riskTag","code":"SURGERY","action":"clear"}]}
						]
					""".trimIndent(),
				),
			),
		)
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(riskRepo.findWardCodeByCureNo("ZY1")).thenReturn("W1")

		engine().publishHisInbound(
			HisRuleTrigger(
				eventCode = "SURGERY_UPSERT",
				patientId = "P1",
				visitId = "10",
				cureNo = "ZY1",
				payload = mapOf("hasOpenSurgery" to true),
			),
			eventId = "E-S1",
		)

		verify(riskRepo).upsert(eq(10L), eq("SURGERY"), eq("术"), eq("SHEET"), any())
		verify(realtime).patientChanged(eq("ZY1"), eq("RISK_SET"), isNull(), isNull())
	}

	@Test
	fun `HIS surgery first push opens PRE_OP_CARE package via rule`() {
		// his_surgery 硬编码派生已退役：术前动作唯一通道 = 规则开 PRE_OP_CARE 护理包 → patrol 任务
		whenever(rules.findEnabledBySource("HIS", "SURGERY_UPSERT")).thenReturn(
			listOf(
				rule(
					"HIS_SURGERY_PRE_OP",
					110,
					"Data.created = true" to
						"""[{"type":"applyTpl","tpl":"PRE_OP_CARE","reason":"收到手术安排"}]""",
					sourceType = "HIS",
					sourceCode = "SURGERY_UPSERT",
				),
			),
		)
		whenever(templates.findTplName("PRE_OP_CARE")).thenReturn("术前准备")
		whenever(templates.listTplItems("PRE_OP_CARE")).thenReturn(
			listOf(CareTplItemDef("PRE_OP_EDU", "术前宣教与知情确认", "ST", 10, execType = CareMeasureExecTypes.PATROL, autoExec = true)),
		)
		whenever(plans.lockByCureAndTpl("ZY1", "PRE_OP_CARE")).thenReturn(
			null,
			null,
			CarePlanJdbcRepository.PlanRef("PLAN1", 1),
		)
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(riskRepo.findWardCodeByCureNo("ZY1")).thenReturn("W1")

		engine().publishHisInbound(
			HisRuleTrigger(
				eventCode = "SURGERY_UPSERT",
				patientId = "P1",
				visitId = "10",
				cureNo = "ZY1",
				payload = mapOf("created" to true, "hasOpenSurgery" to true, "surgeryName" to "胆囊切除"),
			),
			eventId = "E-S2",
		)

		// 开包落计划 + 措施实例 + 首任务（owner 仓储插入，非 upsertExternal）
		verify(plans).insertPlanIfAbsent(
			any(), eq("P1"), eq("10"), eq("ZY1"), anyOrNull(), eq("PRE_OP_CARE"), eq("术前准备"),
			eq("HIS_SURGERY_PRE_OP"), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		val titleCaptor = argumentCaptor<String>()
		val freqCaptor = argumentCaptor<String>()
		val dueCaptor = argumentCaptor<java.time.Instant>()
		val payloadCaptor = argumentCaptor<String>()
		verify(tasks).insertFirstCareTask(
			any(), titleCaptor.capture(), freqCaptor.capture(), eq("P1"), eq("10"), eq("ZY1"),
			anyOrNull(), eq("HIS_SURGERY_PRE_OP"), anyOrNull(), dueCaptor.capture(), payloadCaptor.capture(), any(),
		)
		assertTrue(titleCaptor.firstValue.contains("术前宣教"), titleCaptor.firstValue)
		assertEquals("ST", freqCaptor.firstValue)
		assertTrue(dueCaptor.firstValue.isAfter(java.time.Instant.parse("2026-11-24T01:00:00Z")))
		// 手术上下文注入首任务 payload：护士在任务行能看出是哪台手术（surgeryName/surgeryId）
		assertTrue(payloadCaptor.firstValue.contains("surgeryName"), payloadCaptor.firstValue)
		assertTrue(payloadCaptor.firstValue.contains("胆囊切除"), payloadCaptor.firstValue)
	}

	@Test
	fun `HIS surgery re-push does not reopen PRE_OP_CARE package`() {
		// 台账重推 created=false：规则 when 不命中，不重复开包
		whenever(rules.findEnabledBySource("HIS", "SURGERY_UPSERT")).thenReturn(
			listOf(
				rule(
					"HIS_SURGERY_PRE_OP",
					110,
					"Data.created = true" to
						"""[{"type":"applyTpl","tpl":"PRE_OP_CARE","reason":"收到手术安排"}]""",
					sourceType = "HIS",
					sourceCode = "SURGERY_UPSERT",
				),
			),
		)
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(riskRepo.findWardCodeByCureNo("ZY1")).thenReturn("W1")

		engine().publishHisInbound(
			HisRuleTrigger(
				eventCode = "SURGERY_UPSERT",
				patientId = "P1",
				visitId = "10",
				cureNo = "ZY1",
				payload = mapOf("created" to false, "hasOpenSurgery" to true),
			),
			eventId = "E-S3",
		)

		verify(tasks, never()).upsertExternal(any(), any())
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `dispatch applyTpl auto risk without opening optional patrol`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches()),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallTplItems())
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "50",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(riskRepo).upsert(eq(101L), eq("FALL"), eq("跌"), eq("SHEET"), any())
		// 文书 LEVEL=H 且规则未显式 level → 质控入册 HIGH（勿默认 MEDIUM）
		verify(qcRisk).ensureActiveFromTag(
			eq("C1"),
			eq("FALL"),
			eq(QcRiskSource.RULE),
			any(),
			eq(QcRiskLevel.HIGH),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
		)
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(plans, never()).stopPlan(any(), any())
	}

	@Test
	fun `dispatch medium LEVEL enrolls QC risk as MEDIUM`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches()),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallTplItems())
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "40",
				details = mapOf("LEVEL" to mapOf("value" to "M", "text" to "中危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(qcRisk).ensureActiveFromTag(
			eq("C1"),
			eq("FALL"),
			eq(QcRiskSource.RULE),
			any(),
			eq(QcRiskLevel.MEDIUM),
			anyOrNull(),
			anyOrNull(),
			anyOrNull(),
		)
	}

	@Test
	fun `dispatch low level stops plan and clears risk from tpl auto measures`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches()),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemIds("PLAN1")).thenReturn(listOf("ITEM1"))
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallTplItems())
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "10",
				details = mapOf(
					"LEVEL" to mapOf(
						"value" to "L",
						"text" to "低危",
						"mappingCode" to "risk_level",
					),
				),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(plans).stopPlan(eq("PLAN1"), any())
		verify(tasks).cancelPendingByCareItemIds(eq(listOf("ITEM1")), any())
		verify(riskRepo).deleteByVisitTagSource(eq(101L), eq("FALL"), eq("SHEET"))
		verify(realtime).patientChanged(eq("C1"), eq("RISK_CLEAR"), isNull(), isNull())
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `stopTpl clears risk even when no active plan`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches()),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(
			null,
			CarePlanJdbcRepository.PlanRef("PLAN1", 1),
		)
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallTplItems())
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "10",
				details = mapOf(
					"LEVEL" to mapOf("value" to "L", "text" to "低危", "mappingCode" to "risk_level"),
				),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(plans, never()).stopPlan(any(), any())
		verify(riskRepo).deleteByVisitTagSource(eq(101L), eq("FALL"), eq("SHEET"))
	}

	@Test
	fun `blank LEVEL does not stop plan`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches()),
		)
		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "50",
				details = emptyMap(),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)
		verify(plans, never()).stopPlan(any(), any())
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `interval reassessment preserves the active instance and its task`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(
			listOf(CarePlanItemJdbcRepository.ActiveItemRef("ITEM1", "PATROL_FALL", null, null, null)),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(tasks, never()).cancelPendingByCareItemIds(any(), any())
		verify(tasks, never()).insertFirstCareTask(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyOrNull(),
		)
		verify(items, never()).stopItem(any(), any())
		verify(items, never()).insertItem(
			any(), any(), any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `active ST item is preserved on reassessment`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(
			listOf(CarePlanItemJdbcRepository.ActiveItemRef("ITEM1", "SHOE", null, null, null)),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(tasks, never()).cancelPendingByCareItemIds(any(), any())
		verify(tasks, never()).insertFirstCareTask(
			any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyOrNull(),
		)
		verify(items, never()).stopItem(any(), any())
		verify(items, never()).insertItem(
			any(), any(), any(), any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `stopped ST gets a new instance instead of being reactivated`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(emptyList())

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val insertedId = argumentCaptor<String>()
		verify(items).insertItem(
			insertedId.capture(), eq("PLAN1"), any(), eq("FALL"), anyOrNull(), eq("R2"), eq("R2"), anyOrNull(), anyOrNull(), any(),
		)
		assertNotEquals("ITEM_STOP", insertedId.firstValue)
		verify(tasks).insertFirstCareTask(
			eq(insertedId.firstValue), any(), any(), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"), any(), any(), anyOrNull(),
		)
	}

	@Test
	fun `ST ignores an otherwise invalid execLimit and still creates a task`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true, execLimit = 0,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(emptyList())

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val insertedId = argumentCaptor<String>()
		verify(items).insertItem(
			insertedId.capture(), eq("PLAN1"), any(), eq("FALL"), anyOrNull(), eq("R2"), eq("R2"), anyOrNull(), anyOrNull(), any(),
		)
		verify(tasks).insertFirstCareTask(
			eq(insertedId.firstValue), any(), eq("ST"), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"), any(), any(), anyOrNull(),
		)
		verify(items, never()).stopItem(any(), any())
	}

	@Test
	fun `applyTpl puts evidenceForms into first task payload`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		val evidenceJson =
			"""[{"name":"完成证据","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]"""
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"EDU", "宣教", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true, evidenceReqs = evidenceJson,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(
			null,
			CarePlanJdbcRepository.PlanRef("PLAN1", 1),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val payloadCaptor = argumentCaptor<String>()
		verify(tasks).insertFirstCareTask(
			any(), any(), any(), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"),
			any(), payloadCaptor.capture(), any(),
		)
		assertTrue(payloadCaptor.firstValue.contains(CareEvidenceReqs.PAYLOAD_FORMS_KEY))
		assertTrue(payloadCaptor.firstValue.contains("完成证据"))
		assertTrue(payloadCaptor.firstValue.contains(CareBeforeComplete.PAYLOAD_KEY))
	}

	@Test
	fun `applyTpl snapshots beforeComplete into first task payload`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		val beforeJson =
			"""[{"op":"scan","label":"床号","expect":"pat.bedNo","scope":"patient"},{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"}]"""
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL", "巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true, beforeComplete = beforeJson,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(
			null,
			CarePlanJdbcRepository.PlanRef("PLAN1", 1),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val payloadCaptor = argumentCaptor<String>()
		verify(tasks).insertFirstCareTask(
			any(), any(), any(), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"),
			any(), payloadCaptor.capture(), any(),
		)
		assertTrue(payloadCaptor.firstValue.contains("pat.bedNo"))
		assertTrue(payloadCaptor.firstValue.contains("pat.cureNo"))
		val steps = CareBeforeComplete.loadStepsFromPayload(payloadCaptor.firstValue, jacksonObjectMapper())
		assertEquals(2, steps!!.size)
	}

	@Test
	fun `stopped interval item gets a new instance on reassess`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(emptyList())

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val insertedId = argumentCaptor<String>()
		verify(items).insertItem(
			insertedId.capture(), eq("PLAN1"), any(), eq("FALL"), anyOrNull(), eq("R2"), eq("R2"), anyOrNull(), anyOrNull(), any(),
		)
		assertNotEquals("ITEM_STOP", insertedId.firstValue)
		verify(tasks).insertFirstCareTask(
			eq(insertedId.firstValue), any(), any(), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"), any(), any(), anyOrNull(),
		)
	}

	@Test
	fun `stopped item from another plan is not reattached on reassess`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN_NEW", 1))
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(emptyList())

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val insertedId = argumentCaptor<String>()
		verify(items).insertItem(
			insertedId.capture(), eq("PLAN_NEW"), any(), eq("FALL"), anyOrNull(), eq("R2"), eq("R2"), anyOrNull(), anyOrNull(), any(),
		)
		assertNotEquals("ITEM_STOP", insertedId.firstValue)
	}

	@Test
	fun `HIS applyTpl locks plan before reading stopped optional patrols`() {
		whenever(rules.findEnabledBySource("HIS", "SURGERY_UPSERT")).thenReturn(
			listOf(
				rule(
					"HIS_SURGERY_PRE_OP",
					110,
					"Data.created = true" to """[{"type":"applyTpl","tpl":"PRE_OP_CARE"}]""",
					sourceType = "HIS",
					sourceCode = "SURGERY_UPSERT",
				),
			),
		)
		whenever(templates.findTplName("PRE_OP_CARE")).thenReturn("术前准备")
		whenever(templates.listTplItems("PRE_OP_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = false,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("ZY1", "PRE_OP_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))
		whenever(items.listStoppedItemCodes("ZY1", "PRE_OP_CARE")).thenReturn(setOf("SHOE"))

		engine().publishHisInbound(
			HisRuleTrigger(
				eventCode = "SURGERY_UPSERT",
				patientId = "P1",
				visitId = "10",
				cureNo = "ZY1",
				payload = mapOf("created" to true, "hasOpenSurgery" to true),
			),
			eventId = "E-LOCK",
		)

		val order = inOrder(plans, items)
		order.verify(plans).lockByCureAndTpl("ZY1", "PRE_OP_CARE")
		order.verify(items).listStoppedItemCodes("ZY1", "PRE_OP_CARE")
		verify(tasks).insertFirstCareTask(
			any(), eq("防滑鞋"), any(), eq("P1"), eq("10"), eq("ZY1"),
			anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(),
		)
	}

	@Test
	fun `stopped non-auto patrol waits for measure confirmation on reassess`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = false,
				),
			),
		)
		whenever(items.listStoppedItemCodes("C1", "FALL_CARE")).thenReturn(setOf("SHOE"))
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(items, never()).listStoppedItemCodes("C1", "FALL_CARE")
		verify(items, never()).findLatestItem("C1", "FALL_CARE", "SHOE")
		verify(tasks, never()).insertFirstCareTask(any(), eq("防滑鞋"), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull())
	}

	@Test
	fun `reassess opens default measures but defers stopped optional patrols`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "默认巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
				CareTplItemDef(
					"SHOE", "防滑鞋", "ST", 20,
					execType = CareMeasureExecTypes.PATROL, autoExec = false,
				),
			),
		)
		whenever(items.listStoppedItemCodes("C1", "FALL_CARE")).thenReturn(setOf("SHOE"))
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(CarePlanJdbcRepository.PlanRef("PLAN1", 1))

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(tasks).insertFirstCareTask(
			any(), eq("默认巡视"), any(), eq("P1"), eq("101"), eq("C1"), eq("R2"), eq("FALL"), eq("RISK_FALL"),
			any(), any(), anyOrNull(),
		)
		verify(tasks, never()).insertFirstCareTask(
			any(), eq("防滑鞋"), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(), anyOrNull(),
		)
		verify(items, never()).listStoppedItemCodes("C1", "FALL_CARE")
		verify(items, never()).findLatestItem("C1", "FALL_CARE", "SHOE")
	}

	@Test
	fun `stopped plan is reactivated before opening items`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "巡视", "q2h", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(
			CarePlanJdbcRepository.PlanRef("PLAN_OLD", 2),
		)
		whenever(plans.reactivatePlan(eq("PLAN_OLD"), any())).thenReturn(true)
		whenever(items.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(emptyList())

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R2",
				sheetCode = "RISK_FALL",
				recordId = "R2",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(plans).reactivatePlan(eq("PLAN_OLD"), any())
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(items).insertItem(
			any(), eq("PLAN_OLD"), any(), eq("FALL"), anyOrNull(), eq("R2"), eq("R2"), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `ST due grace minutes come from sys config`() {
		whenever(
			sysConfig.getInt(
				SysConfigGroups.TASK,
				SysConfigKeys.ST_DUE_MINUTES,
				NurseTaskMeta.DEFAULT_ST_DUE_MINUTES,
			),
		).thenReturn(90)
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL",
					100,
					"""Item.LEVEL.Value in ["M", "H"]""" to
						"""[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"PATROL_FALL", "巡视", "ST", 10,
					execType = CareMeasureExecTypes.PATROL, autoExec = true,
				),
			),
		)
		whenever(plans.lockByCureAndTpl("C1", "FALL_CARE")).thenReturn(
			null,
			CarePlanJdbcRepository.PlanRef("PLAN1", 1),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R3",
				sheetCode = "RISK_FALL",
				recordId = "R3",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "75",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(tasks).insertFirstCareTask(any(), any(), any(), eq("P1"), eq("101"), eq("C1"), anyOrNull(), eq("FALL"), anyOrNull(), any(), any(), anyOrNull())
	}

	@Test
	fun `applyTpl sheet auto upserts SHEET task with copied payload`() {
		whenever(rules.findEnabledBySource("TASK", "TASK_COMPLETED")).thenReturn(
			listOf(
				rule(
					"FLOW_FOLLOWUP_ADM",
					100,
					"""Data.taskType = "patrol"""" to
						"""[{"type":"applyTpl","tpl":"ADMIT_CARE"}]""",
					sourceType = "TASK",
					sourceCode = "TASK_COMPLETED",
				),
			),
		)
		whenever(templates.findTplName("ADMIT_CARE")).thenReturn("入院必评")
		whenever(templates.listTplItems("ADMIT_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"SHEET_ADM", "填写ADM", null, 10,
					execType = CareMeasureExecTypes.SHEET, execRef = "ADM", autoExec = true,
				),
			),
		)
		whenever(tasks.upsertExternal(any(), any())).thenReturn(NurseTaskJdbcRepository.UpsertResult.CREATED)
		whenever(sheets.findSheet("ADM")).thenReturn(
			com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository.SheetRow(
				code = "ADM",
				name = "入院评估",
				category = null,
				enabled = 1,
				sortOrder = 0,
				tags = null,
				extProperties = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
		whenever(tasks.findBySource(NurseTaskSourceTypes.SHEET, "EP1:ADM")).thenReturn(
			NurseTaskJdbcRepository.TaskRow(
				id = "ST1",
				careItemId = null,
				taskType = "sheet",
				title = "填写ADM",
				content = null,
				usageText = null,
				freq = null,
				status = 1,
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				planTime = null,
				dueTime = null,
				executorEmpNo = null,
				executorName = null,
				sourceType = NurseTaskSourceTypes.SHEET,
				sourceRefId = "EP1:ADM",
				sourceEvent = CareEventTypes.TASK_COMPLETED,
				sourceRecordId = null,
				sourceSubCode = null,
				sheetCode = "ADM",
				payload = null,
				completeTime = null,
				completeBy = null,
				completeName = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.TASK_COMPLETED,
				eventId = "T1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				operatorEmpNo = "N1",
				operatorName = "护士",
				taskId = "T1",
				taskSourceType = NurseTaskSourceTypes.CARE_RULE,
				taskSourceRefId = "EP1",
				taskType = NurseTaskTypes.PATROL,
				payloadJson = """{"note":"巡视后补评估"}""",
			),
		)

		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertExternal(captor.capture(), any())
		val inserted = captor.firstValue
		assertEquals(NurseTaskSourceTypes.SHEET, inserted.sourceType)
		assertEquals("EP1:ADM", inserted.sourceRefId)
		assertEquals("ADM", inserted.sheetCode)
		assertEquals("填写ADM", inserted.title)
		assertEquals("请填写文书《入院评估》", inserted.content)
		assertTrue(inserted.payload.orEmpty().contains("\"note\":\"巡视后补评估\""))
		verify(realtime).taskChanged(eq("C1"), eq("CREATE"), isNull(), isNull(), isNull(), isNull())
	}

	@Test
	fun `dispatch low LEVEL tags risk but does not enroll QC case`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"FALL_L",
					100,
					"""Item.LEVEL.Value = "L"""" to
						"""{"riskTag":{"code":"FALL","action":"set"},"reason":"低危"}""",
				),
			),
		)
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				score = "10",
				details = mapOf("LEVEL" to mapOf("value" to "L", "text" to "低危")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(riskRepo).upsert(eq(101L), eq("FALL"), eq("跌"), eq("SHEET"), any())
		// 低危不入册质控在监个案（QcRiskLevel 只有 HIGH/MEDIUM，不得兜底成 MEDIUM）
		verify(qcRisk, never()).ensureActiveFromTag(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `dispatch records failure when visit snapshot load fails`() {
		whenever(patientVisitSnap.load("C1")).thenThrow(RuntimeException("db down"))

		val ex = org.junit.jupiter.api.Assertions.assertThrows(RuntimeException::class.java) {
			engine().dispatch(
				ctx(
					eventType = CareEventTypes.SHEET_ARCHIVED,
					eventId = "R1",
					sheetCode = "RISK_FALL",
					recordId = "R1",
					patientId = "P1",
					visitId = null,
					cureNo = "C1",
					operatorEmpNo = "N1",
					operatorName = "护士",
				),
			)
		}
		assertTrue(ex.message?.contains("db down") == true)
	}

	@Test
	fun `dispatch records failure on when evaluation error`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(
				rule(
					"BAD_WHEN",
					100,
					"""${'$'}number(Data.score >= 45""" to """[{"type":"applyTpl","tpl":"FALL_CARE"}]""",
				),
			),
		)

		val engine = engine()
		engine.dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = null,
				cureNo = "C1",
				score = "50",
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		val fails = engine.consumeRuleFailures()
		assertTrue(fails.any { it.ruleCode == "BAD_WHEN" })
	}

	private fun nurse() = LoginUser(
		id = 1,
		empNo = "N1",
		name = "护士",
		reserved = false,
		roles = emptyList(),
		permissions = emptyList(),
		dataScope = DataScope(all = true, wards = emptyList(), depts = emptyList()),
		defaultDeptId = null,
		defaultDeptName = null,
	)

	@Test
	fun `TASK_COMPLETED applyTpl skin pack updates bedside SKIN work`() {
		whenever(rules.findEnabledBySource("TASK", "TASK_COMPLETED")).thenReturn(
			listOf(
				rule(
					"APPLY_SKIN_RESULT_TPL",
					100,
					"""true""" to
						"""[{"type":"applyTpl","tpl":"SKIN_RESULT_CARE","reason":"皮试结果填报"}]""",
					sourceType = "TASK",
					sourceCode = "TASK_COMPLETED",
				),
			),
		)
		whenever(templates.findTplName("SKIN_RESULT_CARE")).thenReturn("皮试结果")
		whenever(templates.listTplItems("SKIN_RESULT_CARE")).thenReturn(
			listOf(
				CareTplItemDef(
					"FILL_SKIN_RESULT", "填写皮试结果", null, 10,
					execType = CareMeasureExecTypes.SHEET,
					execRef = "SKIN_TEST",
					execAction = "his_skin_result",
					autoExec = true,
				),
			),
		)
		whenever(sysConfig.getString(eq("TASK"), eq("his_skin_result"), any())).thenReturn(
			"""{"beforeComplete":[],"sheetCode":"SKIN_TEST"}""",
		)
		whenever(bedsideWorks.findById("T1")).thenReturn(null)
		whenever(bedsideWorks.findBySource(NurseTaskSourceTypes.HIS_EXEC, "EP1")).thenReturn(
			com.ljq.nursing.modules.bedside.infra.BedsideWorkRow(
				id = "BW-SKIN",
				category = "SKIN",
				flowVersion = 1,
				status = BedsideWorkStatuses.PENDING,
				currentAction = "VERIFY",
				groupId = null,
				cureNo = "C1",
				patientId = "P1",
				visitId = "101",
				wardCode = "W1",
				title = "青霉素皮试",
				barcode = "BC1",
				sourceType = NurseTaskSourceTypes.HIS_EXEC,
				sourceRefId = "EP1",
				payload = """{"hisOrderId":"O1","execPlanId":"EP1","itemName":"青霉素"}""",
				planTime = null,
				dueTime = null,
				startedAt = null,
				endedAt = null,
				createTime = null,
				createBy = null,
				createName = null,
				updateTime = null,
				updateBy = null,
				updateName = null,
			),
		)
		whenever(bedsideWorks.updatePayload(eq("BW-SKIN"), any(), any())).thenReturn(1)
		whenever(bedsideWorks.advanceStep(eq("BW-SKIN"), eq("VERIFY"), eq("RESULT"), any())).thenReturn(1)
		val resultStep = com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow(
			id = "S-RESULT",
			category = "SKIN",
			flowVersion = 1,
			action = "RESULT",
			actionName = "皮试结果",
			stepType = "EXEC",
			isEntry = false,
			sortNo = 20,
			required = true,
			enabled = true,
			scanJson = null,
			uiOptions = """{"sheetCode":"SKIN_TEST"}""",
			hisWriteback = true,
			name = null,
			remark = null,
			createTime = null,
			updateTime = null,
		)
		whenever(bedsideFlow.linearSteps(eq("SKIN"), eq(1))).thenReturn(listOf(resultStep))
		// 文书码与措施配置不一致时，按结果步标记定位（不再借用 his_writeback）
		whenever(bedsideFlow.sheetCode(eq(resultStep))).thenReturn("PENICILLIN_SHEET")
		whenever(bedsideFlow.isResultStep(eq(resultStep))).thenReturn(true)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.TASK_COMPLETED,
				eventId = "T1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				operatorEmpNo = "N1",
				operatorName = "护士",
				taskId = "T1",
				taskSourceType = NurseTaskSourceTypes.HIS_EXEC,
				taskSourceRefId = "EP1",
				taskType = BedsideOrderKinds.SKIN_TEST,
				payloadJson = """{"hisOrderId":"O1","execPlanId":"EP1","itemName":"青霉素"}""",
			),
		)

		val payload = argumentCaptor<String>()
		verify(bedsideWorks).updatePayload(eq("BW-SKIN"), payload.capture(), any())
		assertTrue(payload.firstValue.contains("\"skinPhase\":\"RESULT\""))
		assertTrue(payload.firstValue.contains("\"sheetCode\":\"PENICILLIN_SHEET\""))
		assertTrue(payload.firstValue.contains("\"hisOrderId\":\"O1\""))
		verify(bedsideWorks).advanceStep(eq("BW-SKIN"), eq("VERIFY"), eq("RESULT"), any())
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `dispatch skips rule when ward not in scope`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches(wardScope = "WARD_A,WARD_B")),
		)
		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				wardCode = "WARD_C",
				score = "50",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(riskRepo, never()).upsert(any(), any(), any(), any(), any())
	}

	@Test
	fun `dispatch applies rule when ward in multi scope`() {
		whenever(rules.findEnabledBySource("SHEET", "RISK_FALL")).thenReturn(
			listOf(fallBranches(wardScope = "WARD_A,WARD_B")),
		)
		whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
		whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallTplItems())
		whenever(riskRepo.findVisitIdByCureNo("C1")).thenReturn(101L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R1",
				sheetCode = "RISK_FALL",
				recordId = "R1",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				wardCode = "ward_b",
				score = "50",
				details = mapOf("LEVEL" to mapOf("value" to "H", "text" to "高危", "mappingCode" to "risk_level")),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(riskRepo).upsert(eq(101L), eq("FALL"), eq("跌"), eq("SHEET"), any())
		verify(plans, never()).insertPlanIfAbsent(
			any(), any(), anyOrNull(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `AE_FALL archive createAdverse calls service`() {
		whenever(rules.findEnabledBySource("SHEET", "AE_FALL")).thenReturn(
			listOf(
				rule(
					"AE_FALL",
					100,
					"true" to """[{"type":"createAdverse","eventType":"FALL","title":"跌倒发生报告","submit":true}]""",
					sourceCode = "AE_FALL",
				),
			),
		)
		whenever(
			adverseEvents.createOrUpdateFromSheetSource(
				any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), any(), any(), any(), any(), any(),
			),
		).thenReturn(42L)

		engine().dispatch(
			ctx(
				eventType = CareEventTypes.SHEET_ARCHIVED,
				eventId = "R_AE",
				sheetCode = "AE_FALL",
				recordId = "R_AE",
				patientId = "P1",
				visitId = "101",
				cureNo = "C1",
				wardCode = "W1",
				details = mapOf(
					"HOSP_TIME" to mapOf("value" to "2026-10-10 08:00:00", "mappingCode" to "ae_occur_time"),
					"HOSP_LV" to mapOf("value" to "III", "mappingCode" to "ae_severity"),
					"HOSP_DESC" to mapOf("text" to "患者跌倒", "mappingCode" to "ae_desc"),
					"HOSP_ACT" to mapOf("value" to "已处置", "mappingCode" to "ae_action"),
					"OCCUR_TIME" to mapOf("value" to "1999-01-01 00:00:00"),
				),
				operatorEmpNo = "N1",
				operatorName = "护士",
			),
		)

		verify(adverseEvents).createOrUpdateFromSheetSource(
			eq("FALL"),
			eq("III"),
			eq("2026-10-10 08:00:00"),
			eq("跌倒发生报告"),
			eq("患者跌倒"),
			eq("已处置"),
			eq("W1"),
			eq("C1"),
			anyOrNull(),
			anyOrNull(),
			eq("AE_FALL"),
			eq("R_AE"),
			eq("N1"),
			eq("护士"),
			eq(true),
			any(),
		)
	}

	private fun fallTplItems() = listOf(
		CareTplItemDef(
			"TAG_FALL", "跌倒风险标", null, 5,
			execType = CareMeasureExecTypes.RISK_TAG, execRef = "FALL", execAction = "set", autoExec = true,
		),
		CareTplItemDef("PATROL_FALL", "跌倒风险巡视", "q2h", 10),
		CareTplItemDef("USE_CANE", "使用拐杖/助行器", "ST", 20),
	)

	private fun fallBranches(wardScope: String = "*") = rule(
		"FALL",
		100,
		"""Item.LEVEL.Value in ["M", "H"]""" to
			"""[{"type":"applyTpl","tpl":"FALL_CARE","reason":"高危"}]""",
		"""${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in ["M", "H"])""" to
			"""[{"type":"stopTpl","tpl":"FALL_CARE","reason":"低危"}]""",
		wardScope = wardScope,
	)

	private fun rule(
		code: String,
		priority: Int,
		vararg branches: Pair<String, String>,
		wardScope: String = "*",
		sourceType: String = "SHEET",
		sourceCode: String = "RISK_FALL",
	): CareRuleDef {
		val arr = mapper.createArrayNode()
		for ((whenExpr, thenRaw) in branches) {
			val o = mapper.createObjectNode()
			o.put("when", whenExpr)
			o.set<com.fasterxml.jackson.databind.JsonNode>("then", mapper.readTree(thenRaw))
			arr.add(o)
		}
		return CareRuleDef(
			code = code,
			name = code,
			sourceType = sourceType,
			sourceCode = sourceCode,
			enabled = 1,
			priority = priority,
			wardScope = wardScope,
			branchesJson = mapper.writeValueAsString(arr),
		)
	}

	@Test
	fun `HIS入站规则afterCommit阶段异常不得逃逸致接口500`() {
		// 01-H2：事务已提交后 afterCommit 里 dispatch 再加载快照失败会 throw，
		// 若逃逸则数据已提交/审计 APPLIED 但接口 500，HIS 重推 DUPLICATE 规则永久丢失。
		// afterCommit 阶段无法回滚，异常须就地记录而非上抛。
		val eng = engine()
		org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization()
		try {
			// 同步阶段（publishHisInbound 内）快照加载正常
			whenever(patientVisitSnap.load(any())).thenReturn(null)
			eng.publishHisInbound(
				com.ljq.nursing.modules.his.application.HisRuleTrigger(
					eventCode = "ORDER_UPSERT",
					patientId = "P1",
					cureNo = "C1",
				),
				eventId = "EV-AFTER-COMMIT",
			)
			val syncs = org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
			org.junit.jupiter.api.Assertions.assertTrue(syncs.isNotEmpty(), "应注册 afterCommit 回调")
			// afterCommit 阶段快照加载抛错（模拟提交后 DB 异常）
			whenever(patientVisitSnap.load(any())).thenThrow(RuntimeException("db down after commit"))
			for (s in syncs) {
				org.junit.jupiter.api.Assertions.assertDoesNotThrow { s.afterCommit() }
			}
		} finally {
			org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization()
		}
	}

	/**
	 * 测试用上下文构造：沿用旧参数名减少用例改动，内部映射到 TriggerSource。
	 * 生产代码不得使用（脚本契约只有 Data + 环境键）。
	 */
	private fun ctx(
		eventType: String,
		eventId: String,
		sheetCode: String = "",
		recordId: String = "",
		patientId: String = "P1",
		visitId: String? = "101",
		cureNo: String = "C1",
		score: String? = null,
		details: Map<String, Map<String, Any?>> = emptyMap(),
		operatorEmpNo: String = "N1",
		operatorName: String = "护士",
		wardCode: String? = null,
		taskId: String? = null,
		taskSourceType: String? = null,
		taskSourceRefId: String? = null,
		taskType: String? = null,
		payloadJson: String? = null,
	): CareEventContext {
		val now = java.time.Instant.now()
		val source: TriggerSource = when (eventType) {
			CareEventTypes.TASK_COMPLETED -> TriggerSource.Task(
				row = NurseTaskJdbcRepository.TaskRow(
					id = taskId ?: eventId,
					careItemId = null,
					taskType = taskType ?: "PATROL",
					title = "任务",
					content = null,
					usageText = null,
					freq = null,
					status = 2,
					patientId = patientId,
					visitId = visitId,
					cureNo = cureNo,
					wardCode = wardCode,
					planTime = null,
					dueTime = null,
					executorEmpNo = operatorEmpNo,
					executorName = operatorName,
					sourceType = taskSourceType ?: "RULE",
					sourceRefId = taskSourceRefId,
					sourceEvent = null,
					sourceRecordId = null,
					sourceSubCode = null,
					sheetCode = sheetCode.ifBlank { null },
					payload = payloadJson,
					completeTime = now,
					completeBy = operatorEmpNo,
					completeName = operatorName,
					createTime = null,
					createBy = null,
					createName = null,
					updateTime = null,
					updateBy = null,
					updateName = null,
				),
				completeAt = now,
				completeBy = operatorEmpNo,
				completeName = operatorName,
				overdue = false,
				proofs = emptyList(),
				evidenceKey = null,
				evidence = emptyMap(),
			)
			CareEventTypes.HIS_INBOUND -> TriggerSource.HisInbound(
				eventCode = eventId,
				eventId = eventId,
				category = "",
				fields = emptyMap(),
				payloadJson = payloadJson,
				at = now,
			)
			else -> TriggerSource.Sheet(
				sheetCode = sheetCode,
				sheetName = null,
				sheetCategory = null,
				recordId = recordId,
				eventId = eventId,
				score = score?.let { java.math.BigDecimal(it) },
				recordTime = null,
				submitTime = null,
				signTime = null,
				status = null,
				signerId = null,
				signerName = null,
				details = details,
				qc = emptyMap(),
				at = now,
			)
		}
		return CareEventContext(
			source = source,
			patientId = patientId,
			visitId = visitId,
			cureNo = cureNo,
			wardCode = wardCode,
			operatorEmpNo = operatorEmpNo,
			operatorName = operatorName,
		)
	}
}
