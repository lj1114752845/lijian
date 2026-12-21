package com.ljq.his.api

/**
 * 消息流向，参与 IntegrationRegistry 契约键（direction + category + action）的组成。
 *
 * - [IN]：HIS 事实流入护理，由厂家 adapter 转换后经 HisInboundCallback 投递。
 * - [OUT]：护理执行结果流向 HIS，由 HisOutboundGateway 经 HisIntegrationAdapter 投递。
 */
enum class Direction { IN, OUT }
