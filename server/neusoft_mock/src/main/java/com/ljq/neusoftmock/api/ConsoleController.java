package com.ljq.neusoftmock.api;

import com.ljq.neusoftmock.domain.DemoCatalog;
import com.ljq.neusoftmock.domain.IntentAction;
import com.ljq.neusoftmock.domain.IntentActionRegistry;
import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.service.NursingPushService;
import com.ljq.neusoftmock.store.HisStore;
import com.ljq.neusoftmock.store.MemoryStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/console")
public class ConsoleController {
	private final NursingPushService push;
	private final MemoryStore store;
	private final HisStore his;

	public ConsoleController(NursingPushService push, MemoryStore store, HisStore his) {
		this.push = push;
		this.store = store;
		this.his = his;
	}

	@GetMapping("/config")
	public Map<String, Object> config() {
		return push.configView();
	}

	@PutMapping("/config/webhook")
	public Map<String, Object> saveWebhook(@RequestBody Map<String, Object> body) {
		String url = body.get("nursingWebhookUrl") == null ? null : String.valueOf(body.get("nursingWebhookUrl"));
		String token = body.get("nursingWebhookToken") == null ? null : String.valueOf(body.get("nursingWebhookToken"));
		Boolean clear = body.get("clearToken") instanceof Boolean b ? b : null;
		Boolean headerRequired = body.get("headerRequired") instanceof Boolean b ? b : null;
		String pushFormat = body.get("pushFormat") == null ? null : String.valueOf(body.get("pushFormat"));
		push.updateWebhook(url, token, clear, headerRequired, pushFormat);
		return push.configView();
	}

	@GetMapping("/context")
	public Map<String, Object> context() {
		return Map.of("summary", store.contextSnapshot());
	}

	@PostMapping("/context/reset")
	public Map<String, Object> resetContext() {
		store.resetContext();
		return Map.of("summary", store.contextSnapshot());
	}

	@GetMapping("/actions")
	public List<Map<String, String>> actions() {
		return Arrays.stream(NeusoftAction.values())
				.filter(a -> !a.isOutboundCallback())
				.sorted(java.util.Comparator.comparingInt(a -> switch (a.consoleGroup()) {
					case "org" -> 0;
					case "visit" -> 1;
					case "order" -> 2;
					case "result" -> 3;
					default -> 4;
				}))
				.map(a -> {
					Map<String, String> m = new LinkedHashMap<>();
					m.put("action", a.action());
					m.put("serviceCode", a.serviceCode());
					m.put("path", a.path());
					m.put("label", a.label());
					m.put("queue", a.queue());
					m.put("interactionId", a.interactionId());
					m.put("group", a.consoleGroup());
					m.put("groupLabel", a.consoleGroupLabel());
					m.put("placement", a.consolePlacement());
					m.put("nursingReady", a.nursingInboundReady() ? "true" : "false");
					if (!a.nursingInboundReady()) {
						m.put("disabledReason", "护理未接");
					}
					// 这里也标出对应的护理标准动作：adapter 侧另有一份 vendorAction→code 映射，
					// 两边对不齐时在操作台就能看出来，不用等推送报错。
					IntentAction mapped = IntentActionRegistry.findForVendor(a);
					if (mapped != null) {
						m.put("intentCode", mapped.code());
						m.put("category", mapped.category());
					}
					return m;
				})
				.toList();
	}

	/**
	 * 统一模型动作字典：内置种子 + 配置新增项都在这里。
	 * 用于核对「配置里加的动作有没有真的注册上」，以及操作台展示分类。
	 */
	@GetMapping("/intents")
	public Map<String, Object> intents() {
		List<IntentAction> all = new ArrayList<>(IntentActionRegistry.all());
		all.sort(Comparator.comparing(IntentAction::category).thenComparing(IntentAction::code));
		List<Map<String, Object>> items = all.stream().map(a -> {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("code", a.code());
			m.put("category", a.category());
			m.put("directions", new java.util.TreeSet<>(a.directions()));
			m.put("requiredFields", a.requiredFields());
			m.put("builtIn", a.builtIn());
			m.put("description", a.description());
			return m;
		}).toList();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("total", items.size());
		out.put("builtIn", all.stream().filter(IntentAction::builtIn).count());
		out.put("fromConfig", all.stream().filter(a -> !a.builtIn()).count());
		out.put("items", items);
		return out;
	}

	/** 联调第一步：科室/病区 → 人员。 */
	@PostMapping("/fire-org")
	public Map<String, Object> fireOrg() {
		List<MemoryStore.PushRecord> records = push.fireOrgBootstrap();
		boolean ok = records.stream().allMatch(MemoryStore.PushRecord::success);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", ok ? "SUCCESS" : "FAIL");
		out.put("records", records);
		return out;
	}

	/** 一键入院：演示目录全部病人依次推给护理。 */
	@PostMapping("/fire-admit-all")
	public Map<String, Object> fireAdmitAll() {
		List<MemoryStore.PushRecord> records = push.fireAdmitAll();
		long okCount = records.stream().filter(MemoryStore.PushRecord::success).count();
		boolean ok = !records.isEmpty() && okCount == records.size();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", ok ? "SUCCESS" : "FAIL");
		out.put("total", records.size());
		out.put("successCount", okCount);
		out.put("failCount", records.size() - okCount);
		out.put("records", records);
		if (!ok) {
			out.put("message", "部分或全部入院推送失败，请检查护理服务是否已接通");
		}
		return out;
	}

	/** 一键开医嘱（药品模板）：只开立，不审、不开执行单。body 须含 inpatientNo。 */
	@PostMapping("/fire-open-orders")
	public Map<String, Object> fireOpenOrders(@RequestBody Map<String, String> body) {
		if (body == null || body.get("inpatientNo") == null || body.get("inpatientNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 inpatientNo（在院病人）");
		}
		return packRecords(push.fireOpenOrders(body), "一键开医嘱未全部成功");
	}

	/** 一键开执行单：已审且尚无开放执行单的非溶媒药品行。body 须含 inpatientNo。 */
	@PostMapping("/fire-open-exec-forms")
	public Map<String, Object> fireOpenExecForms(@RequestBody Map<String, String> body) {
		if (body == null || body.get("inpatientNo") == null || body.get("inpatientNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 inpatientNo（在院病人）");
		}
		return packRecords(push.fireOpenExecForms(body), "一键开执行单未全部成功");
	}

	/** 停嘱并作废未执行计划。body 须含 orderId。 */
	@PostMapping("/fire-stop-cascade")
	public Map<String, Object> fireStopCascade(@RequestBody Map<String, String> body) {
		if (body == null || body.get("orderId") == null || body.get("orderId").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 orderId");
		}
		List<MemoryStore.PushRecord> records = push.fireStopOrderCascade(body);
		return packRecords(records, "停嘱级联推送未全部成功");
	}

	/** 开用血申请（推输血医嘱 + 本地 APPLIED）。body：inpatientNo，可选 productId。 */
	@PostMapping("/blood/apply")
	public Map<String, Object> bloodApply(@RequestBody Map<String, String> body) {
		return push.fireBloodApply(body == null ? Map.of() : body);
	}

	/** 用血核准 APPLIED→APPROVED。body：applyNo。 */
	@PostMapping("/blood/approve")
	public Map<String, Object> bloodApprove(@RequestBody Map<String, String> body) {
		String applyNo = body == null ? null : body.get("applyNo");
		return push.approveBloodApply(applyNo);
	}

	/** 交叉配血 APPROVED→CROSSMATCHED。body：applyNo。 */
	@PostMapping("/blood/crossmatch")
	public Map<String, Object> bloodCrossmatch(@RequestBody Map<String, String> body) {
		String applyNo = body == null ? null : body.get("applyNo");
		return push.crossmatchBloodApply(applyNo);
	}

	/** 发血入站。body 须含 applyNo（已配血）；可选 inpatientNo。 */
	@PostMapping("/fire-blood")
	public Map<String, Object> fireBlood(@RequestBody Map<String, String> body) {
		if (body == null || body.get("applyNo") == null || body.get("applyNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 applyNo（须先开申请→核准→配血）");
		}
		MemoryStore.PushRecord r = push.fire(NeusoftAction.CREATE_BLOOD_ISSUE, body);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", r.success() ? "SUCCESS" : "FAIL");
		out.put("record", r);
		if (!r.success() && r.detail() != null) {
			out.put("message", r.detail());
		}
		return out;
	}

	/**
	 * 下发输血任务。默认要求护理已回写发血核对（task_status=WAIT_DISPATCH）；
	 * force=true 允许不核准直接下发。body：bagNo、transfusionTime、可选 taskNo。
	 */
	@PostMapping("/blood/task")
	public Map<String, Object> bloodTask(@RequestBody Map<String, String> body) {
		if (body == null || body.get("bagNo") == null || body.get("bagNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 bagNo");
		}
		String bagNo = body.get("bagNo").trim();
		Map<String, Object> issue = his.findBloodByBag(bagNo);
		if (issue == null) {
			return Map.of("code", "FAIL", "message", "血袋不存在：" + bagNo);
		}
		String taskStatus = String.valueOf(issue.get("task_status") == null ? "" : issue.get("task_status"))
				.trim().toUpperCase();
		boolean force = "true".equalsIgnoreCase(body.get("force"));
		if (!force && !"WAIT_DISPATCH".equals(taskStatus)) {
			return Map.of("code", "FAIL", "message", "护理尚未回写发血核对，请核准后再下发（或选择直接下发）");
		}
		Map<String, String> refs = new LinkedHashMap<>();
		refs.put("bagNo", bagNo);
		refs.put("inpatientNo", String.valueOf(issue.get("inpatient_no")));
		String transfusionTime = body.get("transfusionTime");
		if (transfusionTime != null && !transfusionTime.isBlank()) {
			refs.put("transfusionTime", transfusionTime.trim());
		}
		if (body.get("taskNo") != null && !body.get("taskNo").isBlank()) {
			refs.put("taskNo", body.get("taskNo").trim());
		}
		MemoryStore.PushRecord r = push.fire(NeusoftAction.CREATE_BLOOD_TASK, refs);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", r.success() ? "SUCCESS" : "FAIL");
		out.put("record", r);
		if (!r.success() && r.detail() != null) {
			out.put("message", r.detail());
		}
		if (r.success()) {
			his.markBloodTaskDispatched(bagNo, transfusionTime);
		}
		return out;
	}

	/**
	 * 真院用血闭环：申请→核准→配血→发血。body 须含 inpatientNo；可选 productId；
	 * 可选 bagCount（默认 2，范围 1~6），同一申请号分批发多袋。
	 */
	@PostMapping("/fire-blood-cycle")
	public Map<String, Object> fireBloodCycle(@RequestBody Map<String, String> body) {
		if (body == null || body.get("inpatientNo") == null || body.get("inpatientNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 inpatientNo");
		}
		List<MemoryStore.PushRecord> records = push.fireBloodCycle(body);
		return packRecords(records, "用血闭环推送未全部成功");
	}

	/**
	 * @deprecated 仅开立药品+检验医嘱（不模拟审嘱、不开执行单）+ 用血闭环。演示请用三键。
	 * body 须含 inpatientNo（须已入院）。
	 */
	@Deprecated
	@PostMapping("/fire-bedside-bundle")
	public Map<String, Object> fireBedsideBundle(@RequestBody Map<String, String> body) {
		if (body == null || body.get("inpatientNo") == null || body.get("inpatientNo").isBlank()) {
			return Map.of("code", "FAIL", "message", "请指定 inpatientNo（在院病人）");
		}
		List<MemoryStore.PushRecord> records = push.fireBedsideBundle(body);
		Map<String, Object> out = packRecords(records, "床旁多样本推送未全部成功");
		out.put("hint", "仅开立医嘱+用血闭环；请护理审嘱后一键开执行单/发药核对");
		return out;
	}

	@GetMapping("/his/blood")
	public Map<String, Object> hisBlood(@RequestParam String inpatientNo) {
		return Map.of(
				"applies", his.listBloodApplies(inpatientNo),
				"issues", his.listBloodIssues(inpatientNo));
	}

	private static Map<String, Object> packRecords(List<MemoryStore.PushRecord> records, String failMsg) {
		Map<String, Object> out = new LinkedHashMap<>();
		if (records == null || records.isEmpty()) {
			out.put("code", "SUCCESS");
			out.put("total", 0);
			out.put("successCount", 0);
			out.put("failCount", 0);
			out.put("records", List.of());
			out.put("message", "没有可推送的项（已审/执行单/发药条件不满足时会跳过）");
			return out;
		}
		long okCount = records.stream().filter(MemoryStore.PushRecord::success).count();
		boolean ok = okCount == records.size();
		out.put("code", ok ? "SUCCESS" : "FAIL");
		out.put("total", records.size());
		out.put("successCount", okCount);
		out.put("failCount", records.size() - okCount);
		out.put("records", records);
		if (!ok) {
			out.put("message", failMsg);
		}
		return out;
	}

	@PostMapping("/fire")
	public Map<String, Object> fire(@RequestBody Map<String, String> body) {
		String action = body.getOrDefault("action", "").trim();
		NeusoftAction a = NeusoftAction.byAction(action);
		if (a == null) {
			return Map.of("code", "FAIL", "message", "未知 action: " + action);
		}
		if (a.isOutboundCallback()) {
			return Map.of("code", "FAIL", "message", "该 Action 为护理→平台回执，请用平台接收口联调");
		}
		if (!a.nursingInboundReady()) {
			return Map.of("code", "FAIL", "message", "护理未接：" + a.label() + "（" + a.action() + "）");
		}
		Map<String, String> refs = new LinkedHashMap<>();
		for (String k : List.of(
				"orderId", "execPlanId", "inpatientNo", "criticalId",
				"patientTemplateId", "orderTemplateId", "allergyTemplateId", "reportTemplateId",
				"surgeryTemplateId", "surgeryId", "taskId", "taskTitle", "taskContent",
				"noticeId", "planName", "content",
				"requestNo", "eventTypeCode", "barNo",
				"toWardCode", "toWardName", "toDeptCode", "toDeptName", "toBedNo",
				"fromWardCode", "fromWardName", "fromDeptCode", "fromDeptName", "fromBedNo", "status",
				"dangerLevel", "scheduledTime", "plannedExecTime")) {
			String v = body.get(k);
			if (v != null && !v.isBlank()) {
				refs.put(k, v.trim());
			}
		}
		if (a == NeusoftAction.CREATE_MEDICAL_VISIT && !refs.containsKey("patientTemplateId")) {
			return Map.of("code", "FAIL", "message", "请点上面的演示病人卡片办理入院");
		}
		if (a == NeusoftAction.CREATE_ORDER && !refs.containsKey("inpatientNo")) {
			return Map.of("code", "FAIL", "message", "请先选中一个在院病人，再选医嘱类型开立");
		}
		if ((a == NeusoftAction.CREATE_LAB_CRISIS || a == NeusoftAction.CREATE_EXAMINATION_CRISIS
				|| a == NeusoftAction.DELETE_LAB_CRISIS || a == NeusoftAction.DELETE_EXAMINATION_CRISIS
				|| a == NeusoftAction.CREATE_ALLERGY
				|| a == NeusoftAction.CREATE_ISOLATION || a == NeusoftAction.UPDATE_ISOLATION
				|| a == NeusoftAction.CREATE_COMMON_LAB_REPORT || a == NeusoftAction.CREATE_LAB_REPORT_EVENT
				|| a == NeusoftAction.UPDATE_LAB_REPORT_STATUS
				|| a == NeusoftAction.CREATE_EXAMINATION_REPORT || a == NeusoftAction.CREATE_EXAM_REPORT_EVENT
				|| a == NeusoftAction.CREATE_LAB_REQUEST || a == NeusoftAction.CREATE_EXAM_REQUEST
				|| a == NeusoftAction.UPDATE_EXAM_REQUEST || a == NeusoftAction.CREATE_EXAM_REQUEST_EVENT
				|| a == NeusoftAction.CREATE_SPECIMEN || a == NeusoftAction.CREATE_SPECIMEN_EVENT
				|| a == NeusoftAction.CREATE_PATIENT_DIAGNOSIS
				|| a == NeusoftAction.CREATE_OPERATION_PLAN || a == NeusoftAction.CANCEL_OPERATION_PLAN
				|| a == NeusoftAction.CREATE_NURSE_TASK || a == NeusoftAction.CREATE_REHAB_NOTICE)
				&& !refs.containsKey("inpatientNo")) {
			return Map.of("code", "FAIL", "message", "请先选中一个在院病人再推这条业务");
		}
		if (a == NeusoftAction.STOP_ORDER && refs.containsKey("orderId")) {
			List<MemoryStore.PushRecord> cascaded = push.fireStopOrderCascade(refs);
			return packRecords(cascaded, "停嘱级联未全部成功");
		}
		if (a == NeusoftAction.CANCEL_ORDER && refs.containsKey("orderId")) {
			List<MemoryStore.PushRecord> cascaded = push.fireCancelOrderCascade(refs);
			return packRecords(cascaded, "作废级联未全部成功");
		}
		String placement = a.consolePlacement();
		if ("order-row".equals(placement) && !refs.containsKey("orderId")) {
			return Map.of("code", "FAIL", "message", "请在医嘱列表行上操作，才能对准这条医嘱");
		}
		if ("exec-row".equals(placement) && !refs.containsKey("execPlanId")) {
			return Map.of("code", "FAIL", "message", "请在执行单列表行上操作，才能对准这张单");
		}
		if ("visit-row".equals(placement) && !refs.containsKey("inpatientNo")) {
			return Map.of("code", "FAIL", "message", "请在病人列表行上操作，才能对准这个人");
		}
		MemoryStore.PushRecord r = push.fire(a, refs);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", r.success() ? "SUCCESS" : "FAIL");
		out.put("record", r);
		if (!r.success() && r.detail() != null) {
			out.put("message", r.detail());
		}
		return out;
	}

	@GetMapping("/pushes")
	public Map<String, Object> pushes(@RequestParam(defaultValue = "40") int limit) {
		return Map.of("items", store.listPushes(limit));
	}

	@GetMapping("/callbacks")
	public Map<String, Object> callbacks(@RequestParam(defaultValue = "50") int limit) {
		return Map.of("items", store.listCallbacks(limit));
	}

	@GetMapping("/acks")
	public Map<String, Object> acks(@RequestParam(defaultValue = "50") int limit) {
		return Map.of("items", store.listAcks(limit));
	}

	@GetMapping("/his/org")
	public Map<String, Object> hisOrg() {
		return Map.of(
				"depts", his.listDepts(),
				"wards", his.listWards(),
				"employees", his.listEmployees());
	}

	@GetMapping("/catalog")
	public Map<String, Object> catalog() {
		return DemoCatalog.asApi();
	}

	@GetMapping("/his/visits")
	public Map<String, Object> hisVisits() {
		return Map.of("items", his.listVisits());
	}

	@GetMapping("/his/orders")
	public Map<String, Object> hisOrders(@RequestParam(required = false) String inpatientNo) {
		return Map.of("orders", his.listOrders(inpatientNo), "execPlans", his.listExecPlansByInpatient(inpatientNo));
	}

	@GetMapping("/his/tree")
	public Map<String, Object> hisTree(@RequestParam String inpatientNo) {
		return Map.of("inpatientNo", inpatientNo, "orders", his.orderTree(inpatientNo));
	}

	@GetMapping("/his/scan-cards")
	public Map<String, Object> hisScanCards(@RequestParam String inpatientNo) {
		return his.scanCards(inpatientNo);
	}

	@GetMapping("/his/lab")
	public Map<String, Object> hisLab(@RequestParam(required = false) String inpatientNo) {
		return Map.of(
				"criticals", his.listCriticals(inpatientNo),
				"labs", his.listLabReports(inpatientNo),
				"exams", his.listExamReports(inpatientNo));
	}

	@GetMapping("/his/other")
	public Map<String, Object> hisOther(@RequestParam(required = false) String inpatientNo) {
		return Map.of(
				"allergies", his.listAllergies(inpatientNo),
				"surgeries", his.listSurgeries(inpatientNo));
	}

	/**
	 * 全部收发流水。入站行同样补上统一模型的 category / actionCode，
	 * 让「发出去」和「写回来」在操作台用同一套词看。
	 */
	@GetMapping("/his/io")
	public Map<String, Object> hisIo(@RequestParam(defaultValue = "80") int limit) {
		List<Map<String, Object>> items = new ArrayList<>();
		for (Map<String, Object> row : his.listIo(null, limit)) {
			Map<String, Object> copy = new LinkedHashMap<>(row);
			NeusoftAction vendor = NeusoftAction.byAction(
					row.get("action") == null ? null : String.valueOf(row.get("action")));
			// 未映射 / 已下线的动作只影响这两列的展示，不能让日志页整体失败
			IntentAction mapped = IntentActionRegistry.findForVendor(vendor);
			if (mapped != null) {
				copy.put("category", mapped.category());
				copy.put("actionCode", mapped.code());
			}
			items.add(copy);
		}
		return Map.of("items", items);
	}

	/** 清空全部发送/接收记录，不清 HIS 业务账本与绑定配置。 */
	@PostMapping("/io/reset")
	public Map<String, Object> resetIo() {
		int cleared = store.clearTraffic();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", "SUCCESS");
		out.put("clearedIo", cleared);
		out.put("message", "收发记录清空了，可以重新联调一轮");
		return out;
	}

	/** 清空病人/医嘱等临床账与收发，保留科室人员与护理 webhook 绑定。 */
	@PostMapping("/clinical/reset")
	public Map<String, Object> resetClinical() {
		int cleared = store.resetClinical();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", "SUCCESS");
		out.put("clearedRows", cleared);
		out.put("summary", store.contextSnapshot());
		out.put("message", "HIS 临床账已清空，可重新入院开医嘱");
		return out;
	}

	/** 清空临床业务（医嘱/执行单/发药/输血/检验检查等）与收发；保留已推送病人、就诊与科室病区。 */
	@PostMapping("/clinical/business/reset")
	public Map<String, Object> resetClinicalBusiness() {
		int cleared = store.resetClinicalBusiness();
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("code", "SUCCESS");
		out.put("clearedRows", cleared);
		out.put("summary", store.contextSnapshot());
		out.put("message", "HIS 临床业务已清空，病人与科室病区保留，可直接重开医嘱");
		return out;
	}
}
