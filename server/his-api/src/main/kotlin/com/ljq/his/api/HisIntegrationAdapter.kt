package com.ljq.his.api

import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationReceipt
import com.ljq.his.api.transport.InboundRawRequest

/**
 * 厂家对接接口：厂家报文与护理标准消息之间的唯一边界。
 *
 * 由厂家 adapter 工程实现，护理主工程只依赖本接口，不解析厂家私有报文。
 * 换医院时只需替换实现 jar，护理业务代码不变。
 */
interface HisIntegrationAdapter {
    /**
     * 把厂家原文解析为一条或一批标准入站消息。
     *
     * 厂家 action、字段、码值的归一在本实现内完成；无法映射且无需护理消费的厂家 action
     * 应由 adapter 显式忽略，不能抛异常导致 HIS 整帧重推。
     *
     * @param raw adapter 入站入口收到的原始请求（请求头、Content-Type、报文正文）。
     * @return 标准消息列表，由 adapter 入站入口交给 HisInboundCallback 处理。
     */
    fun inbound(raw: InboundRawRequest): List<IntegrationMessage<IntegrationPayload>>

    /**
     * 把护理标准出站消息投递到厂家 HIS，并把厂家应答归一为标准回执。
     *
     * 只有 DeliveryStatus.ACCEPTED 或 DeliveryStatus.DUPLICATE 表示业务已确认；
     * HTTP 2xx、已入队或技术投递成功均不算确认。调用方据此决定是否推进本地业务。
     *
     * @param message 待投递的出站标准消息。
     * @param context 仅供 adapter 与集成审计使用的技术上下文，不进入护理业务决策。
     * @return DeliveryAck，携带业务状态、标准回执与原始应答证据字段。
     */
    fun deliver(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt>
}
