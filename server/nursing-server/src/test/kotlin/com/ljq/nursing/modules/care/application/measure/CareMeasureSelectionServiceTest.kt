package com.ljq.nursing.modules.care.application.measure

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.care.application.CareEventContext
import com.ljq.nursing.modules.care.application.CareFlowAction
import com.ljq.nursing.modules.care.application.CareFlowActionTypes
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareMeasureExecution
import com.ljq.nursing.modules.care.application.CareMeasureSelection
import com.ljq.nursing.modules.care.application.CareRuleDef
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.CareThenAction
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.application.action.CareTaskAction
import com.ljq.nursing.modules.care.application.action.CareTplAction
import com.ljq.nursing.modules.care.application.context.CareEventContextFactory
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheetassessment.infra.SheetAssessmentJdbcRepository
import com.ljq.nursing.security.web.DataScope
import com.ljq.nursing.security.web.LoginUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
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
import org.mockito.kotlin.doCallRealMethod
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import java.math.BigDecimal
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CareMeasureSelectionServiceTest {
    @Mock lateinit var engine: CareRuleEngine
    @Mock lateinit var templates: CareRuleTemplateJdbcRepository
    @Mock lateinit var triggerContext: TriggerContextBuilder
    @Mock lateinit var contexts: CareEventContextFactory
    @Mock lateinit var riskRepo: PatVisitRiskJdbcRepository
    @Mock lateinit var realtime: RealtimePublisher
    @Mock lateinit var tplAction: CareTplAction
    @Mock lateinit var taskAction: CareTaskAction
    @Mock lateinit var careRules: CareRuleJdbcRepository
    @Mock lateinit var openEvents: CareOpenEventJdbcRepository
    @Mock lateinit var assessments: SheetAssessmentJdbcRepository

    private lateinit var service: CareMeasureSelectionService

    private val nurse = LoginUser(
        id = 1L,
        empNo = "N1",
        name = "护士",
        reserved = false,
        roles = listOf("NURSE"),
        permissions = listOf("clinical:care"),
        dataScope = DataScope(all = false, wards = listOf("W1"), depts = emptyList()),
        defaultDeptId = null,
        defaultDeptName = null,
    )

    @BeforeEach
    fun setUp() {
        service = CareMeasureSelectionService(
            engine, templates, triggerContext, contexts, riskRepo, realtime, tplAction, taskAction, careRules, openEvents, assessments,
        )
        whenever(assessments.findById("R1")).thenReturn(assessment("R1", Instant.parse("2026-11-29T09:00:00Z")))
        whenever(assessments.findById("R2")).thenReturn(assessment("R2", Instant.parse("2026-11-29T10:00:00Z")))
        whenever(contexts.enrich(any())).thenAnswer { it.getArgument<CareEventContext>(0) }
        whenever(careRules.lockVisitStatus("C1")).thenReturn(VisitStatuses.IN)
        whenever(riskRepo.findPatientIdByCureNo("C1")).thenReturn("P1")
        whenever(openEvents.claim(any(), any(), any(), any(), any())).thenReturn(
            CareOpenEventJdbcRepository.Claim(
                created = true,
                row = CareOpenEventJdbcRepository.Row("EVENT", "SELECT", "FALL_CARE", "C1", null),
            ),
        )
        doCallRealMethod().whenever(tplAction).selectItems(any(), anyOrNull())
    }

    @Test
    fun `peek returns only non-auto items without opening a plan`() {
        whenever(triggerContext.build(any())).thenReturn(ObjectMapper().createObjectNode())
        whenever(engine.selectMatched(any(), any())).thenReturn(
            CareRuleEngine.Selection(
                1,
                listOf(
                    CareRuleEngine.MatchedRule(
                        rule("FALL"),
                        0,
                        listOf(CareFlowAction(CareFlowActionTypes.APPLY_TPL, raw = mapOf("tpl" to "FALL_CARE"))),
                    ),
                ),
            ),
        )
        whenever(templates.findTplName("FALL_CARE")).thenReturn("跌倒防护")
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(careRules.listMeasureStatesByCure("C1", listOf("FALL_CARE"))).thenReturn(
            mapOf(
                "FALL_CARE::PATROL_FALL" to CareRuleJdbcRepository.CareMeasureState(
                    exists = true, executed = true, active = true, activeFreq = "q2h", activeExecLimit = -1,
                ),
                "FALL_CARE::USE_CANE" to CareRuleJdbcRepository.CareMeasureState(
                    exists = true, executed = false, active = true, activeFreq = "ST", activeExecLimit = null,
                ),
            ),
        )

        val prompt = service.peekMeasurePrompt(
            recordId = "R1",
            sheetCode = "RISK_FALL",
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            score = BigDecimal("50"),
            details = emptyMap(),
            operator = nurse,
        )

        assertEquals("FALL", prompt!!.ruleCode)
        assertEquals("FALL_CARE", prompt.tplCode)
        assertEquals(listOf("PATROL_FALL", "USE_CANE", "WHEELCHAIR", "BED_RAIL"), prompt.items.map { it.itemCode })
        assertEquals(
            CareMeasureExecution(exists = true, executed = true, active = true, activeFreq = "q2h", activeExecLimit = -1),
            prompt.executions["PATROL_FALL"],
        )
        assertEquals(
            CareMeasureExecution(exists = true, executed = false, active = true, activeFreq = "ST", activeExecLimit = null),
            prompt.executions["USE_CANE"],
        )
        assertEquals(
            CareMeasureExecution(exists = false, executed = false, active = false, activeFreq = null, activeExecLimit = null),
            prompt.executions["WHEELCHAIR"],
        )
        verify(tplAction, never()).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
    }

    @Test
    fun `apply rejects patient and cure mismatch before template actions`() {
        whenever(riskRepo.findPatientIdByCureNo("ZY55")).thenReturn("P55")

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
                patientId = "P51",
                visitId = "111",
                cureNo = "ZY55",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.BAD_REQUEST, ex.code)
        assertTrue(ex.message!!.contains("患者与诊疗号不一致"))
        verifyNoInteractions(tplAction, taskAction)
    }

    @Test
    fun `apply rejects draft assessment before claiming an open event`() {
        whenever(assessments.findById("R1")).thenReturn(
            assessment("R1", Instant.parse("2026-11-29T09:00:00Z")).copy(status = 1),
        )

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.CONFLICT, ex.code)
        assertTrue(ex.message!!.contains("尚未归档"))
        verifyNoInteractions(tplAction, taskAction, openEvents)
    }

    @Test
    fun `apply rejects assessment without visit when request visit is present`() {
        whenever(assessments.findById("R1")).thenReturn(
            assessment("R1", Instant.parse("2026-11-29T09:00:00Z")).copy(visitId = null),
        )

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.BAD_REQUEST, ex.code)
        assertTrue(ex.message!!.contains("评估记录与就诊不一致"))
        verifyNoInteractions(tplAction, taskAction, openEvents)
    }

    @Test
    fun `apply normalizes codes frequencies and generate counts and opens chosen patrols only`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf(
                " patrol_fall " to CareMeasureSelection(freq = "q4h", generateCount = 4),
                "WHEELCHAIR" to CareMeasureSelection(),
            ),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "跌倒中高危",
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertEquals("PLAN1", planId)
        val thenCaptor = argumentCaptor<CareThenAction>()
        val freqCaptor = argumentCaptor<Map<String, String>>()
        val limitCaptor = argumentCaptor<Map<String, Int>>()
        verify(tplAction).openTpl(
            eq("FALL_CARE"), thenCaptor.capture(), any(), any(), any(), freqCaptor.capture(), limitCaptor.capture(), eq(false),
        )
        assertEquals(listOf("PATROL_FALL", "WHEELCHAIR"), thenCaptor.firstValue.items)
        assertEquals(mapOf("PATROL_FALL" to "q4h"), freqCaptor.firstValue)
        assertEquals(mapOf("PATROL_FALL" to 4), limitCaptor.firstValue)
    }

    @Test
    fun `reassessment appends selected patrols without stopping unselected measures`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf(
                "PATROL_FALL" to CareMeasureSelection(),
                "USE_CANE" to CareMeasureSelection(),
                "WHEELCHAIR" to CareMeasureSelection(),
            ),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "复评少勾",
            recordId = "R2",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        val thenCaptor = argumentCaptor<CareThenAction>()
        verify(tplAction).openTpl(
            eq("FALL_CARE"), thenCaptor.capture(), any(), any(), any(), any(), any(), eq(false),
        )
        assertEquals(listOf("PATROL_FALL", "USE_CANE", "WHEELCHAIR"), thenCaptor.firstValue.items)
        verify(tplAction, never()).stopActiveItemsNotKept(any(), any(), any(), any(), any())
    }

    @Test
    fun `empty reassessment selection preserves existing measures and does not publish cancellation`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = emptyMap(),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "复评少勾",
            recordId = "R2",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertNull(planId)
        verify(tplAction, never()).stopActiveItemsNotKept(any(), any(), any(), any(), any())
        verify(tplAction, never()).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verifyNoInteractions(realtime)
    }

    @Test
    fun `active patrol is reopened with the reassessment configuration`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf(
                "PATROL_FALL" to CareMeasureSelection(freq = "q4h", generateCount = 2),
                "WHEELCHAIR" to CareMeasureSelection(),
            ),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "复评重开",
            recordId = "R2",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertEquals("PLAN1", planId)
        val thenCaptor = argumentCaptor<CareThenAction>()
        val freqCaptor = argumentCaptor<Map<String, String>>()
        val limitCaptor = argumentCaptor<Map<String, Int>>()
        verify(tplAction).openTpl(
            eq("FALL_CARE"), thenCaptor.capture(), any(), any(), any(), freqCaptor.capture(), limitCaptor.capture(), eq(false),
        )
        assertEquals(listOf("PATROL_FALL", "WHEELCHAIR"), thenCaptor.firstValue.items)
        assertEquals("q4h", freqCaptor.firstValue["PATROL_FALL"])
        assertEquals(2, limitCaptor.firstValue["PATROL_FALL"])
        verify(tplAction, never()).stopActiveItemsNotKept(any(), any(), any(), any(), any())
    }

    @Test
    fun `selecting only an active patrol reopens it and publishes changes`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection(freq = "qd", generateCount = 1)),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "复评重开",
            recordId = "R2",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertEquals("PLAN1", planId)
        verify(tplAction).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verify(realtime).taskChanged("C1", op = "CREATE")
    }

    @Test
    fun `reopened patrol notifies downstream replacement hooks`() {
        val hook = mock<CareMeasureReplacementHook>()
        val hooked = CareMeasureSelectionService(
            engine,
            templates,
            triggerContext,
            contexts,
            riskRepo,
            realtime,
            tplAction,
            taskAction,
            careRules,
            openEvents,
            assessments,
            listOf(hook),
        )
        val old = CareRuleJdbcRepository.ActiveItemRef(
            itemId = "ITEM_OLD",
            itemCode = "PATROL_FALL",
            sourceRecordId = "R1",
            sourceRecordTime = Instant.parse("2026-11-29T09:00:00Z"),
            sourceSubmitTime = Instant.parse("2026-11-29T09:00:30Z"),
        )
        val new = CareRuleJdbcRepository.ActiveItemRef(
            itemId = "ITEM_NEW",
            itemCode = "PATROL_FALL",
            sourceRecordId = "R2",
            sourceRecordTime = Instant.parse("2026-11-29T10:00:00Z"),
            sourceSubmitTime = Instant.parse("2026-11-29T10:00:30Z"),
        )
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(careRules.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(listOf(old), listOf(new))
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false)))
            .thenReturn("PLAN1")

        hooked.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection(freq = "q4h", generateCount = 2)),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "复评重开",
            recordId = "R2",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        val replacements = argumentCaptor<List<CareMeasureReplacement>>()
        verify(hook).afterReplaced(eq("C1"), eq("FALL_CARE"), eq("R2"), replacements.capture(), any())
        val replacement = replacements.firstValue.single()
        assertEquals(listOf("ITEM_OLD"), replacement.previousItemIds)
        assertEquals("ITEM_NEW", replacement.newItemId)
        assertEquals("q4h", replacement.freq)
        assertEquals(2, replacement.execLimit)
    }

    @Test
    fun `late older assessment does not replace a newer active measure`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(careRules.listActiveItemsForTpl("C1", "FALL_CARE")).thenReturn(
            listOf(
                CareRuleJdbcRepository.ActiveItemRef(
                    itemId = "ITEM_NEW",
                    itemCode = "PATROL_FALL",
                    sourceRecordId = "R2",
                    sourceRecordTime = Instant.parse("2026-11-29T10:00:00Z"),
                    sourceSubmitTime = Instant.parse("2026-11-29T10:00:30Z"),
                ),
            ),
        )

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection(freq = "qd", generateCount = 1)),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "旧评估晚确认",
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertNull(planId)
        verify(tplAction, never()).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verifyNoInteractions(realtime)
    }

    @Test
    fun `apply rejects unknown or disabled measure codes instead of reporting success`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("MISSING" to CareMeasureSelection()),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.BAD_REQUEST, ex.code)
        assertTrue(ex.message!!.contains("MISSING"))
        verify(tplAction, never()).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verifyNoInteractions(taskAction)
    }

    @Test
    fun `missing generateCount keeps the template interval limit`() {
        val items = fallItems().map { if (it.itemCode == "PATROL_FALL") it.copy(execLimit = 3) else it }
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(items)
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val normalized = CareMeasureSelectionSupport.normalize(
            mapOf("PATROL_FALL" to CareMeasureSelection(freq = "q4h")),
        )
        val applied = CareMeasureSelectionSupport.applyOverrides(
            items,
            normalized.freqOverrides,
            normalized.limitOverrides,
        ).single { it.itemCode == "PATROL_FALL" }
        assertEquals(3, applied.execLimit)
        assertTrue(normalized.limitOverrides.isEmpty())

        service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection(freq = "q4h")),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = null,
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        val limits = argumentCaptor<Map<String, Int>>()
        verify(tplAction).openTpl(
            eq("FALL_CARE"), any(), any(), any(), any(), any(), limits.capture(), eq(false),
        )
        assertTrue(limits.firstValue.isEmpty())
    }

    @Test
    fun `generateCount zero is rejected before claiming an open event`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("PATROL_FALL" to CareMeasureSelection(generateCount = 0)),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.BAD_REQUEST, ex.code)
        assertTrue(ex.message!!.contains("次数"))
        verifyNoInteractions(openEvents, taskAction)
        verify(tplAction, never()).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verify(tplAction, never()).stopActiveItemsNotKept(any(), any(), any(), any(), any())
    }

    @Test
    fun `ST ignores a submitted zero generate count`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val planId = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("USE_CANE" to CareMeasureSelection(generateCount = 0)),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = null,
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertEquals("PLAN1", planId)
        verify(tplAction).openTpl(
            eq("FALL_CARE"), any(), any(), any(), any(), any(), any(), eq(false),
        )
    }

    @Test
    fun `discharged visit rejects sheet or risk tag measures without patrols`() {
        whenever(careRules.lockVisitStatus("C1")).thenReturn(VisitStatuses.OUT)
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("TAG_FALL" to CareMeasureSelection()),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertTrue(ex.message!!.contains("出院"))
        verifyNoInteractions(openEvents, tplAction, taskAction)
    }

    @Test
    fun `same source record reuses its open event and does not reopen measures`() {
        val created = CareOpenEventJdbcRepository.Claim(
            created = true,
            row = CareOpenEventJdbcRepository.Row("EVENT-R1", "SELECT", "FALL_CARE", "C1", null),
        )
        val duplicate = CareOpenEventJdbcRepository.Claim(
            created = false,
            row = CareOpenEventJdbcRepository.Row("EVENT-R1", "SELECT", "FALL_CARE", "C1", "PLAN1"),
        )
        whenever(openEvents.claim(any(), any(), any(), any(), any())).thenReturn(created, duplicate)
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        val first = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = null,
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )
        val second = service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = null,
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        assertEquals("PLAN1", first)
        assertEquals("PLAN1", second)
        verify(tplAction, times(1)).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        val eventIds = argumentCaptor<String>()
        verify(openEvents, times(2)).claim(
            eventIds.capture(),
            eq(CareOpenEventJdbcRepository.Kind.SELECT),
            eq("C1"),
            eq("FALL_CARE"),
            any(),
        )
        assertEquals(2, eventIds.allValues.size)
        assertEquals(eventIds.firstValue, eventIds.secondValue)
        assertTrue(eventIds.firstValue.matches(Regex("[0-9a-f]{32}")))
    }

    @Test
    fun `apply uses archived assessment time instead of confirmation time`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = null,
            recordId = "R1",
            sheetCode = "RISK_FALL",
            operator = nurse,
        )

        val context = argumentCaptor<CareEventContext>()
        verify(contexts).enrich(context.capture())
        val sheet = context.firstValue.source as TriggerSource.Sheet
        val record = assessment("R1", Instant.parse("2026-11-29T09:00:00Z"))
        assertEquals(record.recordTime, sheet.recordTime)
        assertEquals(record.submitTime, sheet.submitTime)
        assertEquals(record.signTime, sheet.signTime)
    }

    @Test
    fun `apply rejects an assessment belonging to another patient before claiming`() {
        whenever(assessments.findById("R1")).thenReturn(assessment("R1", Instant.parse("2026-11-29T09:00:00Z")).copy(patientId = "P2"))

        val ex = assertThrows(BizException::class.java) {
            service.applySelectedMeasures(
                tplCode = "FALL_CARE",
                selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
                patientId = "P1",
                visitId = "101",
                cureNo = "C1",
                ruleCode = "FALL",
                reason = null,
                recordId = "R1",
                sheetCode = "RISK_FALL",
                operator = nurse,
            )
        }

        assertEquals(ApiCodes.BAD_REQUEST, ex.code)
        verifyNoInteractions(openEvents, tplAction, taskAction)
    }

    @Test
    fun `risk append opens selected measure without stopping unselected measures`() {
        whenever(templates.listTplItems("FALL_CARE")).thenReturn(fallItems())
        whenever(tplAction.openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))).thenReturn("PLAN1")

        service.applySelectedMeasures(
            tplCode = "FALL_CARE",
            selections = mapOf("PATROL_FALL" to CareMeasureSelection()),
            patientId = "P1",
            visitId = "101",
            cureNo = "C1",
            ruleCode = "FALL",
            reason = "高危追加",
            recordId = null,
            sheetCode = null,
            operator = nurse,
        )

        verify(tplAction).openTpl(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull(), eq(false))
        verify(tplAction, never()).stopActiveItemsNotKept(any(), any(), any(), any(), any())
    }

    private fun assessment(id: String, at: Instant) = SheetAssessmentJdbcRepository.RecordRow(
        id = id,
        sheetCode = "RISK_FALL",
        patientId = "P1",
        visitId = "101",
        cureNo = "C1",
        recordTime = at,
        submitTime = at.plusSeconds(30),
        score = BigDecimal("50"),
        status = 2,
        signerId = "N1",
        signerName = "护士",
        signTime = at.plusSeconds(20),
        detailsJson = null,
        createTime = at,
        createBy = "N1",
        createName = "护士",
        updateTime = at.plusSeconds(30),
        updateBy = "N1",
        updateName = "护士",
    )

    private fun fallItems() = listOf(
        CareTplItemDef("TAG_FALL", "跌倒风险标", null, 5, execType = CareMeasureExecTypes.RISK_TAG, autoExec = true),
        CareTplItemDef("PATROL_FALL", "跌倒风险巡视", "q2h", 10),
        CareTplItemDef("USE_CANE", "使用拐杖/助行器", "ST", 20),
        CareTplItemDef("WHEELCHAIR", "轮椅协助活动", "ST", 30),
        CareTplItemDef("BED_RAIL", "床栏保护", "ST", 40),
    )

    private fun rule(code: String) = CareRuleDef(
        code = code,
        name = code,
        sourceType = "SHEET",
        sourceCode = "RISK_FALL",
        enabled = 1,
        priority = 100,
        wardScope = "*",
        branchesJson = "[]",
    )
}
