package com.ljq.neusoftmock.service;

import com.ljq.neusoftmock.config.MockProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class HeaderValidator {
	private final MockProperties props;

	public HeaderValidator(MockProperties props) {
		this.props = props;
	}

	public void validateIfRequired(HttpServletRequest request) {
		if (!props.isHeaderRequired()) {
			return;
		}
		List<String> missing = new ArrayList<>();
		for (String h : List.of("rootId", "token", "domain", "key", "businessTime", "oprationTime")) {
			String v = request.getHeader(h);
			if (v == null || v.isBlank()) {
				missing.add(h);
			}
		}
		if (!missing.isEmpty()) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST,
					"缺少 HIS 模拟器平台消息头: " + String.join(", ", missing)
			);
		}
		String domain = request.getHeader("domain");
		String key = request.getHeader("key");
		if (!props.getDomain().equals(domain) || !props.getKey().equals(key)) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "domain/key 校验失败");
		}
	}
}
