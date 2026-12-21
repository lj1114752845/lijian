package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.AllergyActions
import com.ljq.his.api.integration.AllergySnapshotData
import com.ljq.his.api.integration.BloodActions
import com.ljq.his.api.integration.BloodIssueData
import com.ljq.his.api.integration.BloodTaskData
import com.ljq.his.api.integration.CriticalActions
import com.ljq.his.api.integration.CriticalData
import com.ljq.his.api.integration.CustomActions
import com.ljq.his.api.integration.CustomEventData
import com.ljq.his.api.integration.DictSnapshotData
import com.ljq.his.api.integration.ExamActions
import com.ljq.his.api.integration.ExamReportData
import com.ljq.his.api.integration.ExamRequestData
import com.ljq.his.api.integration.ExecPlanBatchData
import com.ljq.his.api.integration.ExecPlanStateChangeData
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.his.api.integration.ExternalNursingTaskData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.IsolationActions
import com.ljq.his.api.integration.IsolationData
import com.ljq.his.api.integration.LabActions
import com.ljq.his.api.integration.LabReportData
import com.ljq.his.api.integration.LabRequestData
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderData
import com.ljq.his.api.integration.OrgActions
import com.ljq.his.api.integration.StaffData
import com.ljq.his.api.integration.SurgeryActions
import com.ljq.his.api.integration.SurgeryData
import com.ljq.his.api.integration.VisitActions
import com.ljq.his.api.integration.VisitEventData
import com.ljq.his.api.integration.VisitSnapshot
import com.ljq.his.api.integration.VisitTransferData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class NeusoftMockInboundMapperTest {
	private val mapper = NeusoftMockInboundMapper(ObjectMapper(), "DEMO_HOSP")
	private val om = ObjectMapper()

	@Test
	fun `maps createRehabNotice to standard CUSTOM action with typed data`() {
		val root = om.readTree(
			"""
			{
			  "action": "createRehabNotice",
			  "eventId": "E-REHAB",
			  "message": {
			    "inpatientNo": "ZY1",
			    "patientId": "P1",
			    "noticeId": "RN-1",
			    "planName": "术后康复计划",
			    "content": "术后康复训练通知"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as CustomEventData
		assertEquals(IntegrationCategories.CUSTOM, ev.category)
		assertEquals(CustomActions.REHAB_NOTICE, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("RN-1", data.sourceRefId)
		assertEquals("术后康复计划", data.planName)
		assertEquals("术后康复训练通知", data.content)
		// 缺 noticeId（厂家业务唯一号）拒收
		val bad = om.readTree(
			"""
			{"action":"createRehabNotice","eventId":"E-REHAB2","message":{"inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		assertThrows(IllegalArgumentException::class.java) { mapper.map(bad, null) }
	}

	@Test
	fun `maps createOrder to standard ORDER_CREATED with typed data`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "hospitalCode": "H1",
			  "message": {
			    "orderId": "O9",
			    "orderClass": "DRUG",
			    "orderStatus": "NEW",
			    "inpatientNo": "ZY1",
			    "patientId": "P1",
			    "visitId": "V1",
			    "visitSqNo": "SQ1",
			    "itemName": "青霉素",
			    "skinTestRequired": true,
			    "longTempFlag": "TEMP",
			    "orderTime": "2026-03-21T10:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as OrderData
		assertEquals(IntegrationCategories.ORDER, ev.category)
		assertEquals(OrderActions.CREATED, ev.action)
		assertEquals("O9", data.orderId)
		assertEquals("ZY1", data.visitNo)
		assertEquals(true, data.skinTestRequired)
		assertEquals("TEMP", data.longTempFlag)
		assertEquals(Instant.parse("2026-03-21T02:00:00Z"), data.orderTime)
		assertEquals("H1", ev.hospitalCode)
	}

	@Test
	fun `maps vendor combo and recipe numbers to nursing ids`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "message": {
			    "orderId": "O9",
			    "orderClass": "DRUG",
			    "orderStatus": "NEW",
			    "inpatientNo": "ZY1",
			    "comboNo": "C88",
			    "comboSeq": 2,
			    "recipeNo": "R12",
			    "recipeSeq": "2",
			    "itemName": "头孢曲松",
			    "longTempFlag": "TEMP",
			    "orderTime": "2026-03-21T10:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as OrderData
		assertEquals(IntegrationCategories.ORDER, ev.category)
		assertEquals(OrderActions.CREATED, ev.action)
		assertEquals("C88", data.comboId)
		assertEquals("2", data.comboSeq)
		assertEquals("R12", data.recipeId)
		assertEquals("2", data.recipeSeq)
	}

	@Test
	fun `ignores nursing comboId key on vendor inbound`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "message": {
			    "orderId": "O9",
			    "orderClass": "DRUG",
			    "orderStatus": "NEW",
			    "inpatientNo": "ZY1",
			    "comboId": "SHOULD-IGNORE",
			    "recipeId": "SHOULD-IGNORE",
			    "itemName": "头孢曲松",
			    "longTempFlag": "TEMP",
			    "orderTime": "2026-03-21T10:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as OrderData
		assertNull(data.comboId)
		assertNull(data.recipeId)
	}

	@Test
	fun `createOrder without longTempFlag fails fast in adapter`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "message": {
			    "orderId": "O9",
			    "orderClass": "DRUG",
			    "orderStatus": "NEW",
			    "inpatientNo": "ZY1",
			    "itemName": "头孢曲松",
			    "orderTime": "2026-03-21T10:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ex = org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
			mapper.map(root, null)
		}
		assertTrue(ex.message!!.contains("longTempFlag"))
	}

	@Test
	fun `maps createOrder orders array to one upsert per line`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "message": {
			    "inpatientNo": "ZY1",
			    "comboNo": "C1",
			    "recipeNo": "R1",
			    "longTempFlag": "LONG",
			    "orderTime": "2026-03-21T10:00:00",
			    "orders": [
			      {"orderId": "O1", "orderClass": "DRUG", "orderStatus": "NEW", "comboSeq": 1, "itemName": "氯化钠"},
			      {"orderId": "O2", "orderClass": "DRUG", "orderStatus": "NEW", "comboSeq": 2, "itemName": "头孢"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val evs = mapper.map(root, null)
		val replayed = mapper.map(root, null)
		assertEquals(2, evs.size)
		assertEquals(listOf("E1:O1", "E1:O2"), evs.map { it.messageId })
		assertEquals(evs.map { it.messageId }, replayed.map { it.messageId }, "同一 orders 数组重放必须保持幂等键")
		val first = evs[0].data as OrderData
		val second = evs[1].data as OrderData
		assertEquals(IntegrationCategories.ORDER, evs[0].category)
		assertEquals(OrderActions.CREATED, evs[0].action)
		assertEquals("O1", first.orderId)
		assertEquals("O2", second.orderId)
		assertEquals("C1", first.comboId)
		assertEquals("C1", second.comboId)
		assertEquals("1", first.comboSeq)
		assertEquals("2", second.comboSeq)
		assertEquals("R1", first.recipeId)
	}

	@Test
	fun `orders array line without orderId is rejected not fabricated from index`() {
		// 01-H5：缺 orderId 不得用数组下标臆造医嘱号（脏镜像+幂等键碰撞）
		val root = om.readTree(
			"""
			{
			  "action": "createOrder",
			  "eventId": "E1",
			  "message": {
			    "inpatientNo": "ZY1",
			    "longTempFlag": "LONG",
			    "orderTime": "2026-03-21T10:00:00",
			    "orders": [
			      {"orderId": "O1", "orderClass": "DRUG", "orderStatus": "NEW", "itemName": "氯化钠"},
			      {"orderClass": "DRUG", "orderStatus": "NEW", "itemName": "头孢"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("orderId"), ex.message)
	}

	@Test
	fun `isolation without flag is rejected not defaulted true`() {
		// 01-H4：缺 isolationFlag 不得臆造「隔离」，直接拒收
		val root = om.readTree(
			"""
			{
			  "action": "createIsolation",
			  "eventId": "ISO-BAD",
			  "message": {
			    "inpatientNo": "ZY1",
			    "isolationCode": "CONTACT"
			  }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("isolationFlag"), ex.message)
	}

	@Test
	fun `isolation flag false still maps false`() {
		// 01-H4 正向：显式 false 正常映射，防误伤
		val root = om.readTree(
			"""
			{
			  "action": "updateIsolation",
			  "eventId": "ISO-OFF",
			  "message": {
			    "inpatientNo": "ZY1",
			    "isolationFlag": false
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as IsolationData
		assertEquals(IntegrationCategories.ISOLATION, ev.category)
		assertEquals(IsolationActions.ENDED, ev.action)
		assertEquals(false, data.isolationFlag)
	}

	@Test
	fun `nurse task without title is rejected not defaulted`() {
		// 01-H4：缺 title 不得兜底「HIS 下发任务」，护理必填校验不能被 adapter 吞掉
		val root = om.readTree(
			"""
			{
			  "action": "createNurseTask",
			  "eventId": "NT-BAD",
			  "message": {
			    "inpatientNo": "ZY1",
			    "taskId": "NT123"
			  }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("title"), ex.message)
	}

	@Test
	fun `exec plan row without execStatus is rejected not defaulted PENDING`() {
		// 01-H4：plans[] 行缺 execStatus 不得臆造待执行态
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "EP-BAD",
			  "message": {
			    "inpatientNo": "ZY1",
			    "plannedExecTime": "2026-11-04T08:00:00",
			    "plans": [{
			      "execPlanId": "EP1",
			      "orderId": "O1",
			      "orderClass": "DRUG",
			      "itemName": "氯化钠"
			    }]
			  }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("execStatus"), ex.message)
	}

	@Test
	fun `exec plan CARE class split by adapter - explicit codes respected else barcode presence`() {
		// 分类归 adapter：显式 CARE_OP/CARE_OP_SCAN 尊重之；其余（如 CARE）按物品码有无分流
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "EP-CARE",
			  "message": {
			    "inpatientNo": "ZY1",
			    "plannedExecTime": "2026-11-04T08:00:00",
			    "plans": [
			      {"execPlanId":"EP-C1","orderId":"O1","orderClass":"CARE","itemName":"雾化吸入","execStatus":"PENDING","barcode":"BC1"},
			      {"execPlanId":"EP-C2","orderId":"O2","orderClass":"CARE","itemName":"翻身拍背","execStatus":"PENDING"},
			      {"execPlanId":"EP-C3","orderId":"O3","orderClass":"CARE_OP_SCAN","itemName":"体位摆放","execStatus":"PENDING"},
			      {"execPlanId":"EP-C4","orderId":"O4","orderClass":"CARE_OP","itemName":"口腔护理","execStatus":"PENDING","barcode":"BC4"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanBatchData
		assertEquals(IntegrationCategories.EXECUTION, ev.category)
		assertEquals(ExecutionActions.PLAN_CREATED, ev.action)
		assertEquals(
			listOf("CARE_OP_SCAN", "CARE_OP", "CARE_OP_SCAN", "CARE_OP"),
			data.plans.map { it.orderClass },
		)
	}

	@Test
	fun `maps createBloodIssue to BLOOD_ISSUE canonical fields only`() {
		val root = om.readTree(
			"""
			{
			  "action": "createBloodIssue",
			  "eventId": "E-BLOOD",
			  "message": {
			    "inpatientNo": "ZY1",
			    "wardCode": "W01",
			    "bagNo": "BAG1",
			    "productName": "去白悬浮红细胞",
			    "bloodType": "A",
			    "rh": "POS",
			    "volumeText": "1.5U",
			    "hisIssueId": "ISS1"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as BloodIssueData
		assertEquals(IntegrationCategories.BLOOD, ev.category)
		assertEquals(BloodActions.ISSUED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("BAG1", data.bagNo)
		assertEquals("去白悬浮红细胞", data.productName)
		assertEquals("ISS1", data.issueId)
		assertEquals("1.5U", data.volumeText)
		assertEquals(
			BloodIssueData(
				issueId = "ISS1",
				visitNo = "ZY1",
				wardCode = "W01",
				bagNo = "BAG1",
				productName = "去白悬浮红细胞",
				bloodType = "A",
				rh = "POS",
				volumeText = "1.5U",
			),
			data,
		)
	}

	@Test
	fun `maps createBloodTask to BLOOD_TASK with plan time`() {
		val root = om.readTree(
			"""
			{
			  "action": "createBloodTask",
			  "eventId": "E-BLOOD-TASK",
			  "message": {
			    "inpatientNo": "ZY1",
			    "bagNo": "BAG1",
			    "taskNo": "BT1",
			    "transfusionTime": "2026-11-11T10:00:00+08:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as BloodTaskData
		assertEquals(IntegrationCategories.BLOOD, ev.category)
		assertEquals(BloodActions.TASK_ASSIGNED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("BAG1", data.bagNo)
		assertEquals("BT1", data.taskNo)
		assertEquals(Instant.parse("2026-11-11T02:00:00Z"), data.transfusionTime)
	}

	@Test
	fun `rejects vendor blood aliases bloodComponent volume issueId`() {
		val root = om.readTree(
			"""
			{
			  "action": "createBloodIssue",
			  "eventId": "E-BLOOD",
			  "message": {
			    "inpatientNo": "ZY2",
			    "bagNo": "BAG2",
			    "bloodComponent": "悬浮红细胞",
			    "volume": "2U",
			    "issueId": "ISS-ALIAS"
			  }
			}
			""".trimIndent(),
		)
		val ex = org.junit.jupiter.api.assertThrows<IllegalArgumentException> { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("productName"))
	}


	@Test
	fun `createBloodIssue without productName fails fast`() {
		val root = om.readTree(
			"""
			{
			  "action": "createBloodIssue",
			  "eventId": "E-BLOOD",
			  "message": { "inpatientNo": "ZY1", "bagNo": "BAG1" }
			}
			""".trimIndent(),
		)
		val ex = org.junit.jupiter.api.assertThrows<IllegalArgumentException> { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("productName"))
	}

	@Test
	fun `maps execute form comboId and priorityCode`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP-ST",
			    "orderId": "O-ST",
			    "inpatientNo": "ZY1",
			    "comboNo": "C9",
			    "orderClass": "DRUG",
			    "priorityCode": "ST",
			    "routeCode": "PO",
			    "longTempFlag": "TEMP",
			    "plans": [{
			      "execPlanId": "EP-ST",
			      "orderId": "O-ST",
			      "comboNo": "C9",
			      "orderClass": "DRUG",
			      "priorityCode": "ST",
			      "routeCode": "PO",
			      "longTempFlag": "TEMP",
			      "execStatus": "PENDING"
			    }]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanBatchData
		assertEquals(IntegrationCategories.EXECUTION, ev.category)
		assertEquals(ExecutionActions.PLAN_CREATED, ev.action)
		assertEquals("C9", data.plans[0].comboId)
		assertEquals("ST", data.plans[0].priorityCode)
		assertEquals("DRUG", data.plans[0].orderClass)
	}

	@Test
	fun `maps execute form with routeCode and longTempFlag on plans`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP-PO",
			    "orderId": "O-PO",
			    "inpatientNo": "ZY1",
			    "orderClass": "DRUG",
			    "itemName": "阿莫西林胶囊",
			    "routeCode": "PO",
			    "longTempFlag": "TEMP",
			    "execStatus": "PENDING",
			    "plannedExecTime": "2026-11-04T08:00:00",
			    "plans": [{
			      "execPlanId": "EP-PO",
			      "orderId": "O-PO",
			      "orderClass": "DRUG",
			      "routeCode": "PO",
			      "longTempFlag": "TEMP",
			      "itemName": "阿莫西林胶囊",
			      "execStatus": "PENDING"
			    }]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanBatchData
		assertEquals(IntegrationCategories.EXECUTION, ev.category)
		assertEquals(ExecutionActions.PLAN_CREATED, ev.action)
		assertEquals("PO", data.plans[0].routeCode)
		assertEquals("TEMP", data.plans[0].longTempFlag)
		assertEquals("DRUG", data.plans[0].orderClass)
	}

	@Test
	fun `maps execute form orderClass LAB and skinTestRequired`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP-LAB",
			    "orderId": "O-LAB",
			    "inpatientNo": "ZY1",
			    "orderClass": "LAB",
			    "itemName": "血常规",
			    "execStatus": "PENDING",
			    "plannedExecTime": "2026-11-04T08:00:00",
			    "plans": [{
			      "execPlanId": "EP-LAB",
			      "orderId": "O-LAB",
			      "orderClass": "LAB",
			      "itemName": "血常规",
			      "skinTestRequired": false,
			      "execStatus": "PENDING"
			    }]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanBatchData
		assertEquals("LAB", data.plans[0].orderClass)
		assertEquals(false, data.plans[0].skinTestRequired)
	}

	@Test
	fun `maps execute form skinTestRequired true for skin work`() {
		val root = om.readTree(
			"""
			{
			  "action": "createOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP-SKIN",
			    "orderId": "O-SKIN",
			    "inpatientNo": "ZY1",
			    "orderClass": "DRUG",
			    "skinTestRequired": true,
			    "itemName": "青霉素皮试",
			    "execStatus": "PENDING",
			    "plannedExecTime": "2026-11-04T08:00:00",
			    "plans": [{
			      "execPlanId": "EP-SKIN",
			      "orderId": "O-SKIN",
			      "orderClass": "DRUG",
			      "skinTestRequired": true,
			      "itemName": "青霉素皮试",
			      "execStatus": "PENDING"
			    }]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanBatchData
		assertEquals("DRUG", data.plans[0].orderClass)
		assertEquals(true, data.plans[0].skinTestRequired)
	}

	@Test
	fun `maps execute form cancel to CANCELLED plan`() {
		val root = om.readTree(
			"""
			{
			  "action": "cancleOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP1",
			    "orderId": "O1",
			    "inpatientNo": "ZY1",
			    "orderClass": "DRUG",
			    "plannedExecTime": "2026-10-03T08:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanStateChangeData
		assertEquals(IntegrationCategories.EXECUTION, ev.category)
		assertEquals(ExecutionActions.PLAN_VOIDED, ev.action)
		assertEquals("CANCELLED", data.plans[0].execStatus)
		assertEquals("EP1", ev.aggregate.id)
		assertTrue(data.plans[0].plannedExecTime?.toString()?.isNotBlank() == true)
	}

	@Test
	fun `maps execute form cancel plans without plannedExecTime on item`() {
		val root = om.readTree(
			"""
			{
			  "action": "cancleOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "execPlanId": "EP1",
			    "inpatientNo": "ZY1",
			    "plannedExecTime": "2026-10-03T08:00:00",
			    "plans": [{"execPlanId": "EP1", "execStatus": "CANCELLED"}]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExecPlanStateChangeData
		assertEquals("CANCELLED", data.plans[0].execStatus)
		assertEquals("EP1", data.plans[0].execPlanId)
		assertEquals(Instant.parse("2026-10-03T00:00:00Z"), data.plans[0].plannedExecTime)
		assertEquals("ZY1", data.plans[0].visitNo)
	}

	@Test
	fun `rejects execute form cancel without inpatientNo`() {
		val root = om.readTree(
			"""
			{
			  "action": "cancleOrderExecuteForm",
			  "eventId": "E-TEST",
			  "message": {
			    "plans": [{"execPlanId": "EP-MIN", "execStatus": "CANCELLED"}]
			  }
			}
			""".trimIndent(),
		)
		val ex = org.junit.jupiter.api.assertThrows<IllegalArgumentException> { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("inpatientNo"))
	}


	@Test
	fun `rejects cancleOperationPlan without inpatientNo`() {
		val root = om.readTree(
			"""
			{
			  "action": "cancleOperationPlan",
			  "eventId": "E-TEST",
			  "message": {"surgeryId": "S-MIN"}
			}
			""".trimIndent(),
		)
		val ex = org.junit.jupiter.api.assertThrows<IllegalArgumentException> { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("inpatientNo"))
	}


	@Test
	fun `maps createMedicalVisit to standard VISIT_ADMITTED typed data`() {
		val root = om.readTree(
			"""
			{
			  "action": "createMedicalVisit",
			  "eventId": "E-ADMIT",
			  "message": {
			    "patientId": "P1",
			    "patientName": "张三",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "visitSqNo": "SQ100",
			    "visitTypeCode": "03",
			    "visitTypeName": "住院",
			    "status": "IN",
			    "wardCode": "W01",
			    "bedNo": "01",
			    "deptCode": "D01",
			    "ageText": "45岁",
			    "admitTime": "2026-03-21T09:15:00",
			    "insuranceType": "职工医保",
			    "doctorCode": "D1001",
			    "doctorName": "钱医生",
			    "nurseCode": "N2001",
			    "nurseName": "赵护士",
			    "diagnosis": "肺炎",
			    "nurseLevel": "1"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as VisitEventData
		val visit = data.visit ?: error("缺少 typed visit")
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.ADMITTED, ev.action)
		assertEquals("ZY100", data.visitNo)
		assertEquals("ZY100", visit.visitNo)
		assertEquals("V100", visit.visitId)
		assertEquals("SQ100", visit.visitSqNo)
		assertEquals("03", visit.visitTypeCode)
		assertEquals("住院", visit.visitTypeName)
		assertEquals("IN", visit.status)
		assertEquals("肺炎", visit.diagnosis)
		assertEquals("I", visit.nurseLevel)
		assertEquals("职工医保", visit.insuranceType)
		assertEquals("W01", visit.wardCode)
		assertEquals("01", visit.bedNo)
		assertEquals(Instant.parse("2026-03-21T01:15:00Z"), visit.admitTime)
		assertEquals("P1", data.patient?.patientId)
		assertEquals("张三", data.patient?.name)
		assertEquals("45岁", data.patient?.ageText)
		assertEquals(2, data.staff.size)
		assertEquals("DOCTOR", data.staff[0].role)
		assertEquals("D1001", data.staff[0].staffId)
		assertEquals("ZY100", ev.subject?.visitNo)
		assertEquals("V100", ev.subject?.visitId)
	}

	@Test
	fun `maps Chinese dangerLevel to canonical DANGER SERIOUS`() {
		fun admitWithDanger(danger: String): VisitSnapshot {
			val root = om.readTree(
				"""
				{
				  "action": "createMedicalVisit",
				  "eventId": "E-DANGER",
				  "message": {
				    "patientId": "P1",
				    "patientName": "张三",
				    "inpatientNo": "ZY100",
				    "status": "IN",
				    "wardCode": "W01",
				    "bedNo": "01",
				    "diagnosis": "肺炎",
				    "dangerLevel": "$danger"
				  }
				}
				""".trimIndent(),
			)
			val ev = mapper.map(root, null).single()
			val data = ev.data as VisitEventData
			assertEquals(IntegrationCategories.VISIT, ev.category)
			assertEquals(VisitActions.ADMITTED, ev.action)
			return data.visit ?: error("缺少 typed visit")
		}
		assertEquals("DANGER", admitWithDanger("病危").dangerLevel)
		assertEquals("SERIOUS", admitWithDanger("病重").dangerLevel)
		assertEquals("DANGER", admitWithDanger("危").dangerLevel)
		assertEquals("SERIOUS", admitWithDanger("重").dangerLevel)
		assertEquals("DANGER", admitWithDanger("DANGER").dangerLevel)
		// 普通/空 → 显式空串（下游 clearDangerIfExplicit 清标），不得原样透传中文
		assertEquals("", admitWithDanger("普通").dangerLevel)
	}

	@Test
	fun `maps transfer confirmation to typed VISIT_TRANSFERRED message`() {
		val root = om.readTree(
			"""
			{
			  "action": "createTransferDeptIn",
			  "eventId": "E-TRANSFER-IN",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "fromWardCode": "W01",
			    "fromBedNo": "01",
			    "toWardCode": "W02",
			    "toWardName": "呼吸二病区",
			    "toBedNo": "08"
			  }
			}
			""".trimIndent(),
		)

		val ev = mapper.map(root, null).single()
		IntegrationRegistry.validate(ev)
		val data = ev.data as VisitTransferData
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.TRANSFERRED, ev.action)
		assertEquals("ZY100", ev.aggregate.id)
		assertEquals("W01", data.from.wardCode)
		assertEquals("W02", data.to.wardCode)
		assertEquals("08", data.to.bedNo)
	}

	@Test
	fun `maps createTransferDeptOut to standard transfer notice without visit block`() {
		val root = om.readTree(
			"""
			{
			  "action": "createTransferDeptOut",
			  "eventId": "E-TEST",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "fromWardCode": "W01",
			    "fromBedNo": "01",
			    "toWardCode": "W02",
			    "toBedNo": "08"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as VisitEventData
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.TRANSFER_OUT_NOTIFIED, ev.action)
		assertEquals("ZY100", data.visitNo)
		// 通知报文不带 visit 可写块，护理端不落库
		assertNull(data.visit)
		assertEquals("W02", data.to?.wardCode)
		assertEquals("W01", data.from?.wardCode)
	}

	@Test
	fun `maps createNurseTask to standard NURSING_TASK_ASSIGNED typed data`() {
		val root = om.readTree(
			"""
			{
			  "action": "createNurseTask",
			  "eventId": "E-TEST",
			  "message": {
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "taskId": "NT123",
			    "title": "复查通知",
			    "content": "周五上午复查",
			    "plannedTime": "2026-11-20T08:00:00+08:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExternalNursingTaskData
		assertEquals(IntegrationCategories.NURSING_TASK, ev.category)
		assertEquals(NursingTaskActions.ASSIGNED, ev.action)
		assertEquals("ZY100", data.visitNo)
		assertEquals("NT123", data.sourceRefId)
		assertEquals("复查通知", data.title)
		assertEquals("周五上午复查", data.content)
		assertEquals(Instant.parse("2026-11-20T00:00:00Z"), data.planTime)
		// 未配前置扫码：不塞键，护理按系统参数 TASK.his_task 执行
		assertNull(data.beforeComplete)
	}

	@Test
	fun `passes adapter defined beforeComplete through to nursing task payload`() {
		val root = om.readTree(
			"""
			{
			  "action": "createNurseTask",
			  "eventId": "E-TAG",
			  "message": {
			    "inpatientNo": "ZY100",
			    "taskId": "NT-TAG",
			    "title": "贴标签",
			    "plannedTime": "2026-11-20T08:00:00+08:00",
			    "beforeComplete": [
			      {"op": "scan", "label": "腕带", "expect": "pat.cureNo", "scope": "patient"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExternalNursingTaskData
		assertEquals(IntegrationCategories.NURSING_TASK, ev.category)
		assertEquals(NursingTaskActions.ASSIGNED, ev.action)
		val step = data.beforeComplete?.single() ?: error("缺少 typed beforeComplete")
		assertEquals("scan", step.op)
		assertEquals("腕带", step.label)
		assertEquals("pat.cureNo", step.expect)
		assertEquals("patient", step.scope)
	}

	@Test
	fun `maps deleteTransferDeptOut to standard transfer cancellation restoring from location`() {
		val root = om.readTree(
			"""
			{
			  "action": "deleteTransferDeptOut",
			  "eventId": "E-TEST",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "visitSqNo": "SQ100",
			    "fromWardCode": "W01",
			    "fromBedNo": "01",
			    "fromDeptCode": "D01",
			    "toWardCode": "W02",
			    "toBedNo": "08",
			    "toDeptCode": "D02"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as VisitEventData
		val visit = data.visit ?: error("缺少 typed visit")
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.TRANSFER_CANCELLED, ev.action)
		assertEquals("ZY100", data.visitNo)
		assertEquals("W01", data.wardCode)
		assertEquals("01", data.bedNo)
		assertEquals("W01", visit.wardCode)
		assertEquals("01", visit.bedNo)
		assertEquals("SQ100", visit.visitSqNo)
		assertEquals("IN", visit.status)
	}

	@Test
	fun `maps deleteAdmissions to standard VISIT_ADMISSION_CANCELLED`() {
		val root = om.readTree(
			"""
			{
			  "action": "deleteAdmissions",
			  "eventId": "E-TEST",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "visitSqNo": "SQ100"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as VisitEventData
		val visit = data.visit ?: error("缺少 typed visit")
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.ADMISSION_CANCELLED, ev.action)
		assertEquals("ZY100", data.visitNo)
		assertEquals("P1", data.patient?.patientId)
		assertEquals("ZY100", visit.visitNo)
		assertEquals("V100", visit.visitId)
		assertEquals("SQ100", visit.visitSqNo)
		assertEquals("CANCEL_WARD_IN", visit.status)
	}

	@Test
	fun `maps deleteDischargedInfo to standard VISIT_DISCHARGE_CANCELLED`() {
		val root = om.readTree(
			"""
			{
			  "action": "deleteDischargedInfo",
			  "eventId": "E-TEST",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY100",
			    "visitId": "V100",
			    "status": "IN",
			    "wardCode": "W01",
			    "bedNo": "01"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as VisitEventData
		val visit = data.visit ?: error("缺少 typed visit")
		assertEquals(IntegrationCategories.VISIT, ev.category)
		assertEquals(VisitActions.DISCHARGE_CANCELLED, ev.action)
		assertEquals("ZY100", visit.visitNo)
		assertEquals("W01", visit.wardCode)
		assertNull(visit.dischargeTime)
		assertEquals(true, visit.clearOutTime)
		assertEquals("IN", visit.status)
	}

	@Test
	fun `maps createDepartment items to DEPT and WARD dict sync`() {
		val root = om.readTree(
			"""
			{
			  "action": "createDepartment",
			  "eventId": "ORG1",
			  "message": {
			    "items": [
			      {"dictType":"DEPT","deptCode":"D01","deptName":"演示内科"},
			      {"dictType":"WARD","wardCode":"W01","wardName":"演示病区","deptCode":"D01"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val evs = mapper.map(root, null)
		assertEquals(2, evs.size)
		val depts = evs[0].data as DictSnapshotData
		val wards = evs[1].data as DictSnapshotData
		assertEquals(IntegrationCategories.ORG, evs[0].category)
		assertEquals(OrgActions.DICT_SNAPSHOT_SYNCED, evs[0].action)
		assertEquals("ORG1-DEPT", evs[0].messageId)
		assertEquals("DEPT", depts.dictType)
		assertEquals("D01", depts.items[0].code)
		assertEquals("ORG1-WARD", evs[1].messageId)
		assertEquals("WARD", wards.dictType)
		assertEquals("W01", wards.items[0].code)
		assertEquals("D01", wards.items[0].parentCode)
	}

	@Test
	fun `maps createAllergy with medicalRecordNo into standard ALLERGY_RECORDED`() {
		val root = om.readTree(
			"""
			{
			  "action": "createAllergy",
			  "eventId": "ALG1",
			  "message": {
			    "patientId": "P1",
			    "inpatientNo": "ZY1",
			    "medicalRecordNo": "MR1",
			    "allergenCode": "ALG_PNC",
			    "allergenName": "青霉素",
			    "reaction": "皮疹"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as AllergySnapshotData
		val allergy = data.allergies.single()
		assertEquals(IntegrationCategories.ALLERGY, ev.category)
		assertEquals(AllergyActions.RECORDED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("MR1", data.medicalRecordNo)
		assertEquals("UPSERT", data.op)
		assertEquals("ALG_PNC", allergy.allergenCode)
		assertEquals("青霉素", allergy.allergenName)
		assertEquals("皮疹", allergy.reaction)
		assertEquals(true, allergy.active)
	}

	@Test
	fun `maps allergy cancel op into inactive standard ALLERGY_CORRECTED data`() {
		val root = om.readTree(
			"""
			{
			  "action": "updateAllergy",
			  "eventId": "ALG2",
			  "message": {
			    "inpatientNo": "ZY1",
			    "medicalRecordNo": "MR1",
			    "allergenCode": "ALG_PNC",
			    "op": "CANCEL",
			    "active": false
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as AllergySnapshotData
		val allergy = data.allergies.single()
		assertEquals(IntegrationCategories.ALLERGY, ev.category)
		assertEquals(AllergyActions.CORRECTED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("CANCEL", data.op)
		assertEquals(false, allergy.active)
	}

	@Test
	fun `maps createIsolation into standard ISOLATION_STARTED`() {
		val root = om.readTree(
			"""
			{
			  "action": "createIsolation",
			  "eventId": "ISO1",
			  "message": {
			    "inpatientNo": "ZY1",
			    "isolationFlag": true,
			    "isolationCode": "CONTACT",
			    "isolationName": "接触隔离"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as IsolationData
		assertEquals(IntegrationCategories.ISOLATION, ev.category)
		assertEquals(IsolationActions.STARTED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals(true, data.isolationFlag)
		assertEquals("CONTACT", data.isolationCode)
		assertEquals("接触隔离", data.isolationName)
	}

	@Test
	fun `maps lab report items and resultUnit into standard LAB_REPORT_RELEASED`() {
		val root = om.readTree(
			"""
			{
			  "action": "createCommonLabReport",
			  "eventId": "LR1",
			  "message": {
			    "reportId": "R-LAB-1",
			    "inpatientNo": "ZY1",
			    "applyNo": "LAB9",
			    "reportTime": "2026-10-05T08:00:00Z",
			    "labDoctorName": "钱医生",
			    "items": [
			      {"itemCode":"K","itemName":"血钾","resultValue":"4.2","unit":"mmol/L","refRange":"3.5-5.5","abnormalFlag":"N"}
			    ]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as LabReportData
		assertEquals(IntegrationCategories.LAB, ev.category)
		assertEquals(LabActions.REPORT_RELEASED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("R-LAB-1", data.reportId)
		assertEquals("钱医生", data.labDoctorName)
		val item = data.items?.single() ?: error("缺少 typed 检验报告明细")
		assertEquals("K", item.itemCode)
		assertEquals("4.2", item.resultValue)
		assertEquals("mmol/L", item.resultUnit)
		assertEquals("N", item.abnormalFlag)
	}

	@Test
	fun `maps exam report findings into standard EXAM_REPORT_RELEASED`() {
		val root = om.readTree(
			"""
			{
			  "action": "createExaminationReport",
			  "eventId": "E-TEST",
			  "message": {
			    "reportId": "R-EX-1",
			    "inpatientNo": "ZY1",
			    "examCode": "CT_CHEST",
			    "examName": "胸部CT平扫",
			    "findings": "双肺纹理清晰",
			    "conclusion": "未见明显异常",
			    "reportDoctorName": "影像医师"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExamReportData
		assertEquals(IntegrationCategories.EXAM, ev.category)
		assertEquals(ExamActions.REPORT_RELEASED, ev.action)
		assertEquals("ZY1", data.visitNo)
		assertEquals("CT_CHEST", data.examCode)
		assertEquals("双肺纹理清晰", data.findings)
		assertEquals("未见明显异常", data.conclusion)
	}

	@Test
	fun `maps lab report sourceUrl into LAB_RESULT`() {
		val root = om.readTree(
			"""
			{
			  "action": "createCommonLabReport",
			  "eventId": "LR-URL",
			  "message": {
			    "reportId": "R-LAB-URL",
			    "inpatientNo": "ZY1",
			    "sourceUrl": "http://lis.hospital.local/report/R-LAB-URL.pdf"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as LabReportData
		assertEquals("http://lis.hospital.local/report/R-LAB-URL.pdf", data.sourceUrl)
	}

	@Test
	fun `maps exam report imageUrl and imageNo into EXAM_RESULT`() {
		val root = om.readTree(
			"""
			{
			  "action": "createExaminationReport",
			  "eventId": "ER-URL",
			  "message": {
			    "reportId": "R-EX-URL",
			    "inpatientNo": "ZY1",
			    "examCode": "CT_CHEST",
			    "reportImageUrl": "http://pacs.hospital.local/image/R-EX-URL",
			    "imageNo": "IMG-001"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExamReportData
		assertEquals("http://pacs.hospital.local/image/R-EX-URL", data.reportImageUrl)
		assertEquals("IMG-001", data.imageNo)
	}

	@Test
	fun `maps exam crisis as CRITICAL_RAISED with EXAM kind`() {
		val root = om.readTree(
			"""
			{
			  "action": "createExaminationCrisis",
			  "eventId": "CR1",
			  "message": {
			    "criticalId": "E9",
			    "inpatientNo": "ZY1",
			    "itemName": "CT危急",
			    "reportTime": "2026-11-20T08:00:00+08:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as CriticalData
		assertEquals(IntegrationCategories.CRITICAL, ev.category)
		assertEquals(CriticalActions.RAISED, ev.action)
		assertEquals("EXAM", data.criticalKind)
		assertEquals("E9", data.criticalId)
		assertEquals("E9", ev.aggregate.id)
	}

	@Test
	fun `maps createPractitioner emplCode to standard staffId`() {
		val root = om.readTree(
			"""
			{
			  "action": "createPractitioner",
			  "eventId": "E-EMP",
			  "message": {
			    "hospitalCode": "H1",
			    "items": [
			      {
			        "emplCode": "N2001",
			        "emplName": "赵护士",
			        "deptCode": "D01",
			        "wardCode": "W01",
			        "staffType": "NURSE"
			      }
			    ]
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as StaffData
		assertEquals(IntegrationCategories.ORG, ev.category)
		assertEquals(OrgActions.STAFF_REGISTERED, ev.action)
		assertEquals("N2001", data.staffId)
		assertEquals("赵护士", data.staffName)
		assertEquals("D01", data.deptCode)
		assertEquals("W01", data.wardCode)
		assertEquals("NURSE", data.staffType)
	}

	@Test
	fun `rejects createPractitioner without emplCode`() {
		val root = om.readTree(
			"""
			{
			  "action": "createPractitioner",
			  "eventId": "E-EMP-BAD",
			  "message": {
			    "items": [ { "emplName": "无名", "deptCode": "D01" } ]
			  }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("emplCode"))
	}

	@Test
	fun `maps updateExamRequest to standard EXAM_REQUEST_STATUS_CHANGED with normalized applyStatus`() {
		val root = om.readTree(
			"""
			{
			  "action": "updateExamRequest",
			  "eventId": "E-EXS",
			  "message": {
			    "requestNo": "EX-1",
			    "inpatientNo": "ZY1",
			    "orderId": "O1",
			    "eventTypeCode": "063",
			    "eventTypeName": "正在检查",
			    "eventTime": "2026-03-21T08:00:00"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExamRequestData
		assertEquals(IntegrationCategories.EXAM, ev.category)
		assertEquals(ExamActions.REQUEST_STATUS_CHANGED, ev.action)
		assertEquals("EX-1", data.requestId)
		assertEquals("ZY1", data.visitNo)
		assertEquals("O1", data.orderId)
		assertEquals("IN_PROGRESS", data.applyStatus)
		assertEquals("063", data.applyStatusRaw)
	}

	@Test
	fun `maps createExamRequestEvent to standard EXAM_REQUEST_STATUS_CHANGED`() {
		val root = om.readTree(
			"""
			{
			  "action": "createExamRequestEvent",
			  "eventId": "E-EXE",
			  "message": {
			    "requestNo": "EX-2",
			    "inpatientNo": "ZY1",
			    "eventTypeCode": "023"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as ExamRequestData
		assertEquals(IntegrationCategories.EXAM, ev.category)
		assertEquals(ExamActions.REQUEST_STATUS_CHANGED, ev.action)
		assertEquals("COMPLETED", data.applyStatus)
		assertEquals("023", data.applyStatusRaw)
	}

	@Test
	fun `maps updateLabReportStatus to standard LAB_REQUEST_STATUS_CHANGED with HIRP003 normalized`() {
		val root = om.readTree(
			"""
			{
			  "action": "updateLabReportStatus",
			  "eventId": "E-LRS",
			  "message": {
			    "requestNo": "LAB-1",
			    "inpatientNo": "ZY1",
			    "barNo": "BC1",
			    "eventTypeCode": "01",
			    "eventTypeName": "已审核"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as LabRequestData
		assertEquals(IntegrationCategories.LAB, ev.category)
		assertEquals(LabActions.REQUEST_STATUS_CHANGED, ev.action)
		assertEquals("LAB-1", data.requestId)
		assertEquals("COMPLETED", data.applyStatus)
		assertEquals("01", data.applyStatusRaw)
		assertEquals("BC1", data.barcode)
	}

	@Test
	fun `maps createSpecimenEvent to standard LAB_REQUEST_STATUS_CHANGED with HIRP011 normalized`() {
		val root = om.readTree(
			"""
			{
			  "action": "createSpecimenEvent",
			  "eventId": "E-SPE",
			  "message": {
			    "requestNo": "LAB-2",
			    "inpatientNo": "ZY1",
			    "barNo": "BC2",
			    "eventTypeCode": "013"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as LabRequestData
		assertEquals(IntegrationCategories.LAB, ev.category)
		assertEquals(LabActions.REQUEST_STATUS_CHANGED, ev.action)
		assertEquals("IN_PROGRESS", data.applyStatus)
		assertEquals("013", data.applyStatusRaw)
	}

	@Test
	fun `rejects exam status without requestNo`() {
		val root = om.readTree(
			"""
			{
			  "action": "updateExamRequest",
			  "eventId": "E-EXS-BAD",
			  "message": { "inpatientNo": "ZY1", "eventTypeCode": "063" }
			}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("requestNo"))
	}

	@Test
	fun `maps deleteLabCrisis to standard CRITICAL_CANCELLED with criticalId`() {
		val root = om.readTree(
			"""
			{
			  "action": "deleteLabCrisis",
			  "eventId": "E-CRIT-DEL",
			  "message": {
			    "criticalId": "CRIT-9",
			    "inpatientNo": "ZY1"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as CriticalData
		assertEquals(IntegrationCategories.CRITICAL, ev.category)
		assertEquals(CriticalActions.CANCELLED, ev.action)
		assertEquals("CRIT-9", data.criticalId)
		assertEquals("ZY1", data.visitNo)
		assertEquals("LAB", data.criticalKind)
	}

	@Test
	fun `maps deleteExaminationCrisis to standard CRITICAL_CANCELLED with EXAM kind`() {
		val root = om.readTree(
			"""
			{
			  "action": "deleteExaminationCrisis",
			  "eventId": "E-ECRIT-DEL",
			  "message": {
			    "criticalId": "ECRIT-9",
			    "inpatientNo": "ZY1"
			  }
			}
			""".trimIndent(),
		)
		val ev = mapper.map(root, null).single()
		val data = ev.data as CriticalData
		assertEquals(IntegrationCategories.CRITICAL, ev.category)
		assertEquals(CriticalActions.CANCELLED, ev.action)
		assertEquals("ECRIT-9", data.criticalId)
		assertEquals("EXAM", data.criticalKind)
	}

	@Test
	fun `visit without status is rejected not defaulted IN`() {
		// 01-H5：模拟器 visitMessage 恒发 status；缺失拒收，不得臆造在院态
		val root = om.readTree(
			"""
			{"action":"createMedicalVisit","eventId":"E-V-BAD","message":{"inpatientNo":"ZY1","patientId":"P1"}}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("status"), ex.message)
	}

	@Test
	fun `lab specimen exam requests without status rejected not defaulted PENDING`() {
		// 01-H5：三类申请创建动作模拟器均发 status=PENDING；缺失拒收
		val lab = om.readTree(
			"""
			{"action":"createLabRequest","eventId":"E-L-BAD","message":{
			  "requestId":"L1","inpatientNo":"ZY1","itemName":"血钾","plannedExecTime":"2026-11-04T08:00:00"}}
			""".trimIndent(),
		)
		val specimen = om.readTree(
			"""
			{"action":"createSpecimen","eventId":"E-S-BAD","message":{
			  "specimenId":"S1","inpatientNo":"ZY1","itemName":"血钾","plannedExecTime":"2026-11-04T08:00:00"}}
			""".trimIndent(),
		)
		val exam = om.readTree(
			"""
			{"action":"createExamRequest","eventId":"E-E-BAD","message":{"requestId":"X1","inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		for (root in listOf(lab, specimen, exam)) {
			val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
			assertTrue(ex.message!!.contains("status"), ex.message)
		}
	}

	@Test
	fun `surgery create without status rejected while cancel derives CANCELLED`() {
		// 01-H5：创建缺 status 拒收；取消动作按 action 派生 CANCELLED（同取消入院先例）
		val create = om.readTree(
			"""
			{"action":"createOperationPlan","eventId":"E-OP-BAD","message":{"surgeryId":"OP1","inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(create, null) }
		assertTrue(ex.message!!.contains("status"), ex.message)
		val cancel = om.readTree(
			"""
			{"action":"cancleOperationPlan","eventId":"E-OP-CXL","message":{"surgeryId":"OP1","inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		val cancelled = mapper.map(cancel, null).single()
		val data = cancelled.data as SurgeryData
		assertEquals(IntegrationCategories.SURGERY, cancelled.category)
		assertEquals(SurgeryActions.CANCELLED, cancelled.action)
		assertEquals("CANCELLED", data.status)
	}

	@Test
	fun `nurse task planTime alias no longer accepted`() {
		// 01-H5：模拟器只发 plannedTime；planTime 别名互备删除，缺失拒收
		val root = om.readTree(
			"""
			{"action":"createNurseTask","eventId":"E-NT-ALIAS","message":{
			  "inpatientNo":"ZY1","taskId":"NT1","title":"复查","planTime":"2026-11-20T08:00:00"}}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("plannedTime"), ex.message)
	}

	@Test
	fun `crisis criticalTime alias no longer accepted`() {
		// 01-H5：模拟器只发 reportTime；criticalTime 别名互备删除，缺失拒收
		val root = om.readTree(
			"""
			{"action":"createLabCrisis","eventId":"E-CR-ALIAS","message":{
			  "criticalId":"C1","inpatientNo":"ZY1","itemName":"血钾","criticalTime":"2026-11-20T08:00:00"}}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("reportTime"), ex.message)
	}

	@Test
	fun `crisis unit is the single vendor key for resultUnit`() {
		// 01-H5：模拟器 labCrisis 发 unit；resultUnit 别名删除后不再被识别
		val withUnit = om.readTree(
			"""
			{"action":"createLabCrisis","eventId":"E-CR-U","message":{
			  "criticalId":"C1","inpatientNo":"ZY1","itemName":"血钾","reportTime":"2026-11-20T08:00:00","unit":"mmol/L"}}
			""".trimIndent(),
		)
		val withUnitEvent = mapper.map(withUnit, null).single()
		val data = withUnitEvent.data as CriticalData
		assertEquals(IntegrationCategories.CRITICAL, withUnitEvent.category)
		assertEquals(CriticalActions.RAISED, withUnitEvent.action)
		assertEquals("mmol/L", data.resultUnit)
		val withAlias = om.readTree(
			"""
			{"action":"createLabCrisis","eventId":"E-CR-U2","message":{
			  "criticalId":"C2","inpatientNo":"ZY1","itemName":"血钾","reportTime":"2026-11-20T08:00:00","resultUnit":"mmol/L"}}
			""".trimIndent(),
		)
		assertNull((mapper.map(withAlias, null).single().data as CriticalData).resultUnit)
	}

	@Test
	fun `practitioner without staffType rejected not defaulted NURSE`() {
		// 01-H5：缺 staffType 拒收，不得臆造护士角色
		val root = om.readTree(
			"""
			{"action":"createPractitioner","eventId":"E-EMP-ST","message":{
			  "items":[{"emplCode":"N9","emplName":"无名","deptCode":"D01"}]}}
			""".trimIndent(),
		)
		val ex = assertThrows(IllegalArgumentException::class.java) { mapper.map(root, null) }
		assertTrue(ex.message!!.contains("staffType"), ex.message)
	}

	@Test
	fun `report sourceSystem missing stays null not defaulted LIS or PACS`() {
		// 01-H5：来源系统缺失写 NULL（列可空），不得臆造 LIS/PACS
		val lab = om.readTree(
			"""
			{"action":"createCommonLabReport","eventId":"E-LR-SS","message":{"reportId":"R1","inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		assertNull((mapper.map(lab, null).single().data as LabReportData).sourceSystem)
		val exam = om.readTree(
			"""
			{"action":"createExaminationReport","eventId":"E-ER-SS","message":{"reportId":"R2","inpatientNo":"ZY1"}}
			""".trimIndent(),
		)
		assertNull((mapper.map(exam, null).single().data as ExamReportData).sourceSystem)
		val explicit = om.readTree(
			"""
			{"action":"createCommonLabReport","eventId":"E-LR-SS2","message":{"reportId":"R3","inpatientNo":"ZY1","sourceSystem":"LIS"}}
			""".trimIndent(),
		)
		assertEquals("LIS", (mapper.map(explicit, null).single().data as LabReportData).sourceSystem)
	}

}
