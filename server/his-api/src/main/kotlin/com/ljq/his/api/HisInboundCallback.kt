package com.ljq.his.api

import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.ProcessingResult

/**
 * 入站回调接口：由护理应用实现，adapter 在厂家报文解析、鉴权完成并转换为标准消息后调用。
 *
 * 这是护理与厂家 adapter 之间的入站边界：adapter 只产出 [IntegrationMessage]，
 * 不触碰护理业务；护理按 messageId 幂等落库后把逐条结果回给 adapter。
 */
interface HisInboundCallback {
    /**
     * 处理一批标准入站消息。
     *
     * 护理实现须按每条消息的 messageId 幂等处理，单条失败不影响同批其余消息，
     *并返回与入参一一对应的处理结果。
     *
     * @param events adapter 转换后的标准消息列表。
     * @param requestId 本次 HTTP 入站的请求追踪号（非幂等键），可为空；幂等键始终是 messageId。
     * @return [HisInboundBatchAck]，其中每条 [ProcessingResult] 对应一条入站消息。
     */
    fun accept(
        events: List<IntegrationMessage<IntegrationPayload>>,
        requestId: String? = null,
    ): HisInboundBatchAck
}

/**
 * [HisInboundCallback.accept] 的一批处理结果，供厂家决定如何应答 HIS。
 *
 * adapter 据此判定：任一条为 FAILED 或 REJECTED 时以非 2xx 回 HIS，避免落库失败被当成成功。
 *
 * @param events 与入站消息一一对应的逐条处理结果。
 */
data class HisInboundBatchAck(
    val events: List<ProcessingResult>,
)
