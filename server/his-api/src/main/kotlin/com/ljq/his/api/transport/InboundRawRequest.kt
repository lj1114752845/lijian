package com.ljq.his.api.transport

/**
 * adapter 入站入口收到的原始请求。
 *
 * 这是厂家私有报文进入系统的起点，只在 adapter 内部使用；
 * 护理业务侧只接收转换后的标准 [com.ljq.his.api.integration.IntegrationMessage]。
 *
 * @param headers HTTP 请求头，例如 token、请求追踪号、院区编码。
 * @param contentType 请求 Content-Type，可为空。
 * @param bodyText 原始报文正文，由 adapter 负责解析与归一。
 */
data class InboundRawRequest(
    val headers: Map<String, String>,
    val contentType: String?,
    val bodyText: String,
)
