package com.ljq.nursing.config

import com.fasterxml.jackson.core.JsonGenerator as Jackson2JsonGenerator
import com.fasterxml.jackson.core.JsonParser as Jackson2JsonParser
import com.fasterxml.jackson.databind.DeserializationContext as Jackson2DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer as Jackson2JsonDeserializer
import com.fasterxml.jackson.databind.JsonSerializer as Jackson2JsonSerializer
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.SerializerProvider as Jackson2SerializerProvider
import com.fasterxml.jackson.databind.module.SimpleModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.module.SimpleModule as Jackson3SimpleModule
import java.time.Instant
import java.util.TimeZone

/**
 * Spring Boot 4.1 默认 HTTP JSON 为 Jackson 3（tools.jackson）；
 * JwtAuthFilter / SecurityConfig / 部分 Service 仍用 Jackson 2 ObjectMapper。
 * 两处 Instant 均输出 Asia/Shanghai 偏移，避免 API 再带裸 `Z`。
 */
@Configuration
class JacksonConfig {
	@Bean
	fun jackson2ObjectMapper(): ObjectMapper {
		val module =
			SimpleModule().apply {
				addSerializer(
					Instant::class.java,
					object : Jackson2JsonSerializer<Instant>() {
						override fun serialize(
							value: Instant,
							gen: Jackson2JsonGenerator,
							serializers: Jackson2SerializerProvider,
						) {
							gen.writeString(AppTimeZone.formatInstant(value))
						}
					},
				)
				addDeserializer(
					Instant::class.java,
					object : Jackson2JsonDeserializer<Instant>() {
						override fun deserialize(
							p: Jackson2JsonParser,
							ctxt: Jackson2DeserializationContext,
						): Instant = AppTimeZone.parseInstant(p.valueAsString.orEmpty())
					},
				)
			}
		return jacksonObjectMapper()
			.registerModule(module)
			.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
			.setTimeZone(TimeZone.getTimeZone(AppTimeZone.ZONE))
	}

	/**
	 * 双保险：即便组件扫描未挂上 @JacksonComponent，也保证 MVC JsonMapper 覆盖 Instant。
	 */
	@Bean
	fun asiaShanghaiInstantJsonMapperCustomizer(): JsonMapperBuilderCustomizer =
		JsonMapperBuilderCustomizer { builder ->
			builder.defaultTimeZone(TimeZone.getTimeZone(AppTimeZone.ZONE))
			// Kotlin 模块：DTO 默认参数值/可空性/空体 {} 反序列化（缺失时省略字段即 400）
			builder.addModule(tools.jackson.module.kotlin.KotlinModule.Builder().build())
			builder.addModule(
				Jackson3SimpleModule()
					.addSerializer(Instant::class.java, AsiaShanghaiInstantJackson.Serializer())
					.addDeserializer(Instant::class.java, AsiaShanghaiInstantJackson.Deserializer()),
			)
		}
}
