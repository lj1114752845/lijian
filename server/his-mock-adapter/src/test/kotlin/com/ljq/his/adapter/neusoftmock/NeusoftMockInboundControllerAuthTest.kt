package com.ljq.his.adapter.neusoftmock

import com.ljq.his.api.HisInboundBatchAck
import com.ljq.his.api.HisInboundCallback
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.InboundStatus
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationReceipt
import com.ljq.his.api.integration.ProcessingResult
import com.ljq.his.api.transport.InboundRawRequest
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

class NeusoftMockInboundControllerAuthTest {

	private lateinit var props: NeusoftMockAdapterProperties
	private lateinit var controller: NeusoftMockInboundController

	@BeforeEach
	fun setUp() {
		props = NeusoftMockAdapterProperties(inboundToken = "secret-token")
		controller = NeusoftMockInboundController(props, NoopAdapter, NoopCallback)
	}

	@Test
	fun `rejects when inbound token is not configured`() {
		props.inboundToken = "  "
		val ex = assertThrows(ResponseStatusException::class.java) { controller.assertToken("secret-token") }
		assert(ex.statusCode == HttpStatus.UNAUTHORIZED)
	}

	@Test
	fun `rejects missing token`() {
		val ex = assertThrows(ResponseStatusException::class.java) { controller.assertToken(null) }
		assert(ex.statusCode == HttpStatus.UNAUTHORIZED)
	}

	@Test
	fun `rejects wrong token`() {
		val ex = assertThrows(ResponseStatusException::class.java) { controller.assertToken("nope") }
		assert(ex.statusCode == HttpStatus.UNAUTHORIZED)
	}

	@Test
	fun `empty ip whitelist allows any client`() {
		assertDoesNotThrow {
			controller.assertClientIp("10.0.0.1")
			controller.assertClientIp(null)
		}
	}

	@Test
	fun `ip whitelist rejects unknown client`() {
		props.inboundAllowedIps = "10.0.0.8, 10.0.0.9"
		val ex = assertThrows(ResponseStatusException::class.java) { controller.assertClientIp("10.0.0.1") }
		assert(ex.statusCode == HttpStatus.UNAUTHORIZED)
	}

	@Test
	fun `ip whitelist accepts listed client`() {
		props.inboundAllowedIps = "10.0.0.8,10.0.0.9"
		assertDoesNotThrow { controller.assertClientIp("10.0.0.8") }
	}

	private object NoopAdapter : HisIntegrationAdapter {
		override fun inbound(raw: InboundRawRequest): List<IntegrationMessage<IntegrationPayload>> = emptyList()
		override fun deliver(
			message: IntegrationMessage<IntegrationPayload>,
			context: AdapterContext,
		): DeliveryAck<IntegrationReceipt> = DeliveryAck(
			messageId = message.messageId,
			status = DeliveryStatus.UNSUPPORTED,
		)
	}

	private object NoopCallback : HisInboundCallback {
		override fun accept(
			events: List<IntegrationMessage<IntegrationPayload>>,
			requestId: String?,
		): HisInboundBatchAck = HisInboundBatchAck(
			events.map { ProcessingResult(messageId = it.messageId, status = InboundStatus.IGNORED) },
		)
	}
}
