package com.ljq.neusoftmock.service;

import com.ljq.neusoftmock.config.MockProperties;
import com.ljq.neusoftmock.domain.DemoCatalog;
import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.domain.PlatformHeaders;
import com.ljq.neusoftmock.store.HisStore;
import com.ljq.neusoftmock.store.MemoryStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class NursingPushService {
	private final MockProperties props;
	private final MemoryStore store;
	private final MessageFactory factory;
	private final Hl7V3Builder hl7;
	private final SoapHipEnvelopeBuilder soap;
	private final RestClient.Builder restClientBuilder;
	private final ObjectMapper mapper;
	private final HisLedger ledger;
	private final HisStore his;

	public NursingPushService(
			MockProperties props,
			MemoryStore store,
			MessageFactory factory,
			Hl7V3Builder hl7,
			SoapHipEnvelopeBuilder soap,
			RestClient.Builder restClientBuilder,
			ObjectMapper mapper,
			HisLedger ledger,
			HisStore his
	) {
		this.props = props;
		this.store = store;
		this.factory = factory;
		this.hl7 = hl7;
		this.soap = soap;
		this.restClientBuilder = restClientBuilder;
		this.mapper = mapper;
		this.ledger = ledger;
		this.his = his;
	}

	public MemoryStore.PushRecord fire(NeusoftAction action) {
		return fire(action, Map.of());
	}

	public MemoryStore.PushRecord fire(NeusoftAction action, Map<String, String> refs) {
		return fireOnce(action, refs == null ? Map.of() : refs);
	}

	/** 科室/病区先于人员（人员范围挂病区）。 */
	public List<MemoryStore.PushRecord> fireOrgBootstrap() {
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		out.add(fireOnce(NeusoftAction.CREATE_DEPARTMENT, Map.of()));
		out.add(fireOnce(NeusoftAction.CREATE_PRACTITIONER, Map.of()));
		return out;
	}

	/** 一键入院：按演示目录顺序推全部病人。 */
	public List<MemoryStore.PushRecord> fireAdmitAll() {
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		for (Map<String, Object> p : DemoCatalog.patients()) {
			Object id = p.get("id");
			if (id == null || String.valueOf(id).isBlank()) {
				continue;
			}
			out.add(fireOnce(NeusoftAction.CREATE_MEDICAL_VISIT, Map.of("patientTemplateId", String.valueOf(id))));
		}
		return out;
	}

	/**
	 * 一键开医嘱（药品演示模板）：只推开立，不模拟审嘱、不开执行单、不发药。
	 * 审嘱在护理端；执行单走 {@link #fireOpenExecForms}。
	 * refs 须含 inpatientNo。
	 */
	public List<MemoryStore.PushRecord> fireOpenOrders(Map<String, String> refs) {
		Map<String, String> base = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		String inp = firstNonBlank(base.get("inpatientNo"));
		if (inp == null) {
			return List.of(store.addPush(
					NeusoftAction.CREATE_ORDER,
					Map.of("action", "fireOpenOrders"),
					false,
					0,
					"请指定 inpatientNo"));
		}
		if (his.findVisit(inp) == null) {
			return List.of(store.addPush(
					NeusoftAction.CREATE_ORDER,
					Map.of("action", "fireOpenOrders"),
					false,
					0,
					"这个病人还没入院，请先入院"));
		}
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		// 药品+用血+检验+检查：检验执行单→护理 SPECIMEN 标本采集作业；检查医嘱→申请状态展示载体（apply_no 关联）
		List<String> tpls = new ArrayList<>(DemoCatalog.bedsideDrugTemplateIds());
		tpls.addAll(DemoCatalog.bedsideLabTemplateIds());
		tpls.add("exam");
		for (String tpl : tpls) {
			Map<String, String> r = new LinkedHashMap<>(base);
			r.put("inpatientNo", inp);
			r.put("orderTemplateId", tpl);
			out.add(fireOnce(NeusoftAction.CREATE_ORDER, r));
		}
		return out;
	}

	/**
	 * 一键开执行单：已审、未结束、尚无开放执行单的**非溶媒**药品/用血行。
	 * 成组溶媒行跳过（演示：执行档不含溶媒）；非溶媒同行共用袋码。
	 * 用血医嘱也开执行单：输血执行虽独立 lmn_blood_*，但 OD0084 作废执行单级联取消血袋。
	 * refs 须含 inpatientNo。
	 */
	public List<MemoryStore.PushRecord> fireOpenExecForms(Map<String, String> refs) {
		Map<String, String> base = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		String inp = firstNonBlank(base.get("inpatientNo"));
		if (inp == null) {
			return List.of(store.addPush(
					NeusoftAction.CREATE_ORDER_EXECUTE_FORM,
					Map.of("action", "fireOpenExecForms"),
					false,
					0,
					"请指定 inpatientNo"));
		}
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		for (Map<String, Object> row : his.listOrders(inp)) {
			if (!isExecFormOrder(row) || isOrderClosed(row) || !isReviewApproved(row) || isSolvent(row)) {
				continue;
			}
			String orderId = str(row.get("order_id"));
			if (orderId == null || orderId.isBlank()) {
				continue;
			}
			orderId = orderId.trim();
			if (!openExecPlans(orderId).isEmpty()) {
				continue;
			}
			Map<String, String> orderRefs = new LinkedHashMap<>(base);
			orderRefs.put("inpatientNo", inp);
			orderRefs.put("orderId", orderId);
			out.add(fireOnce(NeusoftAction.CREATE_ORDER_EXECUTE_FORM, orderRefs));
		}
		return out;
	}

		private String firstOpenPlanBarcode(String orderId) {
		for (Map<String, Object> p : openExecPlans(orderId)) {
			String bc = str(p.get("barcode"));
			if (bc != null && !bc.isBlank()) {
				return bc.trim();
			}
		}
		return null;
	}

	/**
	 * @deprecated 仅开立（不模拟审嘱、不开执行单）。产品请用 {@link #fireOpenOrders} + 护理审嘱 + {@link #fireOpenExecForms}。
	 */
	@Deprecated
	public List<MemoryStore.PushRecord> fireMedCycle(Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		return List.of(fireOnce(NeusoftAction.CREATE_ORDER, r));
	}

	/** 可开执行单的医嘱类：药品 + 用血 + 检验（标本采集）+ 护理治疗。用血执行单作废级联取消血袋；检验→SPECIMEN；护理治疗→CARE_OP/CARE_OP_SCAN（adapter 分类）。 */
	private static boolean isExecFormOrder(Map<String, Object> row) {
		String oc = str(row.get("order_class"));
		return oc != null && ("DRUG".equalsIgnoreCase(oc.trim()) || "BLOOD".equalsIgnoreCase(oc.trim())
				|| "LAB".equalsIgnoreCase(oc.trim()) || "CARE".equalsIgnoreCase(oc.trim())
				|| "CARE_OP".equalsIgnoreCase(oc.trim()) || "CARE_OP_SCAN".equalsIgnoreCase(oc.trim()));
	}

	/** 模拟器账本溶媒标记；护理不解析此语义。 */
	private static boolean isSolvent(Map<String, Object> row) {
		return MessageFactory.isSolventOrder(row);
	}

	private static boolean isReviewApproved(Map<String, Object> row) {
		String review = str(row.get("review_status"));
		return review != null && "APPROVED".equalsIgnoreCase(review.trim());
	}

	private static boolean isOrderClosed(Map<String, Object> row) {
		String st = str(row.get("order_status"));
		if (st == null || st.isBlank()) {
			return false;
		}
		String u = st.trim().toUpperCase();
		return "CANCELLED".equals(u) || "STOPPED".equals(u) || "CANCEL".equals(u) || "STOP".equals(u);
	}

			private boolean hasOpenExecPlan(String orderId) {
		return !openExecPlans(orderId).isEmpty();
	}

	private List<Map<String, Object>> openExecPlans(String orderId) {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> p : his.listExecPlansByOrder(orderId)) {
			String st = str(p.get("exec_status"));
			if (st != null && (st.equalsIgnoreCase("CANCELLED") || st.equalsIgnoreCase("CANCEL"))) {
				continue;
			}
			out.add(p);
		}
		return out;
	}

	/**
	 * 开用血申请：推输血医嘱（护理镜像）+ 本地申请 APPLIED。
	 * refs 须含 inpatientNo；可选 productId（默认 rbc）。
	 */
	public Map<String, Object> fireBloodApply(Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		String inp = firstNonBlank(r.get("inpatientNo"));
		if (inp == null) {
			return Map.of("code", "FAIL", "message", "请指定 inpatientNo");
		}
		if (his.findVisit(inp) == null) {
			return Map.of("code", "FAIL", "message", "这个病人还没入院，请先入院");
		}
		Map<String, Object> product = DemoCatalog.bloodProduct(r.get("productId"));
		String orderTpl = String.valueOf(product.get("orderTemplateId"));
		Map<String, String> orderRefs = new LinkedHashMap<>(r);
		orderRefs.put("inpatientNo", inp);
		orderRefs.put("orderTemplateId", orderTpl);
		MemoryStore.PushRecord orderRec = fireOnce(NeusoftAction.CREATE_ORDER, orderRefs);
		if (!orderRec.success()) {
			Map<String, Object> out = new LinkedHashMap<>();
			out.put("code", "FAIL");
			out.put("message", "开用血医嘱失败");
			out.put("record", orderRec);
			return out;
		}
		String orderId = firstNonBlank(str(store.contextSnapshot().get("orderId")), r.get("orderId"));
		String applyNo = "BA" + System.currentTimeMillis();
		Map<String, Object> apply = new LinkedHashMap<>();
		apply.put("applyNo", applyNo);
		apply.put("inpatientNo", inp);
		apply.put("orderId", orderId);
		apply.put("productId", product.get("id"));
		apply.put("productCode", product.get("productCode"));
		apply.put("productName", product.get("productName"));
		apply.put("bloodType", product.get("bloodType"));
		apply.put("rh", product.get("rh"));
		apply.put("volumeText", product.get("volumeText"));
		apply.put("status", "APPLIED");
		his.insertBloodApply(apply);
		store.putContext("applyNo", applyNo);
		store.putContext("inpatientNo", inp);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", "SUCCESS");
		out.put("applyNo", applyNo);
		out.put("orderId", orderId);
		out.put("productName", product.get("productName"));
		out.put("status", "APPLIED");
		out.put("record", orderRec);
		return out;
	}

	/** 用血核准：APPLIED → APPROVED（HIS 本地，不推护理）。 */
	public Map<String, Object> approveBloodApply(String applyNo) {
		return advanceBlood("核准", applyNo, "APPLIED", "APPROVED");
	}

	/** 交叉配血：APPROVED → CROSSMATCHED（HIS 本地，不推护理）。 */
	public Map<String, Object> crossmatchBloodApply(String applyNo) {
		return advanceBlood("配血", applyNo, "APPROVED", "CROSSMATCHED");
	}

	private Map<String, Object> advanceBlood(String label, String applyNo, String from, String to) {
		if (applyNo == null || applyNo.isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 applyNo");
		}
		Map<String, Object> row = his.findBloodApply(applyNo);
		if (row == null) {
			return Map.of("code", "FAIL", "message", "用血申请不存在");
		}
		int n = his.advanceBloodApply(applyNo, from, to);
		if (n <= 0) {
			return Map.of(
					"code", "FAIL",
					"message", label + "失败：当前状态为 " + row.get("status") + "，须为 " + from);
		}
		store.putContext("applyNo", applyNo.trim());
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", "SUCCESS");
		out.put("applyNo", applyNo.trim());
		out.put("status", to);
		out.put("message", label + "完成");
		return out;
	}

	/**
	 * @deprecated 产品演示请用一键开医嘱/开执行单/发药三键。本接口仅开立药品+检验医嘱（不模拟审嘱、不开执行单），用血仍走闭环。
	 */
	@Deprecated
	public List<MemoryStore.PushRecord> fireBedsideBundle(Map<String, String> refs) {
		Map<String, String> base = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		String inp = firstNonBlank(base.get("inpatientNo"));
		if (inp == null) {
			return List.of(store.addPush(
					NeusoftAction.CREATE_ORDER,
					Map.of("action", "fireBedsideBundle"),
					false,
					0,
					"请指定 inpatientNo"));
		}
		if (his.findVisit(inp) == null) {
			return List.of(store.addPush(
					NeusoftAction.CREATE_ORDER,
					Map.of("action", "fireBedsideBundle"),
					false,
					0,
					"这个病人还没入院，请先入院"));
		}
		// fireOpenOrders 已含药品+用血+检验，不再重复开检验
		List<MemoryStore.PushRecord> out = new ArrayList<>(fireOpenOrders(base));
		for (String productId : DemoCatalog.bedsideBloodProductIds()) {
			Map<String, String> r = new LinkedHashMap<>(base);
			r.put("inpatientNo", inp);
			r.put("productId", productId);
			out.addAll(fireBloodCycle(r));
		}
		return out;
	}

	/**
	 * @deprecated 仅开立检验医嘱（不模拟审嘱、不开执行单）。演示请用一键开医嘱 + 护理审嘱 + 一键开执行单。
	 */
	@Deprecated
	public List<MemoryStore.PushRecord> fireLabDrawCycle(Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		return List.of(fireOnce(NeusoftAction.CREATE_ORDER, r));
	}

	/**
	 * 真院用血闭环：开申请 → 核准 → 配血 → 发血入站。
	 * refs 须含 inpatientNo；可选 productId；可选 bagCount（默认 2，范围 1~6）。
	 * 同一申请号分批发多个血袋，护理端按 requestNo 归入同一个输血病例。
	 */
	public List<MemoryStore.PushRecord> fireBloodCycle(Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		Map<String, Object> applyRes = fireBloodApply(r);
		Object rec = applyRes.get("record");
		if (rec instanceof MemoryStore.PushRecord pr) {
			out.add(pr);
		}
		if (!"SUCCESS".equals(String.valueOf(applyRes.get("code")))) {
			return out;
		}
		String applyNo = String.valueOf(applyRes.get("applyNo"));
		Map<String, Object> appr = approveBloodApply(applyNo);
		if (!"SUCCESS".equals(String.valueOf(appr.get("code")))) {
			out.add(store.addPush(NeusoftAction.CREATE_BLOOD_ISSUE, Map.of("action", "approveBlood"),
					false, 0, String.valueOf(appr.get("message"))));
			return out;
		}
		Map<String, Object> xm = crossmatchBloodApply(applyNo);
		if (!"SUCCESS".equals(String.valueOf(xm.get("code")))) {
			out.add(store.addPush(NeusoftAction.CREATE_BLOOD_ISSUE, Map.of("action", "crossmatchBlood"),
					false, 0, String.valueOf(xm.get("message"))));
			return out;
		}
		int bagCount = bagCountOf(r.get("bagCount"));
		long seq = System.currentTimeMillis();
		for (int i = 1; i <= bagCount; i++) {
			Map<String, String> issueRefs = new LinkedHashMap<>(r);
			issueRefs.put("applyNo", applyNo);
			issueRefs.put("inpatientNo",
					firstNonBlank(r.get("inpatientNo"), str(store.contextSnapshot().get("inpatientNo"))));
			// 同一次推送内保证袋码/发血单号唯一（毫秒时间戳可能相同）
			issueRefs.put("bagNo", "BAG" + seq + "-" + i);
			issueRefs.put("hisIssueId", "ISS" + seq + "-" + i);
			out.add(fireOnce(NeusoftAction.CREATE_BLOOD_ISSUE, issueRefs));
		}
		return out;
	}

	private static int bagCountOf(String raw) {
		try {
			int n = Integer.parseInt(raw == null ? "" : raw.trim());
			return Math.max(1, Math.min(6, n));
		} catch (NumberFormatException ex) {
			return 2;
		}
	}

	/** 停嘱成功后，自动作废该医嘱（及同组成组行）下未执行计划。 */
	public List<MemoryStore.PushRecord> fireStopOrderCascade(Map<String, String> refs) {
		return fireCloseOrderCascade(NeusoftAction.STOP_ORDER, refs);
	}

	/** 作废医嘱成功后，级联作废同组执行单（与停嘱一致）。 */
	public List<MemoryStore.PushRecord> fireCancelOrderCascade(Map<String, String> refs) {
		return fireCloseOrderCascade(NeusoftAction.CANCEL_ORDER, refs);
	}

	private List<MemoryStore.PushRecord> fireCloseOrderCascade(NeusoftAction closeAction, Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : new LinkedHashMap<>(refs);
		List<MemoryStore.PushRecord> out = new ArrayList<>();
		MemoryStore.PushRecord close = fireOnce(closeAction, r);
		out.add(close);
		if (!close.success()) {
			return out;
		}
		String orderId = firstNonBlank(r.get("orderId"), str(store.contextSnapshot().get("orderId")));
		if (orderId == null || orderId.isBlank()) {
			return out;
		}
		Map<String, Object> head = his.findOrder(orderId.trim());
		String combo = head == null ? null : str(head.get("combo_no"));
		List<Map<String, Object>> siblings = his.listOrdersByCombo(combo, orderId.trim());
		for (Map<String, Object> sib : siblings) {
			String oid = str(sib.get("order_id"));
			if (oid == null || oid.isBlank()) {
				continue;
			}
			for (Map<String, Object> plan : his.listExecPlansByOrder(oid.trim())) {
				String st = str(plan.get("exec_status"));
				if (st != null && (st.equalsIgnoreCase("CANCELLED") || st.equalsIgnoreCase("DONE"))) {
					continue;
				}
				String planId = str(plan.get("exec_plan_id"));
				if (planId == null || planId.isBlank()) {
					continue;
				}
				Map<String, String> planRefs = new LinkedHashMap<>(r);
				planRefs.put("orderId", oid.trim());
				planRefs.put("execPlanId", planId.trim());
				out.add(fireOnce(NeusoftAction.CANCEL_ORDER_EXECUTE_FORM, planRefs));
			}
		}
		return out;
	}

	private static String str(Object o) {
		return o == null ? null : String.valueOf(o);
	}

	private static String firstNonBlank(String... values) {
		if (values == null) {
			return null;
		}
		for (String v : values) {
			if (v != null && !v.isBlank()) {
				return v.trim();
			}
		}
		return null;
	}

	private MemoryStore.PushRecord fireOnce(NeusoftAction action, Map<String, String> refs) {
		Map<String, Object> business;
		try {
			business = factory.messageFor(action, refs);
		} catch (IllegalArgumentException ex) {
			Map<String, Object> envelope = new LinkedHashMap<>();
			envelope.put("action", action.action());
			envelope.put("format", "none");
			return store.addPush(action, envelope, false, 0, ex.getMessage());
		}
		ledger.applyOutbound(action, business, false);
		// 护理入站按 eventId 幂等；模拟器每次推送生成唯一键（生产方保证，adapter 不再兜底造号）
		String eventId = "MOCK-" + UUID.randomUUID();
		String tokenBiz = firstBizToken(business);
		PlatformHeaders headers = PlatformHeaders.of(props.getDomain(), props.getKey(), tokenBiz, action.action());
		String hl7Xml = hl7.build(action, business, props.getSenderSystem(), props.getReceiverSystem());
		String soapBody = soap.build(action, hl7Xml);
		String format = normalizeFormat(props.getPushFormat());

		Map<String, Object> envelope = new LinkedHashMap<>();
		envelope.put("format", format);
		envelope.put("action", action.action());
		envelope.put("eventId", eventId);
		envelope.put("serviceCode", action.serviceCode());
		envelope.put("path", action.path());
		envelope.put("queue", action.queue());
		envelope.put("interactionId", action.interactionId());
		envelope.put("headers", headers.asMap());
		envelope.put("business", business);
		envelope.put("hl7Xml", hl7Xml);
		envelope.put("soapBody", soapBody);

		String url = props.getNursingWebhookUrl() == null ? "" : props.getNursingWebhookUrl().trim();
		if (url.isEmpty()) {
			return store.addPush(action, envelope, false, 0, "未配置 nursing-webhook-url");
		}

		String body;
		MediaType contentType;
		switch (format) {
			case "hl7" -> {
				body = hl7Xml;
				contentType = MediaType.APPLICATION_XML;
			}
			case "json" -> {
				try {
					Map<String, Object> json = new LinkedHashMap<>();
					json.put("action", action.action());
					json.put("eventId", eventId);
					json.put("serviceCode", action.serviceCode());
					json.put("path", action.path());
					json.put("queue", action.queue());
					json.put("interactionId", action.interactionId());
					json.put("creationTime", headers.businessTime());
					json.put("hospitalCode", props.getHospitalCode());
					json.put("hospitalName", props.getHospitalName());
					json.put("sender", props.getSenderSystem());
					json.put("receiver", props.getReceiverSystem());
					json.put("message", business);
					json.put("hl7Xml", hl7Xml);
					body = mapper.writeValueAsString(json);
				} catch (Exception e) {
					return store.addPush(action, envelope, false, 0, e.getMessage());
				}
				contentType = MediaType.APPLICATION_JSON;
			}
			default -> {
				body = soapBody;
				contentType = MediaType.valueOf("application/soap+xml;charset=UTF-8");
			}
		}
		envelope.put("bodySent", body);

		try {
			RestClient client = restClientBuilder.build();
			var spec = client.post()
					.uri(url)
					.contentType(contentType)
					.headers(h -> {
						headers.asMap().forEach(h::set);
						h.set("SOAPAction", "");
						h.set("X-HIP-Action", action.action());
						h.set("X-Neusoft-Path", action.path());
						h.set("X-Neusoft-Queue", action.queue());
					});
			String token = props.getNursingWebhookToken();
			if (token != null && !token.isBlank()) {
				spec = spec.header("X-HIS-Token", token.trim());
			}
			spec = spec.header("X-Hospital-Code", props.getHospitalCode())
					.header("X-Sender-System", props.getSenderSystem());
			ResponseEntity<String> resp = spec.body(body).retrieve().toEntity(String.class);
			boolean ok = resp.getStatusCode().is2xxSuccessful();
			String detail = resp.getBody() == null ? "" : resp.getBody();
			if (detail.length() > 800) {
				detail = detail.substring(0, 800);
			}
			afterSuccess(action, business);
			ledger.applyOutbound(action, business, ok);
			return store.addPush(action, envelope, ok, resp.getStatusCode().value(), detail);
		} catch (RestClientResponseException ex) {
			String err = ex.getResponseBodyAsString();
			if (err != null && err.length() > 800) {
				err = err.substring(0, 800);
			}
			return store.addPush(action, envelope, false, ex.getStatusCode().value(), err);
		} catch (Exception ex) {
			return store.addPush(action, envelope, false, 0, ex.getMessage());
		}
	}

	private void afterSuccess(NeusoftAction action, Map<String, Object> message) {
		if (action == NeusoftAction.TRANSFER_BED && message.get("toBedNo") != null) {
			store.putContext("bedNo", message.get("toBedNo"));
		}
		if (action == NeusoftAction.DISCHARGE || action == NeusoftAction.NO_FEE_DISCHARGE) {
			store.putContext("status", "OUT");
		}
		if (action == NeusoftAction.TRANSFER_DEPT_IN && message.get("toDeptCode") != null) {
			store.putContext("deptCode", message.get("toDeptCode"));
			store.putContext("deptName", message.get("toDeptName"));
		}
	}

	public Map<String, Object> configView() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("hospitalCode", props.getHospitalCode());
		m.put("hospitalName", props.getHospitalName());
		m.put("domain", props.getDomain());
		m.put("key", props.getKey());
		m.put("headerRequired", props.isHeaderRequired());
		m.put("pushFormat", normalizeFormat(props.getPushFormat()));
		m.put("nursingWebhookUrl", props.getNursingWebhookUrl());
		String token = props.getNursingWebhookToken();
		m.put("nursingWebhookToken", token == null ? "" : token);
		m.put("hasToken", token != null && !token.isBlank());
		return m;
	}

	public synchronized void updateWebhook(
			String url,
			String token,
			Boolean clearToken,
			Boolean headerRequired,
			String pushFormat
	) {
		if (url != null) {
			props.setNursingWebhookUrl(url.trim());
		}
		if (Boolean.TRUE.equals(clearToken)) {
			props.setNursingWebhookToken("");
		} else if (token != null) {
			props.setNursingWebhookToken(token.trim());
		}
		if (headerRequired != null) {
			props.setHeaderRequired(headerRequired);
		}
		if (pushFormat != null && !pushFormat.isBlank()) {
			props.setPushFormat(normalizeFormat(pushFormat));
		}
	}

	private static String normalizeFormat(String format) {
		if (format == null) {
			return "soap";
		}
		String f = format.trim().toLowerCase();
		return switch (f) {
			case "hl7", "xml" -> "hl7";
			case "json" -> "json";
			default -> "soap";
		};
	}

	private static String firstBizToken(Map<String, Object> business) {
		for (String k : new String[] {"inpatientNo", "orderId", "applyNo", "criticalId", "visitId", "patientId"}) {
			Object v = business.get(k);
			if (v != null && !String.valueOf(v).isBlank()) {
				return String.valueOf(v);
			}
		}
		return "TOKEN";
	}
}
