package com.ljq.his.adapter.neusoftmock

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * 联调/演示用：对接仓库内 neusoft_mock 的HIS 模拟器向简化协议。
 * 正式HIS 模拟器对接将另发 server/his-neusoft-adapter 工程，勿把本模块当生产厂家包。
 */
@ConfigurationProperties(prefix = "nursing.his.neusoft-mock")
data class NeusoftMockAdapterProperties(
	/** 默认指向本地 neusoft_mock（正式值以护理 application.properties 为准） */
	var baseUrl: String = "http://127.0.0.1:8081",
	var timeoutMs: Long = 8_000,
	var hospitalCode: String = "DEMO_HOSP",
	/** 入站 HTTP `X-HIS-Token`；空则拒绝入站 */
	var inboundToken: String = "",
	/** 可选客户端 IP 白名单（逗号分隔）；空=仅校验 token */
	var inboundAllowedIps: String = "",
) {
	fun allowedIpSet(): Set<String> =
		inboundAllowedIps.split(',')
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.toSet()
}
