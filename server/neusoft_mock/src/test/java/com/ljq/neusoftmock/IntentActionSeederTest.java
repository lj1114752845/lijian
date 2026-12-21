package com.ljq.neusoftmock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ljq.neusoftmock.config.IntentActionProperties;
import com.ljq.neusoftmock.config.IntentActionSeeder;
import com.ljq.neusoftmock.domain.IntentAction;
import com.ljq.neusoftmock.domain.IntentActionRegistry;
import com.ljq.neusoftmock.domain.IntentCategories;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** 配置化新增动作：不依赖 Spring 容器，直接验证绑定、校验与注册行为。 */
class IntentActionSeederTest {

	private static final String CUSTOM_CODE = "PATIENT_PRE_DISCHARGE";

	private static IntentActionProperties.Definition def(String code, String category, String direction) {
		IntentActionProperties.Definition d = new IntentActionProperties.Definition();
		d.setCode(code);
		d.setCategory(category);
		d.setDirection(direction);
		return d;
	}

	/** 真实 Binder 绑定：防止「属性名改了但测试仍手工赋值」导致的假绿。 */
	@Test
	void bindsFromProperties() {
		Map<String, String> src = new LinkedHashMap<>();
		src.put("neusoft.mock.intent-actions.definitions[0].code", CUSTOM_CODE);
		src.put("neusoft.mock.intent-actions.definitions[0].category", "PATIENT");
		src.put("neusoft.mock.intent-actions.definitions[0].direction", "IN,OUT");
		src.put("neusoft.mock.intent-actions.definitions[0].required-fields[0]", "expectedDate");
		src.put("neusoft.mock.intent-actions.definitions[0].description", "pre-discharge notice");

		IntentActionProperties props = new Binder(new MapConfigurationPropertySource(src))
				.bind("neusoft.mock.intent-actions", Bindable.of(IntentActionProperties.class))
				.orElseThrow(() -> new IllegalStateException("intent-actions 绑定失败"));

		assertEquals(1, props.getDefinitions().size());
		IntentActionProperties.Definition d = props.getDefinitions().get(0);
		assertEquals(CUSTOM_CODE, d.getCode());
		assertEquals("PATIENT", d.getCategory());
		assertEquals("IN,OUT", d.getDirection());
		assertEquals(List.of("expectedDate"), d.getRequiredFields());
		assertEquals("pre-discharge notice", d.getDescription());

		try {
			IntentActionSeeder.apply(props);
			IntentAction registered = IntentActionRegistry.require(CUSTOM_CODE);
			assertEquals(Set.of("IN", "OUT"), registered.directions(), "逗号分隔的方向应拆成两项");
			assertEquals(Set.of("expectedDate"), registered.requiredFields());
		} finally {
			IntentActionRegistry.unregister(CUSTOM_CODE);
		}
	}

	@Test
	void registersCustomActionFromConfig() {
		IntentActionProperties props = new IntentActionProperties();
		IntentActionProperties.Definition d = def(CUSTOM_CODE, "patient", "IN");
		d.setRequiredFields(List.of("expectedDate"));
		d.setDescription("pre-discharge notice");
		props.setDefinitions(List.of(d));
		try {
			List<IntentAction> applied = IntentActionSeeder.apply(props);
			assertEquals(1, applied.size());

			IntentAction registered = IntentActionRegistry.require(CUSTOM_CODE);
			assertEquals(IntentCategories.PATIENT, registered.category(), "分类应统一大写");
			assertEquals(Set.of("IN"), registered.directions());
			assertEquals(Set.of("expectedDate"), registered.requiredFields());
			assertEquals("pre-discharge notice", registered.description());
			assertFalse(registered.builtIn(), "配置新增项不得标成内置");
		} finally {
			IntentActionRegistry.unregister(CUSTOM_CODE);
		}
	}

	@Test
	void configOverridesBuiltInAndKeepsBuiltInFlag() {
		IntentAction original = IntentActionRegistry.require("VISIT_ADMITTED");
		assertTrue(original.builtIn());

		IntentActionProperties props = new IntentActionProperties();
		IntentActionProperties.Definition d = def("VISIT_ADMITTED", IntentCategories.PATIENT, "IN,OUT");
		d.setRequiredFields(List.of("inpatientNo"));
		d.setDescription("override");
		props.setDefinitions(List.of(d));
		try {
			IntentActionSeeder.apply(props);
			IntentAction now = IntentActionRegistry.require("VISIT_ADMITTED");
			assertEquals(Set.of("IN", "OUT"), now.directions());
			assertEquals(Set.of("inpatientNo"), now.requiredFields());
			assertTrue(now.builtIn(), "覆盖内置项仍属于出厂动作，不能算成配置新增");
		} finally {
			IntentActionRegistry.register(original);
		}
		assertTrue(IntentActionRegistry.require("VISIT_ADMITTED").builtIn(), "必须恢复内置定义，避免污染其它用例");
	}

	@Test
	void rejectsUnknownDirection() {
		IntentActionProperties props = new IntentActionProperties();
		props.setDefinitions(List.of(def("BAD_A", "PATIENT", "BOTH")));
		IllegalStateException ex = assertThrows(IllegalStateException.class, () -> IntentActionSeeder.apply(props));
		assertTrue(ex.getMessage().contains("direction"), ex.getMessage());
	}

	@Test
	void rejectsBlankCodeAndMissingCategory() {
		IntentActionProperties emptyCode = new IntentActionProperties();
		emptyCode.setDefinitions(List.of(def(" ", "PATIENT", "IN")));
		assertThrows(IllegalStateException.class, () -> IntentActionSeeder.apply(emptyCode));

		IntentActionProperties noCategory = new IntentActionProperties();
		noCategory.setDefinitions(List.of(def("NO_CATEGORY", "", "IN")));
		assertThrows(IllegalStateException.class, () -> IntentActionSeeder.apply(noCategory));
	}

	@Test
	void rejectsEmptyDirection() {
		IntentActionProperties props = new IntentActionProperties();
		props.setDefinitions(List.of(def("NO_DIRECTION", "PATIENT", " , ")));
		assertThrows(IllegalStateException.class, () -> IntentActionSeeder.apply(props));
	}

	/** 第 2 项写错时，第 1 项不能已经进注册表（两段式校验）。 */
	@Test
	void invalidEntryDoesNotPartiallyRegister() {
		IntentActionProperties props = new IntentActionProperties();
		props.setDefinitions(List.of(
				def("VALID_BUT_NOT_APPLIED", "PATIENT", "IN"),
				def("BAD_DIRECTION", "PATIENT", "SIDEWAYS")));
		assertThrows(IllegalStateException.class, () -> IntentActionSeeder.apply(props));
		assertNull(IntentActionRegistry.find("VALID_BUT_NOT_APPLIED"), "校验失败时不得残留半套定义");
	}

	@Test
	void emptyConfigKeepsBuiltInsUntouched() {
		long before = IntentActionRegistry.all().stream().filter(IntentAction::builtIn).count();
		List<IntentAction> applied = IntentActionSeeder.apply(new IntentActionProperties());
		assertTrue(applied.isEmpty());
		assertEquals(before, IntentActionRegistry.all().stream().filter(IntentAction::builtIn).count());
	}

	@Test
	void nullPropertiesIsNoop() {
		assertTrue(IntentActionSeeder.apply(null).isEmpty());
	}
}
