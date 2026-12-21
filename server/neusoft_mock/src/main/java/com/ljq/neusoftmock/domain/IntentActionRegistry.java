package com.ljq.neusoftmock.domain;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模拟器侧标准动作注册中心：内置当前厂家映射所需种子，运行时可新增 / 覆盖 / 下线。
 * 与护理侧 his-api 的 IntegrationRegistry 保持同一套 code 与分类口径。
 */
public final class IntentActionRegistry {
	private static final Map<String, IntentAction> ACTIONS = new ConcurrentHashMap<>();

	static {
		seedBuiltIns();
	}

	private IntentActionRegistry() {}

	private static String key(String code) {
		return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
	}

	public static IntentAction register(IntentAction action) {
		IntentAction normalized = new IntentAction(
				key(action.code()), action.category(), action.directions(),
				action.requiredFields(), action.description(), action.builtIn());
		ACTIONS.put(normalized.code(), normalized);
		return normalized;
	}

	public static IntentAction unregister(String code) {
		return ACTIONS.remove(key(code));
	}

	public static IntentAction find(String code) {
		return ACTIONS.get(key(code));
	}

	public static IntentAction require(String code) {
		IntentAction action = find(code);
		if (action == null) {
			throw new IllegalArgumentException("未注册的 HIS 动作: " + code);
		}
		return action;
	}

	/** 取动作并校验方向。 */
	public static IntentAction requireFor(String code, String direction) {
		IntentAction action = require(code);
		if (!action.directions().contains(direction)) {
			throw new IllegalArgumentException(
					"动作 " + action.code() + " 不允许用于 " + direction + "（允许：" + action.directions() + "）");
		}
		return action;
	}

	public static Set<String> codes() {
		return Set.copyOf(ACTIONS.keySet());
	}

	public static Collection<IntentAction> all() {
		return ACTIONS.values();
	}

	/**
	 * 厂家动作 → 已注册动作；未映射或已被下线时返回 null。
	 * 用于日志/展示这类「查不到也不能炸」的场景；需要强校验时用 {@link #fromVendorAction}。
	 */
	public static IntentAction findForVendor(NeusoftAction a) {
		if (a == null) {
			return null;
		}
		try {
			return fromVendorAction(a);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** 厂家 action → 护理标准动作；新增 NeusoftAction 必须在此补齐，否则测试失败。 */
	public static IntentAction fromVendorAction(NeusoftAction a) {
		if (a == null) {
			throw new IllegalArgumentException("NeusoftAction 不能为空");
		}
		String code = switch (a) {
			case CREATE_MEDICAL_VISIT, CREATE_ADMISSIONS, INPATIENT_VISIT_EVENT -> "VISIT_ADMITTED";
			case CANCEL_ADMISSIONS -> "VISIT_ADMISSION_CANCELLED";
			case UPDATE_MEDICAL_VISIT -> "VISIT_INFO_UPDATED";
			case TRANSFER_DOCTOR -> "VISIT_BED_CHANGED";
			case TRANSFER_DEPT_OUT -> "VISIT_TRANSFER_OUT_NOTIFIED";
			case TRANSFER_DEPT_IN, TRANSFER_BED -> "VISIT_TRANSFERRED";
			case CANCEL_TRANSFER_DEPT_OUT -> "VISIT_TRANSFER_CANCELLED";
			case DISCHARGE -> "VISIT_DISCHARGED";
			case NO_FEE_DISCHARGE -> "VISIT_NO_FEE_DISCHARGED";
			case CANCEL_DISCHARGE -> "VISIT_DISCHARGE_CANCELLED";
			case CREATE_ORDER -> "ORDER_CREATED";
			case UPDATE_ORDER -> "ORDER_CLINICAL_UPDATED";
			case STOP_ORDER -> "ORDER_STOPPED";
			case CANCEL_ORDER -> "ORDER_VOIDED";
			case CREATE_ORDER_EXECUTE_FORM -> "EXEC_PLAN_CREATED";
			case CANCEL_ORDER_EXECUTE_FORM -> "EXEC_PLAN_VOIDED";
			case CREATE_ORDER_EXECUTE_EVENT -> "MEDICATION_ADMINISTERED";
			case REG_ORDER_OPEN_REVIEW -> "ORDER_REVIEW_SUBMITTED";
			case CREATE_LAB_REQUEST -> "LAB_REQUESTED";
			case UPDATE_LAB_REQUEST -> "LAB_REQUEST_UPDATED";
			case CREATE_SPECIMEN_EVENT, UPDATE_LAB_REPORT_STATUS -> "LAB_REQUEST_STATUS_CHANGED";
			case CREATE_SPECIMEN -> "SPECIMEN_REGISTERED";
			case CREATE_LAB_CRISIS, CREATE_EXAMINATION_CRISIS -> "CRITICAL_RAISED";
			case DELETE_LAB_CRISIS, DELETE_EXAMINATION_CRISIS -> "CRITICAL_CANCELLED";
			case CREATE_COMMON_LAB_REPORT, CREATE_LAB_REPORT_EVENT -> "LAB_REPORT_RELEASED";
			case CREATE_EXAM_REQUEST -> "EXAM_REQUESTED";
			case UPDATE_EXAM_REQUEST, CREATE_EXAM_REQUEST_EVENT -> "EXAM_REQUEST_STATUS_CHANGED";
			case CREATE_EXAMINATION_REPORT, CREATE_EXAM_REPORT_EVENT -> "EXAM_REPORT_RELEASED";
			// 危急值回写在当前生产范围保持休眠，模拟器不得注册成可用标准出站。
			case CREATE_LAB_CRISIS_DEAL, CREATE_EXAMINATION_CRISIS_DEAL -> null;
			case CREATE_ALLERGY -> "ALLERGY_RECORDED";
			case UPDATE_ALLERGY -> "ALLERGY_CORRECTED";
			case CREATE_ISOLATION -> "ISOLATION_STARTED";
			case UPDATE_ISOLATION -> "ISOLATION_UPDATED";
			case CREATE_PATIENT_DIAGNOSIS -> "DIAGNOSIS_RECORDED";
			case CREATE_OPERATION_PLAN -> "SURGERY_SCHEDULED";
			case CANCEL_OPERATION_PLAN -> "SURGERY_CANCELLED";
			case CREATE_BLOOD_ISSUE -> "BLOOD_ISSUED";
			case CREATE_BLOOD_TASK -> "BLOOD_TASK_ASSIGNED";
			case CREATE_NURSE_TASK -> "NURSING_TASK_ASSIGNED";
			case CREATE_REHAB_NOTICE -> "CUSTOM_REHAB_NOTICE";
			case CREATE_BLOOD_EVENT -> "BLOOD_RECORD_ARCHIVED";
			case CREATE_DEPARTMENT -> "DICT_SNAPSHOT_SYNCED";
			case CREATE_PRACTITIONER -> "STAFF_REGISTERED";
		};
		return code == null ? null : require(code);
	}

	private static void seed(String code, String category, String direction) {
		register(new IntentAction(code, category, Set.of(direction), Set.of(), "", true));
	}

	private static void seedBuiltIns() {
		String v = IntentCategories.VISIT;
		seed("VISIT_ADMITTED", v, "IN");
		seed("VISIT_ADMISSION_CANCELLED", v, "IN");
		seed("VISIT_INFO_UPDATED", v, "IN");
		seed("VISIT_BED_CHANGED", v, "IN");
		seed("VISIT_TRANSFER_OUT_NOTIFIED", v, "IN");
		seed("VISIT_TRANSFERRED", v, "IN");
		seed("VISIT_TRANSFER_CANCELLED", v, "IN");
		seed("VISIT_DISCHARGED", v, "IN");
		seed("VISIT_NO_FEE_DISCHARGED", v, "IN");
		seed("VISIT_DISCHARGE_CANCELLED", v, "IN");

		String p = IntentCategories.PATIENT;
		seed("ALLERGY_RECORDED", p, "IN");
		seed("ALLERGY_CORRECTED", p, "IN");
		seed("ALLERGY_SNAPSHOT_REPLACED", p, "IN");
		seed("ISOLATION_STARTED", p, "IN");
		seed("ISOLATION_UPDATED", p, "IN");
		seed("ISOLATION_ENDED", p, "IN");
		seed("DIAGNOSIS_RECORDED", p, "IN");

		String o = IntentCategories.ORDER;
		seed("ORDER_CREATED", o, "IN");
		seed("ORDER_CLINICAL_UPDATED", o, "IN");
		seed("ORDER_VERIFIED", o, "IN");
		seed("ORDER_STOPPED", o, "IN");
		seed("ORDER_VOIDED", o, "IN");
		seed("ORDER_REVIEW_SUBMITTED", o, "OUT");

		String e = IntentCategories.EXECUTION;
		seed("EXEC_PLAN_CREATED", e, "IN");
		seed("EXEC_PLAN_VOIDED", e, "IN");
		seed("MEDICATION_ADMINISTERED", e, "OUT");
		seed("SKIN_TEST_RESULT_RECORDED", e, "OUT");

		seed("NURSING_TASK_ASSIGNED", IntentCategories.NURSING_TASK, "IN");

		String lab = IntentCategories.LAB;
		seed("LAB_REQUESTED", lab, "IN");
		seed("LAB_REQUEST_UPDATED", lab, "IN");
		seed("LAB_REQUEST_STATUS_CHANGED", lab, "IN");
		seed("SPECIMEN_REGISTERED", lab, "IN");
		seed("LAB_REPORT_RELEASED", lab, "IN");

		String exam = IntentCategories.EXAM;
		seed("EXAM_REQUESTED", exam, "IN");
		seed("EXAM_REQUEST_UPDATED", exam, "IN");
		seed("EXAM_REQUEST_STATUS_CHANGED", exam, "IN");
		seed("EXAM_REPORT_RELEASED", exam, "IN");

		seed("CRITICAL_RAISED", IntentCategories.CRITICAL, "IN");
		seed("CRITICAL_CANCELLED", IntentCategories.CRITICAL, "IN");

		String b = IntentCategories.BLOOD;
		seed("BLOOD_ISSUED", b, "IN");
		seed("BLOOD_TASK_ASSIGNED", b, "IN");
		seed("BLOOD_RECORD_ARCHIVED", b, "OUT");

		seed("SURGERY_SCHEDULED", IntentCategories.SURGERY, "IN");
		seed("SURGERY_STARTED", IntentCategories.SURGERY, "IN");
		seed("SURGERY_COMPLETED", IntentCategories.SURGERY, "IN");
		seed("SURGERY_CANCELLED", IntentCategories.SURGERY, "IN");

		String md = IntentCategories.MASTER_DATA;
		seed("DICT_SNAPSHOT_SYNCED", md, "IN");
		seed("STAFF_REGISTERED", md, "IN");
		seed("STAFF_UPDATED", md, "IN");

		// CUSTOM 长尾（非内置，与护理侧契约一致：CUSTOM_ 前缀/仅入站/必填 cureNo）
		register(new IntentAction("CUSTOM_REHAB_NOTICE", IntentCategories.CUSTOM,
				Set.of("IN"), Set.of("cureNo"), "康复计划通知（NI0002）：仅护理规则监听", false));
	}
}
