package com.ljq.nursing.web

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** 浏览器默认拉图标；无图时直接 204，避免落到静态资源 404 异常日志。 */
@RestController
class FaviconController {
	@GetMapping("/favicon.ico")
	fun favicon(): ResponseEntity<Void> = ResponseEntity.noContent().build()
}
