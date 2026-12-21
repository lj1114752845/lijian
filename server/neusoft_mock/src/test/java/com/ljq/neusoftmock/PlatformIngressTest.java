package com.ljq.neusoftmock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ljq.neusoftmock.domain.DemoCatalog;
import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.service.Hl7V3Builder;
import com.ljq.neusoftmock.service.MessageFactory;
import com.ljq.neusoftmock.service.SoapHipEnvelopeBuilder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PlatformIngressTest {
	@Autowired
	MockMvc mvc;
	@Autowired
	MessageFactory messageFactory;
	@Autowired
	Hl7V3Builder hl7;
	@Autowired
	SoapHipEnvelopeBuilder soap;
	@Autowired
	com.ljq.neusoftmock.service.HisLedger ledger;
	@Autowired
	com.ljq.neusoftmock.store.HisStore his;
	@Autowired
	com.ljq.neusoftmock.store.MemoryStore store;

	@Test
	void updateMedicalVisitCarriesDangerLevelOverride() throws Exception {
		// 专用病人号隔离台账，避免其它用例改写 P1 病情干扰断言
		Map<String, Object> admit = messageFactory.messageFor(
				NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", "P1"));
		admit.put("inpatientNo", "ZY-DANGER-T1");
		admit.put("dangerLevel", "普通"); // 固定台账病情，免受共享 context 污染
		his.upsertVisit(admit, "OK");
		// refs 显式病情等级覆盖台账值（演示/联调下病危病重）
		Map<String, Object> msg = messageFactory.messageFor(
				NeusoftAction.UPDATE_MEDICAL_VISIT,
				Map.of("inpatientNo", "ZY-DANGER-T1", "dangerLevel", "病危"));
		assertThat(msg.get("dangerLevel")).isEqualTo("病危");
		// 不带 refs 时沿用台账病情；先清共享 context 里其它用例残留的病情值
		store.putContext("dangerLevel", "");
		Map<String, Object> plain = messageFactory.messageFor(
				NeusoftAction.UPDATE_MEDICAL_VISIT,
				Map.of("inpatientNo", "ZY-DANGER-T1"));
		assertThat(plain.get("dangerLevel")).isEqualTo("普通");
	}

	@Test
	void updateOtherPatientDoesNotInheritPreviousDangerLevel() throws Exception {
		// A 入院病危（模板会写共享 context）；B 台账普通；更新 B 不得串带 A 的病情
		Map<String, Object> a = messageFactory.messageFor(
				NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", "P1"));
		a.put("inpatientNo", "ZY-XCONT-A");
		a.put("dangerLevel", "病危");
		his.upsertVisit(a, "OK");
		Map<String, Object> b = messageFactory.messageFor(
				NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", "P1"));
		b.put("inpatientNo", "ZY-XCONT-B");
		b.put("dangerLevel", "普通");
		his.upsertVisit(b, "OK");
		store.putContext("dangerLevel", "病危"); // 模拟 A 入院后的共享 context 残留
		Map<String, Object> msg = messageFactory.messageFor(
				NeusoftAction.UPDATE_MEDICAL_VISIT, Map.of("inpatientNo", "ZY-XCONT-B"));
		assertThat(msg.get("dangerLevel")).isEqualTo("普通");
	}

	@Test
	void firstAdmitPushCarriesDangerLevelsForSomePatients() throws Exception {
		// 首推即自带：重点病人 P1（张敏）病危
		Map<String, Object> p1 = messageFactory.messageFor(
				NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", "P1"));
		assertThat(p1.get("dangerLevel")).isEqualTo("病危");
		// 25 人模板按诊断池分布：含病危与病重，非全普通
		List<Map<String, Object>> all = DemoCatalog.patients();
		assertThat(all).anyMatch(p -> "病危".equals(p.get("dangerLevel")));
		assertThat(all).anyMatch(p -> "病重".equals(p.get("dangerLevel")));
	}

	@Test
	void rehabNoticeMessageCarriesNoticeIdAndPlan() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		Map<String, Object> msg = messageFactory.messageFor(
				NeusoftAction.CREATE_REHAB_NOTICE,
				Map.of("inpatientNo", "ZY20261012001", "noticeId", "RN-T1", "planName", "术后康复计划"));
		assertThat(msg.get("noticeId")).isEqualTo("RN-T1");
		assertThat(msg.get("planName")).isEqualTo("术后康复计划");
		assertThat(msg.get("inpatientNo")).isEqualTo("ZY20261012001");
		// 映射到护理 CUSTOM 通道
		assertThat(com.ljq.neusoftmock.domain.IntentActionRegistry
				.fromVendorAction(NeusoftAction.CREATE_REHAB_NOTICE).code())
				.isEqualTo("CUSTOM_REHAB_NOTICE");
	}

	@Test
	void rocDeptQuery() throws Exception {
		mvc.perform(get("/api/v1/common/dept/query"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value(1))
				.andExpect(jsonPath("$.data[0].deptCode").value("D01"));
	}

	@Test
	void nursingReviewUpdatesHisOrderLedger() throws Exception {
		Map<String, Object> order = new java.util.LinkedHashMap<>(messageFactory.messageFor(NeusoftAction.CREATE_ORDER));
		order.put("orderId", "O-LEDGER-1");
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER, order, true);
		mvc.perform(
						post("/RegOrder/review")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "regOrderOpenReview")
								.content(
										"""
										{"action":"regOrderOpenReview","intent":"ORDER_REVIEW","refs":{"hisOrderId":"O-LEDGER-1"},"outcome":{"statusCode":"APPROVED"},"actor":{"operName":"赵护士"}}
										"""
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied.updated").value(1))
				.andExpect(jsonPath("$.applied.reviewStatus").value("APPROVED"));
		mvc.perform(get("/api/console/his/orders"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[?(@.order_id=='O-LEDGER-1')].review_status", hasItem("APPROVED")));
	}

	@Test
	void receiveOrderReviewJson() throws Exception {
		String orderId = seedApprovedOrderWithTemplate("skin");
		mvc.perform(
						post("/RegOrder/review")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "regOrderOpenReview")
								.content(
										"""
										{"action":"regOrderOpenReview","requestId":"OR-1","intent":"ORDER_REVIEW","refs":{"hisOrderId":"%s"},"outcome":{"statusCode":"APPROVED"},"actor":{"operName":"赵护士"}}
										""".formatted(orderId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.ackCode").value("AA"))
				.andExpect(jsonPath("$.action").value("regOrderOpenReview"));
	}

	@Test
	void receiveOrderExecuteEventJson() throws Exception {
		String orderId = seedApprovedOrderWithTemplate("oral");
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, true);
		String planId = String.valueOf(exec.get("execPlanId"));
		mvc.perform(
						post("/Order/OrderExecuteEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.content(
										"""
										{"action":"createOrderExecuteEvent","requestId":"R1","intent":"ORDER_EXEC","refs":{"execPlanId":"%s"},"outcome":{"statusCode":"DONE"}}
										""".formatted(planId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.ackCode").value("AA"))
				.andExpect(jsonPath("$.action").value("createOrderExecuteEvent"));
	}

	@Test
	void execPlanCarriesRouteCodeAndLongTempFlagForMedModes() {
		assertExecPlanRoute("oral", "PO", "TEMP");
		assertExecPlanRoute("im", "IM", "TEMP");
		assertExecPlanRoute("iv", "IVGTT", "LONG");
	}

	@Test
	void infusionOrderExecAcceptsStartedThenDoneWithExecTimes() throws Exception {
		String orderId = seedApprovedOrderWithTemplate("iv");
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, true);
		String planId = String.valueOf(exec.get("execPlanId"));
		assertThat(exec.get("routeCode")).isEqualTo("IVGTT");
		assertThat(exec.get("longTempFlag")).isEqualTo("LONG");
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> plans = (List<Map<String, Object>>) exec.get("plans");
		assertThat(plans.get(0).get("routeCode")).isEqualTo("IVGTT");
		assertThat(plans.get(0).get("longTempFlag")).isEqualTo("LONG");

		mvc.perform(
						post("/Order/OrderExecuteEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createOrderExecuteEvent")
								.content(
										"""
										{"action":"createOrderExecuteEvent","intent":"ORDER_EXEC","requestId":"EX-%s","refs":{"execPlanId":"%s"},"outcome":{"statusCode":"STARTED","execTimes":1},"actor":{"operName":"赵护士"}}
										""".formatted(planId, planId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.applied.updated").value(1))
				.andExpect(jsonPath("$.applied.execStatus").value("STARTED"))
				.andExpect(jsonPath("$.applied.execTimes").value(1));

		Map<String, Object> afterStart = his.findExecPlan(planId);
		assertThat(afterStart.get("exec_status")).isEqualTo("STARTED");
		assertThat(afterStart.get("exec_times")).isEqualTo(1);

		mvc.perform(
						post("/Order/OrderExecuteEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createOrderExecuteEvent")
								.content(
										"""
										{"action":"createOrderExecuteEvent","intent":"ORDER_EXEC","requestId":"EX2-%s","refs":{"execPlanId":"%s"},"outcome":{"statusCode":"DONE","execTimes":2},"actor":{"operName":"赵护士"}}
										""".formatted(planId, planId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied.updated").value(1))
				.andExpect(jsonPath("$.applied.execStatus").value("DONE"))
				.andExpect(jsonPath("$.applied.execTimes").value(2));

		Map<String, Object> afterEnd = his.findExecPlan(planId);
		assertThat(afterEnd.get("exec_status")).isEqualTo("DONE");
		assertThat(afterEnd.get("exec_times")).isEqualTo(2);
	}

	private String seedCrossmatchedBloodApply(String inpatientNo) {
		String applyNo = "BA-TEST-" + System.currentTimeMillis();
		Map<String, Object> apply = new java.util.LinkedHashMap<>();
		apply.put("applyNo", applyNo);
		apply.put("inpatientNo", inpatientNo);
		apply.put("orderId", "O-BLOOD-1");
		apply.put("productId", "rbc");
		apply.put("productCode", "RBC-LW");
		apply.put("productName", "去白悬浮红细胞");
		apply.put("bloodType", "A");
		apply.put("rh", "POS");
		apply.put("volumeText", "1.5U");
		apply.put("status", "APPLIED");
		his.insertBloodApply(apply);
		assertThat(his.advanceBloodApply(applyNo, "APPLIED", "APPROVED")).isEqualTo(1);
		assertThat(his.advanceBloodApply(applyNo, "APPROVED", "CROSSMATCHED")).isEqualTo(1);
		return applyNo;
	}

	@Test
	void bloodIssueRequiresCrossmatchedApply() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		// 勿沿用其它用例留在 context 的 applyNo（已配血会误通过）
		store.putContext("applyNo", "");
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () ->
				messageFactory.messageFor(NeusoftAction.CREATE_BLOOD_ISSUE, Map.of("inpatientNo", "ZY20261012001")));
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () ->
				messageFactory.messageFor(
						NeusoftAction.CREATE_BLOOD_ISSUE,
						Map.of("inpatientNo", "ZY20261012001", "applyNo", "BA-MISSING")));
		String applyNo = "BA-APPLIED-ONLY";
		Map<String, Object> apply = new java.util.LinkedHashMap<>();
		apply.put("applyNo", applyNo);
		apply.put("inpatientNo", "ZY20261012001");
		apply.put("productName", "去白悬浮红细胞");
		apply.put("status", "APPLIED");
		his.insertBloodApply(apply);
		IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(
				IllegalArgumentException.class,
				() -> messageFactory.messageFor(
						NeusoftAction.CREATE_BLOOD_ISSUE,
						Map.of("inpatientNo", "ZY20261012001", "applyNo", applyNo)));
		assertThat(ex.getMessage()).contains("配血");
	}

	@Test
	void bloodIssueAllowsMultipleBagsUnderSameApply() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String applyNo = seedCrossmatchedBloodApply("ZY20261012001");
		Map<String, Object> bag1 = messageFactory.messageFor(
				NeusoftAction.CREATE_BLOOD_ISSUE,
				Map.of("inpatientNo", "ZY20261012001", "applyNo", applyNo,
						"bagNo", "BAG-MULTI-1", "hisIssueId", "ISS-MULTI-1"));
		ledger.applyOutbound(NeusoftAction.CREATE_BLOOD_ISSUE, bag1, true);
		assertThat(his.findBloodApply(applyNo).get("status")).isEqualTo("ISSUED");

		Map<String, Object> bag2 = messageFactory.messageFor(
				NeusoftAction.CREATE_BLOOD_ISSUE,
				Map.of("inpatientNo", "ZY20261012001", "applyNo", applyNo,
						"bagNo", "BAG-MULTI-2", "hisIssueId", "ISS-MULTI-2"));
		ledger.applyOutbound(NeusoftAction.CREATE_BLOOD_ISSUE, bag2, true);

		assertThat(bag2.get("bagNo")).isEqualTo("BAG-MULTI-2");
		assertThat(bag2.get("hisIssueId")).isEqualTo("ISS-MULTI-2");
		assertThat(his.findBloodByBag("BAG-MULTI-1")).isNotNull();
		assertThat(his.findBloodByBag("BAG-MULTI-2")).isNotNull();
	}

	@Test
	void bloodIssueThenBloodEventStartedAndEnded() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String applyNo = seedCrossmatchedBloodApply("ZY20261012001");
		Map<String, Object> issue = messageFactory.messageFor(
				NeusoftAction.CREATE_BLOOD_ISSUE,
				Map.of("inpatientNo", "ZY20261012001", "applyNo", applyNo));
		assertThat(issue.get("bagNo")).isNotNull();
		assertThat(issue.get("inpatientNo")).isEqualTo("ZY20261012001");
		assertThat(issue.get("productName")).isEqualTo("去白悬浮红细胞");
		assertThat(issue.get("hisIssueId")).isNotNull();
		assertThat(issue.get("volumeText")).isEqualTo("1.5U");
		assertThat(issue.get("bloodType")).isEqualTo("A");
		assertThat(issue.get("applyNo")).isEqualTo(applyNo);
		assertThat(issue).doesNotContainKey("bloodComponent");
		assertThat(issue).doesNotContainKey("issueId");
		assertThat(issue).doesNotContainKey("volume");
		ledger.applyOutbound(NeusoftAction.CREATE_BLOOD_ISSUE, issue, true);
		assertThat(his.findBloodApply(applyNo).get("status")).isEqualTo("ISSUED");
		String bagNo = String.valueOf(issue.get("bagNo"));
		String caseId = "TXC-DEMO-1";

		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-BAG-1-10","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"10","eventName":"床旁输注","eventAt":"2026-11-10T10:00:00+08:00"},"outcome":{"statusCode":"10"},"actor":{"operName":"赵护士"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.applied.execStatus").value("STARTED"))
				.andExpect(jsonPath("$.applied.bagNo").value(bagNo));

		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-BAG-1-15","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"15","eventName":"输血结束","eventAt":"2026-11-10T11:00:00+08:00"},"outcome":{"statusCode":"15"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied.execStatus").value("DONE"));

		assertThat(his.findBloodByBag(bagNo).get("exec_status")).isEqualTo("DONE");
		assertThat(his.findBloodByBag(bagNo).get("case_id")).isEqualTo(caseId);

		// 文书节点（mock 扩展码 18）只留痕，不改血袋执行状态
		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-BAG-1-18","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"18","eventName":"输血前评估","eventAt":"2026-11-10T09:00:00+08:00"},"outcome":{"statusCode":"18"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.applied.eventCode").value("18"))
				.andExpect(jsonPath("$.applied.updated").value(1));
		assertThat(his.findBloodByBag(bagNo).get("exec_status")).isEqualTo("DONE");

		// 血袋销毁（HIRP014 13）标记血袋为已销毁
		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-BAG-1-13","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"13","eventName":"血袋销毁","eventAt":"2026-11-10T11:30:00+08:00"},"outcome":{"statusCode":"13"},"actor":{"operName":"赵护士"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.applied.execStatus").value("DESTROYED"));
		assertThat(his.findBloodByBag(bagNo).get("exec_status")).isEqualTo("DESTROYED");

		// 输血反应：HIRP014 无编码，adapter/mock 用扩展码 21
		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-BAG-1-21","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"21","eventName":"输血反应","eventAt":"2026-11-10T11:35:00+08:00"},"outcome":{"statusCode":"21"},"actor":{"operName":"赵护士"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.applied.execStatus").value("REACTION"));
		assertThat(his.findBloodByBag(bagNo).get("exec_status")).isEqualTo("REACTION");
	}

	@Test
	void execPlanCarriesComboIdAndPriorityCode() {
		String orderId = seedApprovedOrderWithTemplate("oral_st");
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		assertThat(exec.get("priorityCode")).isEqualTo("ST");
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> plans = (List<Map<String, Object>>) exec.get("plans");
		assertThat(plans.get(0).get("priorityCode")).isEqualTo("ST");

		String ivOrderId = seedApprovedOrderWithTemplate("iv");
		Map<String, Object> ivExec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM,
				Map.of("orderId", ivOrderId, "omitBarcode", "true"));
		assertThat(ivExec.get("barcode")).isNull();
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> ivPlans = (List<Map<String, Object>>) ivExec.get("plans");
		assertThat(ivPlans.get(0).get("barcode")).isNull();
	}

	@Test
	void orderExecRejectedAckUpdatesPlan() throws Exception {
		String orderId = seedApprovedOrderWithTemplate("oral");
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, true);
		String planId = String.valueOf(exec.get("execPlanId"));
		mvc.perform(
						post("/Order/OrderExecuteEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createOrderExecuteEvent")
								.content(
										"""
										{"action":"createOrderExecuteEvent","intent":"ORDER_EXEC","requestId":"EXR-%s","refs":{"execPlanId":"%s"},"outcome":{"statusCode":"REJECTED","execTimes":1,"remark":"患者拒药"},"actor":{"operName":"赵护士"}}
										""".formatted(planId, planId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied.execStatus").value("REJECTED"));
		assertThat(his.findExecPlan(planId).get("exec_status")).isEqualTo("REJECTED");
	}

	private void assertExecPlanRoute(String templateId, String routeCode, String longTempFlag) {
		String orderId = seedApprovedOrderWithTemplate(templateId);
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		assertThat(exec.get("routeCode")).isEqualTo(routeCode);
		assertThat(exec.get("longTempFlag")).isEqualTo(longTempFlag);
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> plans = (List<Map<String, Object>>) exec.get("plans");
		assertThat(plans.get(0).get("routeCode")).isEqualTo(routeCode);
		assertThat(plans.get(0).get("longTempFlag")).isEqualTo(longTempFlag);
		assertThat(exec).doesNotContainKey("medExecMode");
		assertThat(plans.get(0)).doesNotContainKey("medExecMode");
	}

	private String seedApprovedOrderWithTemplate(String templateId) {
		Map<String, Object> order = new java.util.LinkedHashMap<>(messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER,
				Map.of("orderTemplateId", templateId, "orderId", "O-" + templateId + "-" + System.nanoTime())));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER, order, true);
		String id = String.valueOf(order.get("orderId"));
		his.markReviewed(id, "APPROVED", "赵护士", "", "2026-10-05T04:00:00Z");
		assertThat(order.get("routeCode")).isNotNull();
		return id;
	}

	@Test
	void receiveSkinTestWritebackMarksExecDoneNotNeg() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		String orderId = seedApprovedOrder();
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, true);
		String planId = String.valueOf(exec.get("execPlanId"));
		mvc.perform(
						post("/Order/OrderExecuteEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createOrderExecuteEvent")
								.content(
										"""
										{"action":"createOrderExecuteEvent","intent":"SKIN_TEST","refs":{"execPlanId":"%s","hisOrderId":"%s"},"actor":{"operName":"赵护士"},"outcome":{"statusCode":"NEG","statusName":"阴性"}}
										""".formatted(planId, orderId)
								)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied.updated").value(1))
				.andExpect(jsonPath("$.applied.execStatus").value("DONE"))
				.andExpect(jsonPath("$.applied.skinResult").value("NEG"));
		mvc.perform(get("/api/console/his/tree").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[*].execPlans[?(@.exec_plan_id=='" + planId + "')].exec_status", hasItem("DONE")))
				.andExpect(jsonPath("$.orders[*].execPlans[?(@.exec_plan_id=='" + planId + "')].skin_result", hasItem("NEG")));
	}

	@Test
	void receiveLabCrisisDealSoap() throws Exception {
		String body = """
				<?xml version="1.0" encoding="UTF-8"?>
				<soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope" xmlns:urn="urn:hl7-org:v3">
				  <soap:Body>
				    <urn:HIPMessageServer>
				      <urn:action>createLabCrisisDealRes</urn:action>
				      <urn:message>&lt;POLB_IN224000UV01/&gt;</urn:message>
				    </urn:HIPMessageServer>
				  </soap:Body>
				</soap:Envelope>
				""";
		mvc.perform(
						post("/LabPoint/LabCrisisDealRes")
								.contentType("application/soap+xml")
								.content(body)
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.action").value("createLabCrisisDealRes"));
	}

	@Test
	void consoleCatalogListsSimplifiedPatientsAndOrders() throws Exception {
		mvc.perform(get("/api/console/catalog"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.patients.length()").value(25))
				.andExpect(jsonPath("$.orders.length()").value(16))
				.andExpect(jsonPath("$.patients[0].patientName").value("张敏"))
				.andExpect(jsonPath("$.patients[0].wardCode").value("W01"))
				.andExpect(jsonPath("$.patients[19].wardCode").value("W01"))
				.andExpect(jsonPath("$.patients[20].wardCode").value("W02"))
				.andExpect(jsonPath("$.patients[24].wardCode").value("W06"))
				.andExpect(jsonPath("$.patients[?(@.wardCode=='W01')]", hasSize(20)))
				.andExpect(jsonPath("$.patients[?(@.wardCode=='W02')]", hasSize(1)))
				.andExpect(jsonPath("$.patients[?(@.wardCode=='W06')]", hasSize(1)))
				.andExpect(jsonPath("$.patients[0].dangerLevel").value("病危"))
				.andExpect(jsonPath("$.patients[0].dietName").value("半流食"))
				.andExpect(jsonPath("$.orders[?(@.id=='oral')].routeCode", hasItem("PO")))
				.andExpect(jsonPath("$.orders[?(@.id=='oral_st')].priorityCode", hasItem("ST")))
				.andExpect(jsonPath("$.orders[?(@.id=='im')].routeCode", hasItem("IM")))
				.andExpect(jsonPath("$.orders[?(@.id=='im2')].routeCode", hasItem("IM")))
				.andExpect(jsonPath("$.orders[?(@.id=='iv')].itemName", hasItem("0.9%氯化钠注射液")))
				.andExpect(jsonPath("$.orders[?(@.id=='iv2')].itemName", hasItem("5%葡萄糖注射液")))
				.andExpect(jsonPath("$.orders[?(@.id=='lab2')].routeCode", hasItem("DRAW")))
				.andExpect(jsonPath("$.bloodProducts.length()").value(3))
				.andExpect(jsonPath("$.labReports.length()").value(2))
				.andExpect(jsonPath("$.examReports.length()").value(2));
	}

	@Test
	void demoCatalogSimplifiedDistribution() {
		List<Map<String, Object>> patients = DemoCatalog.patients();
		assertThat(patients).hasSize(25);
		assertThat(patients.stream().filter(p -> "W01".equals(p.get("wardCode"))).count()).isEqualTo(20);
		assertThat(patients.stream().filter(p -> "W02".equals(p.get("wardCode"))).count()).isEqualTo(1);
		assertThat(patients.stream().filter(p -> "W06".equals(p.get("wardCode"))).count()).isEqualTo(1);

		List<Map<String, Object>> employees = DemoCatalog.orgEmployees();
		assertThat(employees).hasSize(28);
		assertThat(employees.stream().filter(e -> "W01".equals(e.get("wardCode"))).count()).isEqualTo(13);
		assertThat(employees.stream().filter(e -> "W02".equals(e.get("wardCode"))).count()).isEqualTo(3);
		for (Map<String, Object> p : patients) {
			String doctor = String.valueOf(p.get("doctorCode"));
			String nurse = String.valueOf(p.get("nurseCode"));
			assertThat(employees.stream().anyMatch(e -> doctor.equals(e.get("emplCode")))).isTrue();
			assertThat(employees.stream().anyMatch(e -> nurse.equals(e.get("emplCode")))).isTrue();
		}
	}

	@Test
	void consoleFireAdmitAllPushesAllPatients() throws Exception {
		mvc.perform(post("/api/console/clinical/reset").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
		mvc.perform(post("/api/console/fire-admit-all").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(25))
				.andExpect(jsonPath("$.records.length()").value(25));
		mvc.perform(get("/api/console/his/visits"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(25))
				.andExpect(jsonPath("$.items[?(@.inpatient_no=='ZY20261012001')]", hasSize(1)))
				.andExpect(jsonPath("$.items[?(@.inpatient_no=='ZY20261012025')]", hasSize(1)));
	}

	@Test
	void consoleAdmitRetryKeepsSingleVisit() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P5\"}");
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P5\"}");
		mvc.perform(get("/api/console/his/visits"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[?(@.inpatient_no=='ZY20261012005')]", hasSize(1)));
	}

	@Test
	void consoleCreateOrderRetrySameOrderId() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P5\"}");
		String inp = "ZY20261012005";
		String payload = "{\"action\":\"createOrder\",\"inpatientNo\":\"" + inp
				+ "\",\"orderTemplateId\":\"iv\",\"orderId\":\"O-RETRY-1\"}";
		fire(payload);
		fire(payload);
		mvc.perform(get("/api/console/his/orders").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[?(@.order_id=='O-RETRY-1')]", hasSize(1)));
	}

	@Test
	void consoleFireUpdateOrderRequiresTargetOrderId() throws Exception {
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"updateOrder\"}")
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("FAIL"));
	}

	@Test
	void consoleFireCreateOrderWithoutInpatientNoFails() throws Exception {
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createOrder\"}")
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("FAIL"));
	}

	@Test
	void consoleFireLabReportRequiresInpatientNo() throws Exception {
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createCommonLabReport\"}")
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("FAIL"));
	}

	@Test
	void consoleFireLabAndExamReportsPersist() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		fire("{\"action\":\"createCommonLabReport\",\"inpatientNo\":\"" + inp + "\",\"reportTemplateId\":\"k\"}");
		fire("{\"action\":\"createExaminationReport\",\"inpatientNo\":\"" + inp + "\",\"reportTemplateId\":\"ct\"}");
		mvc.perform(get("/api/console/his/lab").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.labs", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.labs[0].items[0].item_name").value("血钾"))
				.andExpect(jsonPath("$.exams", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.exams[0].exam_name").value("胸部CT平扫"));
	}

	@Test
	void consoleFireSurgeryPlanPersistsAndCancelReusesId() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		fire("{\"action\":\"createOperationPlan\",\"inpatientNo\":\"" + inp
				+ "\",\"surgeryTemplateId\":\"appendectomy\"}");
		var listed = mvc.perform(get("/api/console/his/other").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.surgeries", hasSize(1)))
				.andExpect(jsonPath("$.surgeries[0].surgery_name").value("阑尾切除术"))
				.andExpect(jsonPath("$.surgeries[0].status").value("SCHEDULED"))
				.andReturn();
		String json = listed.getResponse().getContentAsString();
		int i = json.indexOf("\"surgery_id\":\"");
		assertThat(i).isGreaterThanOrEqualTo(0);
		int start = i + "\"surgery_id\":\"".length();
		String surgeryId = json.substring(start, json.indexOf('"', start));
		fire("{\"action\":\"cancleOperationPlan\",\"inpatientNo\":\"" + inp
				+ "\",\"surgeryId\":\"" + surgeryId + "\"}");
		mvc.perform(get("/api/console/his/other").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.surgeries[0].surgery_id").value(surgeryId))
				.andExpect(jsonPath("$.surgeries[0].status").value("CANCELLED"));
	}

	@Test
	void consoleFireCreateThenRowUpdateUsesSameOrderId() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		var create = mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createOrder\",\"inpatientNo\":\"" + inp
										+ "\",\"orderTemplateId\":\"skin\"}")
				)
				.andExpect(status().isOk())
				.andReturn();
		String body = create.getResponse().getContentAsString();
		assertThat(body).contains("createOrder");
		var orders = mvc.perform(get("/api/console/his/orders").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andReturn();
		String ordersJson = orders.getResponse().getContentAsString();
		assertThat(ordersJson).contains("order_id");
		int i = ordersJson.indexOf("\"order_id\":\"");
		assertThat(i).isGreaterThanOrEqualTo(0);
		int start = i + "\"order_id\":\"".length();
		int end = ordersJson.indexOf('"', start);
		String orderId = ordersJson.substring(start, end);
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"updateOrder\",\"orderId\":\"" + orderId + "\"}")
				)
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/orders").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[?(@.order_id=='" + orderId + "')].item_name", hasItem("0.9%氯化钠注射液")));
	}

	@Test
	void updateAndCancelOrderCarryLongTempFlagAndOrderTime() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P4\"}");
		String inp = "ZY20261012004";
		Map<String, Object> created = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER,
				Map.of("inpatientNo", inp, "orderTemplateId", "skin", "orderId", "O-CONTRACT-1"));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER, created, true);
		assertThat(created.get("longTempFlag")).isIn("LONG", "TEMP");
		assertThat(created.get("orderTime")).isNotNull();

		Map<String, Object> updated = messageFactory.messageFor(
				NeusoftAction.UPDATE_ORDER, Map.of("orderId", "O-CONTRACT-1"));
		assertThat(updated.get("longTempFlag")).isEqualTo("LONG");
		assertThat(updated.get("orderTime")).isEqualTo(created.get("orderTime"));

		ledger.applyOutbound(NeusoftAction.UPDATE_ORDER, updated, true);

		Map<String, Object> cancelled = messageFactory.messageFor(
				NeusoftAction.CANCEL_ORDER, Map.of("orderId", "O-CONTRACT-1"));
		assertThat(cancelled.get("longTempFlag")).isEqualTo("LONG");
		assertThat(cancelled.get("orderTime")).isEqualTo(created.get("orderTime"));
		assertThat(cancelled.get("orderStatus")).isEqualTo("CANCELLED");
	}

	@Test
	void consoleTwoPatientsThenExecPlanNestedUnderOrder() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P2\"}");
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P3\"}");
		mvc.perform(get("/api/console/his/visits"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[?(@.inpatient_no=='ZY20261012002')].patient_name", hasItem("李强")))
				.andExpect(jsonPath("$.items[?(@.inpatient_no=='ZY20261012003')].patient_name", hasItem("王洋")));
		String inp = "ZY20261012003";
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createOrder\",\"inpatientNo\":\"" + inp
										+ "\",\"orderTemplateId\":\"oral\"}")
				)
				.andExpect(status().isOk());
		var listed = mvc.perform(get("/api/console/his/orders").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[0].item_name").value("阿莫西林胶囊"))
				.andReturn();
		String ordersJson = listed.getResponse().getContentAsString();
		int i = ordersJson.indexOf("\"order_id\":\"");
		assertThat(i).isGreaterThanOrEqualTo(0);
		int start = i + "\"order_id\":\"".length();
		int end = ordersJson.indexOf('"', start);
		String orderId = ordersJson.substring(start, end);
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createOrderExecuteForm\",\"orderId\":\"" + orderId
										+ "\",\"inpatientNo\":\"" + inp + "\"}")
				)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("FAIL"))
				.andExpect(jsonPath("$.message").value("医嘱未审核通过，不能开执行单"));
		mvc.perform(
						post("/RegOrder/review")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "regOrderOpenReview")
								.content("{\"action\":\"regOrderOpenReview\",\"intent\":\"ORDER_REVIEW\",\"refs\":{\"hisOrderId\":\""
										+ orderId + "\"},\"outcome\":{\"statusCode\":\"APPROVED\"},\"actor\":{\"operName\":\"赵护士\"}}")
				)
				.andExpect(status().isOk());
		mvc.perform(
						post("/api/console/fire")
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"action\":\"createOrderExecuteForm\",\"orderId\":\"" + orderId
										+ "\",\"inpatientNo\":\"" + inp + "\"}")
				)
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/tree").param("inpatientNo", inp))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[?(@.order_id=='" + orderId + "')].execPlans[0].order_id", hasItem(orderId)));
	}

	private void fire(String json) throws Exception {
		mvc.perform(post("/api/console/fire").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isOk());
	}

	@Test
	void consoleResetIoClearsSendReceiveRecords() throws Exception {
		mvc.perform(
						post("/RegOrder/review")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "regOrderOpenReview")
								.content("{\"action\":\"regOrderOpenReview\",\"requestId\":\"OR-RESET\",\"orderId\":\"O-RESET\"}")
				)
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/io?limit=80"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()", greaterThan(0)));
		mvc.perform(post("/api/console/io/reset").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
		mvc.perform(get("/api/console/his/io?limit=80"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0));
		mvc.perform(get("/api/console/pushes?limit=40"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0));
		mvc.perform(get("/api/console/callbacks?limit=50"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void consoleResetClinicalClearsVisitsOrdersAndIo() throws Exception {
		mvc.perform(post("/api/console/clinical/reset").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
		mvc.perform(get("/api/console/his/visits"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0));
		mvc.perform(get("/api/console/his/orders"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders.length()").value(0));
		mvc.perform(get("/api/console/his/org"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.depts[?(@.code=='D01')].name", hasItem("呼吸内科")));
	}

	@Test
	void consoleHisOrgSeeded() throws Exception {
		mvc.perform(get("/api/console/his/org"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.depts.length()").value(3))
				.andExpect(jsonPath("$.wards.length()").value(6))
				.andExpect(jsonPath("$.depts[?(@.code=='D01')].name", hasItem("呼吸内科")))
				.andExpect(jsonPath("$.wards[?(@.code=='W01')].name", hasItem("呼吸一病区")))
				.andExpect(jsonPath("$.employees.length()").value(28))
				.andExpect(jsonPath("$.employees[?(@.ward_code=='W01')]", hasSize(13)))
				.andExpect(jsonPath("$.employees[?(@.ward_code=='W02')]", hasSize(3)))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='N2001')].empl_name", hasItem("赵护士")))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='N2010')].empl_name", hasItem("韩超护士")))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='N2011')].empl_name", hasItem("钱护士")))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='H3002')].empl_name", hasItem("何护士长")))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='D1011')].empl_name", hasItem("韩医生")))
				.andExpect(jsonPath("$.employees[?(@.empl_code=='D1012')]", hasSize(0)));
	}

	@Test
	void consoleActionsExcludeOutboundCallbacks() throws Exception {
		mvc.perform(get("/api/console/actions"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].action").exists())
				.andExpect(jsonPath("$[0].interactionId").exists())
				.andExpect(jsonPath("$[0].queue").exists());
	}

	@Test
	void soapAndHl7EnvelopeMatchDocShape() throws Exception {
		mvc.perform(post("/api/console/context/reset").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
		Map<String, Object> biz = messageFactory.messageFor(NeusoftAction.CREATE_MEDICAL_VISIT);
		assertThat(biz).containsKeys("patientId", "inpatientNo", "visitId", "ageText", "diagnosis", "nurseLevel", "admitTime");
		assertThat(biz.get("ageText")).isEqualTo("29岁");
		assertThat(biz.get("staff")).asList().hasSize(2);
		String hl7Xml = hl7.build(NeusoftAction.CREATE_MEDICAL_VISIT, biz, "HIS", "NIS");
		assertThat(hl7Xml).contains("<PRPA_IN400001UV");
		assertThat(hl7Xml).contains("createMedicalVisit");
		assertThat(hl7Xml).contains("extension=\"" + biz.get("inpatientNo") + "\"");
		assertThat(hl7Xml).contains("code=\"ageText\"");
		assertThat(hl7Xml).contains("code=\"nurseLevel\"");
		String soapBody = soap.build(NeusoftAction.CREATE_MEDICAL_VISIT, hl7Xml);
		assertThat(soapBody).contains("HIPMessageServer");
		assertThat(soapBody).contains("<urn:action>createMedicalVisit</urn:action>");
		assertThat(soapBody).contains("&lt;PRPA_IN400001UV");
	}

	@Test
	void transferBedCarriesNewWardForNursingContract() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		Map<String, Object> bed = messageFactory.messageFor(
				NeusoftAction.TRANSFER_BED, Map.of("inpatientNo", "ZY20261012001"));
		// 护理侧转科契约：新病区必填；换床默认同病区，须补当前病区而非留空
		assertThat(bed.get("toWardCode")).isEqualTo("W01");
		assertThat(bed.get("toBedNo")).isEqualTo("02");
		Map<String, Object> bed2 = messageFactory.messageFor(
				NeusoftAction.TRANSFER_BED,
				Map.of("inpatientNo", "ZY20261012001", "toBedNo", "05", "toWardCode", "W02"));
		assertThat(bed2.get("toBedNo")).isEqualTo("05");
		assertThat(bed2.get("toWardCode")).isEqualTo("W02");
	}

	@Test
	void hl7CarriesTransferAndOrderCriticalFields() {
		Map<String, Object> bed = messageFactory.messageFor(NeusoftAction.TRANSFER_BED);
		String bedXml = hl7.build(NeusoftAction.TRANSFER_BED, bed, "HIS", "NIS");
		assertThat(bedXml).contains("root=\"toBedNo\"");
		assertThat(bedXml).contains("root=\"fromBedNo\"");

		Map<String, Object> order = messageFactory.messageFor(NeusoftAction.CREATE_ORDER);
		String orderXml = hl7.build(NeusoftAction.CREATE_ORDER, order, "HIS", "NIS");
		assertThat(orderXml).contains("code=\"freqCode\"");
		assertThat(orderXml).contains("code=\"dose\"");
		assertThat(orderXml).contains("code=\"skinTestRequired\"");

		String approvedId = seedApprovedOrder();
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", approvedId));
		String execXml = hl7.build(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, "HIS", "NIS");
		assertThat(execXml).contains("root=\"plan0_execPlanId\"");
		assertThat(execXml).contains("root=\"plan0_barcode\"");
	}

	@Test
	void allergyMessageCarriesMedicalRecordNo() throws Exception {
		mvc.perform(post("/api/console/context/reset").contentType(MediaType.APPLICATION_JSON).content("{}"));
		Map<String, Object> allergy = messageFactory.messageFor(NeusoftAction.CREATE_ALLERGY);
		assertThat(allergy.get("medicalRecordNo")).isEqualTo("MR10086001");
		assertThat(allergy.get("inpatientNo")).isEqualTo("ZY20261012001");
		assertThat(allergy.get("allergenCode")).isNotNull();
	}

	@Test
	void scanCardsCarryBedWristAndBloodBag() throws Exception {
		mvc.perform(post("/api/console/context/reset").contentType(MediaType.APPLICATION_JSON).content("{}"));
		Map<String, Object> visit = messageFactory.messageFor(NeusoftAction.CREATE_MEDICAL_VISIT);
		ledger.applyOutbound(NeusoftAction.CREATE_MEDICAL_VISIT, visit, true);
		String inpatientNo = String.valueOf(visit.get("inpatientNo"));
		String bedNo = String.valueOf(visit.get("bedNo"));
		String orderId = seedApprovedOrder();
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", orderId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, exec, true);
		mvc.perform(get("/api/console/his/scan-cards").param("inpatientNo", inpatientNo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.found").value(true))
				.andExpect(jsonPath("$.bedNo").value(bedNo))
				.andExpect(jsonPath("$.inpatientNo").value(inpatientNo))
				.andExpect(jsonPath("$.bloodBags").isArray())
				.andExpect(jsonPath("$.bloodBags").isEmpty())
				.andExpect(jsonPath("$.tasks").doesNotExist());
		String applyNo = seedCrossmatchedBloodApply(inpatientNo);
		Map<String, Object> issue = messageFactory.messageFor(
				NeusoftAction.CREATE_BLOOD_ISSUE, Map.of("inpatientNo", inpatientNo, "applyNo", applyNo));
		ledger.applyOutbound(NeusoftAction.CREATE_BLOOD_ISSUE, issue, true);
		String bagNo = String.valueOf(issue.get("bagNo"));
		mvc.perform(get("/api/console/his/scan-cards").param("inpatientNo", inpatientNo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bloodBags[0].bagNo").value(bagNo))
				.andExpect(jsonPath("$.bloodBags[0].productName").value(String.valueOf(issue.get("productName"))));
		String caseId = "TXC-SCAN-1";
		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-SCAN-10","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"10","eventName":"床旁输注","eventAt":"2026-11-10T10:00:00+08:00"},"outcome":{"statusCode":"10"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/scan-cards").param("inpatientNo", inpatientNo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bloodBags[0].bagNo").value(bagNo))
				.andExpect(jsonPath("$.bloodBags[0].execStatus").value("STARTED"));
		mvc.perform(
						post("/BloodPoint/BloodEvent")
								.contentType(MediaType.APPLICATION_JSON)
								.header("X-HIP-Action", "createBloodEvent")
								.content(
										"""
										{"action":"createBloodEvent","intent":"BLOOD_EVENT","requestId":"BE-SCAN-15","refs":{"transfusionId":"%s","bagNo":"%s"},"event":{"eventCode":"15","eventName":"输血结束","eventAt":"2026-11-10T11:00:00+08:00"},"outcome":{"statusCode":"15"}}
										""".formatted(caseId, bagNo)
								)
				)
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/scan-cards").param("inpatientNo", inpatientNo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bloodBags").isEmpty());
		mvc.perform(get("/api/console/his/tree").param("inpatientNo", inpatientNo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.orders[*].execPlans[*].barcode", hasItem(String.valueOf(exec.get("barcode")))));
	}

	@Test
	void messageFactoryCoversDay2Actions() {
		Map<String, Object> visit = messageFactory.messageFor(
				NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", "P1"));
		ledger.applyOutbound(NeusoftAction.CREATE_MEDICAL_VISIT, visit, true);
		String inpatientNo = String.valueOf(visit.get("inpatientNo"));
		String approvedId = seedApprovedOrder();
		String applyNo = "BA-COVER-" + System.currentTimeMillis();
		Map<String, Object> apply = new java.util.LinkedHashMap<>();
		apply.put("applyNo", applyNo);
		apply.put("inpatientNo", inpatientNo);
		apply.put("orderId", approvedId);
		apply.put("productId", "rbc");
		apply.put("productCode", "RBC-LW");
		apply.put("productName", "去白悬浮红细胞");
		apply.put("bloodType", "A");
		apply.put("rh", "POS");
		apply.put("volumeText", "1.5U");
		apply.put("status", "CROSSMATCHED");
		his.insertBloodApply(apply);
		// 发药须先有执行单（条码对齐）
		Map<String, Object> execCover = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", approvedId));
		ledger.applyOutbound(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, execCover, true);
		for (NeusoftAction a : NeusoftAction.values()) {
			if (a.isOutboundCallback()) {
				continue;
			}
			Map<String, String> refs = new java.util.LinkedHashMap<>();
			refs.put("inpatientNo", inpatientNo);
			if (a == NeusoftAction.CREATE_ORDER_EXECUTE_FORM) {
				refs.put("orderId", approvedId);
			}
			if (a == NeusoftAction.CANCEL_ORDER_EXECUTE_FORM) {
				refs.put("execPlanId", "EP-COVER");
			}
			if (a == NeusoftAction.CREATE_BLOOD_ISSUE) {
				refs.put("applyNo", applyNo);
			}
			Map<String, Object> m = messageFactory.messageFor(a, refs);
			assertThat(m).as(a.action()).isNotEmpty();
		}
	}

	private String seedApprovedOrder() {
		return seedApprovedOrderWithTemplate("skin");
	}

	@Test
	void consoleIntentsExposeUnifiedRegistry() throws Exception {
		mvc.perform(get("/api/console/intents"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.builtIn").value(49))
				.andExpect(jsonPath("$.total", greaterThanOrEqualTo(49)))
				.andExpect(jsonPath("$.items[?(@.code=='VISIT_ADMITTED')].category", hasItem("VISIT")));
	}

	@Test
	void consoleIoRowsCarryUnifiedCategory() throws Exception {
		mvc.perform(post("/api/console/io/reset").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
		mvc.perform(post("/api/console/fire-org").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
		mvc.perform(get("/api/console/his/io").param("limit", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(greaterThan(0))))
				.andExpect(jsonPath("$.items[0].category").value("MASTER_DATA"))
				.andExpect(jsonPath("$.items[0].actionCode").isNotEmpty());
	}

	/**
	 * 用血医嘱也开执行单（输血执行独立 lmn_blood_*，但执行单/作废挂钩医嘱）：
	 * 一键开嘱含 BLOOD → 审嘱 → 一键开执行单应为 BLOOD 生成执行单 → OD0084 可作废。
	 */
	@Test
	void fireOpenExecFormsCreatesExecPlanForBloodOrder() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		mvc.perform(post("/api/console/fire-open-orders")
						.contentType(MediaType.APPLICATION_JSON).content("{\"inpatientNo\":\"" + inp + "\"}"))
				.andExpect(status().isOk());
		String bloodOrderId = his.listOrders(inp).stream()
				.filter(o -> "BLOOD".equalsIgnoreCase(String.valueOf(o.get("order_class"))))
				.map(o -> String.valueOf(o.get("order_id"))).findFirst().orElseThrow();
		his.markReviewed(bloodOrderId, "APPROVED", "赵护士", "", "2026-10-05T04:00:00Z");
		mvc.perform(post("/api/console/fire-open-exec-forms")
						.contentType(MediaType.APPLICATION_JSON).content("{\"inpatientNo\":\"" + inp + "\"}"))
				.andExpect(status().isOk());
		assertThat(his.listExecPlansByOrder(bloodOrderId)).isNotEmpty();
		String planId = String.valueOf(his.listExecPlansByOrder(bloodOrderId).get(0).get("exec_plan_id"));
		fire("{\"action\":\"cancleOrderExecuteForm\",\"orderId\":\"" + bloodOrderId + "\",\"execPlanId\":\"" + planId + "\"}");
		assertThat(String.valueOf(his.listExecPlansByOrder(bloodOrderId).get(0).get("exec_status")))
				.isEqualToIgnoringCase("CANCELLED");
	}

	@Test
	@SuppressWarnings("unchecked")
	void fireOpenExecFormsCreatesExecPlanForLabOrder() throws Exception {
		fire("{\"action\":\"createMedicalVisit\",\"patientTemplateId\":\"P1\"}");
		String inp = "ZY20261012001";
		mvc.perform(post("/api/console/fire-open-orders")
						.contentType(MediaType.APPLICATION_JSON).content("{\"inpatientNo\":\"" + inp + "\"}"))
				.andExpect(status().isOk());
		String labOrderId = his.listOrders(inp).stream()
				.filter(o -> "LAB".equalsIgnoreCase(String.valueOf(o.get("order_class"))))
				.map(o -> String.valueOf(o.get("order_id"))).findFirst().orElseThrow();
		his.markReviewed(labOrderId, "APPROVED", "赵护士", "", "2026-10-05T04:00:00Z");
		mvc.perform(post("/api/console/fire-open-exec-forms")
						.contentType(MediaType.APPLICATION_JSON).content("{\"inpatientNo\":\"" + inp + "\"}"))
				.andExpect(status().isOk());
		assertThat(his.listExecPlansByOrder(labOrderId)).isNotEmpty();
		Map<String, Object> exec = messageFactory.messageFor(
				NeusoftAction.CREATE_ORDER_EXECUTE_FORM, Map.of("orderId", labOrderId));
		assertThat(exec.get("orderClass")).isEqualTo("LAB");
		assertThat(exec.get("specimenType")).isEqualTo("血清");
		List<Map<String, Object>> plans = (List<Map<String, Object>>) exec.get("plans");
		assertThat(plans.get(0).get("orderClass")).isEqualTo("LAB");
		assertThat(plans.get(0).get("specimenType")).isEqualTo("血清");
	}
}
