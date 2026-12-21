package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.HisInboundCallback
import com.ljq.his.api.HisIntegrationAdapter
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean

/**
 * 外置 his-lib：用 Boot AutoConfiguration 显式注册（子 ClassLoader 下 ComponentScan 不可靠）。
 * his-lib 只放当前要用的那一个 adapter jar；进 classpath 即启用。
 * 配置键 `nursing.his.neusoft-mock.*` 写在护理主工程 application.properties（外置可覆盖）。
 */
@AutoConfiguration
@EnableConfigurationProperties(NeusoftMockAdapterProperties::class)
class NeusoftMockHisAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean(HisIntegrationAdapter::class)
	fun neusoftMockHisIntegrationAdapter(
		props: NeusoftMockAdapterProperties,
		objectMapper: ObjectMapper,
	): HisIntegrationAdapter = NeusoftMockHisIntegrationAdapter(props, objectMapper)

	@Bean
	@ConditionalOnBean(HisInboundCallback::class)
	@ConditionalOnMissingBean(NeusoftMockInboundController::class)
	fun neusoftMockInboundController(
		props: NeusoftMockAdapterProperties,
		adapter: HisIntegrationAdapter,
		callback: HisInboundCallback,
	): NeusoftMockInboundController = NeusoftMockInboundController(props, adapter, callback)
}
