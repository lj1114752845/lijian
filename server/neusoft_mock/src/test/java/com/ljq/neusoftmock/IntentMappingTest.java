package com.ljq.neusoftmock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ljq.neusoftmock.domain.IntentAction;
import com.ljq.neusoftmock.domain.IntentActionRegistry;
import com.ljq.neusoftmock.domain.IntentCategories;
import com.ljq.neusoftmock.domain.IntentData;
import com.ljq.neusoftmock.domain.NeusoftAction;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 阶段一：动作集合开放可注册，且与护理侧现行契约值保持一致。 */
class IntentMappingTest {

	/** 模拟器当前厂家映射及动态分支使用的标准 Action，一个都不能改回旧内部路由码。 */
	private static final List<String> NURSING_CODES = List.of(
			"VISIT_ADMITTED", "VISIT_ADMISSION_CANCELLED", "VISIT_INFO_UPDATED", "VISIT_BED_CHANGED",
			"VISIT_TRANSFER_OUT_NOTIFIED", "VISIT_TRANSFERRED", "VISIT_TRANSFER_CANCELLED",
			"VISIT_DISCHARGED", "VISIT_NO_FEE_DISCHARGED", "VISIT_DISCHARGE_CANCELLED",
			"ALLERGY_RECORDED", "ALLERGY_CORRECTED", "ALLERGY_SNAPSHOT_REPLACED",
			"ISOLATION_STARTED", "ISOLATION_UPDATED", "ISOLATION_ENDED", "DIAGNOSIS_RECORDED",
			"ORDER_CREATED", "ORDER_CLINICAL_UPDATED", "ORDER_VERIFIED", "ORDER_STOPPED", "ORDER_VOIDED",
			"ORDER_REVIEW_SUBMITTED", "EXEC_PLAN_CREATED", "EXEC_PLAN_VOIDED",
			"MEDICATION_ADMINISTERED", "SKIN_TEST_RESULT_RECORDED", "NURSING_TASK_ASSIGNED",
			"LAB_REQUESTED", "LAB_REQUEST_UPDATED", "LAB_REQUEST_STATUS_CHANGED", "SPECIMEN_REGISTERED", "LAB_REPORT_RELEASED",
			"EXAM_REQUESTED", "EXAM_REQUEST_UPDATED", "EXAM_REQUEST_STATUS_CHANGED", "EXAM_REPORT_RELEASED",
			"CRITICAL_RAISED", "CRITICAL_CANCELLED", "BLOOD_ISSUED", "BLOOD_TASK_ASSIGNED",
			"BLOOD_RECORD_ARCHIVED", "SURGERY_SCHEDULED", "SURGERY_STARTED", "SURGERY_COMPLETED",
			"SURGERY_CANCELLED", "DICT_SNAPSHOT_SYNCED", "STAFF_REGISTERED", "STAFF_UPDATED");

	@Test
	void everyVendorActionHasAnIntent() {
		for (NeusoftAction a : NeusoftAction.values()) {
			IntentAction mapped = IntentActionRegistry.fromVendorAction(a);
			if (a == NeusoftAction.CREATE_LAB_CRISIS_DEAL || a == NeusoftAction.CREATE_EXAMINATION_CRISIS_DEAL) {
				assertNull(mapped, "休眠危急值回写不得注册为标准出站: " + a.name());
				continue;
			}
			assertNotNull(mapped, "缺少映射: " + a.name());
			assertNotNull(mapped.code());
			assertNotNull(mapped.category());
		}
		assertEquals(53, NeusoftAction.values().length);
	}

	@Test
	void builtInActionCodesMatchNursingContractExactly() {
		Set<String> builtIn = IntentActionRegistry.all().stream()
				.filter(IntentAction::builtIn)
				.map(IntentAction::code)
				.collect(java.util.stream.Collectors.toSet());
		assertEquals(Set.copyOf(NURSING_CODES), builtIn, "内置动作必须与护理侧现行契约完全一致");
		// 配置 / 运行时可追加动作，但内置项不得缺失或改名
		assertTrue(IntentActionRegistry.codes().containsAll(NURSING_CODES));
	}

	@Test
	void intentDataOfBuildsConsistentCategory() {
		Map<String, Object> body = Map.of("inpatientNo", "ZY20261012001");
		IntentData data = IntentData.of(NeusoftAction.CREATE_MEDICAL_VISIT, body);
		assertEquals(IntentCategories.VISIT, data.category());
		assertEquals("VISIT_ADMITTED", data.action().code());
		assertEquals("ZY20261012001", data.obj().get("inpatientNo"));
	}

	@Test
	void customActionCanBeRegisteredAtRuntime() {
		String code = "CUSTOM_WARD_NOTICE";
		IntentActionRegistry.register(IntentAction.custom(code, "CUSTOM_DOMAIN", "IN", "OUT"));
		try {
			IntentData data = new IntentData(
					"CUSTOM_DOMAIN", IntentActionRegistry.require(code), Map.of("note", "x"));
			assertEquals(code, data.action().code());
			assertEquals("CUSTOM_DOMAIN", data.category());
			assertEquals(Set.of("IN", "OUT"), data.action().directions());
			assertEquals(code, IntentActionRegistry.requireFor(code, "OUT").code());
		} finally {
			IntentActionRegistry.unregister(code);
		}
		assertThrows(IllegalArgumentException.class, () -> IntentActionRegistry.require(code));
	}

	@Test
	void customRequiredFieldsAreEnforcedOnlyForThatAction() {
		String code = "CUSTOM_WITH_REQUIRED";
		IntentActionRegistry.register(new IntentAction(
				code, "CUSTOM_DOMAIN", Set.of("IN"), Set.of("expectedDate"), "", false));
		try {
			IntentAction action = IntentActionRegistry.require(code);
			assertThrows(IllegalArgumentException.class,
					() -> new IntentData("CUSTOM_DOMAIN", action, Map.of()));
			IntentData ok = new IntentData("CUSTOM_DOMAIN", action,
					Map.of("expectedDate", "2026-11-11"));
			assertEquals("2026-11-11", ok.obj().get("expectedDate"));
			// 内置项不受自定义必填规则影响
			assertEquals("VISIT_ADMITTED",
					IntentData.of(NeusoftAction.CREATE_MEDICAL_VISIT, Map.of()).action().code());
		} finally {
			IntentActionRegistry.unregister(code);
		}
	}

	@Test
	void findForVendorIsNullSafeForLogPaths() {
		IntentAction mapped = IntentActionRegistry.findForVendor(NeusoftAction.CREATE_MEDICAL_VISIT);
		assertEquals("VISIT", mapped.category());
		assertEquals("VISIT_ADMITTED", mapped.code());

		// 查不到也不能炸：日志/展示路径用 findForVendor 兜空
		assertNull(IntentActionRegistry.findForVendor(null));
		IntentAction saved = IntentActionRegistry.require("VISIT_ADMITTED");
		IntentActionRegistry.unregister("VISIT_ADMITTED");
		try {
			assertNull(IntentActionRegistry.findForVendor(NeusoftAction.CREATE_MEDICAL_VISIT),
					"动作被下线后查询应返回 null，而不是抛异常拖垮推送");
		} finally {
			IntentActionRegistry.register(saved);
		}
		assertNotNull(IntentActionRegistry.findForVendor(NeusoftAction.CREATE_MEDICAL_VISIT));
	}

	@Test
	void mismatchedCategoryIsRejected() {
		assertThrows(IllegalArgumentException.class, () ->
				new IntentData(IntentCategories.LAB,
						IntentActionRegistry.require("VISIT_ADMITTED"), Map.of()));
		assertThrows(IllegalArgumentException.class, () ->
				IntentActionRegistry.fromVendorAction(null));
		assertThrows(IllegalArgumentException.class, () ->
				IntentActionRegistry.require("NOT_A_REAL_ACTION"));
	}
}
