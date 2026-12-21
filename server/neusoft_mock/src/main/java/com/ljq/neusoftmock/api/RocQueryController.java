package com.ljq.neusoftmock.api;

import com.ljq.neusoftmock.store.MemoryStore;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/** ROC 风格主数据查询（Day-1 种子）。 */
@RestController
@RequestMapping("/api/v1/common")
public class RocQueryController {
	private final MemoryStore store;

	public RocQueryController(MemoryStore store) {
		this.store = store;
	}

	@RequestMapping(value = "/dept/query", method = {RequestMethod.GET, RequestMethod.POST})
	public Map<String, Object> deptQuery() {
		return ok(store.seedDepts());
	}

	@GetMapping("/dept/get/{deptId}")
	public Map<String, Object> deptGet(@PathVariable String deptId) {
		return store.seedDepts().stream()
				.filter(d -> deptId.equals(d.get("deptId")) || deptId.equals(d.get("deptCode")))
				.findFirst()
				.map(this::ok)
				.orElseGet(() -> fail("科室不存在"));
	}

	@RequestMapping(value = "/ward/query", method = {RequestMethod.GET, RequestMethod.POST})
	public Map<String, Object> wardQuery() {
		return ok(store.seedWards());
	}

	@RequestMapping(value = "/employee/query", method = {RequestMethod.GET, RequestMethod.POST})
	public Map<String, Object> employeeQuery() {
		return ok(store.seedEmployees());
	}

	@GetMapping("/employee/get/{emplId}")
	public Map<String, Object> employeeGet(@PathVariable String emplId) {
		return store.seedEmployees().stream()
				.filter(e -> emplId.equals(e.get("emplId")) || emplId.equals(e.get("emplCode")))
				.findFirst()
				.map(this::ok)
				.orElseGet(() -> fail("人员不存在"));
	}

	private Map<String, Object> ok(Object data) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("code", 1);
		m.put("data", data);
		m.put("message", "ok");
		return m;
	}

	private Map<String, Object> fail(String msg) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("code", 0);
		m.put("data", List.of());
		m.put("message", msg);
		return m;
	}
}
