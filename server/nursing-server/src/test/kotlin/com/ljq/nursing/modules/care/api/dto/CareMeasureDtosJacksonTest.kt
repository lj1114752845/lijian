package com.ljq.nursing.modules.care.api.dto

import com.ljq.nursing.config.JacksonConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper

class CareMeasureDtosJacksonTest {

    private val mapper = JsonMapper.builder().apply {
        JacksonConfig().asiaShanghaiInstantJsonMapperCustomizer().customize(this)
    }.build()

    @Test
    fun `measure generation count rejects decimal and string numbers`() {
        assertThrows(JacksonException::class.java) {
            mapper.readValue("""{"itemCode":"I1","generateCount":1.5}""", ApplyCareMeasureItemRequest::class.java)
        }
        assertThrows(JacksonException::class.java) {
            mapper.readValue("""{"itemCode":"I1","generateCount":"2"}""", ApplyCareMeasureItemRequest::class.java)
        }
    }

    @Test
    fun `template execution limit rejects decimal and string numbers`() {
        assertThrows(JacksonException::class.java) {
            mapper.readValue("""{"itemCode":"I1","execLimit":1.5}""", CareTplItemPayload::class.java)
        }
        assertThrows(JacksonException::class.java) {
            mapper.readValue("""{"itemCode":"I1","execLimit":"2"}""", CareTplItemPayload::class.java)
        }
    }

    @Test
    fun `integer unlimited null and ST zero values remain deserializable`() {
        assertEquals(
            3,
            mapper.readValue("""{"itemCode":"I1","generateCount":3}""", ApplyCareMeasureItemRequest::class.java).generateCount,
        )
        assertEquals(
            -1,
            mapper.readValue("""{"itemCode":"I1","generateCount":-1}""", ApplyCareMeasureItemRequest::class.java).generateCount,
        )
        assertNull(
            mapper.readValue("""{"itemCode":"I1","generateCount":null}""", ApplyCareMeasureItemRequest::class.java).generateCount,
        )
        assertEquals(
            0,
            mapper.readValue("""{"itemCode":"I1","freq":"ST","generateCount":0}""", ApplyCareMeasureItemRequest::class.java).generateCount,
        )
        assertEquals(
            -1,
            mapper.readValue("""{"itemCode":"I1","execLimit":-1}""", CareTplItemPayload::class.java).execLimit,
        )
        assertNull(
            mapper.readValue("""{"itemCode":"I1","execLimit":null}""", CareTplItemPayload::class.java).execLimit,
        )
        assertEquals(
            0,
            mapper.readValue("""{"itemCode":"I1","freq":"ST","execLimit":0}""", CareTplItemPayload::class.java).execLimit,
        )
    }
}
