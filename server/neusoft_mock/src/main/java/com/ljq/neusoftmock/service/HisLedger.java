package com.ljq.neusoftmock.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.store.HisStore;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HIS 账本：推护理前先落库；护理回写改同一行，而不是只记一条提示。
 * 落账失败必须对护理可见（上抛 / applied.error → AE），禁止半更新当成功。
 */
@Service
public class HisLedger {
	private static final Logger log = LoggerFactory.getLogger(HisLedger.class);
	private final HisStore his;
	private final ObjectMapper mapper;

	public HisLedger(HisStore his, ObjectMapper mapper) {
		this.his = his;
		this.mapper = mapper;
	}

	@Transactional
	public void applyOutbound(NeusoftAction action, Map<String, Object> biz, boolean nursingOk) {
		String sync = nursingOk ? "PUSHED" : "PUSH_FAIL";
		try {
			switch (action) {
				case CREATE_DEPARTMENT, CREATE_PRACTITIONER -> applyOrg(biz);
				case CREATE_MEDICAL_VISIT, UPDATE_MEDICAL_VISIT, CREATE_ADMISSIONS, INPATIENT_VISIT_EVENT,
						TRANSFER_DEPT_OUT, TRANSFER_DEPT_IN, TRANSFER_BED, TRANSFER_DOCTOR,
						DISCHARGE, CANCEL_DISCHARGE, NO_FEE_DISCHARGE, CANCEL_TRANSFER_DEPT_OUT -> {
					his.upsertPatient(biz);
					// 转出通知（TRANSFER_DEPT_OUT）是"变更前通知"：护理侧不落就诊病区，
					// 模拟器账本同样不改当前病区（否则 to* 污染 from 回填，取消转科回滚错病区）。
					if (action != NeusoftAction.TRANSFER_DEPT_OUT) {
						his.upsertVisit(biz, sync);
					}
					if (action == NeusoftAction.TRANSFER_BED) {
						String inp = HisStore.str(biz, "inpatientNo");
						String bed = HisStore.str(biz, "toBedNo");
						if (inp != null && bed != null) {
							his.patchVisitBed(inp, bed);
						}
					}
				}
				case CREATE_ORDER, UPDATE_ORDER, STOP_ORDER, CANCEL_ORDER -> applyOrders(biz, sync);
				case CREATE_ORDER_EXECUTE_FORM, CANCEL_ORDER_EXECUTE_FORM -> {
					his.upsertExecPlan(biz);
					@SuppressWarnings("unchecked")
					Object plans = biz.get("plans");
					if (plans instanceof List<?> list) {
						for (Object p : list) {
							if (p instanceof Map<?, ?> pm) {
								Map<String, Object> row = new LinkedHashMap<>();
								pm.forEach((k, v) -> row.put(String.valueOf(k), v));
								his.upsertExecPlan(row);
							}
						}
					}
				}
				case CREATE_LAB_CRISIS -> his.upsertCritical(biz, "LAB");
				case CREATE_EXAMINATION_CRISIS -> his.upsertCritical(biz, "EXAM");
				case CREATE_COMMON_LAB_REPORT, CREATE_LAB_REPORT_EVENT -> his.upsertLabReport(biz);
				case CREATE_EXAMINATION_REPORT, CREATE_EXAM_REPORT_EVENT -> his.upsertExamReport(biz);
				case CREATE_ALLERGY, UPDATE_ALLERGY -> his.insertAllergy(biz);
				case CREATE_OPERATION_PLAN, CANCEL_OPERATION_PLAN -> his.upsertSurgery(biz);
				case CREATE_BLOOD_ISSUE -> his.upsertBloodIssue(biz);
				default -> {
				}
			}
		} catch (Exception ex) {
			log.error("HIS 账本落库失败 action={}: {}", action.action(), ex.getMessage(), ex);
			throw new IllegalStateException("HIS 账本落库失败 action=" + action.action() + ": " + ex.getMessage(), ex);
		}
	}

	@SuppressWarnings("unchecked")
	private void applyOrders(Map<String, Object> biz, String sync) {
		Object orders = biz.get("orders");
		if (orders instanceof List<?> list && !list.isEmpty()) {
			for (Object o : list) {
				if (o instanceof Map<?, ?> pm) {
					Map<String, Object> row = new LinkedHashMap<>();
					pm.forEach((k, v) -> row.put(String.valueOf(k), v));
					his.upsertOrder(row, sync);
				}
			}
			return;
		}
		his.upsertOrder(biz, sync);
	}

	@SuppressWarnings("unchecked")
	private void applyOrg(Map<String, Object> biz) {
		Object items = biz.get("items");
		if (!(items instanceof List<?> list)) {
			return;
		}
		for (Object o : list) {
			if (!(o instanceof Map<?, ?> raw)) {
				continue;
			}
			Map<String, Object> it = new LinkedHashMap<>();
			raw.forEach((k, v) -> it.put(String.valueOf(k), v));
			String dict = HisStore.str(it, "dictType");
			String staff = HisStore.str(it, "staffType");
			if (staff != null || HisStore.str(it, "emplCode") != null) {
				his.upsertEmployee(
						HisStore.str(it, "emplCode"),
						HisStore.str(it, "emplName"),
						HisStore.str(it, "deptCode"),
						HisStore.str(it, "wardCode"),
						staff == null ? "NURSE" : staff);
			} else if ("WARD".equalsIgnoreCase(dict) || HisStore.str(it, "wardCode") != null) {
				his.upsertWard(
						HisStore.str(it, "wardCode"),
						HisStore.str(it, "wardName"),
						HisStore.str(it, "deptCode"));
			} else {
				his.upsertDept(
						HisStore.str(it, "deptCode"),
						HisStore.str(it, "deptName"),
						HisStore.str(it, "hospitalCode"));
			}
		}
	}

	@Transactional
	public Map<String, Object> applyNursingCallback(String action, String path, String raw) {
		Map<String, Object> applied = new LinkedHashMap<>();
		applied.put("action", action);
		applied.put("updated", 0);
		try {
			JsonNode root = raw != null && raw.trim().startsWith("{") ? mapper.readTree(raw) : mapper.createObjectNode();
			String act = nz(action);
			if (act.isEmpty()) {
				act = text(root, "action");
			}
			String intent = text(root, "intent");
			// 护理出站契约：intent + subject/actor/refs/outcome（单键，不做别名互备）
			JsonNode refs = root.path("refs");
			JsonNode outcome = root.path("outcome");
			JsonNode actor = root.path("actor");
			if ("regOrderOpenReview".equalsIgnoreCase(act) || "ORDER_REVIEW".equalsIgnoreCase(intent)) {
				String orderId = text(refs, "hisOrderId");
				String status = normalizeReview(text(outcome, "statusCode"));
				String reviewer = text(actor, "operName");
				String remark = text(outcome, "remark");
				int n = his.markReviewed(orderId, status, reviewer, remark, Instant.now().toString());
				applied.put("updated", n);
				if (n == 0 && his.findOrder(orderId) == null) {
					applied.put("error", "医嘱不存在：" + orderId);
				}
				applied.put("entity", "order");
				applied.put("orderId", orderId);
				applied.put("reviewStatus", status);
			} else if ("createBloodEvent".equalsIgnoreCase(act) || "BLOOD_EVENT".equalsIgnoreCase(intent)) {
				JsonNode event = root.path("event");
				String bagNo = text(refs, "bagNo");
				String eventCode = text(event, "eventCode");
				if (eventCode.isEmpty()) {
					eventCode = text(root, "eventCode");
				}
				if (eventCode.isEmpty()) {
					applied.put("error", "BLOOD_EVENT 缺少 eventCode");
				} else {
					applied.put("updated", 1);
					applied.put("entity", "bloodEvent");
					applied.put("transfusionId", text(refs, "transfusionId"));
					applied.put("bagNo", bagNo);
					applied.put("eventCode", eventCode);
					String eventName = text(event, "eventName");
					if (eventName.isEmpty()) {
						eventName = text(root, "eventName");
					}
					applied.put("eventName", eventName);
					String eventAt = text(event, "eventAt");
					if (eventAt.isEmpty()) {
						eventAt = text(root, "eventAt");
					}
					applied.put("eventAt", eventAt);
					applied.put("status", "DONE");
					String execStatus = switch (eventCode) {
						case "10" -> "STARTED";
						case "15" -> "DONE";
						case "12" -> "RETURNED";
						// HIRP014 13：血袋销毁
						case "13" -> "DESTROYED";
						// 输血反应：HIRP014 无编码，护理 adapter 用扩展码 21（真实接口走输血不良反应服务）
						case "21" -> "REACTION";
						default -> "";
					};
					if (!execStatus.isEmpty() && !bagNo.isBlank()) {
						applied.put("execStatus", execStatus);
						applied.put(
								"bloodUpdated",
								his.markBloodExec(bagNo, text(refs, "transfusionId"), execStatus));
					}
					// 护理发血核对回写（RECEIVE=9）：HIS 进入「待下发输血任务」。
					if ("9".equals(eventCode) && !bagNo.isBlank()) {
						applied.put("taskStatus", "WAIT_DISPATCH");
						applied.put("taskUpdated", his.markBloodTaskReceived(bagNo));
					}
				}
			} else if ("createOrderExecuteEvent".equalsIgnoreCase(act) || "ORDER_EXEC".equalsIgnoreCase(intent)
					|| "SKIN_TEST".equalsIgnoreCase(intent)) {
				String planId = text(refs, "execPlanId");
				// 护理出站以 category+action 为准；intent 仅兼容旧报文
				boolean skin = "SKIN_TEST".equalsIgnoreCase(intent)
						|| "SKIN".equalsIgnoreCase(text(root, "category"));
				String st = text(outcome, "statusCode");
				Integer execTimes = intOrNull(outcome, "execTimes");
				String skinResult = null;
				if (skin) {
					String result = text(outcome, "result");
					skinResult = result.isEmpty() ? st : result;
					st = "DONE";
					if (execTimes == null) {
						execTimes = 1;
					}
				} else if (st.isEmpty() || isSkinResultCode(st)) {
					st = "DONE";
				}
				// 保留 STARTED（输液开始）；同 plan 可再收 execTimes=2 + DONE
				int n = his.markExecDone(
						planId,
						st,
						text(actor, "operName"),
						Instant.now().toString(),
						skinResult,
						execTimes);
				applied.put("updated", n);
				if (n == 0 && his.findExecPlan(planId) == null) {
					applied.put("error", "执行计划不存在：" + planId);
				}
				applied.put("entity", "execPlan");
				applied.put("execPlanId", planId);
				applied.put("execStatus", st);
				if (execTimes != null) {
					applied.put("execTimes", execTimes);
				}
				if (skinResult != null && !skinResult.isBlank()) {
					applied.put("skinResult", skinResult);
				}
			} else if (act.toLowerCase().contains("crisisdeal") || "CRITICAL_ACK".equalsIgnoreCase(intent)
					|| "EXAM_CRITICAL_ACK".equalsIgnoreCase(intent)) {
				String cid = text(refs, "criticalId");
				String result = text(outcome, "statusName");
				if (result.isEmpty()) {
					result = text(outcome, "content");
				}
				int n = his.markCriticalDeal(cid, result, text(actor, "operName"));
				applied.put("updated", n);
				if (n == 0 && !cid.isBlank()) {
					applied.put("error", "危急值不存在：" + cid);
				}
				applied.put("entity", "critical");
				applied.put("criticalId", cid);
			}
		} catch (Exception ex) {
			log.warn("护理回写落账失败 action={}: {}", action, ex.getMessage());
			applied.put("error", ex.getMessage());
		}
		boolean ioOk = !appliedError(applied);
		his.insertIo("C" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
				"IN", action, path, ioOk, ioOk ? 200 : 500, String.valueOf(applied), raw);
		return applied;
	}

	private static boolean appliedError(Map<String, Object> applied) {
		Object err = applied.get("error");
		return err != null && !String.valueOf(err).isBlank();
	}

	private static String normalizeReview(String raw) {
		String s = raw == null ? "" : raw.trim().toUpperCase();
		if (s.contains("REJECT") || s.contains("退")) {
			return "REJECTED";
		}
		if (s.isEmpty() || s.contains("APPROV") || s.contains("已审") || "OK".equals(s)) {
			return "APPROVED";
		}
		return s;
	}

	private static boolean isSkinResultCode(String raw) {
		String s = raw == null ? "" : raw.trim().toUpperCase();
		return "NEG".equals(s) || "POS".equals(s) || "WEAK_POS".equals(s)
				|| "NEGATIVE".equals(s) || "POSITIVE".equals(s);
	}

	private static String text(JsonNode n, String field) {
		if (n == null || n.isMissingNode() || n.isNull()) {
			return "";
		}
		JsonNode v = n.path(field);
		if (v.isMissingNode() || v.isNull()) {
			return "";
		}
		return v.asText("").trim();
	}

	private static Integer intOrNull(JsonNode n, String field) {
		if (n == null || n.isMissingNode() || n.isNull()) {
			return null;
		}
		JsonNode v = n.path(field);
		if (v.isMissingNode() || v.isNull()) {
			return null;
		}
		if (v.isNumber()) {
			return v.intValue();
		}
		String s = v.asText("").trim();
		if (s.isEmpty()) {
			return null;
		}
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static String nz(String s) {
		return s == null ? "" : s.trim();
	}
}
