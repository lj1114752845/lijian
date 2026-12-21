package com.ljq.neusoftmock.api;

import com.ljq.neusoftmock.domain.NeusoftAction;
import com.ljq.neusoftmock.service.HeaderValidator;
import com.ljq.neusoftmock.service.HisLedger;
import com.ljq.neusoftmock.store.MemoryStore;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * HIS 模拟器交互服务接收口（护理/桥 → 平台回执）及 ACK。
 * 路径对齐预集成表；支持 JSON / SOAP / HL7 V3 原文。
 */
@RestController
public class PlatformIngressController {
	private static final Pattern ACTION_IN_SOAP = Pattern.compile(
			"<[^>]*action[^>]*>\\s*([^<]+)\\s*</",
			Pattern.CASE_INSENSITIVE
	);
	private static final Pattern CODE_IN_HL7 = Pattern.compile(
			"<code\\s+code=\"([^\"]+)\"",
			Pattern.CASE_INSENSITIVE
	);

	private final MemoryStore store;
	private final HeaderValidator headers;
	private final HisLedger ledger;

	public PlatformIngressController(MemoryStore store, HeaderValidator headers, HisLedger ledger) {
		this.store = store;
		this.headers = headers;
		this.ledger = ledger;
	}

	@PostMapping(
			path = {
					"/OrderPoint/OrderExecuteEvent",
					"/Order/OrderExecuteEvent",
					"/BloodPoint/BloodEvent",
					"/RegOrder/review",
					"/LabPoint/LabCrisisDealRes",
					"/ExamPoint/ExaminationCrisisDealRes",
					"/HIPMessageServer",
					"/services/HIPMessageServer"
			},
			consumes = {
					MediaType.APPLICATION_JSON_VALUE,
					MediaType.APPLICATION_XML_VALUE,
					MediaType.TEXT_XML_VALUE,
					"application/soap+xml",
					MediaType.ALL_VALUE
			}
	)
	public Map<String, Object> receiveCallback(HttpServletRequest request) throws IOException {
		headers.validateIfRequired(request);
		String path = request.getRequestURI();
		String raw = StreamUtils.copyToString(request.getInputStream(), StandardCharsets.UTF_8);
		String contentType = request.getContentType() == null ? "" : request.getContentType();
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("contentType", contentType);
		payload.put("raw", raw == null ? "" : raw);

		String action = firstNonBlank(
				request.getHeader("methodName"),
				request.getHeader("X-HIP-Action"),
				extractActionFromBody(raw),
				defaultActionForPath(path)
		);
		payload.put("action", action);
		if (raw != null && looksLikeJson(raw)) {
			payload.put("jsonHint", true);
		}

		var rec = store.addCallback(path, action, payload);
		Map<String, Object> applied = ledger.applyNursingCallback(action, path, raw);
		payload.put("applied", applied);
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("action", action);
		resp.put("acceptId", rec.id());
		resp.put("applied", applied);
		Object err = applied == null ? null : applied.get("error");
		if (err != null && !String.valueOf(err).isBlank()) {
			// 落账失败须对护理可见，禁止仍回 AA 造成「HIS 已确认」假象
			resp.put("code", "FAIL");
			resp.put("ackCode", "AE");
			resp.put("message", String.valueOf(err));
			resp.put("error", String.valueOf(err));
			return resp;
		}
		resp.put("code", "SUCCESS");
		resp.put("ackCode", "AA");
		resp.put("message", "HIS 账本已按回写更新");
		return resp;
	}

	@PostMapping(path = "/ack", consumes = MediaType.APPLICATION_JSON_VALUE)
	public Map<String, Object> ack(@RequestBody Map<String, Object> body) {
		var rec = store.addAck(body == null ? Map.of() : body);
		return Map.of("code", "SUCCESS", "id", rec.id());
	}

	private static String defaultActionForPath(String path) {
		if (path == null) {
			return "";
		}
		if (path.contains("LabCrisis")) {
			return NeusoftAction.CREATE_LAB_CRISIS_DEAL.action();
		}
		if (path.contains("ExaminationCrisis")) {
			return NeusoftAction.CREATE_EXAMINATION_CRISIS_DEAL.action();
		}
		if (path.contains("RegOrder") || path.contains("/review")) {
			return NeusoftAction.REG_ORDER_OPEN_REVIEW.action();
		}
		if (path.contains("OrderExecuteEvent")) {
			return NeusoftAction.CREATE_ORDER_EXECUTE_EVENT.action();
		}
		if (path.contains("BloodEvent")) {
			return NeusoftAction.CREATE_BLOOD_EVENT.action();
		}
		return "";
	}

	private static String extractActionFromBody(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		Matcher soap = ACTION_IN_SOAP.matcher(raw);
		if (soap.find()) {
			return soap.group(1).trim();
		}
		Matcher hl7 = CODE_IN_HL7.matcher(raw);
		if (hl7.find()) {
			return hl7.group(1).trim();
		}
		if (looksLikeJson(raw) && raw.contains("\"action\"")) {
			int i = raw.indexOf("\"action\"");
			int colon = raw.indexOf(':', i);
			int q1 = raw.indexOf('"', colon + 1);
			int q2 = raw.indexOf('"', q1 + 1);
			if (q1 >= 0 && q2 > q1) {
				return raw.substring(q1 + 1, q2);
			}
		}
		return "";
	}

	private static boolean looksLikeJson(String raw) {
		String t = raw.trim();
		return t.startsWith("{") || t.startsWith("[");
	}

	private static String firstNonBlank(String... values) {
		if (values == null) {
			return "";
		}
		for (String v : values) {
			if (v != null && !v.isBlank() && !"null".equals(v)) {
				return v.trim();
			}
		}
		return "";
	}
}
