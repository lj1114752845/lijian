package com.ljq.nursing.modules.integration.infra
import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.JsonSerializer
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.module.SimpleModule
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** 契约消息统一时间格式：ISO-8601 字符串，不依赖环境是否注册 JavaTimeModule。 */
fun integrationInstantModule(): SimpleModule = SimpleModule().apply {
	addSerializer(Instant::class.java, object : JsonSerializer<Instant>() {
		override fun serialize(value: Instant, gen: JsonGenerator, serializers: SerializerProvider) {
			gen.writeString(value.toString())
		}
	})
	addDeserializer(Instant::class.java, object : JsonDeserializer<Instant>() {
		override fun deserialize(p: JsonParser, ctxt: DeserializationContext): Instant? {
			val value = p.valueAsString?.trim()?.takeIf { it.isNotEmpty() } ?: return null
			return runCatching { Instant.parse(value) }.getOrElse {
				LocalDateTime.parse(value).atZone(ZoneId.of("Asia/Shanghai")).toInstant()
			}
		}
	})
}
