package com.ljq.neusoftmock.api;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {
	@ExceptionHandler(ResponseStatusException.class)
	public ResponseEntity<Map<String, Object>> handle(ResponseStatusException ex) {
		return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
				"code", "FAIL",
				"ackCode", "AE",
				"message", ex.getReason() == null ? ex.getMessage() : ex.getReason()
		));
	}
}
