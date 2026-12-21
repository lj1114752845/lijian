package com.ljq.nursing.config

import org.springframework.boot.jackson.JacksonComponent
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.ValueSerializer
import java.time.Instant

/**
 * Spring Boot 4 / Jackson 3：HTTP JSON 的 Instant 读写。
 * 写入统一为 Asia/Shanghai 偏移 ISO；读取兼容 `Z`、`+08:00` 与无偏移本地串。
 */
@JacksonComponent
class AsiaShanghaiInstantJackson {
	class Serializer : ValueSerializer<Instant>() {
		override fun serialize(value: Instant, gen: JsonGenerator, ctxt: SerializationContext) {
			gen.writeString(AppTimeZone.formatInstant(value))
		}
	}

	class Deserializer : ValueDeserializer<Instant>() {
		override fun deserialize(p: JsonParser, ctxt: DeserializationContext): Instant {
			val text = p.valueAsString
			if (text.isNullOrBlank()) {
				return ctxt.reportInputMismatch(Instant::class.java, "Instant 不能为空")
			}
			return try {
				AppTimeZone.parseInstant(text)
			} catch (_: Exception) {
				ctxt.reportInputMismatch(Instant::class.java, "无法解析 Instant: %s", text)
			}
		}
	}
}
