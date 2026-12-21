package com.ljq.neusoftmock.service;

import com.ljq.neusoftmock.config.MockProperties;
import com.ljq.neusoftmock.domain.DemoCatalog;
import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.store.HisStore;
import com.ljq.neusoftmock.store.MemoryStore;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class MessageFactory {
	private final MemoryStore store;
	private final HisStore his;
	private final MockProperties props;

	public MessageFactory(MemoryStore store, HisStore his, MockProperties props) {
		this.store = store;
		this.his = his;
		this.props = props;
	}

	public Map<String, Object> messageFor(NeusoftAction action) {
		return messageFor(action, Map.of());
	}

	/** refs：orderId / execPlanId / inpatientNo，行内操作时指定目标。 */
	public Map<String, Object> messageFor(NeusoftAction action, Map<String, String> refs) {
		Map<String, String> r = refs == null ? Map.of() : refs;
		Map<String, Object> ctx = store.contextSnapshot();
		applyRefsToCtx(ctx, r);
		hydrateVisitIntoCtx(ctx, r);
		return switch (action) {
			case CREATE_MEDICAL_VISIT -> admitVisit(ctx, r);
			case UPDATE_MEDICAL_VISIT, CREATE_ADMISSIONS, CANCEL_ADMISSIONS, INPATIENT_VISIT_EVENT -> visitMessage(ctx);
			case TRANSFER_DEPT_OUT, TRANSFER_DEPT_IN, CANCEL_TRANSFER_DEPT_OUT -> transferDept(ctx);
			case TRANSFER_BED -> transferBed(ctx);
			case TRANSFER_DOCTOR -> transferDoctor(ctx);
			case DISCHARGE, NO_FEE_DISCHARGE -> discharge(ctx);
			// 取消出院登记 = 恢复在院：不能沿用 discharge()，否则报文带 status=OUT + dischargeTime，
			// 护理侧按终态补 out_time，取消反而刷新一遍出院时间，状态也回不到 IN。
			case CANCEL_DISCHARGE -> cancelDischarge(ctx);
			case CREATE_ORDER, UPDATE_ORDER, STOP_ORDER, CANCEL_ORDER -> order(ctx, action, r);
			case CREATE_ORDER_EXECUTE_FORM, CANCEL_ORDER_EXECUTE_FORM -> execForm(ctx, action, r);
			case CREATE_ORDER_EXECUTE_EVENT -> execEvent(ctx);
			case REG_ORDER_OPEN_REVIEW -> reviewAck(ctx);
			case CREATE_BLOOD_ISSUE -> bloodIssue(ctx, r);
			case CREATE_BLOOD_TASK -> bloodTask(ctx, r);
			case CREATE_NURSE_TASK -> nurseTask(ctx, r);
			case CREATE_REHAB_NOTICE -> rehabNotice(ctx, r);
			case CREATE_BLOOD_EVENT -> Map.of(
					"intent", "BLOOD_EVENT",
					"transfusionId", firstNonBlank(r.get("transfusionId"), str(ctx.get("transfusionId"))),
					"bagNo", firstNonBlank(r.get("bagNo"), str(ctx.get("bagNo"))),
					"eventCode", firstNonBlank(r.get("eventCode"), str(ctx.get("eventCode"))),
					"eventName", firstNonBlank(r.get("eventName"), str(ctx.get("eventName"))),
					"eventAt", firstNonBlank(r.get("eventAt"), str(ctx.get("eventAt")))
			);
			case CREATE_LAB_REQUEST, UPDATE_LAB_REQUEST -> labRequest(ctx);
			case CREATE_SPECIMEN -> specimen(ctx);
			case CREATE_SPECIMEN_EVENT -> specimenEvent(ctx, r);
			case UPDATE_LAB_REPORT_STATUS -> labReportStatus(ctx, r);
			case CREATE_LAB_CRISIS, CREATE_LAB_CRISIS_DEAL -> labCrisis(ctx, action);
			case DELETE_LAB_CRISIS, DELETE_EXAMINATION_CRISIS -> crisisCancel(ctx, r);
			case CREATE_COMMON_LAB_REPORT, CREATE_LAB_REPORT_EVENT -> labReport(ctx, r);
			case CREATE_EXAM_REQUEST -> examRequest(ctx);
			case UPDATE_EXAM_REQUEST, CREATE_EXAM_REQUEST_EVENT -> examRequestStatus(ctx, r);
			case CREATE_EXAMINATION_CRISIS, CREATE_EXAMINATION_CRISIS_DEAL -> examCrisis(ctx, action);
			case CREATE_EXAMINATION_REPORT, CREATE_EXAM_REPORT_EVENT -> examReport(ctx, r);
			case CREATE_ALLERGY, UPDATE_ALLERGY -> allergy(ctx, r);
			case CREATE_ISOLATION, UPDATE_ISOLATION -> isolation(ctx, action, r);
			case CREATE_PATIENT_DIAGNOSIS -> diagnosis(ctx);
			case CREATE_OPERATION_PLAN, CANCEL_OPERATION_PLAN -> surgery(ctx, action, r);
			case CREATE_DEPARTMENT -> orgMessage();
			case CREATE_PRACTITIONER -> Map.of(
					"hospitalCode", props.getHospitalCode(),
					"items", store.seedEmployees()
			);
		};
	}

	private Map<String, Object> isolation(Map<String, Object> ctx, NeusoftAction action, Map<String, String> refs) {
		String inp = firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo")));
		if (blank(inp)) {
			throw new IllegalArgumentException("隔离须指定在院病人");
		}
		if (his.findVisit(inp) == null) {
			throw new IllegalArgumentException("这个病人还没入院，请先入院再设隔离");
		}
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", inp);
		boolean on = action == NeusoftAction.CREATE_ISOLATION
				|| !"false".equalsIgnoreCase(firstNonBlank(refs.get("isolationFlag"), "true"));
		if (action == NeusoftAction.UPDATE_ISOLATION && "false".equalsIgnoreCase(refs.get("isolationFlag"))) {
			on = false;
		}
		m.put("isolationFlag", on);
		m.put("isolationCode", firstNonBlank(refs.get("isolationCode"), "CONTACT"));
		m.put("isolationName", firstNonBlank(refs.get("isolationName"), on ? "接触隔离" : "解除隔离"));
		return m;
	}

	private Map<String, Object> orgMessage() {
		List<Map<String, Object>> items = new ArrayList<>();
		for (Map<String, Object> d : store.seedDepts()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("dictType", "DEPT");
			row.put("deptCode", d.get("deptCode"));
			row.put("deptName", d.get("deptName"));
			items.add(row);
		}
		for (Map<String, Object> w : store.seedWards()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("dictType", "WARD");
			row.put("wardCode", w.get("wardCode"));
			row.put("wardName", w.get("wardName"));
			row.put("deptCode", w.get("deptCode"));
			items.add(row);
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("hospitalCode", props.getHospitalCode());
		m.put("items", items);
		return m;
	}

	private Map<String, Object> visitMessage(Map<String, Object> ctx) {
		Map<String, Object> m = new LinkedHashMap<>();
		copy(ctx, m,
				"patientId", "patientName", "genderName", "genderCode",
				"ageText", "birthDate", "phone", "idCardNo", "medicalRecordNo",
				"visitId", "visitSqNo", "visitTypeCode", "visitTypeName",
				"inpatientNo",
				"wardCode", "wardName", "deptCode", "deptName", "bedNo", "roomNo",
				"diagnosis", "diagnosisCode",
				"nurseLevel",
				"admitTime", "wardInTime",
				"insuranceType", "admitSource", "dangerLevel", "dietCode", "dietName", "allergyText",
				"doctorCode", "doctorName", "nurseCode", "nurseName");
		m.put("status", "IN");
		m.put("hospitalCode", props.getHospitalCode());
		m.put("staff", List.of(
				Map.of(
						"role", "DOCTOR",
						"staffId", String.valueOf(ctx.getOrDefault("doctorCode", "D1001")),
						"staffName", String.valueOf(ctx.getOrDefault("doctorName", "钱医生"))
				),
				Map.of(
						"role", "NURSE",
						"staffId", String.valueOf(ctx.getOrDefault("nurseCode", "N2001")),
						"staffName", String.valueOf(ctx.getOrDefault("nurseName", "赵护士"))
				)
		));
		return m;
	}

	private static void copy(Map<String, Object> ctx, Map<String, Object> dest, String... keys) {
		for (String k : keys) {
			Object v = ctx.get(k);
			if (v != null) {
				dest.put(k, v);
			}
		}
	}

	private Map<String, Object> transferDept(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		m.put("fromWardCode", ctx.get("wardCode"));
		m.put("fromWardName", ctx.get("wardName"));
		m.put("fromDeptCode", ctx.get("deptCode"));
		m.put("fromDeptName", ctx.get("deptName"));
		m.put("fromBedNo", ctx.get("bedNo"));
		m.put("toWardCode", firstNonBlank(str(ctx.get("toWardCode")), "W01"));
		m.put("toWardName", firstNonBlank(str(ctx.get("toWardName")), "呼吸一病区"));
		m.put("toDeptCode", firstNonBlank(str(ctx.get("toDeptCode")), "D02"));
		m.put("toDeptName", firstNonBlank(str(ctx.get("toDeptName")), "演示外科"));
		m.put("toBedNo", firstNonBlank(str(ctx.get("toBedNo")), str(ctx.get("bedNo"))));
		return m;
	}

	private Map<String, Object> transferBed(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		m.put("fromBedNo", ctx.get("bedNo"));
		m.put("toBedNo", firstNonBlank(str(ctx.get("toBedNo")), "02"));
		// 换床=同病区换床：护理侧转科契约要求新病区必填，默认补当前病区，
		// 否则入站 400「转科报文必须携带新病区 wardCode」。
		m.put("toWardCode", firstNonBlank(str(ctx.get("toWardCode")), str(ctx.get("wardCode"))));
		m.put("toWardName", firstNonBlank(str(ctx.get("toWardName")), str(ctx.get("wardName"))));
		m.put("toDeptCode", firstNonBlank(str(ctx.get("toDeptCode")), str(ctx.get("deptCode"))));
		m.put("toDeptName", firstNonBlank(str(ctx.get("toDeptName")), str(ctx.get("deptName"))));
		return m;
	}

	private Map<String, Object> transferDoctor(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		m.put("doctorCode", "D1001");
		m.put("doctorName", "钱医生");
		m.put("nurseCode", "N2001");
		m.put("nurseName", "赵护士");
		return m;
	}

	private static final ZoneId DISCHARGE_ZONE = ZoneId.of("Asia/Shanghai");
	private static final DateTimeFormatter DISCHARGE_TIME_FMT =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

	private Map<String, Object> discharge(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		m.put("status", "OUT");
		// 出院时间取当前时刻，勿写死旧日期：床位卡「近期出院」按 out_time 区间过滤。
		// 固定到本地秒（不带纳秒小数），与护理侧 parseInstant 的 Asia/Shanghai + yyyy-MM-ddTHH:mm:ss 口径一致。
		m.put("dischargeTime", LocalDateTime.now(DISCHARGE_ZONE).format(DISCHARGE_TIME_FMT));
		return m;
	}

	/**
	 * 取消出院：病人回在院，报文 status 必须是 IN。
	 * 护理侧 HisPatientVisitSyncService.applyVisitEvent 按报文 status 落库，
	 * 若沿用 discharge() 的 OUT，会把就诊又更新成出院，取消出院后仍回不到在院。
	 * 不带 dischargeTime：取消出院不是新的出院时刻，避免覆盖/续写 out_time。
	 */
	private Map<String, Object> cancelDischarge(Map<String, Object> ctx) {
		return visitMessage(ctx);
	}

	private void applyRefsToCtx(Map<String, Object> ctx, Map<String, String> refs) {
		putRef(ctx, refs, "orderId");
		putRef(ctx, refs, "execPlanId");
		putRef(ctx, refs, "inpatientNo");
		putRef(ctx, refs, "criticalId");
		putRef(ctx, refs, "patientTemplateId");
		putRef(ctx, refs, "orderTemplateId");
		putRef(ctx, refs, "allergyTemplateId");
		putRef(ctx, refs, "toWardCode");
		putRef(ctx, refs, "toWardName");
		putRef(ctx, refs, "toDeptCode");
		putRef(ctx, refs, "toDeptName");
		putRef(ctx, refs, "toBedNo");
		// 取消转科（deleteTransferDeptOut）用 from* 回填转出前病区/床位，须一并并入 ctx
		putRef(ctx, refs, "fromWardCode");
		putRef(ctx, refs, "fromWardName");
		putRef(ctx, refs, "fromDeptCode");
		putRef(ctx, refs, "fromDeptName");
		putRef(ctx, refs, "fromBedNo");
		putRef(ctx, refs, "status");
		putRef(ctx, refs, "dangerLevel");
	}

	private void hydrateVisitIntoCtx(Map<String, Object> ctx, Map<String, String> r) {
		String inp = str(ctx.get("inpatientNo"));
		if (blank(inp)) {
			return;
		}
		Map<String, Object> v = his.findVisit(inp);
		if (v == null) {
			return;
		}
		ctx.put("inpatientNo", v.get("inpatient_no"));
		ctx.put("patientId", v.get("patient_id"));
		ctx.put("visitId", v.get("visit_id"));
		ctx.put("visitSqNo", v.get("visit_sq_no"));
		ctx.put("wardCode", v.get("ward_code"));
		ctx.put("wardName", v.get("ward_name"));
		ctx.put("deptCode", v.get("dept_code"));
		ctx.put("deptName", v.get("dept_name"));
		ctx.put("bedNo", v.get("bed_no"));
		ctx.put("roomNo", v.get("room_no"));
		ctx.put("diagnosis", v.get("diagnosis"));
		ctx.put("diagnosisCode", v.get("diagnosis_code"));
		ctx.put("nurseLevel", v.get("nurse_level"));
		ctx.put("admitTime", v.get("admit_time"));
		ctx.put("insuranceType", v.get("insurance_type"));
		// 病情等级以当前病人台账为权威（refs 显式指定已先写 ctx）：
		// 共享 context 残留的是上一病人病情，换病人推更新不得串带；台账无值则清残留
		if (blank(str(r.get("dangerLevel")))) {
			ctx.put("dangerLevel", v.get("danger_level") == null ? "" : str(v.get("danger_level")));
		}
		if (v.get("patient_name") != null) {
			ctx.put("patientName", v.get("patient_name"));
		}
		if (v.get("gender") != null) {
			ctx.put("genderName", v.get("gender"));
		}
		if (v.get("age_text") != null) {
			ctx.put("ageText", v.get("age_text"));
		}
		if (v.get("phone") != null) {
			ctx.put("phone", v.get("phone"));
		}
		if (v.get("allergy_text") != null) {
			ctx.put("allergyText", v.get("allergy_text"));
		}
		if (v.get("medical_record_no") != null) {
			ctx.put("medicalRecordNo", v.get("medical_record_no"));
		}
		if (v.get("birth_date") != null) {
			ctx.put("birthDate", v.get("birth_date"));
		}
	}

	private Map<String, Object> admitVisit(Map<String, Object> ctx, Map<String, String> refs) {
		String tid = refs.get("patientTemplateId");
		if (!blank(tid)) {
			Map<String, Object> t = DemoCatalog.patient(tid.trim());
			if (t == null) {
				throw new IllegalArgumentException("未知病人模板: " + tid);
			}
			ctx.putAll(t);
			for (Map.Entry<String, Object> e : t.entrySet()) {
				store.putContext(e.getKey(), e.getValue());
			}
		}
		return visitMessage(ctx);
	}

	private static void putRef(Map<String, Object> ctx, Map<String, String> refs, String key) {
		String v = refs.get(key);
		if (!blank(v)) {
			ctx.put(key, v.trim());
		}
	}

	private static boolean blank(String s) {
		return s == null || s.isBlank();
	}

	/**
	 * 控制台时间入参归一：`datetime-local`（`2026-11-24T09:00`，无时区）或带偏移的 ISO → Instant 字符串。
	 * 解析不了就回落到默认值，不因手输格式问题把推送打挂。
	 */
	private static String instantText(String raw, String fallback) {
		String v = raw == null ? null : raw.trim();
		if (v == null || v.isEmpty()) {
			return fallback;
		}
		try {
			return java.time.OffsetDateTime.parse(v).toInstant().toString();
		} catch (RuntimeException ignored) {
			// 继续尝试无时区格式
		}
		try {
			return java.time.LocalDateTime.parse(v)
					.atZone(java.time.ZoneId.systemDefault())
					.toInstant()
					.toString();
		} catch (RuntimeException ignored) {
			return fallback;
		}
	}

	private Map<String, Object> order(Map<String, Object> ctx, NeusoftAction action, Map<String, String> refs) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("doctorCode", ctx.get("doctorCode"));
		m.put("doctorName", ctx.get("doctorName"));

		if (action == NeusoftAction.CREATE_ORDER) {
			String inp = firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo")));
			if (blank(inp)) {
				throw new IllegalArgumentException("请先选中一个在院病人再开医嘱");
			}
			if (his.findVisit(inp) == null && !blank(refs.get("inpatientNo"))) {
				throw new IllegalArgumentException("这个病人还没入院，请先到病人页新增入院");
			}
			String orderId = firstNonBlank(refs.get("orderId"));
			Map<String, Object> existed = blank(orderId) ? null : his.findOrder(orderId);
			Map<String, Object> tpl = DemoCatalog.order(refs.get("orderTemplateId"));
			if (existed != null) {
				inp = firstNonBlank(str(existed.get("inpatient_no")), inp);
				if (existed.get("item_name") != null) {
					tpl.put("itemName", existed.get("item_name"));
				}
				if (existed.get("item_code") != null) {
					tpl.put("itemCode", existed.get("item_code"));
				}
				if (existed.get("order_class") != null) {
					tpl.put("orderClass", existed.get("order_class"));
				}
			} else if (blank(orderId)) {
				orderId = "O" + System.currentTimeMillis();
			}
			store.putContext("orderId", orderId);
			store.putContext("inpatientNo", inp);
			m.put("inpatientNo", inp);
			m.put("orderId", orderId);
			m.put("orderClass", tpl.get("orderClass"));
			m.put("itemCode", tpl.get("itemCode"));
			m.put("itemName", tpl.get("itemName"));
			m.put("skinTestRequired", tpl.get("skinTestRequired"));
			m.put("dose", tpl.get("dose"));
			m.put("doseUnit", tpl.get("doseUnit"));
			m.put("freqCode", tpl.get("freqCode"));
			m.put("freqName", tpl.get("freqName"));
			m.put("routeCode", tpl.get("routeCode"));
			m.put("routeName", tpl.get("routeName"));
			m.put("usageText", tpl.get("usageText"));
			m.put("longTempFlag", tpl.get("longTempFlag"));
			putIfPresent(m, "barcode", str(tpl.get("barcode")));
			if (tpl.get("priorityCode") != null && !String.valueOf(tpl.get("priorityCode")).isBlank()) {
				m.put("priorityCode", String.valueOf(tpl.get("priorityCode")).trim().toUpperCase());
			}
			m.put("orderStatus", firstNonBlank(str(existed == null ? null : existed.get("order_status")), "NEW"));
			String now = Instant.now().toString();
			m.put("orderTime", now);
			m.put("startTime", now);
			putIfPresent(m, "pharmReviewStatus", firstNonBlank(refs.get("pharmReviewStatus")));
			if (existed == null && blank(refs.get("orderId"))) {
				fillComboLines(m, tpl);
			}
			return m;
		}

		String orderId = firstNonBlank(refs.get("orderId"), str(ctx.get("orderId")));
		if (blank(orderId)) {
			orderId = store.ensureOrderId();
		} else {
			orderId = orderId.trim();
			store.putContext("orderId", orderId);
		}
		m.put("orderId", orderId);

		Map<String, Object> existed = his.findOrder(orderId);
		if (existed != null) {
			m.put("inpatientNo", firstNonBlank(str(existed.get("inpatient_no")), str(ctx.get("inpatientNo"))));
			m.put("visitId", firstNonBlank(str(existed.get("visit_id")), str(ctx.get("visitId"))));
			m.put("orderClass", firstNonBlank(str(existed.get("order_class")), "DRUG"));
			m.put("itemCode", existed.get("item_code"));
			m.put("itemName", existed.get("item_name"));
		} else {
			m.put("orderClass", "DRUG");
			m.put("itemCode", "YP_QMS");
			m.put("itemName", "青霉素皮试");
		}

		if (action == NeusoftAction.UPDATE_ORDER) {
			// 联调用：在原医嘱上改成另一药，方便测护理重审
			m.put("itemCode", "YP_NS");
			m.put("itemName", "0.9%氯化钠注射液");
			m.put("skinTestRequired", false);
			m.put("dose", "100");
			m.put("doseUnit", "ml");
			m.put("freqCode", "QD");
			m.put("freqName", "每日一次");
			m.put("routeCode", "IVGTT");
			m.put("routeName", "静脉滴注");
			m.put("usageText", "静滴 100ml");
			// 造数用：显式 status 可推 VERIFIED 等中间业务态，不传仍为 NEW。
			m.put("orderStatus", firstNonBlank(str(refs.get("status")), "NEW"));
			m.put("longTempFlag", DemoCatalog.longTempFlag("QD"));
			// 开立时间保留原值；无账本记录时用当前时刻
			m.put("orderTime", firstNonBlank(str(existed == null ? null : existed.get("order_time")), Instant.now().toString()));
		} else if (action == NeusoftAction.STOP_ORDER) {
			m.put("orderStatus", "STOPPED");
			putOrderSnapshotFromExisted(m, existed);
			expandComboOrders(m, existed, "STOPPED");
		} else {
			m.put("orderStatus", "CANCELLED");
			putOrderSnapshotFromExisted(m, existed);
			expandComboOrders(m, existed, "CANCELLED");
		}
		return m;
	}

	/**
	 * 停/作废推护理：须带齐开立快照（剂量/途径/成组等），否则护理 upsert 会把列冲成空，
	 * 成组号丢失后同组其它药看起来「没了」。
	 */
	private static void putOrderSnapshotFromExisted(Map<String, Object> m, Map<String, Object> existed) {
		if (existed == null) {
			m.put("longTempFlag", "TEMP");
			m.put("orderTime", Instant.now().toString());
			return;
		}
		String lt = firstNonBlank(
				str(existed.get("long_temp_flag")),
				DemoCatalog.longTempFlag(str(existed.get("freq_code"))));
		m.put("longTempFlag", blank(lt) ? "TEMP" : lt);
		m.put("orderTime", firstNonBlank(str(existed.get("order_time")), Instant.now().toString()));
		putIfPresent(m, "dose", str(existed.get("dose")));
		putIfPresent(m, "doseUnit", str(existed.get("dose_unit")));
		putIfPresent(m, "freqCode", str(existed.get("freq_code")));
		putIfPresent(m, "freqName", str(existed.get("freq_name")));
		putIfPresent(m, "routeCode", str(existed.get("route_code")));
		putIfPresent(m, "routeName", str(existed.get("route_name")));
		putIfPresent(m, "comboNo", str(existed.get("combo_no")));
		Object seq = existed.get("combo_seq");
		if (seq != null) {
			m.put("comboSeq", seq);
		}
		putIfPresent(m, "recipeNo", str(existed.get("recipe_no")));
		putIfPresent(m, "recipeSeq", str(existed.get("recipe_seq")));
		putIfPresent(m, "startTime", str(existed.get("start_time")));
		putIfPresent(m, "priorityCode", str(existed.get("priority_code")));
		Object skin = existed.get("skin_test_required");
		if (skin != null) {
			m.put("skinTestRequired", truthy(skin));
		}
		Object solvent = existed.get("is_solvent");
		if (solvent != null) {
			m.put("solvent", truthy(solvent));
		}
	}

	/** 成组停/作废：同 combo 各行一并推（护理侧仍按行 upsert）。 */
	private void expandComboOrders(Map<String, Object> m, Map<String, Object> existed, String status) {
		if (existed == null) {
			return;
		}
		String combo = str(existed.get("combo_no"));
		String orderId = str(existed.get("order_id"));
		List<Map<String, Object>> siblings = his.listOrdersByCombo(combo, orderId);
		if (siblings.size() <= 1) {
			return;
		}
		List<Map<String, Object>> orders = new ArrayList<>();
		for (Map<String, Object> sib : siblings) {
			Map<String, Object> line = new LinkedHashMap<>(m);
			line.put("orderId", sib.get("order_id"));
			line.put("itemCode", sib.get("item_code"));
			line.put("itemName", sib.get("item_name"));
			line.put("orderStatus", status);
			putOrderSnapshotFromExisted(line, sib);
			orders.add(line);
		}
		m.put("orders", orders);
		Map<String, Object> first = orders.get(0);
		m.put("orderId", first.get("orderId"));
		store.putContext("orderId", String.valueOf(first.get("orderId")));
	}

	@SuppressWarnings("unchecked")
	private void fillComboLines(Map<String, Object> m, Map<String, Object> tpl) {
		Object linesObj = tpl.get("lines");
		if (!(linesObj instanceof List<?> lines) || lines.isEmpty()) {
			return;
		}
		long base = System.currentTimeMillis();
		String comboNo = "C" + base;
		String recipeNo = "R" + base;
		List<Map<String, Object>> orders = new ArrayList<>();
		int seq = 1;
		for (Object o : lines) {
			if (!(o instanceof Map<?, ?> lm)) {
				continue;
			}
			Map<String, Object> line = new LinkedHashMap<>(m);
			lm.forEach((k, v) -> line.put(String.valueOf(k), v));
			line.put("orderId", "O" + base + "-" + seq);
			line.put("comboNo", comboNo);
			line.put("comboSeq", seq);
			line.put("recipeNo", recipeNo);
			line.put("recipeSeq", String.valueOf(seq));
			orders.add(line);
			seq++;
		}
		if (orders.isEmpty()) {
			return;
		}
		Map<String, Object> first = orders.get(0);
		m.putAll(first);
		m.put("orders", orders);
		store.putContext("orderId", String.valueOf(first.get("orderId")));
	}

	private Map<String, Object> execForm(Map<String, Object> ctx, NeusoftAction action, Map<String, String> refs) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));

		if (action == NeusoftAction.CANCEL_ORDER_EXECUTE_FORM) {
			String planId = firstNonBlank(refs.get("execPlanId"), str(ctx.get("execPlanId")));
			if (blank(planId)) {
				throw new IllegalArgumentException("作废执行单须指定 execPlanId");
			}
			Map<String, Object> plan = his.findExecPlan(planId);
			String orderId = plan == null ? firstNonBlank(refs.get("orderId"), str(ctx.get("orderId")))
					: firstNonBlank(str(plan.get("order_id")), refs.get("orderId"));
			Map<String, Object> order = blank(orderId) ? null : his.findOrder(orderId);
			String itemName = plan == null ? "青霉素皮试" : firstNonBlank(str(plan.get("item_name")), "青霉素皮试");
			String barcode = plan == null ? "BC" + planId : firstNonBlank(str(plan.get("barcode")), "BC" + planId);
			String routeCode = firstNonBlank(str(order == null ? null : order.get("route_code")));
			String routeName = firstNonBlank(str(order == null ? null : order.get("route_name")));
			String longTemp = firstNonBlank(
					str(order == null ? null : order.get("long_temp_flag")),
					DemoCatalog.longTempFlag(str(order == null ? null : order.get("freq_code"))));
			m.put("orderId", orderId);
			m.put("execPlanId", planId);
			m.put("barcode", barcode);
			m.put("itemName", itemName);
			m.put("plannedExecTime", plan == null ? null : plan.get("planned_exec_time"));
			putIfPresent(m, "routeCode", routeCode);
			putIfPresent(m, "routeName", routeName);
			putIfPresent(m, "longTempFlag", longTemp);
			Map<String, Object> planRow = new LinkedHashMap<>();
			planRow.put("execPlanId", planId);
			planRow.put("orderId", orderId == null ? "" : orderId);
			planRow.put("barcode", barcode);
			planRow.put("itemName", itemName);
			planRow.put("execStatus", "CANCELLED");
			putIfPresent(planRow, "routeCode", routeCode);
			putIfPresent(planRow, "routeName", routeName);
			putIfPresent(planRow, "longTempFlag", longTemp);
			if (plan != null && plan.get("planned_exec_time") != null) {
				planRow.put("plannedExecTime", plan.get("planned_exec_time"));
			}
			Object inp = m.get("inpatientNo");
			if (inp != null && !String.valueOf(inp).isBlank()) {
				planRow.put("inpatientNo", inp);
			}
			m.put("plans", List.of(planRow));
			return m;
		}

		String orderId = firstNonBlank(refs.get("orderId"), str(ctx.get("orderId")));
		if (blank(orderId)) {
			throw new IllegalArgumentException("开执行单须指定医嘱");
		}
		orderId = orderId.trim();
		Map<String, Object> order = requireApprovedOrder(orderId, "不能开执行单");
		if (isSolventOrder(order)) {
			throw new IllegalArgumentException("溶媒行不开执行单（仅开立/发药核对；执行档由非溶媒行承担）");
		}
		String itemName = firstNonBlank(str(order.get("item_name")), "青霉素皮试");
		String itemCode = firstNonBlank(str(order.get("item_code")), "YP_QMS");
		String routeCode = firstNonBlank(str(order.get("route_code")));
		String routeName = firstNonBlank(str(order.get("route_name")));
		String longTemp = firstNonBlank(
				str(order.get("long_temp_flag")),
				DemoCatalog.longTempFlag(str(order.get("freq_code"))));
		if (blank(longTemp)) {
			longTemp = "TEMP";
		}
		String comboNo = firstNonBlank(str(order.get("combo_no")), refs.get("comboNo"));
		String priorityCode = firstNonBlank(
				refs.get("priorityCode"),
				str(order.get("priority_code")));
		if (!blank(priorityCode)) {
			priorityCode = priorityCode.trim().toUpperCase();
		}
		boolean omitBarcode = "true".equalsIgnoreCase(firstNonBlank(refs.get("omitBarcode"), "false"));
		m.put("inpatientNo", firstNonBlank(str(order.get("inpatient_no")), str(ctx.get("inpatientNo"))));
		m.put("visitId", firstNonBlank(str(order.get("visit_id")), str(ctx.get("visitId"))));
		String planId = firstNonBlank(refs.get("execPlanId"));
		if (blank(planId)) {
			planId = "EP" + System.currentTimeMillis();
		} else {
			planId = planId.trim();
		}
		store.putContext("orderId", orderId);
		store.putContext("execPlanId", planId);
		m.put("orderId", orderId);
		m.put("execPlanId", planId);
		// 成组静滴：同 comboNo 共用一个袋码（一袋一签）；无组仍按执行单号造码
		// 护理治疗类仅用医嘱自带物品码（有码→CARE_OP_SCAN，无码→CARE_OP），不造码
		String oc = str(order.get("order_class"));
		boolean isCare = oc != null && (oc.trim().equalsIgnoreCase("CARE")
				|| oc.trim().equalsIgnoreCase("CARE_OP") || oc.trim().equalsIgnoreCase("CARE_OP_SCAN"));
		String barcode = omitBarcode ? null
				: isCare ? str(order.get("barcode"))
				: firstNonBlank(str(order.get("barcode")), resolveExecBagBarcode(order, comboNo, planId, refs));
		putIfPresent(m, "barcode", barcode);
		m.put("itemCode", itemCode);
		m.put("itemName", itemName);
		putIfPresent(m, "routeCode", routeCode);
		putIfPresent(m, "routeName", routeName);
		m.put("longTempFlag", longTemp);
		putIfPresent(m, "comboNo", comboNo);
		putIfPresent(m, "priorityCode", priorityCode);
		boolean skinRequired = truthy(order.get("skin_test_required"));
		m.put("skinTestRequired", skinRequired);
		String planned = instantText(refs.get("plannedExecTime"), Instant.now().toString());
		m.put("plannedExecTime", planned);
		String orderClass = firstNonBlank(str(order.get("order_class")), "DRUG");
		// 标本类型为属性（血/尿/痰…），检验执行单携带供护理采集页提示用对容器；非类别
		String specimenType = "LAB".equalsIgnoreCase(orderClass.trim()) ? "血清" : null;
		putIfPresent(m, "specimenType", specimenType);
		Map<String, Object> planRow = new LinkedHashMap<>();
		planRow.put("execPlanId", planId);
		planRow.put("orderId", orderId);
		putIfPresent(planRow, "barcode", barcode);
		planRow.put("itemName", itemName);
		planRow.put("itemCode", itemCode);
		planRow.put("orderClass", orderClass);
		putIfPresent(planRow, "specimenType", specimenType);
		planRow.put("plannedExecTime", planned);
		planRow.put("execStatus", "PENDING");
		planRow.put("longTempFlag", longTemp);
		planRow.put("skinTestRequired", skinRequired);
		putIfPresent(planRow, "routeCode", routeCode);
		putIfPresent(planRow, "routeName", routeName);
		putIfPresent(planRow, "comboNo", comboNo);
		putIfPresent(planRow, "priorityCode", priorityCode);
		Object inp = m.get("inpatientNo");
		if (inp != null && !String.valueOf(inp).isBlank()) {
			planRow.put("inpatientNo", inp);
		}
		m.put("plans", List.of(planRow));
		m.put("orderClass", orderClass);
		return m;
	}

	private Map<String, Object> bloodIssue(Map<String, Object> ctx, Map<String, String> refs) {
		String applyNo = firstNonBlank(refs.get("applyNo"), str(ctx.get("applyNo")));
		if (blank(applyNo)) {
			throw new IllegalArgumentException("发血须指定用血申请号 applyNo（先开申请→核准→配血）");
		}
		Map<String, Object> apply = his.findBloodApply(applyNo);
		if (apply == null) {
			throw new IllegalArgumentException("用血申请不存在：" + applyNo);
		}
		String status = str(apply.get("status"));
		// 同一申请可分批发多个血袋：首次发血后申请进入 ISSUED，后续袋仍允许继续发。
		boolean issuedOk = "CROSSMATCHED".equalsIgnoreCase(status == null ? "" : status.trim())
				|| "ISSUED".equalsIgnoreCase(status == null ? "" : status.trim());
		if (!issuedOk) {
			throw new IllegalArgumentException("发血前须完成配血（当前申请状态：" + (status == null ? "空" : status) + "）");
		}
		String inp = firstNonBlank(
				str(apply.get("inpatient_no")),
				refs.get("inpatientNo"),
				str(ctx.get("inpatientNo")));
		if (blank(inp)) {
			throw new IllegalArgumentException("发血须指定在院病人");
		}
		if (his.findVisit(inp) == null) {
			throw new IllegalArgumentException("这个病人还没入院，请先入院再发血");
		}
		Map<String, Object> tpl = DemoCatalog.bloodIssue();
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", firstNonBlank(refs.get("patientId"), str(ctx.get("patientId"))));
		m.put("visitId", firstNonBlank(refs.get("visitId"), str(ctx.get("visitId"))));
		m.put("inpatientNo", inp);
		m.put("wardCode", firstNonBlank(refs.get("wardCode"), str(ctx.get("wardCode"))));
		String bagNo = firstNonBlank(refs.get("bagNo"), str(tpl.get("bagNo")));
		m.put("bagNo", bagNo);
		// 成分取自已配血申请；护理现行字段 productName 必填
		String productName = firstNonBlank(refs.get("productName"), str(apply.get("product_name")));
		if (blank(productName)) {
			throw new IllegalArgumentException("发血须带 productName（申请缺少成分名）");
		}
		m.put("productName", productName);
		putIfPresent(m, "productCode", firstNonBlank(refs.get("productCode"), str(apply.get("product_code"))));
		putIfPresent(m, "bloodType", firstNonBlank(refs.get("bloodType"), str(apply.get("blood_type"))));
		putIfPresent(m, "rh", firstNonBlank(refs.get("rh"), str(apply.get("rh"))));
		putIfPresent(m, "volumeText", firstNonBlank(refs.get("volumeText"), str(apply.get("volume_text"))));
		String issueId = firstNonBlank(refs.get("hisIssueId"), "ISS" + System.currentTimeMillis());
		m.put("hisIssueId", issueId);
		m.put("applyNo", applyNo.trim());
		store.putContext("inpatientNo", inp);
		store.putContext("bagNo", bagNo);
		store.putContext("hisIssueId", issueId);
		store.putContext("applyNo", applyNo.trim());
		return m;
	}

	/** 联调下发输血任务：只带袋码与计划输血时间。 */
	private Map<String, Object> bloodTask(Map<String, Object> ctx, Map<String, String> refs) {
		String bagNo = firstNonBlank(refs.get("bagNo"), str(ctx.get("bagNo")));
		if (blank(bagNo)) {
			throw new IllegalArgumentException("下发输血任务须指定 bagNo");
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("inpatientNo", firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo"))));
		m.put("bagNo", bagNo);
		m.put("taskNo", firstNonBlank(refs.get("taskNo"), "BT" + System.currentTimeMillis()));
		m.put("transfusionTime", firstNonBlank(refs.get("transfusionTime"), java.time.Instant.now().toString()));
		return m;
	}

	private static void putIfPresent(Map<String, Object> m, String key, String value) {
		if (!blank(value)) {
			m.put(key, value);
		}
	}

	private Map<String, Object> reviewAck(Map<String, Object> ctx) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("orderId", ctx.get("orderId"));
		m.put("intent", "ORDER_REVIEW");
		m.put("outcome", Map.of(
				"statusCode", "APPROVED",
				"statusName", "已审核"
		));
		return m;
	}

	private Map<String, Object> execEvent(Map<String, Object> ctx) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("orderId", ctx.get("orderId"));
		m.put("execPlanId", ctx.get("execPlanId"));
		m.put("execStatus", "DONE");
		m.put("execNurseCode", "N2001");
		m.put("execNurseName", "赵护士");
		return m;
	}

	/**
	 * 成组：复用同 combo 已有开放执行单袋码；否则 BAG+comboNo。
	 * 非成组：BC+execPlanId。
	 */
	private String resolveExecBagBarcode(
			Map<String, Object> order, String comboNo, String planId, Map<String, String> refs) {
		String forced = firstNonBlank(refs.get("barcode"));
		if (!blank(forced)) {
			return forced.trim();
		}
		if (!blank(comboNo)) {
			String shared = findOpenComboBarcode(str(order.get("inpatient_no")), comboNo.trim());
			if (!blank(shared)) {
				return shared.trim();
			}
			String sanitized = comboNo.trim().replaceAll("[^A-Za-z0-9_-]", "");
			return "BAG" + (blank(sanitized) ? planId : sanitized);
		}
		return "BC" + planId;
	}

	/** 同病人同 combo 下任一开放执行单已有条码则返回（成组一袋一码）。 */
	private String findOpenComboBarcode(String inpatientNo, String comboNo) {
		if (blank(inpatientNo) || blank(comboNo)) {
			return null;
		}
		for (Map<String, Object> o : his.listOrders(inpatientNo.trim())) {
			String cn = str(o.get("combo_no"));
			if (cn == null || !comboNo.equalsIgnoreCase(cn.trim())) {
				continue;
			}
			String oid = str(o.get("order_id"));
			if (blank(oid)) {
				continue;
			}
			for (Map<String, Object> p : his.listExecPlansByOrder(oid.trim())) {
				String st = str(p.get("exec_status"));
				if (st != null && (st.equalsIgnoreCase("CANCELLED") || st.equalsIgnoreCase("CANCEL"))) {
					continue;
				}
				String bc = str(p.get("barcode"));
				if (!blank(bc)) {
					return bc.trim();
				}
			}
		}
		return null;
	}

	/**
	 * 优先 refs.barcode → 开放执行单条码；溶媒无执行单则独立药码；退药可回落到原发药单条码。
	/** 演示账本溶媒标记（护理不消费；只影响 mock 是否推执行单）。 */
	static boolean isSolventOrder(Map<String, Object> order) {
		if (order == null) {
			return false;
		}
		Object v = order.get("is_solvent");
		if (v == null) {
			v = order.get("solvent");
		}
		if (v == null) {
			v = order.get("isSolvent");
		}
		if (v instanceof Boolean b) {
			return b;
		}
		if (v instanceof Number n) {
			return n.intValue() != 0;
		}
		String s = str(v);
		if (s == null || s.isBlank()) {
			return false;
		}
		String u = s.trim().toUpperCase();
		return "1".equals(u) || "Y".equals(u) || "YES".equals(u) || "TRUE".equals(u);
	}
	private Map<String, Object> requireApprovedOrder(String orderId, String denyTail) {
		Map<String, Object> order = his.findOrder(orderId);
		if (order == null) {
			throw new IllegalArgumentException("找不到医嘱 " + orderId);
		}
		String review = str(order.get("review_status"));
		if (review == null || !"APPROVED".equalsIgnoreCase(review.trim())) {
			throw new IllegalArgumentException("医嘱未审核通过，" + denyTail);
		}
		return order;
	}

	private static String str(Object o) {
		return o == null ? null : String.valueOf(o);
	}

	private static String firstNonBlank(String... values) {
		if (values == null) {
			return null;
		}
		for (String v : values) {
			if (!blank(v)) {
				return v.trim();
			}
		}
		return null;
	}

	private Map<String, Object> labRequest(Map<String, Object> ctx) {
		String applyNo = "LAB" + System.currentTimeMillis();
		store.putContext("labApplyNo", applyNo);
		Map<String, Object> m = visitMessage(ctx);
		m.put("requestId", applyNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("itemCode", "K");
		m.put("itemName", "血钾");
		m.put("status", "PENDING");
		m.put("barcode", "BCLAB" + applyNo);
		m.put("plannedExecTime", Instant.now().toString());
		// 携带对应已开检验医嘱号（按 itemCode 匹配）：护理侧回写 apply_no 建立状态展示关联
		String orderId = matchOrderId(ctx, "K");
		if (!blank(orderId)) {
			m.put("orderId", orderId);
		}
		return m;
	}

	/** 演示服务根地址（scheme://host:port），由影像基址截去路径得到；供报告资源URL拼接。 */
	private String serverRoot() {
		String base = props.getImageBaseUrl();
		int idx = base.indexOf("://");
		if (idx < 0) {
			return base;
		}
		int slash = base.indexOf('/', idx + 3);
		return slash < 0 ? base : base.substring(0, slash);
	}

	/** 按 itemCode 匹配该病人已开医嘱号（申请→医嘱关联）；取最新一条（order_id 时间戳后缀最大），避免台账跨运行累积的旧单。 */
	private String matchOrderId(Map<String, Object> ctx, String itemCode) {
		String inp = str(ctx.get("inpatientNo"));
		if (blank(inp) || blank(itemCode)) {
			return null;
		}
		String best = null;
		for (Map<String, Object> o : his.listOrders(inp)) {
			if (itemCode.equalsIgnoreCase(str(o.get("item_code")))) {
				String oid = str(o.get("order_id"));
				if (best == null || oid.compareTo(best) > 0) {
					best = oid;
				}
			}
		}
		return best;
	}

	private Map<String, Object> specimen(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		String applyNo = firstNonBlank(str(store.contextSnapshot().get("labApplyNo")), "LAB" + System.currentTimeMillis());
		String specimenId = "SP" + System.currentTimeMillis();
		m.put("specimenId", specimenId);
		m.put("requestId", applyNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("itemName", "血清");
		m.put("barcode", "BCSP" + specimenId);
		m.put("status", "PENDING");
		return m;
	}

	private Map<String, Object> labCrisis(Map<String, Object> ctx, NeusoftAction action) {
		// 每次推危急值生成新 criticalId（不复用 ctx，避免多次推送幂等跳过）；refs 显式指定除外
		String cid = "CR" + System.currentTimeMillis();
		store.putContext("criticalId", cid);
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("criticalId", cid);
		m.put("itemName", "血钾");
		m.put("resultValue", "6.8");
		m.put("unit", "mmol/L");
		m.put("reportTime", Instant.now().toString());
		if (action == NeusoftAction.CREATE_LAB_CRISIS_DEAL) {
			m.put("dealResult", "已处理");
			m.put("ackNurseCode", "N2001");
		}
		return m;
	}

	private Map<String, Object> labReport(Map<String, Object> ctx, Map<String, String> refs) {
		Map<String, Object> tpl = DemoCatalog.labReport(firstNonBlank(refs.get("reportTemplateId"), str(ctx.get("reportTemplateId"))));
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("reportId", "LR" + System.currentTimeMillis());
		m.put("applyNo", firstNonBlank(str(store.contextSnapshot().get("labApplyNo")), "LAB" + System.currentTimeMillis()));
		m.put("hisOrderId", firstNonBlank(str(ctx.get("orderId"))));
		m.put("reportTime", Instant.now().toString());
		m.put("labDoctorId", "D1001");
		m.put("labDoctorName", "钱医生");
		m.put("sourceSystem", "LIS");
		m.put("sourceUrl", serverRoot() + "/lis/demo-report.pdf");
		m.put("items", tpl.get("items"));
		return m;
	}

	private Map<String, Object> examRequest(Map<String, Object> ctx) {
		String applyNo = "EX" + System.currentTimeMillis();
		store.putContext("examApplyNo", applyNo);
		Map<String, Object> m = visitMessage(ctx);
		m.put("requestId", applyNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("itemCode", "CT_CHEST");
		m.put("itemName", "胸部CT");
		m.put("status", "PENDING");
		m.put("plannedExecTime", Instant.now().toString());
		// 携带对应已开检查医嘱号（按 itemCode 匹配）：护理侧回写 apply_no 建立状态展示关联
		String orderId = matchOrderId(ctx, "CT_CHEST");
		if (!blank(orderId)) {
			m.put("orderId", orderId);
		}
		return m;
	}

	/**
	 * 检查申请单状态变更（CU0056 / HIRP012）。requestNo 取 refs 或上下文 examApplyNo；
	 * eventTypeCode 取 refs（默认 063 正在检查），演示可推 004 预约/023 出报告等。
	 */
	private Map<String, Object> examRequestStatus(Map<String, Object> ctx, Map<String, String> refs) {
		String requestNo = firstNonBlank(refs.get("requestNo"), str(store.contextSnapshot().get("examApplyNo")));
		if (blank(requestNo)) {
			throw new IllegalArgumentException("检查状态变更须先开检查申请（或指定 requestNo）");
		}
		String code = firstNonBlank(refs.get("eventTypeCode"), "063");
		Map<String, Object> m = visitMessage(ctx);
		m.put("requestNo", requestNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("eventTypeCode", code);
		m.put("eventTypeName", examStatusName(code));
		m.put("eventTime", Instant.now().toString());
		return m;
	}

	private String examStatusName(String code) {
		return switch (code == null ? "" : code.trim()) {
			case "004" -> "预约完成/分诊";
			case "005" -> "叫号";
			case "063" -> "正在检查";
			case "007" -> "检查完成";
			case "023" -> "出报告";
			case "022" -> "取消分诊";
			case "101" -> "患者暂离";
			case "102" -> "患者回病区";
			default -> "状态变更";
		};
	}

	/** 标本事件（LI0038 / HIRP011）：requestNo 取上下文 labApplyNo，eventTypeCode 默认 013 采集。 */
	private Map<String, Object> specimenEvent(Map<String, Object> ctx, Map<String, String> refs) {
		String requestNo = firstNonBlank(refs.get("requestNo"), str(store.contextSnapshot().get("labApplyNo")));
		if (blank(requestNo)) {
			throw new IllegalArgumentException("标本事件须先开检验申请（或指定 requestNo）");
		}
		String code = firstNonBlank(refs.get("eventTypeCode"), "013");
		Map<String, Object> m = visitMessage(ctx);
		m.put("requestNo", requestNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("barNo", firstNonBlank(refs.get("barNo"), "BCLAB" + requestNo));
		m.put("eventTypeCode", code);
		m.put("eventTime", Instant.now().toString());
		return m;
	}

	/** 检验报告状态（HIRP003）：requestNo 取上下文 labApplyNo，eventTypeCode 默认 01 已审核。 */
	private Map<String, Object> labReportStatus(Map<String, Object> ctx, Map<String, String> refs) {
		String requestNo = firstNonBlank(refs.get("requestNo"), str(store.contextSnapshot().get("labApplyNo")));
		if (blank(requestNo)) {
			throw new IllegalArgumentException("检验报告状态须先开检验申请（或指定 requestNo）");
		}
		String code = firstNonBlank(refs.get("eventTypeCode"), "01");
		Map<String, Object> m = visitMessage(ctx);
		m.put("requestNo", requestNo);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("eventTypeCode", code);
		m.put("eventTypeName", "01".equals(code) ? "已审核" : "03".equals(code) ? "撤销审核" : "未审核");
		m.put("eventTime", Instant.now().toString());
		return m;
	}

	/** 危急值作废（LI0041）：criticalId 取 refs 或上下文，取消对应开放通知任务。 */
	private Map<String, Object> crisisCancel(Map<String, Object> ctx, Map<String, String> refs) {
		String cid = firstNonBlank(refs.get("criticalId"), str(store.contextSnapshot().get("criticalId")));
		if (blank(cid)) {
			throw new IllegalArgumentException("危急值作废须先推危急值（或指定 criticalId）");
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("criticalId", cid);
		return m;
	}

	private Map<String, Object> examCrisis(Map<String, Object> ctx, NeusoftAction action) {
		Map<String, Object> m = examRequest(ctx);
		m.put("criticalId", "ECR" + System.currentTimeMillis());
		m.put("resultValue", "占位性病变");
		m.put("reportTime", Instant.now().toString());
		if (action == NeusoftAction.CREATE_EXAMINATION_CRISIS_DEAL) {
			m.put("dealResult", "已处理");
		}
		return m;
	}

	private Map<String, Object> examReport(Map<String, Object> ctx, Map<String, String> refs) {
		Map<String, Object> tpl = DemoCatalog.examReport(firstNonBlank(refs.get("reportTemplateId"), str(ctx.get("reportTemplateId"))));
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("reportId", "ER" + System.currentTimeMillis());
		m.put("applyNo", firstNonBlank(str(store.contextSnapshot().get("examApplyNo")), "EX" + System.currentTimeMillis()));
		m.put("examCode", tpl.get("examCode"));
		m.put("examName", tpl.get("examName"));
		m.put("findings", tpl.get("findings"));
		m.put("conclusion", tpl.get("conclusion"));
		m.put("reportTime", Instant.now().toString());
		m.put("reportDoctorId", "D1001");
		m.put("reportDoctorName", "钱医生");
		m.put("sourceSystem", "PACS");
		// 指向托管的演示PACS多图查看器（一次检查多张图像）；CT→CT序列，其余→X光序列
		String series = "CT_CHEST".equalsIgnoreCase(str(tpl.get("examCode"))) ? "ct" : "xray";
		m.put("reportImageUrl", props.getImageBaseUrl() + "/viewer.html?type=" + series + "&report=" + m.get("reportId"));
		m.put("imageNo", "IMG" + m.get("reportId"));
		return m;
	}

	private Map<String, Object> allergy(Map<String, Object> ctx, Map<String, String> refs) {
		Map<String, Object> tpl = DemoCatalog.allergy(firstNonBlank(refs.get("allergyTemplateId"), str(ctx.get("allergyTemplateId"))));
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("patientId", ctx.get("patientId"));
		m.put("visitId", ctx.get("visitId"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("medicalRecordNo", ctx.get("medicalRecordNo"));
		String code = firstNonBlank(refs.get("allergenCode"), str(tpl.get("allergenCode")));
		if (blank(code)) {
			throw new IllegalArgumentException("过敏须带 allergenCode");
		}
		m.put("allergenCode", code);
		m.put("allergenName", firstNonBlank(refs.get("allergenName"), str(tpl.get("allergenName")), code));
		m.put("reaction", firstNonBlank(refs.get("reaction"), str(tpl.get("reaction"))));
		m.put("allergyText", m.get("allergenName"));
		// 作废：op=CANCEL 或 active=false
		String op = firstNonBlank(refs.get("op"));
		if ("CANCEL".equalsIgnoreCase(op) || "false".equalsIgnoreCase(refs.get("active"))) {
			m.put("op", "CANCEL");
			m.put("active", false);
		} else {
			m.put("op", "UPSERT");
			m.put("active", true);
		}
		return m;
	}

	private Map<String, Object> diagnosis(Map<String, Object> ctx) {
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", ctx.get("inpatientNo"));
		m.put("diagnosisCode", "J18.900");
		m.put("diagnosis", "社区获得性肺炎");
		m.put("diagnosisType", "MAIN");
		return m;
	}

	private Map<String, Object> nurseTask(Map<String, Object> ctx, Map<String, String> refs) {
		String inp = firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo")));
		if (blank(inp)) {
			throw new IllegalArgumentException("HIS 下发任务须指定在院病人");
		}
		if (his.findVisit(inp) == null) {
			throw new IllegalArgumentException("这个病人还没入院，请先入院再下发任务");
		}
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", inp);
		m.put("taskId", firstNonBlank(refs.get("taskId"), "NT" + System.currentTimeMillis()));
		m.put("title", firstNonBlank(refs.get("taskTitle"), "HIS 下发任务（演示）"));
		m.put("content", firstNonBlank(refs.get("taskContent"), ""));
		m.put("plannedTime", Instant.now().plusSeconds(3600).toString());
		return m;
	}

	/** 康复计划通知（CUSTOM 长尾）：noticeId=厂家业务唯一号，planName/content 供护理规则 obj.*。 */
	private Map<String, Object> rehabNotice(Map<String, Object> ctx, Map<String, String> refs) {
		String inp = firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo")));
		if (blank(inp)) {
			throw new IllegalArgumentException("康复通知须指定在院病人");
		}
		if (his.findVisit(inp) == null) {
			throw new IllegalArgumentException("这个病人还没入院，请先入院再推康复通知");
		}
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", inp);
		m.put("noticeId", firstNonBlank(refs.get("noticeId"), "RN" + System.currentTimeMillis()));
		m.put("planName", firstNonBlank(refs.get("planName"), "术后康复计划"));
		m.put("content", firstNonBlank(refs.get("content"), "术后康复训练通知（演示）"));
		return m;
	}

	private Map<String, Object> surgery(Map<String, Object> ctx, NeusoftAction action, Map<String, String> refs) {
		String inp = firstNonBlank(refs.get("inpatientNo"), str(ctx.get("inpatientNo")));
		if (blank(inp)) {
			throw new IllegalArgumentException("手术安排须指定在院病人");
		}
		if (his.findVisit(inp) == null) {
			throw new IllegalArgumentException("这个病人还没入院，请先入院再推手术");
		}
		Map<String, Object> m = visitMessage(ctx);
		m.put("inpatientNo", inp);
		if (action == NeusoftAction.CREATE_OPERATION_PLAN) {
			Map<String, Object> tpl = DemoCatalog.surgeryById(refs.get("surgeryTemplateId"));
			// 造数用：显式传 surgeryId/status 可对同一台手术重推「手术中/完成」，
			// 不传时保持模拟器原行为（新 id + SCHEDULED）。
			String surgeryId = firstNonBlank(str(refs.get("surgeryId")), "SU" + System.currentTimeMillis());
			m.put("surgeryId", surgeryId);
			m.put("surgeryName", firstNonBlank(str(tpl.get("surgeryName")), "阑尾切除术"));
			m.put("status", firstNonBlank(str(refs.get("status")), "SCHEDULED"));
			m.put(
					"scheduledTime",
					instantText(refs.get("scheduledTime"), Instant.now().plusSeconds(24 * 3600).toString()));
			m.put("orName", firstNonBlank(str(tpl.get("orName")), "手术室1"));
			m.put(
					"surgeonName",
					firstNonBlank(str(tpl.get("surgeonName")), str(ctx.get("doctorName")), "张医生"));
			m.put("preOpPrep", firstNonBlank(str(tpl.get("preOpPrep")), "禁食禁饮、备皮、术前评估"));
			return m;
		}
		String surgeryId = firstNonBlank(refs.get("surgeryId"));
		Map<String, Object> existed = null;
		if (!blank(surgeryId)) {
			existed = his.findSurgery(surgeryId);
		}
		if (existed == null) {
			existed = his.findLatestOpenSurgery(inp);
		}
		if (existed == null) {
			// 无账本时仍产出取消报文（预览）；真正推送请先推手术安排
			m.put("surgeryId", firstNonBlank(surgeryId, "SU0"));
			m.put("surgeryName", "阑尾切除术");
			m.put("status", "CANCELLED");
			return m;
		}
		m.put("surgeryId", existed.get("surgery_id"));
		m.put("surgeryName", existed.get("surgery_name"));
		m.put("status", "CANCELLED");
		m.put("scheduledTime", existed.get("scheduled_time"));
		m.put("orName", existed.get("or_name"));
		m.put("surgeonName", existed.get("surgeon_name"));
		return m;
	}

	private static boolean truthy(Object v) {
		if (v instanceof Boolean b) {
			return b;
		}
		if (v instanceof Number n) {
			return n.intValue() != 0;
		}
		if (v == null) {
			return false;
		}
		String s = String.valueOf(v).trim();
		return "true".equalsIgnoreCase(s) || "1".equals(s) || "Y".equalsIgnoreCase(s);
	}
}
