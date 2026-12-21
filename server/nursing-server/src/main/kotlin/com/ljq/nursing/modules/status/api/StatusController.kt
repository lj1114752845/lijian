package com.ljq.nursing.modules.status.api

import com.ljq.nursing.modules.status.application.StatusReportService
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 根路径探活：浏览器直接打开 http://host:8080/ 看纯文本检测报告。
 * 匿名可访问，不走 /api 鉴权。
 */
@RestController
class StatusController(
	private val statusReportService: StatusReportService,
) {
	@GetMapping("/", produces = [MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8"])
	fun root(): String = statusReportService.renderPlainText()
}
