package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.patient.infra.core.CorePatientJdbcRepository
import com.ljq.nursing.modules.his.application.visit.HisPatientVisitWriter
import com.ljq.nursing.modules.his.application.visit.HisVisitEventApplier
import com.ljq.nursing.modules.his.application.visit.HisVisitOrgSync
import com.ljq.nursing.modules.his.application.visit.HisVisitSideEffects
import com.ljq.nursing.modules.his.application.visit.PatientDischargeCoordinator
import com.ljq.nursing.modules.patient.infra.core.CoreVisitJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness

/**
 * 就诊域统一更新入口测试：所有用例走标准 category/action，
 * 报文按统一契约嵌套 patient/visit/staff 块（与 adapter 产出一致）。
 */
@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HisPatientVisitSyncServiceTest {

	@Mock
	lateinit var patients: CorePatientJdbcRepository

	@Mock
	lateinit var visits: CoreVisitJdbcRepository

	@Mock
	lateinit var realtime: RealtimePublisher

	@Mock
	lateinit var depts: DeptJdbcRepository

	@Mock
	lateinit var qcRisk: com.ljq.nursing.modules.qc.application.QcRiskService

	@Mock
	lateinit var discharge: PatientDischargeCoordinator

	private val mapper: ObjectMapper = jacksonObjectMapper()

	private fun service(): HisPatientVisitSyncService {
		val writer = HisPatientVisitWriter(patients, visits)
		val applier = HisVisitEventApplier(
			writer = writer,
			orgSync = HisVisitOrgSync(depts),
			sideEffects = HisVisitSideEffects(realtime, qcRisk, discharge),
			visits = visits,
		)
		return HisPatientVisitSyncService(mapper, applier)
	}

	@Test
	fun `public entry points keep transaction on Spring service`() {
		val apply = HisPatientVisitSyncService::class.java.getMethod(
			"apply", String::class.java, String::class.java, Any::class.java,
		)
		val applyVisitEvent = HisPatientVisitSyncService::class.java.getMethod(
			"applyVisitEvent", String::class.java, JsonNode::class.java,
		)
		assertTrue(apply.isAnnotationPresent(Transactional::class.java))
		assertTrue(applyVisitEvent.isAnnotationPresent(Transactional::class.java))
		assertEquals(Isolation.READ_COMMITTED, apply.getAnnotation(Transactional::class.java).isolation)
		assertEquals(Isolation.READ_COMMITTED, applyVisitEvent.getAnnotation(Transactional::class.java).isolation)
	}

	// —— 入院形状（visit 不存在 → insert） ——

	@Test
	fun `admit publishes PATIENT_CHANGED for ward`() {
		stubDeptUpsert()
		stubPatientUpsert(created = true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(null)
		stubInsertVisit(101L)

		val body = admitBody()
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.ADMITTED, body)!!
		assertEquals(2, summary.created)
		// 报文未涉及危重等级 → null（不是 NONE）；规则三条分支都不命中
		assertNull(summary.ruleTrigger?.payload?.get("dangerKind"))
		assertEquals("ADMIT", summary.ruleTrigger?.payload?.get("op"))
		verify(depts).insertHis(
			eq("WARD_3A"), eq("WARD_3A"), eq("WARD_3A"), eq("WARD"),
			anyOrNull(), eq(1), eq(0), any(),
		)
		verify(realtime).patientChanged(eq("ZY1"), eq("ADMIT"), eq("WARD_3A"), anyOrNull())
	}

	@Test
	fun `admit retry updates existing visit without second insert`() {
		stubDeptUpsert()
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(101L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.ADMITTED, admitBody())!!
		assertEquals(0, summary.created)
		assertEquals(2, summary.updated)
		assertNull(summary.ruleTrigger?.payload?.get("dangerKind"))
		verify(visits, never()).insertVisit(
			any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
		verify(visits).updateVisit(
			eq(101L), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
		verify(realtime).patientChanged(eq("ZY1"), eq("ADMIT"), eq("WARD_3A"), anyOrNull())
	}

	@Test
	fun `admit writes duty doctor and nurse onto visit`() {
		stubDeptUpsert()
		stubPatientUpsert(created = true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(null)
		stubInsertVisit(101L)

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN"},
			  "staff": [
			    {"role":"DOCTOR","staffId":"D1","staffName":"王医生"},
			    {"role":"NURSE","staffId":"N1","staffName":"赵护士"}
			  ]
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.ADMITTED, body)
		verify(visits).updateDutyStaff(
			eq(101L), eq("D1"), eq("王医生"), eq("N1"), eq("赵护士"),
			eq(true), eq(true), any(),
		)
	}

	@Test
	fun `admit with dangerLevel returns DANGER rule trigger`() {
		stubDeptUpsert()
		stubPatientUpsert(created = true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(null)
		stubInsertVisit(101L)

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN","dangerLevel":"DANGER"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.ADMITTED, body)!!
		assertEquals(VisitActions.ADMITTED, summary.ruleTrigger?.eventCode)
		assertEquals("DANGER", summary.ruleTrigger?.payload?.get("dangerKind"))
		assertEquals("P1", summary.ruleTrigger?.patientId)
		assertEquals("101", summary.ruleTrigger?.visitId)
	}

	/** 非入院形状（缺患者姓名或病区）不允许凭空建就诊。 */
	@Test
	fun `insert requires admit-shaped payload`() {
		stubPatientUpsert(created = true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(null)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn(null)

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A"}
			}
			""".trimIndent(),
		)
		val ex = assertThrows(BizException::class.java) {
			service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)
		}
		assertTrue(ex.message!!.contains("非入院形状"))
	}

	// —— 更新 / 医护 ——

	/** 更新报文常只带部分字段（换床/转科），不能把「没提危重等级」当成「HIS 说他不危重」。 */
	@Test
	fun `update without dangerLevel keeps level and derives no dangerKind`() {
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(101L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)!!
		assertNull(summary.ruleTrigger?.payload?.get("dangerKind"))
		verify(visits, never()).clearDangerLevel(any())
	}

	@Test
	fun `update with explicit none derives NONE and clears level`() {
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(101L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","dangerLevel":"普通"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)!!
		assertEquals("NONE", summary.ruleTrigger?.payload?.get("dangerKind"))
		verify(visits).clearDangerLevel(101L)
	}

	/** adapter 漏映射漏过来的中文码：护理侧不猜别名，保留原值也不清标。 */
	@Test
	fun `update with unknown dangerLevel keeps level and derives no dangerKind`() {
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(101L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","dangerLevel":"危"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)!!
		assertNull(summary.ruleTrigger?.payload?.get("dangerKind"))
		verify(visits, never()).clearDangerLevel(any())
	}

	@Test
	fun `update with only doctor staff leaves nurse column`() {
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(101L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A"},
			  "staff": [{"role":"DOCTOR","staffId":"D2","staffName":"李医生"}]
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)
		verify(visits).updateDutyStaff(
			eq(101L), eq("D2"), eq("李医生"), eq(null), eq(null),
			eq(true), eq(false), any(),
		)
	}

	// —— 转科 ——

	@Test
	fun `transfer notifies both old and new ward`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A", "WARD_3B")

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3B","wardName":"四病区","status":"TRANSFER"}
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.TRANSFERRED, body)
		verify(realtime).patientChanged(eq("ZY1"), eq("TRANSFER"), eq("WARD_3A"), anyOrNull())
		verify(realtime).patientChanged(eq("ZY1"), eq("TRANSFER"), eq("WARD_3B"), anyOrNull())
	}

	@Test
	fun `transfer clears assignees and syncs active risk cases`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A", "WARD_3B")
		whenever(qcRisk.onPatientTransfer(eq("ZY1"), any())).thenReturn(1)

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3B","wardName":"四病区"}
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.TRANSFERRED, body)
		verify(qcRisk).onPatientTransfer(eq("ZY1"), any())
	}

	/** 转科取消：报文带还原后病区（from），visit 块显式 status=IN。 */
	@Test
	fun `transfer cancel restores ward and notifies`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3B", "WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.TRANSFER_CANCELLED, body)!!
		assertEquals(2, summary.updated)
		assertEquals(VisitActions.TRANSFER_CANCELLED, summary.ruleTrigger?.eventCode)
		verify(realtime).patientChanged(eq("ZY1"), eq("TRANSFER_CANCEL"), eq("WARD_3A"), anyOrNull())
	}

	// —— 通知类（不落任何数据） ——

	@Test
	fun `TRANSFER_OUT_NOTIFIED publishes rule trigger without touching any table`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "from": {"wardCode":"WARD_3A"},
			  "to": {"wardCode":"WARD_3B"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.TRANSFER_OUT_NOTIFIED, body)!!
		assertEquals(0, summary.updated)
		assertEquals(0, summary.created)
		assertEquals(VisitActions.TRANSFER_OUT_NOTIFIED, summary.ruleTrigger?.eventCode)
		assertEquals("P1", summary.ruleTrigger?.patientId)
		assertEquals("WARD_3A", summary.ruleTrigger?.payload?.get("fromWard"))
		assertEquals("WARD_3B", summary.ruleTrigger?.payload?.get("toWard"))
		// 通知类事件不落任何数据、不推送前端、不动高危在监
		verify(visits).findVisitIdByCureNo("ZY1")
		verify(visits).findWardCodeByCureNo("ZY1")
		verify(patients, never()).upsertPatient(any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any())
		verify(visits, never()).updateVisit(any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull())
		verifyNoMoreInteractions(patients, visits)
		verifyNoInteractions(realtime, qcRisk, discharge)
	}

	@Test
	fun `unknown event code returns null for next domain`() {
		assertNull(service().apply(IntegrationCategories.ORDER, "UNKNOWN", mapper.readTree("""{"a":1}""")))
	}

	// —— 出院 ——

	@Test
	fun `discharge notifies ward before clearing`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","status":"OUT","dischargeTime":"2026-09-23T10:00:00+08:00"}
			}
			""".trimIndent(),
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.DISCHARGED, body)!!
		assertEquals(2, summary.updated)
		assertEquals(VisitActions.DISCHARGED, summary.ruleTrigger?.eventCode)
		verify(realtime).patientChanged(eq("ZY1"), eq("DISCHARGE"), eq("WARD_3A"), anyOrNull())
		verify(discharge).onDischarge(eq("ZY1"), any())
		verifyNoInteractions(qcRisk)
	}

	@Test
	fun `discharge without visit block is rejected instead of acknowledged`() {
		val body = mapper.readTree("""{"visitNo":"ZY1","status":"OUT","patient":{"patientId":"P1"}}""")

		val ex = assertThrows(BizException::class.java) {
			service().apply(IntegrationCategories.VISIT, VisitActions.DISCHARGED, body)
		}

		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertTrue(ex.message!!.contains("visit"))
		verifyNoInteractions(patients, discharge, realtime)
		verify(visits).findWardCodeByCureNo("ZY1")
		verifyNoMoreInteractions(visits)
	}

	@Test
	fun `discharge domain failure propagates instead of acknowledging partial success`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")
		whenever(discharge.onDischarge(eq("ZY1"), any())).thenThrow(RuntimeException("护理关闭失败"))
		val body = mapper.readTree(
			"""{"visitNo":"ZY1","patient":{"patientId":"P1"},"visit":{"visitNo":"ZY1","status":"OUT"}}""",
		)

		assertThrows(RuntimeException::class.java) {
			service().apply(IntegrationCategories.VISIT, VisitActions.DISCHARGED, body)
		}

		verify(discharge).onDischarge(eq("ZY1"), any())
		verifyNoInteractions(realtime)
	}

	@Test
	fun `no fee discharge uses the same closure coordinator`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""
			{
			  "visitNo":"ZY1",
			  "patient": {"patientId":"P1"},
			  "visit": {"visitNo":"ZY1","status":"OUT"}
			}
			""".trimIndent(),
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.NO_FEE_DISCHARGED, body)

		verify(discharge).onDischarge(eq("ZY1"), any())
		verifyNoInteractions(qcRisk)
	}

	/** 出院语义缺 dischargeTime 时按状态补当前时刻（状态驱动，非事件分支）。 */
	@Test
	fun `discharge without dischargeTime defaults outTime by status semantics`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""{"visitNo":"ZY1","patient":{"patientId":"P1"},"visit":{"visitNo":"ZY1","status":"OUT"}}""",
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.DISCHARGED, body)
		val captor = org.mockito.kotlin.argumentCaptor<java.time.Instant>()
		verify(visits).updateVisit(
			eq(55L), any(), anyOrNull(), eq("OUT"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), captor.capture(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
	}

	// —— 取消出院 ——

	/** 01-H4：取消出院带显式清空标记 → out_time 置 NULL；updateVisit 的 outTime 入参为 null 不回写。 */
	@Test
	fun `discharge cancel with clearOutTime clears out_time explicitly`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""{"visitNo":"ZY1","patient":{"patientId":"P1"},"visit":{"visitNo":"ZY1","status":"IN","clearOutTime":true}}""",
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.DISCHARGE_CANCELLED, body)
		verify(visits).clearOutTime(55L)
		verify(visits).updateVisit(
			eq(55L), any(), anyOrNull(), eq("IN"), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), eq(null), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
		)
	}

	/** 未带清空标记的普通更新不得清 out_time（COALESCE 保留原值语义不变）。 */
	@Test
	fun `update without clearOutTime never clears out_time`() {
		stubPatientUpsert(created = false)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""{"patient":{"patientId":"P1","name":"张三"},"visit":{"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN"}}""",
		)
		service().apply(IntegrationCategories.VISIT, VisitActions.INFO_UPDATED, body)
		verify(visits, never()).clearOutTime(any())
	}

	// —— 取消入院 ——

	@Test
	fun `admit cancel without patientId resolves from visit`() {
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(55L)
		whenever(visits.findPatientIdByCureNo("ZY1")).thenReturn("P1")
		whenever(visits.findWardCodeByCureNo("ZY1")).thenReturn("WARD_3A")

		val body = mapper.readTree(
			"""{"visitNo":"ZY1","visit":{"visitNo":"ZY1","status":"CANCEL_WARD_IN"}}""",
		)
		val summary = service().apply(IntegrationCategories.VISIT, VisitActions.ADMISSION_CANCELLED, body)!!
		assertEquals(1, summary.updated)
		assertEquals("P1", summary.ruleTrigger?.patientId)
		assertEquals(VisitActions.ADMISSION_CANCELLED, summary.ruleTrigger?.eventCode)
		verify(visits).findPatientIdByCureNo("ZY1")
		verify(realtime).patientChanged(eq("ZY1"), eq("ADMIT_CANCEL"), eq("WARD_3A"), anyOrNull())
	}

	// —— 事务中止 ——

	/**
	 * applyEvent 入口已挂 @Transactional：insertVisit 失败须整事件中止，不得继续写值班/推送。
	 * 单测用 mock 断言后半程不落；真实库回滚由 Spring 事务保证。
	 */
	@Test
	fun `applyEvent PATIENT_ADMIT aborts when insertVisit fails after upsertPatient`() {
		stubDeptUpsert()
		stubPatientUpsert(created = true)
		whenever(visits.findVisitIdByCureNo("ZY1")).thenReturn(null)
		whenever(
			visits.insertVisit(
				any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			),
		).thenThrow(RuntimeException("db down"))

		val body = mapper.readTree(
			"""
			{
			  "patient": {"patientId":"P1","name":"张三"},
			  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN"},
			  "staff": [{"role":"DOCTOR","staffId":"D1","staffName":"王医生"}]
			}
			""".trimIndent(),
		)
		assertThrows(RuntimeException::class.java) {
			service().apply(IntegrationCategories.VISIT, VisitActions.ADMITTED, body)
		}
		verify(patients).upsertPatient(
			any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
		)
		verify(visits, never()).updateDutyStaff(
			any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
			any(), any(), any(),
		)
		verify(realtime, never()).patientChanged(any(), any(), anyOrNull(), anyOrNull())
	}

	// —— 夹具 ——

	private fun admitBody() = mapper.readTree(
		"""
		{
		  "patient": {"patientId":"P1","name":"张三"},
		  "visit": {"visitNo":"ZY1","wardCode":"WARD_3A","status":"IN"}
		}
		""".trimIndent(),
	)

	private fun stubDeptUpsert() {
		whenever(depts.findByHisCode(any())).thenReturn(null)
		whenever(depts.findByCode(any())).thenReturn(null)
		whenever(
			depts.insertHis(any(), any(), any(), any(), anyOrNull(), any(), any(), any()),
		).thenReturn(1L)
	}

	private fun stubPatientUpsert(created: Boolean) {
		whenever(
			patients.upsertPatient(
				any(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), any(),
			),
		).thenReturn(created)
	}

	private fun stubInsertVisit(id: Long) {
		whenever(
			visits.insertVisit(
				any(), anyOrNull(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(),
				anyOrNull(), anyOrNull(), any(), anyOrNull(), anyOrNull(), anyOrNull(),
			),
		).thenReturn(id)
	}
}
