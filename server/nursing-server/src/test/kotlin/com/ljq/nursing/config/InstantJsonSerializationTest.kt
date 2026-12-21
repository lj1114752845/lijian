package com.ljq.nursing.config

import com.fasterxml.jackson.module.kotlin.readValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.module.SimpleModule
import java.time.Instant

class InstantJsonSerializationTest {
	data class Payload(val at: Instant)

	@Test
	fun `jackson2 ObjectMapper writes Shanghai offset`() {
		val mapper = JacksonConfig().jackson2ObjectMapper()
		val json = mapper.writeValueAsString(Payload(Instant.parse("2026-09-16T07:35:00Z")))
		assertEquals("""{"at":"2026-09-16T15:35:00+08:00"}""", json)
		val back: Payload = mapper.readValue(json)
		assertEquals(Instant.parse("2026-09-16T07:35:00Z"), back.at)
	}

	@Test
	fun `jackson3 JsonMapper with customizer writes Shanghai offset`() {
		val builder = JsonMapper.builder()
		JacksonConfig().asiaShanghaiInstantJsonMapperCustomizer().customize(builder)
		val mapper = builder.build()
		val json = mapper.writeValueAsString(Payload(Instant.parse("2026-09-16T07:35:00Z")))
		assertEquals("""{"at":"2026-09-16T15:35:00+08:00"}""", json)
		val back = mapper.readValue(json, Payload::class.java)
		assertEquals(Instant.parse("2026-09-16T07:35:00Z"), back.at)
	}
}
