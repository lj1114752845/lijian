package com.ljq.nursing.modules.his.application

import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.ExamActions
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.critical.infra.CriticalValueJdbcRepository
import com.ljq.nursing.modules.his.infra.HisClinicalInboundJdbcRepository
import com.ljq.nursing.modules.his.application.sync.ExamSync
import com.ljq.nursing.modules.his.application.sync.HisSyncSupport
import com.ljq.nursing.modules.his.application.sync.HisTaskSync
import com.ljq.nursing.modules.his.application.sync.LabSync
import com.ljq.nursing.modules.his.application.sync.OrderSync
import com.ljq.nursing.modules.his.application.sync.PatientInfoSync
import com.ljq.nursing.modules.his.application.sync.SurgerySync
import com.ljq.nursing.modules.his.application.sync.execution.ExecutionPlanSync
import com.ljq.nursing.modules.orderexec.infra.HisOrderJdbcRepository
import com.ljq.nursing.modules.bedside.application.MedExecModeResolver
import com.ljq.nursing.modules.bedside.application.MedExecModes
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.modules.transfusion.application.TransfusionInboundService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.modules.surgery.infra.SurgeryJdbcRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HisClinicalSyncServiceTest {

	@Mock lateinit var clinical: HisClinicalInboundJdbcRepository
	@Mock lateinit var allergies: AllergyJdbcRepository
	@Mock lateinit var riskRepo: PatVisitRiskJdbcRepository
	@Mock lateinit var visits: CoreVisitJdbcRepository
	@Mock lateinit var tasks: NurseTaskJdbcRepository
	@Mock lateinit var criticals: CriticalValueJdbcRepository
	@Mock lateinit var bedsideWorks: BedsideWorkJdbcRepository
	@Mock lateinit var bedsideFlow: com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
	@Mock lateinit var jdbc: JdbcTemplate
	@Mock lateinit var realtime: RealtimePublisher
	@Mock lateinit var medExecModes: MedExecModeResolver
	@Mock lateinit var bloodInbound: TransfusionInboundService
	@Mock lateinit var surgeries: SurgeryJdbcRepository

	private val mapper: ObjectMapper = jacksonObjectMapper()

	private fun service(): HisClinicalSyncService {
		val support = HisSyncSupport(clinical, allergies, visits, bedsideFlow, realtime, bloodInbound)
		val executionPlans = ExecutionPlanSync(tasks, bedsideWorks, mapper, medExecModes, support)
		return HisClinicalSyncService(
			orderSync = OrderSync(clinical, tasks, bedsideWorks, HisOrderJdbcRepository(jdbc), executionPlans, support),
			executionPlanSync = executionPlans,
			labSync = LabSync(clinical, criticals, bedsideWorks, mapper, support),
			examSync = ExamSync(clinical, tasks, support),
			surgerySync = SurgerySync(riskRepo, surgeries, tasks, mapper, support),
			patientInfoSync = PatientInfoSync(allergies, visits, support),
			hisTaskSync = HisTaskSync(tasks, mapper, support),
			bloodInbound = bloodInbound,
			mapper = mapper,
		)
	}

	@BeforeEach
	fun setUp() {
		whenever(tasks.upsertExternal(any(), any())).thenReturn(NurseTaskJdbcRepository.UpsertResult.CREATED)
		whenever(criticals.upsertExternal(any(), any())).thenReturn(CriticalValueJdbcRepository.UpsertResult.CREATED)
		whenever(surgeries.upsert(any(), any())).thenReturn(1L)
		whenever(surgeries.existsOpenByCureNo(anyString())).thenReturn(false)
		whenever(bedsideWorks.upsert(any(), any())).thenReturn(BedsideWorkJdbcRepository.UpsertResult.CREATED)
		whenever(bedsideWorks.cancelBySourceExact(any(), any(), any())).thenReturn(0)
		whenever(bedsideWorks.cancelBySourceExact(any(), any(), any())).thenReturn(0)
		whenever(bedsideWorks.cancelOpenHisExecByHisOrderId(any(), any())).thenReturn(0)
		whenever(bedsideFlow.firstStep(any(), any())).thenReturn(
			com.ljq.nursing.modules.bedside.infra.BedsideFlowStepRow(
				id = "S1",
				category = "MED_ORAL",
				flowVersion = 1,
				action = "EXEC",
				actionName = "执行",
				stepType = "EXEC",
				isEntry = false,
				sortNo = 10,
				required = true,
				enabled = true,
				scanJson = "[]",
				uiOptions = null,
				hisWriteback = true,
				name = null,
				remark = null,
				createTime = null,
				updateTime = null,
			),
		)
		whenever(allergies.listByMedicalRecordNo(any())).thenReturn(emptyList())
		whenever(tasks.listBySourcePrefix(any(), any())).thenReturn(emptyList())
		whenever(medExecModes.requireMode(anyOrNull())).thenAnswer { inv ->
			when (inv.getArgument<String?>(0)?.trim()?.uppercase()) {
				"PO" -> MedExecModes.ORAL
				"IM", "SC", "IVP" -> MedExecModes.INJECT
				"IV", "IVGTT", "PUMP" -> MedExecModes.INFUSION
				else -> throw BizException.badRequest("途径码未配置 medExecMode 映射：${inv.getArgument<String?>(0)}")
			}
		}
		stubVisitSnapshot()
	}

	@Test
	fun `allergy replaceAll deactivates then upserts and notifies`() {
		whenever(allergies.deactivateAllByMrn(eq("MR1"), any())).thenReturn(2)
		whenever(
			allergies.upsertHis(
				anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(allergies.listByMedicalRecordNo("MR1")).thenReturn(
			listOf(
				AllergyJdbcRepository.AllergyRow(
					id = 1L,
					patientId = "P1",
					medicalRecordNo = "MR1",
					cureNo = "ZY1",
					allergenCode = "ALG_PCN",
					allergenName = "青霉素",
					allergyType = "DRUG",
					reaction = null,
					severityCode = null,
					severityName = null,
					recordedTime = null,
					source = "HIS",
					status = 1,
				),
			),
		)

		val body = mapper.readTree(
			"""
			{
			  "patientId":"P1","medicalRecordNo":"MR1","visitNo":"ZY1","replaceAll":true,
			  "allergies":[{"allergenCode":"ALG_PCN","allergenName":"青霉素","allergyType":"DRUG"}]
			}
			""".trimIndent(),
		)
		val summary = service().apply(
			IntegrationCategories.ALLERGY,
			AllergyActions.SNAPSHOT_REPLACED,
			body,
		)!!
		assertEquals(1, summary.created)
		assertEquals(2, summary.disabled)
		assertEquals(true, summary.ruleTrigger?.payload?.get("hasActiveAllergy"))
		assertEquals(AllergyActions.SNAPSHOT_REPLACED, summary.ruleTrigger?.eventCode)
		verify(riskRepo, never()).upsert(any(), any(), any(), any(), any())
		verify(realtime).patientChanged(eq("ZY1"), eq("ALLERGY"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `lab result upserts report and items then notifies`() {
		whenever(
			clinical.upsertLabReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)

		val body = mapper.readTree(
			"""
			{
			  "reportId":"LR1","visitNo":"ZY1","applyNo":"LAB1","orderId":"O1",
			  "reportTime":"2026-10-05T08:00:00Z","labDoctorName":"钱医生","sourceSystem":"LIS",
			  "items":[{"itemCode":"K","itemName":"血钾","resultValue":"4.2","resultUnit":"mmol/L","refRange":"3.5-5.5","abnormalFlag":"N"}]
			}
			""".trimIndent(),
		)
		val summary = service().applyLabResult(body)
		assertEquals(1, summary.created)
		val items = argumentCaptor<List<HisClinicalInboundJdbcRepository.LabItemIn>>()
		verify(clinical).replaceLabItems(eq("LR1"), items.capture(), any())
		assertEquals(1, items.firstValue.size)
		assertEquals("K", items.firstValue[0].itemCode)
		assertEquals("mmol/L", items.firstValue[0].resultUnit)
		verify(realtime).patientChanged(eq("ZY1"), eq("LAB"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `exam result upserts report then notifies`() {		whenever(
			clinical.upsertExamReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree(
			"""
			{
			  "reportId":"ER1","visitNo":"ZY1","examCode":"CT_CHEST","examName":"胸部CT平扫",
			  "findings":"双肺纹理清晰","conclusion":"未见明显异常","reportDoctorName":"钱医生"
			}
			""".trimIndent(),
		)
		val summary = service().applyExamResult(body)
		assertEquals(1, summary.created)
		verify(realtime).patientChanged(eq("ZY1"), eq("EXAM"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `lab result passes sourceUrl to report upsert`() {
		whenever(
			clinical.upsertLabReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree(
			"""
			{"reportId":"LR-U","visitNo":"ZY1","sourceUrl":"http://lis.local/r/LR-U.pdf"}
			""".trimIndent(),
		)
		service().applyLabResult(body)
		verify(clinical).upsertLabReport(
			eq("LR-U"), eq("ZY1"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			eq("http://lis.local/r/LR-U.pdf"), anyOrNull(), any(),
		)
	}

	@Test
	fun `exam result passes reportImageUrl and imageNo to report upsert`() {
		whenever(
			clinical.upsertExamReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree(
			"""
			{"reportId":"ER-U","visitNo":"ZY1","reportImageUrl":"http://pacs.local/i/ER-U","imageNo":"IMG-9"}
			""".trimIndent(),
		)
		service().applyExamResult(body)
		verify(clinical).upsertExamReport(
			eq("ER-U"), eq("ZY1"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			eq("http://pacs.local/i/ER-U"), eq("IMG-9"), any(),
		)
	}

	@Test
	fun `report sourceSystem missing passes null not LIS or PACS`() {
		// 01-H5：来源系统缺失传 NULL（列可空），Sync 层不得臆造 LIS/PACS
		whenever(
			clinical.upsertLabReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		whenever(
			clinical.upsertExamReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		service().applyLabResult(mapper.readTree("""{"reportId":"LR-NS","visitNo":"ZY1"}"""))
		verify(clinical).upsertLabReport(
			eq("LR-NS"), eq("ZY1"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), eq(null),
			anyOrNull(), anyOrNull(), any(),
		)
		service().applyExamResult(mapper.readTree("""{"reportId":"ER-NS","visitNo":"ZY1"}"""))
		verify(clinical).upsertExamReport(
			eq("ER-NS"), eq("ZY1"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), eq(null), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `lab result upsert code routes to same upsert and reports updated on correction`() {
		whenever(
			clinical.upsertLabReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(false)
		val body = mapper.readTree(
			"""{"reportId":"LR1","visitNo":"ZY1","items":[{"itemCode":"K","itemName":"血钾","resultValue":"5.9"}]}""",
		)
		val summary = service().apply(IntegrationCategories.LAB, LabActions.RESULT_UPSERT, body)
		assertEquals(1, summary!!.updated, "宽口径更新码复用 upsert，报告更正计 updated")
		assertEquals(LabActions.RESULT_UPSERT, summary.ruleTrigger?.eventCode, "规则源须为实际入站码，平台按更新码配规则才能命中")
		verify(clinical).replaceLabItems(eq("LR1"), any(), any())
	}

	@Test
	fun `lab result arrival code keeps LAB_RESULT rule source`() {
		whenever(
			clinical.upsertLabReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree("""{"reportId":"LR1","visitNo":"ZY1"}""")
		val summary = service().apply(IntegrationCategories.LAB, LabActions.RESULT, body)
		assertEquals(LabActions.RESULT, summary!!.ruleTrigger?.eventCode, "到达码规则源保持 LAB_RESULT 不回归")
	}

	@Test
	fun `exam result upsert code routes to same upsert and reports updated on correction`() {
		whenever(
			clinical.upsertExamReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(false)
		val body = mapper.readTree(
			"""{"reportId":"ER1","visitNo":"ZY1","examCode":"CT_CHEST","conclusion":"更正结论"}""",
		)
		val summary = service().apply(IntegrationCategories.EXAM, ExamActions.RESULT_UPSERT, body)
		assertEquals(1, summary!!.updated, "宽口径更新码复用 upsert，报告更正计 updated")
		assertEquals(ExamActions.RESULT_UPSERT, summary.ruleTrigger?.eventCode, "规则源须为实际入站码")
	}

	@Test
	fun `exam result arrival code keeps EXAM_RESULT rule source`() {
		whenever(
			clinical.upsertExamReport(
				any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree("""{"reportId":"ER1","visitNo":"ZY1","examCode":"CT_CHEST"}""")
		val summary = service().apply(IntegrationCategories.EXAM, ExamActions.RESULT, body)
		assertEquals(ExamActions.RESULT, summary!!.ruleTrigger?.eventCode, "到达码规则源保持 EXAM_RESULT 不回归")
	}

	@Test
	fun `isolation set returns rule trigger without writing tag`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(visits.findPatientIdByVisitId(10L)).thenReturn("P1")
		val body = mapper.readTree(
			"""{"visitNo":"ZY1","isolationFlag":true,"isolationName":"接触隔离"}""",
		)
		val summary = service().applyIsolation(body)
		assertEquals(1, summary.updated)
		assertEquals(true, summary.ruleTrigger?.payload?.get("isolationFlag"))
		verify(riskRepo, never()).upsert(any(), any(), any(), any(), any())
		verify(realtime).patientChanged(eq("ZY1"), eq("ISOLATION"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `isolation clear returns rule trigger without deleting tag`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(visits.findPatientIdByVisitId(10L)).thenReturn("P1")
		val body = mapper.readTree("""{"visitNo":"ZY1","isolationFlag":false}""")
		val summary = service().applyIsolation(body)
		assertEquals(false, summary.ruleTrigger?.payload?.get("isolationFlag"))
		verify(riskRepo, never()).deleteByVisitTagSource(any(), any(), any())
		verify(riskRepo, never()).upsert(any(), any(), any(), any(), any())
	}

	@Test
	fun `nurse level updates visit only without order upsert`() {
		whenever(clinical.deleteOrder("O1")).thenReturn(0)
		whenever(clinical.updateVisitNurseLevel(eq("ZY1"), eq("II"), any())).thenReturn(1)

		val body = mapper.readTree(
			"""
			{
			  "orderId":"O1","visitNo":"ZY1","orderClass":"NURSE_LEVEL",
			  "itemCode":"II","itemName":"二级护理","orderStatus":"VERIFIED"
			}
			""".trimIndent(),
		)
		val summary = service().applyOrder(body)
		assertEquals(1, summary.updated)
		verify(clinical).deleteOrder("O1")
		verify(clinical).updateVisitNurseLevel(eq("ZY1"), eq("II"), any())
		verify(clinical, never()).upsertOrder(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
		verify(realtime).patientChanged(eq("ZY1"), eq("NURSE_LEVEL"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `diet updates visit only without order upsert`() {
		whenever(clinical.deleteOrder("O2")).thenReturn(0)
		whenever(clinical.updateVisitDiet(eq("ZY1"), eq("DIET_LOW_SALT"), eq("低盐饮食"), any())).thenReturn(1)

		val body = mapper.readTree(
			"""
			{
			  "orderId":"O2","visitNo":"ZY1","orderClass":"DIET",
			  "itemCode":"DIET_LOW_SALT","itemName":"低盐饮食","orderStatus":"VERIFIED"
			}
			""".trimIndent(),
		)
		val summary = service().applyOrder(body)
		assertEquals(1, summary.updated)
		verify(clinical).deleteOrder("O2")
		verify(clinical).updateVisitDiet(eq("ZY1"), eq("DIET_LOW_SALT"), eq("低盐饮食"), any())
		verify(realtime).patientChanged(eq("ZY1"), eq("DIET"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `drug order missing longTempFlag throws BizException`() {
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O9","visitNo":"ZY1","orderClass":"DRUG",
			  "itemCode":"YP_NS","itemName":"0.9%氯化钠注射液","orderStatus":"NEW",
			  "orderTime":"2026-03-21T10:00:00+08:00"
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) {
			service().applyOrder(body)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("longTempFlag"))
		verify(clinical, never()).upsertOrder(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
	}

	@Test
	fun `drug order missing orderTime throws BizException`() {
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O9","visitNo":"ZY1","orderClass":"DRUG",
			  "itemCode":"YP_NS","itemName":"0.9%氯化钠注射液","orderStatus":"NEW",
			  "longTempFlag":"TEMP"
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) {
			service().applyOrder(body)
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("orderTime"))
		verify(clinical, never()).upsertOrder(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
	}

	@Test
	fun `drug order upsert notifies PATIENT_CHANGED ORDER`() {
		whenever(
			clinical.upsertOrder(
				any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O9","visitNo":"ZY1","orderClass":"DRUG",
			  "itemCode":"YP_NS","itemName":"0.9%氯化钠注射液","orderStatus":"NEW",
			  "longTempFlag":"TEMP","orderTime":"2026-03-21T10:00:00+08:00"
			}
			""".trimIndent(),
		)
		val summary = service().applyOrder(body)
		assertEquals(1, summary.created)
		verify(realtime).patientChanged(eq("ZY1"), eq("ORDER"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `drug order upserts comboId and recipeId from standard event`() {
		whenever(
			clinical.upsertOrder(
				any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), any(),
			),
		).thenReturn(true)
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O9","visitNo":"ZY1","orderClass":"DRUG",
			  "comboId":"CB1","comboSeq":2,"recipeId":"RX1","recipeSeq":"2",
			  "itemCode":"YP_NS","itemName":"0.9%氯化钠注射液","orderStatus":"NEW",
			  "longTempFlag":"TEMP","orderTime":"2026-03-21T10:00:00+08:00"
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyOrder(body).created)
		org.mockito.kotlin.verify(clinical).upsertOrder(
			eq("O9"), eq("CB1"), eq(2), eq("RX1"), eq("2"), anyOrNull(), anyOrNull(), eq("ZY1"), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
	}

	@Test
	fun `order upsert retry same hisOrderId is update not duplicate row`() {
		whenever(
			clinical.upsertOrder(
				any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), any(),
			),
		).thenReturn(true, false)
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O9","visitNo":"ZY1","orderClass":"DRUG",
			  "itemCode":"YP_NS","itemName":"0.9%氯化钠注射液","orderStatus":"NEW",
			  "longTempFlag":"TEMP","orderTime":"2026-03-21T10:00:00+08:00"
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyOrder(body).created)
		assertEquals(1, service().applyOrder(body).updated)
		org.mockito.kotlin.verify(clinical, org.mockito.kotlin.times(2)).upsertOrder(
			eq("O9"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), eq("ZY1"), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
	}

	@Test
	fun `exec plan caches visitSnapshot by cureNo within one request`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[
			    {
			      "execPlanId":"EP1","orderId":"O1","visitNo":"ZY1",
			      "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			      "itemName":"药A","orderClass":"DRUG","routeCode":"IV","longTempFlag":"LONG"
			    },
			    {
			      "execPlanId":"EP2","orderId":"O2","visitNo":"ZY1",
			      "plannedExecTime":"2026-03-21T10:00:00+08:00","execStatus":"PENDING",
			      "itemName":"药B","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP"
			    }
			  ]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(2, summary.created)
		// 同一 cureNo 只查一次就诊快照
		verify(visits, org.mockito.kotlin.times(1)).findSnapshotByCureNo("ZY1")
	}

	@Test
	fun `exec plan notifies and slices rule triggers for every visit in batch`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[
			    {"execPlanId":"EP1","orderId":"O1","visitNo":"ZY1","plannedExecTime":"2026-03-21T08:00:00+08:00",
			     "itemName":"药A","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP"},
			    {"execPlanId":"EP2","orderId":"O2","visitNo":"ZY2","plannedExecTime":"2026-03-21T09:00:00+08:00",
			     "itemName":"药B","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP"},
			    {"execPlanId":"EP3","orderId":"O3","visitNo":"ZY1","plannedExecTime":"2026-03-21T10:00:00+08:00",
			     "itemName":"药C","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP"}
			  ]
			}
			""".trimIndent(),
		)

		val summary = service().applyExecPlan(body)

		assertEquals(3, summary.created)
		verify(realtime).taskChanged(eq("ZY1"), eq(ExecutionActions.PLAN_CREATED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		verify(realtime).taskChanged(eq("ZY2"), eq(ExecutionActions.PLAN_CREATED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		assertEquals(listOf("ZY1", "ZY2"), summary.ruleTriggers.map { it.cureNo })
		val planIdsByCure = summary.ruleTriggers.associate { trigger ->
			trigger.cureNo to (trigger.payload["plans"] as List<*>).map { mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(it).path("execPlanId").asText() }
		}
		assertEquals(listOf("EP1", "EP3"), planIdsByCure["ZY1"])
		assertEquals(listOf("EP2"), planIdsByCure["ZY2"])
	}

	@Test
	fun `exec plan cancellation notifies and triggers every changed visit in batch`() {
		whenever(bedsideWorks.cancelBySourceExact(any(), any(), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{
			  "plans":[
			    {"execPlanId":"EP1","visitNo":"ZY1","execStatus":"CANCELLED"},
			    {"execPlanId":"EP2","visitNo":"ZY2","execStatus":"CANCELLED"}
			  ]
			}
			""".trimIndent(),
		)

		val summary = service().apply(IntegrationCategories.EXECUTION, ExecutionActions.PLAN_CANCELLED, body)!!

		assertEquals(2, summary.updated)
		verify(realtime).taskChanged(eq("ZY1"), eq(ExecutionActions.PLAN_CANCELLED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		verify(realtime).taskChanged(eq("ZY2"), eq(ExecutionActions.PLAN_CANCELLED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		assertEquals(listOf("ZY1", "ZY2"), summary.ruleTriggers.map { it.cureNo })
		assertEquals(
			listOf(listOf("EP1"), listOf("EP2")),
			summary.ruleTriggers.map { trigger ->
				(trigger.payload["plans"] as List<*>).map {
					mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(it).path("execPlanId").asText()
				}
			},
		)
	}

	@Test
	fun `exec plan writes HIS_EXEC task from plan fields without his_order`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","orderId":"O1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "barcode":"BC-1","itemName":"氯化钠","orderClass":"DRUG",
			    "routeCode":"IV","routeName":"静滴","dose":"100","doseUnit":"ml","freqCode":"qd",
			    "longTempFlag":"LONG","skinTestRequired":false
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		// his_care 纠偏取消已删：创建床旁作业不再触碰护理任务
		verify(tasks, never()).cancelBySourceExact(any(), any(), any())
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals("氯化钠", captor.firstValue.title)
		assertEquals(BedsideWorkKinds.INFUSION, captor.firstValue.category)
		assertEquals("BC-1", captor.firstValue.barcode)
		val payload = mapper.readTree(captor.firstValue.payload)
		assertEquals("O1", payload.path("hisOrderId").asText())
		assertEquals("EP1", payload.path("execPlanId").asText())
		assertEquals("氯化钠", payload.path("itemName").asText())
		assertEquals(false, payload.path("skinTestRequired").asBoolean())
		assertEquals("BC-1", payload.path("barcode").asText())
		assertEquals("IV", payload.path("routeCode").asText())
		assertEquals(MedExecModes.INFUSION, payload.path("medExecMode").asText())
		assertEquals("LONG", payload.path("longTempFlag").asText())
		assertEquals("PENDING_START", payload.path("infusionPhase").asText())
		verify(realtime).taskChanged(eq("ZY1"), eq(ExecutionActions.PLAN_CREATED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `exec plan oral inject infusion write distinct medExecMode`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[
			    {"execPlanId":"EP-PO","orderId":"O-PO","visitNo":"ZY1","plannedExecTime":"2026-03-21T08:00:00+08:00",
			     "itemName":"阿莫西林","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP","barcode":"B1"},
			    {"execPlanId":"EP-IM","orderId":"O-IM","visitNo":"ZY1","plannedExecTime":"2026-03-21T09:00:00+08:00",
			     "itemName":"哌替啶","orderClass":"DRUG","routeCode":"IM","longTempFlag":"TEMP","barcode":"B2"},
			    {"execPlanId":"EP-IV","orderId":"O-IV","visitNo":"ZY1","plannedExecTime":"2026-03-21T10:00:00+08:00",
			     "itemName":"氯化钠","orderClass":"DRUG","routeCode":"IV","longTempFlag":"LONG","barcode":"B3"}
			  ]
			}
			""".trimIndent(),
		)
		assertEquals(3, service().applyExecPlan(body).created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks, org.mockito.kotlin.times(3)).upsert(captor.capture(), any())
		verify(tasks, never()).upsertExternal(any(), any())
		val modes = captor.allValues.map { mapper.readTree(it.payload).path("medExecMode").asText() }
		assertEquals(listOf(MedExecModes.ORAL, MedExecModes.INJECT, MedExecModes.INFUSION), modes)
		assertEquals(
			listOf(BedsideWorkKinds.MED_ORAL, BedsideWorkKinds.MED_INJECT, BedsideWorkKinds.INFUSION),
			captor.allValues.map { it.category },
		)
	}

	@Test
	fun `exec plan drug without routeCode fails`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"氯化钠","orderClass":"DRUG","longTempFlag":"LONG","barcode":"BC-1"
			  }]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyExecPlan(body) }
		assertTrue(ex.message!!.contains("routeCode") || ex.message!!.contains("途径码"))
		verify(bedsideWorks, never()).upsert(any(), any())
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `exec plan drug without longTempFlag fails`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"氯化钠","orderClass":"DRUG","routeCode":"IV","barcode":"BC-1"
			  }]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyExecPlan(body) }
		assertTrue(ex.message!!.contains("longTempFlag"))
		verify(bedsideWorks, never()).upsert(any(), any())
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `exec plan without orderId is rejected`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"氯化钠","orderClass":"DRUG","routeCode":"PO","longTempFlag":"TEMP"
			  }]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyExecPlan(body) }
		assertTrue(ex.message!!.contains("orderId"))
		verify(bedsideWorks, never()).upsert(any(), any())
	}

	@Test
	fun `his task inserts nurse task idempotently`() {
		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1","sourceRefId":"NT123","title":"复查通知",
			  "content":"周五上午复查","planTime":"2026-03-21T09:00:00+08:00"
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body)!!
		assertEquals(1, summary.created)
		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertExternal(captor.capture(), any())
		assertEquals(NurseTaskTypes.HIS_TASK, captor.firstValue.taskType)
		assertEquals("NT123", captor.firstValue.sourceRefId)
		assertEquals("复查通知", captor.firstValue.title)
		assertEquals("ZY1", captor.firstValue.cureNo)
		// 未传前置扫码：payload 不写该键，完成时仍按系统配置 TASK.his_task
		assertNull(mapper.readTree(captor.firstValue.payload).get("beforeComplete"))
		assertNull(mapper.readTree(captor.firstValue.payload).get("scanSource"))
	}

	@Test
	fun `his task writes adapter beforeComplete into payload snapshot`() {
		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1","sourceRefId":"NT-TAG","title":"贴标签",
			  "planTime":"2026-03-21T09:00:00+08:00",
			  "beforeComplete":[
			    {"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"}
			  ]
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body)!!
		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertExternal(captor.capture(), any())
		val payload = mapper.readTree(captor.firstValue.payload)
		val steps = payload.path("beforeComplete")
		assertEquals(1, steps.size())
		assertEquals("scan", steps[0].path("op").asText())
		assertEquals("腕带", steps[0].path("label").asText())
		assertEquals("pat.cureNo", steps[0].path("expect").asText())
		assertEquals("patient", steps[0].path("scope").asText())
		assertEquals("ADAPTER", payload.path("scanSource").asText())
	}

	@Test
	fun `his task rejects invalid beforeComplete instead of silently disabling scan`() {
		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1","sourceRefId":"NT-BAD","title":"非法扫码",
			  "planTime":"2026-03-21T09:00:00+08:00",
			  "beforeComplete":[{"op":"scan","label":"","expect":"whatever"}]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body) }
		assertTrue(ex.message!!.contains("beforeComplete") || ex.message!!.contains("步"))
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `his task without sourceRefId is rejected`() {
		val body = mapper.readTree("""{"visitNo":"ZY1","title":"缺唯一号"}""")
		val ex = assertThrows(BizException::class.java) { service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body) }
		assertTrue(ex.message!!.contains("sourceRefId"))
	}

	@Test
	fun `his task in NOTICE mode lands as not-required without scan`() {
		whenever(tasks.upsertNotice(any(), any()))
			.thenReturn(NurseTaskJdbcRepository.UpsertResult.CREATED)
		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1","sourceRefId":"NT-NOTICE","title":"病理已送检（告知）",
			  "planTime":"2026-03-21T09:00:00+08:00",
			  "execMode":"NOTICE",
			  "beforeComplete":[{"op":"scan","label":"腕带","expect":"pat.cureNo"}]
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body)!!
		assertEquals(1, summary.created)
		verify(tasks, never()).upsertExternal(any(), any())
		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertNotice(captor.capture(), any())
		assertEquals(NurseTaskStatus.NOT_REQUIRED, captor.firstValue.status)
		// 告知类不参与逾期
		assertNull(captor.firstValue.dueTime)
		val payload = mapper.readTree(captor.firstValue.payload)
		assertEquals("NOTICE", payload.path("execMode").asText())
		// 不执行就不需要核对，扫码不入快照
		assertNull(payload.get("beforeComplete"))
	}

	@Test
	fun `his task with unknown execMode is rejected`() {
		val body = mapper.readTree(
			"""
			{"visitNo":"ZY1","sourceRefId":"NT-BADMODE","title":"x",
			 "planTime":"2026-03-21T09:00:00+08:00","execMode":"SOMETIMES"}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body) }
		assertTrue(ex.message!!.contains("execMode"))
		verify(tasks, never()).upsertExternal(any(), any())
		verify(tasks, never()).upsertNotice(any(), any())
	}

	@Test
	fun `his task re-push flips NOTICE back to pending when execMode becomes EXECUTE`() {
		// 先前按告知落库(status=6)：upsertExternal 只认待办 → SKIPPED，再用 upsertNotice 把 6 刷回待办
		whenever(tasks.upsertExternal(any(), any()))
			.thenReturn(NurseTaskJdbcRepository.UpsertResult.SKIPPED)
		whenever(tasks.findBySource(any(), any()))
			.thenReturn(taskRow(status = NurseTaskStatus.NOT_REQUIRED))
		whenever(tasks.upsertNotice(any(), any()))
			.thenReturn(NurseTaskJdbcRepository.UpsertResult.UPDATED)
		val body = mapper.readTree(
			"""
			{"visitNo":"ZY1","sourceRefId":"NT-FLIP","title":"需要执行了",
			 "planTime":"2026-03-21T09:00:00+08:00","execMode":"EXECUTE"}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.ASSIGNED, body)!!
		assertEquals(1, summary.updated)
		val captor = argumentCaptor<NurseTaskJdbcRepository.ExternalTaskInsert>()
		verify(tasks).upsertNotice(captor.capture(), any())
		assertEquals(NurseTaskStatus.PENDING, captor.firstValue.status)
	}

	@Test
	fun `cancel his task also closes notice-mode rows`() {
		whenever(tasks.cancelBySourceExact(any(), any(), any())).thenReturn(0)
		whenever(tasks.cancelNotice(any(), any(), any())).thenReturn(1)
		val body = mapper.readTree("""{"visitNo":"ZY1","sourceRefId":"NT-NOTICE"}""")
		val summary = service().apply(IntegrationCategories.NURSING_TASK, NursingTaskActions.CANCELLED, body)!!
		assertEquals(1, summary.updated)
		verify(tasks).cancelBySourceExact(any(), any(), any())
		verify(tasks).cancelNotice(any(), any(), any())
	}

	/** 构造最小 TaskRow，只关心 status（其余字段取空）。 */
	private fun taskRow(status: Int): NurseTaskJdbcRepository.TaskRow =
		NurseTaskJdbcRepository.TaskRow(
			id = "T1",
			careItemId = null,
			taskType = NurseTaskTypes.HIS_TASK,
			title = "t",
			content = null,
			usageText = null,
			freq = null,
			status = status,
			patientId = "P1",
			visitId = "V1",
			cureNo = "ZY1",
			planTime = null,
			dueTime = null,
			executorEmpNo = null,
			executorName = null,
			sourceType = NurseTaskSourceTypes.HIS_TASK,
			sourceRefId = "NT-FLIP",
			sourceEvent = "HIS_TASK",
			sourceRecordId = null,
			sourceSubCode = null,
			sheetCode = null,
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
		)

	@Test
	fun `lab request stores hisOrderId in work payload`() {
		val body = mapper.readTree(
			"""
			{
			  "requestId":"LAB1","orderId":"O1","visitNo":"ZY1",
			  "itemName":"血常规","plannedExecTime":"2026-03-21T08:00:00+08:00"
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyLabRequest(body).created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		assertEquals("O1", mapper.readTree(captor.firstValue.payload).path("hisOrderId").asText())
	}

	@Test
	fun `lab request carries specimenType as attribute in work payload`() {
		val body = mapper.readTree(
			"""
			{
			  "requestId":"LAB2","visitNo":"ZY1","itemName":"尿常规",
			  "specimenType":"尿","plannedExecTime":"2026-03-21T08:00:00+08:00"
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyLabRequest(body).created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		assertEquals("尿", mapper.readTree(captor.firstValue.payload).path("specimenType").asText())
	}

	@Test
	fun `lab request cancel also cancels by hisOrderId`() {
		whenever(bedsideWorks.cancelBySourceExact(any(), any(), any())).thenReturn(1)
		whenever(bedsideWorks.cancelOpenHisExecByHisOrderId(any(), any())).thenReturn(1)
		val body = mapper.readTree(
			"""{"requestId":"LAB1","orderId":"O1","visitNo":"ZY1","status":"CANCELLED"}""",
		)
		val summary = service().applyLabRequest(body)
		assertEquals(2, summary.updated)
		verify(bedsideWorks).cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("LAB1"), any())
		verify(bedsideWorks).cancelOpenHisExecByHisOrderId(eq("O1"), any())
	}

	@Test
	fun `exam request cancel also cancels by hisOrderId`() {
		whenever(tasks.cancelBySourceExact(any(), any(), any())).thenReturn(1)
		whenever(tasks.cancelOpenHisExecByHisOrderId(any(), any())).thenReturn(1)
		val body = mapper.readTree(
			"""{"requestId":"EX1","orderId":"O1","visitNo":"ZY1","status":"CANCELLED"}""",
		)
		val summary = service().applyExamRequest(body)
		assertEquals(2, summary.updated)
		verify(tasks).cancelBySourceExact(eq(NurseTaskSourceTypes.HIS_EXEC), eq("EX1"), any())
		verify(tasks).cancelOpenHisExecByHisOrderId(eq("O1"), any())
	}

	@Test
	fun `exec plan retry same execPlanId updates existing task`() {
		whenever(bedsideWorks.upsert(any(), any())).thenReturn(
			BedsideWorkJdbcRepository.UpsertResult.CREATED,
			BedsideWorkJdbcRepository.UpsertResult.UPDATED,
		)
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","orderId":"O1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "barcode":"BC-1","itemName":"氯化钠","orderClass":"DRUG",
			    "routeCode":"IV","longTempFlag":"LONG"
			  }]
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyExecPlan(body).created)
		assertEquals(1, service().applyExecPlan(body).updated)
		org.mockito.kotlin.verify(bedsideWorks, org.mockito.kotlin.times(2)).upsert(any(), any())
	}

	@Test
	fun `exec plan cancel without cureNo is rejected`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","execStatus":"CANCELLED"
			  }]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyExecPlan(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(bedsideWorks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `exec plan cancel without plannedExecTime still cancels task`() {
		whenever(bedsideWorks.cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("EP1"), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","visitNo":"ZY1","execStatus":"CANCELLED"
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().apply(
			IntegrationCategories.EXECUTION,
			ExecutionActions.PLAN_CANCELLED,
			body,
		)!!
		assertEquals(1, summary.updated)
		verify(bedsideWorks).cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("EP1"), any())
		verify(realtime).taskChanged(eq("ZY1"), eq(ExecutionActions.PLAN_CANCELLED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `order cancel also closes lab work and task by apply no`() {
		whenever(tasks.cancelOpenHisExecByHisOrderId(any(), any())).thenReturn(0)
		whenever(bedsideWorks.cancelOpenHisExecByHisOrderId(any(), any())).thenReturn(0)
		whenever(tasks.cancelBySourceExact(any(), any(), any())).thenReturn(1)
		whenever(bedsideWorks.cancelBySourceExact(any(), any(), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O-LAB-1","visitNo":"ZY1","orderClass":"LAB","longTempFlag":"TEMP",
			  "itemCode":"LAB_CBC","itemName":"血常规","orderStatus":"CANCELLED","applyNo":"NX-1",
			  "orderTime":"2026-11-12T10:00:00+08:00"
			}
			""".trimIndent(),
		)

		val summary = service().applyOrder(body)

		assertEquals(2, summary.disabled)
		verify(tasks).cancelBySourceExact(eq(NurseTaskSourceTypes.HIS_EXEC), eq("NX-1"), any())
		verify(bedsideWorks).cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("NX-1"), any())
	}

	@Test
	fun `exec plan cancel cancels task`() {
		whenever(bedsideWorks.cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("EP1"), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","orderId":"O1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"CANCEL"
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.updated)
		verify(bedsideWorks).cancelBySourceExact(eq(BedsideSourceTypes.HIS_EXEC), eq("EP1"), any())
		verify(tasks).cancelBySourceExact(eq(NurseTaskSourceTypes.HIS_EXEC), eq("EP1"), any())
		verify(bedsideWorks, never()).upsert(any(), any())
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `exec plan skips non-exec order class from plan`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP-D","orderId":"O-DIET","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"低盐","orderClass":"DIET"
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.skipped)
		verify(tasks, never()).upsertExternal(any(), any())
		verify(bedsideWorks, never()).upsert(any(), any())
		verify(realtime, never()).taskChanged(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `exec plan LAB creates SPECIMEN bedside work`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP-LAB","orderId":"O-LAB","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"血常规","orderClass":"LAB","barcode":"BCEP-LAB"
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals(BedsideWorkKinds.SPECIMEN, captor.firstValue.category)
		assertEquals("血常规", captor.firstValue.title)
		assertEquals("BCEP-LAB", captor.firstValue.barcode)
		assertEquals(BedsideSourceTypes.HIS_EXEC, captor.firstValue.sourceType)
		assertEquals("EP-LAB", captor.firstValue.sourceRefId)
		verify(realtime).taskChanged(eq("ZY1"), eq(ExecutionActions.PLAN_CREATED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `exec plan LAB carries specimenType attribute into work payload`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP-LAB2","orderId":"O-LAB2","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"血常规","orderClass":"LAB","barcode":"BCEP-LAB2","specimenType":"血清"
			  }]
			}
			""".trimIndent(),
		)
		assertEquals(1, service().applyExecPlan(body).created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		assertEquals(BedsideWorkKinds.SPECIMEN, captor.firstValue.category)
		assertEquals("血清", mapper.readTree(captor.firstValue.payload).path("specimenType").asText())
	}

	@Test
	fun `exec plan unmapped orderClass is skipped without any task or work`() {
		// his_care 兜底已退役：未映射类别由 adapter 负责归一，护理侧跳过不建任务/作业
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP-X","orderId":"O-X","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "itemName":"某治疗","orderClass":"SOME_UNMAPPED"
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.skipped)
		assertEquals(0, summary.created)
		verify(tasks, never()).upsertExternal(any(), any())
		verify(bedsideWorks, never()).upsert(any(), any())
	}

	@Test
	fun `exam request no longer creates nurse task but keeps rule trigger`() {
		// 检查申请非护理发起/执行：不建待办；保留规则触发供后续护理计划/检查检验接入
		val body = mapper.readTree(
			"""
			{"requestId":"EX-N1","visitNo":"ZY1","itemName":"胸部CT","plannedExecTime":"2026-03-21T08:00:00+08:00"}
			""".trimIndent(),
		)
		val summary = service().applyExamRequest(body)
		assertEquals(1, summary.skipped)
		assertEquals(0, summary.created)
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals(1, summary.allRuleTriggers().size)
	}

	@Test
	fun `exam request links applyNo to order when hisOrderId present`() {
		// 申请携带医嘱号 → 回写 his_order.apply_no 建立关联（状态展示按 apply_no 定位的前提）
		val body = mapper.readTree(
			"""
			{"requestId":"EX-L1","orderId":"O-EX1","visitNo":"ZY1","itemName":"胸部CT"}
			""".trimIndent(),
		)
		service().applyExamRequest(body)
		verify(clinical).linkApplyNoToOrder(eq("O-EX1"), eq("EX-L1"), any())
	}

	@Test
	fun `lab request links applyNo to order when hisOrderId present`() {
		val body = mapper.readTree(
			"""
			{"requestId":"LAB-L1","orderId":"O-LAB1","visitNo":"ZY1","itemName":"血钾","plannedExecTime":"2026-03-21T08:00:00+08:00"}
			""".trimIndent(),
		)
		service().applyLabRequest(body)
		verify(clinical).linkApplyNoToOrder(eq("O-LAB1"), eq("LAB-L1"), any())
	}

	@Test
	fun `exam request status updates his_order apply_status by applyNo`() {
		whenever(clinical.updateApplyStatusByApplyNo(eq("EX-1"), eq("IN_PROGRESS"), eq("063"), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{"requestId":"EX-1","visitNo":"ZY1","applyStatus":"IN_PROGRESS","applyStatusRaw":"063","applyStatusName":"正在检查"}
			""".trimIndent(),
		)
		val summary = service().applyExamRequestStatus(body)
		assertEquals(1, summary.updated)
		verify(clinical).updateApplyStatusByApplyNo(eq("EX-1"), eq("IN_PROGRESS"), eq("063"), any())
		// 状态展示层：不建护理任务/床旁作业
		verify(tasks, never()).upsertExternal(any(), any())
		verify(bedsideWorks, never()).upsert(any(), any())
	}

	@Test
	fun `lab request status updates his_order apply_status by applyNo`() {
		whenever(clinical.updateApplyStatusByApplyNo(eq("LAB-1"), eq("COMPLETED"), eq("01"), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{"requestId":"LAB-1","visitNo":"ZY1","applyStatus":"COMPLETED","applyStatusRaw":"01"}
			""".trimIndent(),
		)
		val summary = service().applyLabRequestStatus(body)
		assertEquals(1, summary.updated)
		verify(clinical).updateApplyStatusByApplyNo(eq("LAB-1"), eq("COMPLETED"), eq("01"), any())
	}

	@Test
	fun `request status without matching order is skipped`() {
		whenever(clinical.updateApplyStatusByApplyNo(any(), any(), any(), any())).thenReturn(0)
		val body = mapper.readTree(
			"""
			{"requestId":"EX-404","visitNo":"ZY1","applyStatus":"COMPLETED","applyStatusRaw":"023"}
			""".trimIndent(),
		)
		val summary = service().applyExamRequestStatus(body)
		assertEquals(1, summary.skipped)
		assertEquals(0, summary.updated)
	}

	@Test
	fun `request status without requestId is rejected`() {
		val body = mapper.readTree("""{"visitNo":"ZY1","applyStatus":"COMPLETED"}""")
		val ex = assertThrows(BizException::class.java) { service().applyExamRequestStatus(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `critical cancel cancels open task by criticalId`() {
		// 危急值撤销只作用危急值表：未签收 → 2，已签收 → 4
		whenever(criticals.cancelByCriticalId(eq("CRIT-9"), any())).thenReturn(1)
		val body = mapper.readTree(
			"""
			{"criticalId":"CRIT-9","visitNo":"ZY1","criticalKind":"LAB"}
			""".trimIndent(),
		)
		val summary = service().applyLabCriticalCancel(body)
		assertEquals(1, summary.updated)
		verify(criticals).cancelByCriticalId(eq("CRIT-9"), any())
	}

	@Test
	fun `critical cancel without matching task is skipped`() {
		whenever(criticals.cancelByCriticalId(any(), any())).thenReturn(0)
		val body = mapper.readTree("""{"criticalId":"CRIT-404","visitNo":"ZY1"}""")
		val summary = service().applyLabCriticalCancel(body)
		assertEquals(1, summary.skipped)
		assertEquals(0, summary.updated)
	}

	@Test
	fun `critical cancel without criticalId is rejected`() {
		val body = mapper.readTree("""{"visitNo":"ZY1"}""")
		val ex = assertThrows(BizException::class.java) { service().applyLabCriticalCancel(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	@Test
	fun `exec plan requires plan fields and does not enrich from his_order`() {
		val body = mapper.readTree(
			"""
			{
			  "plans":[{
			    "execPlanId":"EP1","orderId":"O1","visitNo":"ZY1",
			    "plannedExecTime":"2026-03-21T08:00:00+08:00","execStatus":"PENDING",
			    "barcode":"BC-1","itemName":"氯化钠","orderClass":"DRUG",
			    "routeCode":"IV","longTempFlag":"LONG","skinTestRequired":true
			  }]
			}
			""".trimIndent(),
		)
		val summary = service().applyExecPlan(body)
		assertEquals(1, summary.created)
		val captor = argumentCaptor<BedsideWorkJdbcRepository.WorkInsert>()
		verify(bedsideWorks).upsert(captor.capture(), any())
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals("氯化钠", captor.firstValue.title)
		assertEquals(BedsideWorkKinds.SKIN, captor.firstValue.category)
		val payload = mapper.readTree(captor.firstValue.payload)
		assertEquals(true, payload.path("skinTestRequired").asBoolean())
		// skinPhase 跟流程首步 / current_action 对齐，不写死 VERIFY
		assertEquals(captor.firstValue.currentAction, payload.path("skinPhase").asText())
	}

	@Test
	fun `surgery scheduled writes ledger only and rule trigger drives prep measures`() {
		// 术前任务硬编码派生已退役：只落台账；术前动作由规则 HIS_SURGERY_PRE_OP → PRE_OP_CARE 护理包派生
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(true)
		whenever(surgeries.findId("ZY1", "S1")).thenReturn(null) // 台账首推
		val body = mapper.readTree(
			"""
			{
			  "surgeryId":"S1","visitNo":"ZY1","surgeryName":"胆囊切除",
			  "scheduledTime":"2026-03-22T08:00:00+08:00","status":"SCHEDULED",
			  "orName":"手术室1","surgeonName":"张医生"
			}
			""".trimIndent(),
		)
		val summary = service().applySurgery(body)
		assertEquals(1, summary.created)
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals(true, summary.ruleTrigger?.payload?.get("hasOpenSurgery"))
		assertEquals(true, summary.ruleTrigger?.payload?.get("created"))
		verify(riskRepo, never()).upsert(any(), any(), any(), any(), any())
		verify(realtime).taskChanged(eq("ZY1"), eq(SurgeryActions.SCHEDULED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
		verify(realtime).patientChanged(eq("ZY1"), eq("SURGERY"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `surgery re-push existing ledger does not retrigger measure dispatch`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(true)
		// HIS 重推同一台手术：台账已存在 → updated，created=false 不重复派护理包
		whenever(surgeries.findId("ZY1", "S1")).thenReturn(77L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","surgeryName":"胆囊切除","status":"SCHEDULED"}""",
		)
		val summary = service().applySurgery(body)
		assertEquals(0, summary.created)
		assertEquals(1, summary.updated)
		verify(tasks, never()).upsertExternal(any(), any())
		assertEquals(false, summary.ruleTrigger?.payload?.get("created"))
	}

	@Test
	fun `surgery completed updates ledger only without any task`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(false)
		whenever(surgeries.findId("ZY1", "S1")).thenReturn(77L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","surgeryName":"胆囊切除","status":"COMPLETED"}""",
		)
		val summary = service().applySurgery(body)
		assertEquals(0, summary.created)
		verify(tasks, never()).upsertExternal(any(), any())
		val captor = argumentCaptor<SurgeryJdbcRepository.SurgeryUpsert>()
		verify(surgeries).upsert(captor.capture(), any())
		// 完成 = 结论码 1 + 补 actual_end_time（开始时间不动）
		assertEquals(WorkStatus.DONE, captor.firstValue.status)
		assertNotNull(captor.firstValue.endedAt)
		assertNull(captor.firstValue.startedAt)
		assertEquals(false, summary.ruleTrigger?.payload?.get("hasOpenSurgery"))
		assertEquals(false, summary.ruleTrigger?.payload?.get("created"))
	}

	@Test
	fun `surgery in progress keeps pending code and records start time`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(true)
		whenever(surgeries.findId("ZY1", "S1")).thenReturn(77L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","surgeryName":"胆囊切除","status":"IN_PROGRESS"}""",
		)
		val summary = service().applySurgery(body)
		val captor = argumentCaptor<SurgeryJdbcRepository.SurgeryUpsert>()
		verify(surgeries).upsert(captor.capture(), any())
		// 手术中不占状态码：仍是「未结束」，环节靠 actual_start_time
		assertEquals(WorkStatus.PENDING, captor.firstValue.status)
		assertNotNull(captor.firstValue.startedAt)
		assertNull(captor.firstValue.endedAt)
		// 规则侧拿得到环节，when 分支不必再认厂家原始码
		assertEquals("IN_PROGRESS", summary.ruleTrigger?.payload?.get("phase"))
		assertEquals(WorkStatus.PENDING, summary.ruleTrigger?.payload?.get("status"))
		assertEquals(true, summary.ruleTrigger?.payload?.get("hasOpenSurgery"))
	}

	@Test
	fun `surgery cancel marks ledger and leaves task cancellation to stopTpl rule`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","status":"CANCELLED","statusReason":"病人拒绝"}""",
		)
		service().applySurgery(body)
		verify(surgeries).cancel(eq("ZY1"), eq("S1"), eq("病人拒绝"), any())
		// 任务侧不由手术入站直接取消：SURGERY 来源任务已退役，停计划/停任务交给规则 stopTpl
		verify(tasks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `surgery cancel rule trigger hasOpenSurgery false when no open surgery remains`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(false)

		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","status":"CANCELLED"}""",
		)
		val summary = service().applySurgery(body)
		assertEquals(false, summary.ruleTrigger?.payload?.get("hasOpenSurgery"))
		verify(riskRepo, never()).deleteByVisitTagSource(any(), any(), any())
	}

	@Test
	fun `surgery cancel rule trigger keeps hasOpenSurgery when another surgery still open`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(surgeries.existsOpenByCureNo("ZY1")).thenReturn(true)

		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","status":"CANCELLED"}""",
		)
		val summary = service().applySurgery(body)
		assertEquals(true, summary.ruleTrigger?.payload?.get("hasOpenSurgery"))
		verify(riskRepo, never()).deleteByVisitTagSource(any(), any(), any())
	}

	@Test
	fun `surgery without surgeryName is rejected`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		val body = mapper.readTree("""{"surgeryId":"S1","visitNo":"ZY1","status":"SCHEDULED"}""")
		val ex = assertThrows(BizException::class.java) { service().applySurgery(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(surgeries, never()).upsert(any(), any())
	}

	@Test
	fun `surgery cancel only reads statusReason without legacy alias`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","status":"CANCELLED","cancelReason":"旧字段不应再读"}""",
		)
		service().applySurgery(body)
		verify(surgeries).cancel(eq("ZY1"), eq("S1"), eq(null), any())
	}

	@Test
	fun `surgery reschedule after cancel clears stale status reason`() {
		whenever(riskRepo.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		val body = mapper.readTree(
			"""{"surgeryId":"S1","visitNo":"ZY1","surgeryName":"胆囊切除","status":"SCHEDULED"}""",
		)
		service().applySurgery(body)
		val captor = argumentCaptor<SurgeryJdbcRepository.SurgeryUpsert>()
		verify(surgeries).upsert(captor.capture(), any())
		// 恢复排期不得残留上次取消原因；仓储按 clearStatusReason 落 NULL
		assertTrue(captor.firstValue.clearStatusReason)
	}

	@Test
	fun `lab critical writes critical value table only`() {
		val body = mapper.readTree(
			"""
			{
			  "criticalId":"C1","visitNo":"ZY1","itemName":"血钾","itemCode":"K",
			  "resultValue":"6.8","resultUnit":"mmol/L","criticalLevel":"HIGH","criticalKind":"LAB",
			  "reportTime":"2026-03-21T09:00:00+08:00"
			}
			""".trimIndent(),
		)
		val summary = service().applyLabCritical(body)
		assertEquals(1, summary.created)
		val captor = argumentCaptor<CriticalValueJdbcRepository.CriticalInsert>()
		verify(criticals).upsertExternal(captor.capture(), any())
		val c = captor.firstValue
		assertEquals("C1", c.criticalId)
		assertEquals("LAB", c.kind)
		assertEquals("ZY1", c.cureNo)
		assertEquals("血钾", c.itemName)
		assertEquals("6.8", c.resultValue)
		val payload = c.payload.orEmpty()
		assertTrue(payload.contains("\"criticalKind\":\"LAB\""))
		verify(tasks, never()).upsertExternal(any(), any())
	}

	@Test
	fun `lab critical fails when visit missing`() {
		whenever(visits.findSnapshotByCureNo("ZY-NONE")).thenReturn(null)
		val body = mapper.readTree("""{"criticalId":"C1","visitNo":"ZY-NONE"}""")
		val ex = assertThrows(BizException::class.java) { service().applyLabCritical(body) }
		assertTrue(ex.message!!.contains("ZY-NONE"))
		verify(criticals, never()).upsertExternal(any(), any())
	}

	@Test
	fun `unknown event returns null`() {
		assertNull(service().apply("UNKNOWN", "UNKNOWN_X", mapOf("a" to 1)))
	}

	@Test
	fun `stop order cancels open HIS_EXEC by hisOrderId`() {
		whenever(clinical.findOrderCureNo("O-STOP")).thenReturn("ZY1")
		whenever(clinical.updateOrderStatus(eq("O-STOP"), eq("STOPPED"), any())).thenReturn(1)
		whenever(tasks.cancelOpenHisExecByHisOrderId(eq("O-STOP"), any())).thenReturn(2)
		val body = mapper.readTree(
			"""
			{
			  "orderId":"O-STOP","visitNo":"ZY1","orderClass":"DRUG","longTempFlag":"TEMP",
			  "orderTime":"2026-11-04T08:00:00+08:00","orderStatus":"STOPPED","itemName":"头孢"
			}
			""".trimIndent(),
		)
		val summary = service().applyOrder(body, OrderActions.STOPPED)
		assertEquals(1, summary.updated)
		assertEquals(2, summary.disabled)
		verify(clinical).updateOrderStatus(eq("O-STOP"), eq("STOPPED"), any())
		verify(clinical, never()).upsertOrder(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
		verify(tasks).cancelOpenHisExecByHisOrderId(eq("O-STOP"), any())
		verify(realtime).taskChanged(eq("ZY1"), eq(OrderActions.STOPPED), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
	}

	@Test
	fun `cancel with only hisOrderId keeps snapshot and closes`() {
		whenever(clinical.findOrderCureNo("O-MIN")).thenReturn("ZY1")
		whenever(clinical.updateOrderStatus(eq("O-MIN"), eq("CANCELLED"), any())).thenReturn(1)
		whenever(tasks.cancelOpenHisExecByHisOrderId(eq("O-MIN"), any())).thenReturn(1)
		whenever(bedsideWorks.cancelOpenHisExecByHisOrderId(eq("O-MIN"), any())).thenReturn(1)
		val body = mapper.readTree("""{"orderId":"O-MIN","orderStatus":"CANCELLED"}""")
		val summary = service().applyOrder(body)
		assertEquals(1, summary.updated)
		assertEquals(2, summary.disabled)
		verify(clinical).updateOrderStatus(eq("O-MIN"), eq("CANCELLED"), any())
		verify(clinical, never()).upsertOrder(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), any(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), any(),
		)
		verify(realtime).patientChanged(eq("ZY1"), eq("ORDER"), anyOrNull(), anyOrNull())
	}

	@Test
	fun `allergy cancel deactivates by code`() {
		whenever(allergies.deactivateByMrnAndCode(eq("MR1"), eq("ALG_PCN"), any())).thenReturn(1)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(10L)
		whenever(allergies.listByMedicalRecordNo("MR1")).thenReturn(emptyList())
		val body = mapper.readTree(
			"""
			{
			  "patientId":"P1","medicalRecordNo":"MR1","visitNo":"ZY1","op":"CANCEL",
			  "allergies":[{"allergenCode":"ALG_PCN","allergenName":"青霉素","active":false}]
			}
			""".trimIndent(),
		)
		val summary = service().applyAllergy(body)
		assertEquals(1, summary.disabled)
		assertEquals(0, summary.created)
		verify(allergies).deactivateByMrnAndCode(eq("MR1"), eq("ALG_PCN"), any())
		verify(allergies, never()).upsertHis(
			anyOrNull(), any(), any(), any(), any(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
	}

	@Test
	fun `allergy cancel without cureNo is rejected`() {
		val body = mapper.readTree(
			"""
			{
			  "medicalRecordNo":"MR1","op":"CANCEL",
			  "allergies":[{"allergenCode":"ALG_PCN","active":false}]
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyAllergy(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(allergies, never()).deactivateByMrnAndCode(any(), any(), any())
	}

	@Test
	fun `lab cancel without cureNo is rejected`() {
		val body = mapper.readTree("""{"requestId":"LAB1","status":"CANCELLED"}""")
		val ex = assertThrows(BizException::class.java) { service().applyLabRequest(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(bedsideWorks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `specimen cancel without cureNo is rejected`() {
		val body = mapper.readTree("""{"specimenId":"SP1","status":"CANCELLED"}""")
		val ex = assertThrows(BizException::class.java) { service().applySpecimen(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(bedsideWorks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `exam cancel without cureNo is rejected`() {
		val body = mapper.readTree("""{"requestId":"EX1","status":"CANCELLED"}""")
		val ex = assertThrows(BizException::class.java) { service().applyExamRequest(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(tasks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `surgery cancel without cureNo is rejected`() {
		val body = mapper.readTree("""{"surgeryId":"S1","status":"CANCELLED"}""")
		val ex = assertThrows(BizException::class.java) { service().applySurgery(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		verify(tasks, never()).cancelBySourceExact(any(), any(), any())
	}

	@Test
	fun `allergy without allergenCode fails`() {
		val body = mapper.readTree(
			"""
			{"patientId":"P1","medicalRecordNo":"MR1","visitNo":"ZY1","allergies":[{"allergenName":"青霉素"}]}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) { service().applyAllergy(body) }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun stubVisitSnapshot() {
		whenever(visits.findSnapshotByCureNo(any())).thenReturn(
			CoreVisitJdbcRepository.VisitSnapshot(
				patientId = "P1",
				visitId = 101L,
				wardCode = "W1",
			),
		)
	}

	private fun bedsideOpen(ref: String, kind: String = BedsideWorkKinds.MED_ORAL) =
		BedsideWorkRow(
			id = "BW-$ref",
			category = kind,
			flowVersion = 1,
			status = BedsideWorkStatuses.PENDING,
			currentAction = "EXEC",
			groupId = null,
			cureNo = "ZY1",
			patientId = "P1",
			visitId = "101",
			wardCode = "W1",
			title = "床旁作业",
			barcode = null,
			sourceType = BedsideSourceTypes.HIS_EXEC,
			sourceRefId = ref,
			payload = null,
			planTime = Instant.parse("2026-01-01T00:00:00Z"),
			dueTime = null,
			startedAt = null,
			endedAt = null,
			createTime = null,
			createBy = null,
			createName = null,
			updateTime = null,
			updateBy = null,
			updateName = null,
		)
}
