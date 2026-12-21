package com.ljq.his.adapter.neusoftmock

import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

class NeusoftMockOutboundClient(
	private val props: NeusoftMockAdapterProperties,
) {
	data class HttpResult(
		val httpStatus: Int,
		val bodyText: String?,
	)

	private val rest: RestClient by lazy {
		val http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofMillis(props.timeoutMs.coerceAtLeast(1_000)))
			.build()
		val factory = JdkClientHttpRequestFactory(http)
		factory.setReadTimeout(Duration.ofMillis(props.timeoutMs.coerceAtLeast(1_000)))
		RestClient.builder()
			.baseUrl(props.baseUrl.trim().trimEnd('/'))
			.requestFactory(factory)
			.build()
	}

	fun postJson(path: String, body: Any, headers: Map<String, String>): HttpResult {
		val p = if (path.startsWith("/")) path else "/$path"
		val spec = rest.post()
			.uri(p)
			.contentType(MediaType.APPLICATION_JSON)
		headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) spec.header(k, v) }
		val response = spec.body(body).retrieve().toEntity(String::class.java)
		return HttpResult(httpStatus = response.statusCode.value(), bodyText = response.body)
	}
}
