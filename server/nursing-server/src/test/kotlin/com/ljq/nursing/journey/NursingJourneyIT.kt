package com.ljq.nursing.journey

import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.VisitActions
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.modules.his.application.HisInboundService
import com.ljq.nursing.modules.bedside.api.dto.BedsideStepRequest
import com.ljq.nursing.modules.bedside.application.BedsideProof
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.application.BedsideStepService
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.nursetask.application.NurseTaskService
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest

/**
 * HIS 入站 → 床卡 / 床旁作业全流程（真实 Service + 本机 nursing 库，不走 HTTP）。
 * 护理治疗两类 CARE_OP/CARE_OP_SCAN 由 adapter 入站分类，护理只认标准码；his_care 兜底已退役。
 *
 * 运行：`gradlew journeyTest`
 * 默认 `gradlew test` 排除本 tag，避免门禁依赖本地库。
 */
@SpringBootTest
@Tag("journey")
class NursingJourneyIT @Autowired constructor(
	private val cleanup: JourneyCleanup,
	private val inbound: HisInboundService,
	private val beds: BedService,
	private val tasks: NurseTaskService,
	private val bedsideSteps: BedsideStepService,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val adapterProps: com.ljq.his.adapter.neusoftmock.NeusoftMockAdapterProperties,
) {
	private val admin = JourneySupport.admin()
	private val json = com.fasterxml.jackson.databind.ObjectMapper()

	@BeforeEach
	fun wipeBusiness() {
		cleanup.clearBusinessData()
	}

	@Test
	fun admit_thenVisibleOnBedBoard() {
		val ward = requireWard()
		val patientId = JourneySupport.uid("P")
		val cureNo = JourneySupport.uid("C")
		val bedNo = "J${(1..98).random()}"

		JourneySupport.push(
			inbound,
			category = IntegrationCategories.VISIT,
			action = VisitActions.ADMITTED,
			data = JourneySupport.admitBody(
				patientId = patientId,
				cureNo = cureNo,
				wardCode = ward.code,
				wardName = ward.name,
				bedNo = bedNo,
			),
		)

		val list = beds.listPatients(admin, wardCode = ward.code, cureNo = cureNo)
		assertTrue(list.any { it.cureNo == cureNo && it.patientId == patientId }) {
			"入院后床卡应可见 cureNo=$cureNo ward=${ward.code}"
		}
	}

	@Test
	fun orderExecPlan_careOp_createsBedsideWork_completeThenCancelToDoneCancelled() {
		// 完成需 HIS 出站 ACK（真实 adapter+mock 环境）；无出站环境跳过，不阻塞门禁
		assumeTrue(hisOutboundReachable()) { "HIS 出站不可达，跳过出站依赖旅程" }
		val ctx = admitFreshViaHis()

		// 真实联调链路：HIS 开护理治疗医嘱（无器具码）→ 护理审嘱回写 → HIS 开执行单 → adapter 分类 CARE_OP → 床旁作业
		val hisOrderId = openApprovedCareOrder(ctx.cureNo, "care_op")
		val execPlanId = JourneySupport.uid("EP")
		fireBusiness(
			"createOrderExecuteForm",
			mapOf("inpatientNo" to ctx.cureNo, "orderId" to hisOrderId, "execPlanId" to execPlanId),
		)

		// his_care 兜底已退役：不建护理任务，只建床旁 CARE_OP 作业
		assertTrue(tasks.list(admin, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.HIS_EXEC).isEmpty()) {
			"护理治疗不应再建 HIS_EXEC 护理任务"
		}
		val work = bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, execPlanId)
			?: error("应生成床旁 CARE_OP 作业 execPlanId=$execPlanId")
		assertEquals(BedsideWorkKinds.CARE_OP, work.category)
		assertEquals(BedsideWorkStatuses.PENDING, work.status)
		assertNull(work.barcode) { "无器具码类不应造码" }

		// CARE_OP 两扫（床号+腕带）；完成出站 ORDER_EXEC 须 HIS AA
		val result = bedsideSteps.complete(
			work.id, "EXEC", admin,
			BedsideStepRequest(
				proofs = listOf(
					BedsideProof(expect = "pat.bedNo", value = ctx.bedNo),
					BedsideProof(expect = "pat.cureNo", value = ctx.cureNo),
				),
			),
			enforceWebGuard = false,
		)
		assertTrue(result.completed) { "CARE_OP 单步 EXEC 应完成" }
		assertEquals("SUCCESS", result.outboundStatus)
		assertEquals(BedsideWorkStatuses.DONE, bedsideWorks.findById(work.id)!!.status)

		// 作废执行单（exec-row 动作）→ 已完成后取消落 DONE_CANCELLED
		fireBusiness(
			"cancleOrderExecuteForm",
			mapOf("inpatientNo" to ctx.cureNo, "execPlanId" to execPlanId),
		)
		assertEquals(BedsideWorkStatuses.DONE_CANCELLED, bedsideWorks.findById(work.id)!!.status) {
			"已完成后取消应落 DONE_CANCELLED"
		}
	}

	@Test
	fun orderExecPlan_careOpScan_createsBedsideWork_threeScansComplete() {
		assumeTrue(hisOutboundReachable()) { "HIS 出站不可达，跳过出站依赖旅程" }
		val ctx = admitFreshViaHis()

		// 带器具码护理治疗（雾化）→ adapter 分类 CARE_OP_SCAN → 床旁作业三扫
		val hisOrderId = openApprovedCareOrder(ctx.cureNo, "care_scan")
		val execPlanId = JourneySupport.uid("EP")
		val formBody = fireBusiness(
			"createOrderExecuteForm",
			mapOf("inpatientNo" to ctx.cureNo, "orderId" to hisOrderId, "execPlanId" to execPlanId),
		)
		val barcode = formBody.path("barcode").asText("")
		check(barcode.isNotEmpty()) { "care_scan 执行单应带器具码: $formBody" }

		val work = bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, execPlanId)
			?: error("应生成床旁 CARE_OP_SCAN 作业 execPlanId=$execPlanId")
		assertEquals(BedsideWorkKinds.CARE_OP_SCAN, work.category)
		assertEquals(barcode, work.barcode)

		// CARE_OP_SCAN 三扫（床号+腕带+器具码）
		val result = bedsideSteps.complete(
			work.id, "EXEC", admin,
			BedsideStepRequest(
				proofs = listOf(
					BedsideProof(expect = "pat.bedNo", value = ctx.bedNo),
					BedsideProof(expect = "pat.cureNo", value = ctx.cureNo),
					BedsideProof(expect = "plan.barcode", value = barcode),
				),
			),
			enforceWebGuard = false,
		)
		assertTrue(result.completed) { "CARE_OP_SCAN 单步 EXEC 应完成" }
		assertEquals("SUCCESS", result.outboundStatus)
		assertEquals(BedsideWorkStatuses.DONE, bedsideWorks.findById(work.id)!!.status)
	}

	/** 开护理治疗医嘱并审嘱回写 APPROVED，返回 HIS 医嘱号。 */
	private fun openApprovedCareOrder(cureNo: String, templateId: String): String {
		val orderBody = fireBusiness("createOrder", mapOf("inpatientNo" to cureNo, "orderTemplateId" to templateId))
		val hisOrderId = orderBody.path("orderId").asText("")
		check(hisOrderId.isNotEmpty()) { "createOrder 报文无 orderId: $orderBody" }
		val review = json.readTree(
			mockPostRaw(
				"/RegOrder/review",
				mapOf(
					"intent" to "ORDER_REVIEW",
					"refs" to mapOf("hisOrderId" to hisOrderId),
					"outcome" to mapOf("statusCode" to "APPROVED"),
					"actor" to mapOf("operName" to "旅程护士"),
				),
			),
		)
		check(review.path("code").asText() == "SUCCESS") { "审嘱回写失败: $review" }
		return hisOrderId
	}

	private fun requireWard() =
		beds.listWards(admin).also {
			assumeTrue(it.isNotEmpty()) { "本机 nursing 库无启用病区，请先 DICT_SYNC / seed 科室" }
		}.first()

	/** HIS 出站依赖 neusoft_mock（8081）；不可达时跳过出站旅程，不阻塞门禁。 */
	private fun hisOutboundReachable(): Boolean = try {
		val conn = java.net.URL("http://127.0.0.1:8081/api/console/catalog").openConnection() as java.net.HttpURLConnection
		conn.connectTimeout = 1500
		conn.readTimeout = 1500
		conn.responseCode in 200..299
	} catch (_: Exception) {
		false
	}

	private fun admitFresh(): AdmitCtx {
		val ward = requireWard()
		val patientId = JourneySupport.uid("P")
		val cureNo = JourneySupport.uid("C")
		val bedNo = "J${(1..98).random()}"
		JourneySupport.push(
			inbound,
			category = IntegrationCategories.VISIT,
			action = VisitActions.ADMITTED,
			data = JourneySupport.admitBody(
				patientId = patientId,
				cureNo = cureNo,
				wardCode = ward.code,
				wardName = ward.name,
				bedNo = bedNo,
			),
		)
		return AdmitCtx(patientId = patientId, cureNo = cureNo, wardCode = ward.code, bedNo = bedNo)
	}

	/** 入院走 HIS 真实链路：P1 模板 fire 落台账+自动推护理（webhook），取台账病人标识。 */
	private fun admitFreshViaHis(): AdmitCtx {
		val ward = requireWard()
		val fire = mockPostJson("/api/console/fire", mapOf("action" to "createMedicalVisit", "patientTemplateId" to "P1"))
		check(fire.path("code").asText() == "SUCCESS") { "mock 入院 fire 失败: $fire" }
		val biz = fire.path("record").path("envelope").path("business")
		val cureNo = biz.path("inpatientNo").asText("")
		val patientId = biz.path("patientId").asText("")
		val bedNo = biz.path("bedNo").asText("")
		check(cureNo.isNotEmpty() && patientId.isNotEmpty()) { "入院报文缺病人标识: $biz" }
		return AdmitCtx(patientId = patientId, cureNo = cureNo, wardCode = ward.code, bedNo = bedNo)
	}

	/** /fire 落 HIS 台账并返回业务报文（webhook 自动推护理的 action 会双推，调用方自行取舍）。 */
	private fun fireBusiness(action: String, refs: Map<String, String>): com.fasterxml.jackson.databind.JsonNode {
		val body = LinkedHashMap<String, Any?>(refs)
		body["action"] = action
		val fire = mockPostJson("/api/console/fire", body)
		check(fire.path("code").asText() == "SUCCESS") { "mock fire $action 失败: $fire" }
		return fire.path("record").path("envelope").path("business")
	}

	/** 业务报文装 JSON 信封 POST 护理 adapter 入站口（token 同配置），与模拟器推送同壳。 */
	private fun postHisEnvelope(action: String, business: com.fasterxml.jackson.databind.JsonNode) {
		val envelope = mapOf(
			"action" to action,
			"eventId" to JourneySupport.uid("JHIS_"),
			"hospitalCode" to "DEMO_HOSP",
			"message" to business,
		)
		val conn = java.net.URL("http://127.0.0.1:8080/api/integration/his/events")
			.openConnection() as java.net.HttpURLConnection
		conn.requestMethod = "POST"
		conn.connectTimeout = 5000
		conn.readTimeout = 15000
		conn.setRequestProperty("Content-Type", "application/json")
		conn.setRequestProperty("X-HIS-Token", adapterProps.inboundToken)
		conn.doOutput = true
		conn.outputStream.use { it.write(json.writeValueAsBytes(envelope)) }
		val resp = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
			?.bufferedReader()?.use { it.readText() }.orEmpty()
		check(conn.responseCode in 200..299) { "adapter 入站失败 ${conn.responseCode}: $resp" }
	}

	private fun mockPostJson(path: String, body: Map<String, Any?>): com.fasterxml.jackson.databind.JsonNode =
		json.readTree(mockPostRaw(path, body))

	private fun mockPostRaw(path: String, body: Map<String, Any?>): String {
		val conn = java.net.URL("http://127.0.0.1:8081$path").openConnection() as java.net.HttpURLConnection
		conn.requestMethod = "POST"
		conn.connectTimeout = 5000
		conn.readTimeout = 15000
		conn.setRequestProperty("Content-Type", "application/json")
		conn.doOutput = true
		conn.outputStream.use { it.write(json.writeValueAsBytes(body)) }
		val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
			?.bufferedReader()?.use { it.readText() }.orEmpty()
		check(conn.responseCode in 200..299) { "mock $path 失败 ${conn.responseCode}: $text" }
		return text
	}

	private data class AdmitCtx(
		val patientId: String,
		val cureNo: String,
		val wardCode: String,
		val bedNo: String,
	)
}
