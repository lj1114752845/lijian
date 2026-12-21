package com.ljq.neusoftmock.domain;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** HIS 模拟器《消息头增加说明》字段；oprationTime 拼写按文档保留。 */
public record PlatformHeaders(
		String rootId,
		String token,
		String domain,
		String key,
		String businessTime,
		String oprationTime,
		String methodName
) {
	public static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	public static PlatformHeaders of(String domain, String key, String businessToken, String methodName) {
		String now = LocalDateTime.now().format(FMT);
		return new PlatformHeaders(
				UUID.randomUUID().toString(),
				businessToken == null ? "" : businessToken,
				domain,
				key,
				now,
				now,
				methodName
		);
	}

	public Map<String, String> asMap() {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("rootId", rootId);
		m.put("token", token);
		m.put("domain", domain);
		m.put("key", key);
		m.put("businessTime", businessTime);
		m.put("oprationTime", oprationTime);
		if (methodName != null && !methodName.isBlank()) {
			m.put("methodName", methodName);
		}
		return m;
	}
}
