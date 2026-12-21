package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.module.SimpleModule
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SubjectRef
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 厂家归一字段 → 标准 IntegrationMessage；仅存在于 adapter 边界。 */
class NeusoftIntegrationMessageFactory(
    mapper: ObjectMapper,
) {
    private val typedMapper = mapper.copy().findAndRegisterModules()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .registerModule(SimpleModule().addDeserializer(Instant::class.java, FlexibleInstantDeserializer()))

    fun create(
        eventId: String,
        category: String,
        action: String,
        hospitalCode: String?,
        message: Map<String, Any?>,
    ): IntegrationMessage<IntegrationPayload> {
        val definition = IntegrationRegistry.require(category, action, Direction.IN)
        val normalized = normalizeMap(message)
        val occurredAt = occurredAtOf(normalized)
        val data = typedMapper.convertValue(normalized, definition.payloadType.java) as IntegrationPayload
        val visitNo = scalar(normalized, "visitNo")
        val patientId = scalar(normalized, "patientId") ?: nested(normalized, "patient", "patientId")
        return IntegrationMessage(
            messageId = eventId,
            direction = Direction.IN,
            messageKind = MessageKind.EVENT,
            category = definition.category,
            action = action,
            occurredAt = occurredAt,
            aggregate = AggregateRef(type = definition.category, id = aggregateId(eventId, normalized)),
            subject = SubjectRef(
                patientId = patientId,
                visitId = scalar(normalized, "visitId") ?: nested(normalized, "visit", "visitId"),
                visitNo = visitNo,
            ),
            data = data,
            hospitalCode = hospitalCode,
        )
    }

    private fun aggregateId(eventId: String, message: Map<String, Any?>): String {
        val plans = message["plans"] as? List<*>
        val firstPlan = plans?.firstOrNull() as? Map<*, *>
        val candidates = listOf(
            firstPlan?.get("execPlanId"),
            message["orderId"], message["surgeryId"], message["requestId"],
            message["reportId"], message["criticalId"], message["specimenId"], message["bagNo"],
            message["taskNo"], message["sourceRefId"], message["dictType"], message["staffId"],
            message["visitNo"], nested(message, "visit", "visitNo"),
        )
        return candidates.firstOrNull { it?.toString()?.isNotBlank() == true }?.toString() ?: eventId
    }

    /** 厂家事件时间优先；未提供时回退处理时间。 */
    private fun occurredAtOf(message: Map<String, Any?>): Instant {
        val raw = listOf("occurredAt", "eventTime", "reportTime", "transferredAt", "occurredTime")
            .firstNotNullOfOrNull { scalar(message, it) }
            ?: return Instant.now()
        return parseInstant(raw)
    }

    private fun parseInstant(value: String): Instant =
        runCatching { Instant.parse(value) }.getOrElse {
            runCatching { OffsetDateTime.parse(value).toInstant() }.getOrElse {
                runCatching {
                    LocalDateTime.parse(value).atZone(ZoneId.of("Asia/Shanghai")).toInstant()
                }.getOrElse {
                    runCatching {
                        LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                            .atZone(ZoneId.of("Asia/Shanghai")).toInstant()
                    }.getOrElse { Instant.now() }
                }
            }
        }

    private fun scalar(message: Map<String, Any?>, key: String): String? =
        message[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private fun nested(message: Map<String, Any?>, section: String, key: String): String? =
        (message[section] as? Map<*, *>)?.get(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        val KEY_ALIASES = mapOf(
            "hisOrderId" to "orderId",
            "hisIssueId" to "issueId",
            "hisVisitId" to "visitId",
            "cureNo" to "visitNo",
            "patientName" to "name",
            "deptHisCode" to "deptCode",
            "wardHisCode" to "wardCode",
        )
    }

    private fun normalize(value: Any?, key: String? = null): Any? = when (value) {
        is Map<*, *> -> normalizeMap(value)
        is List<*> -> value.mapNotNull { normalize(it, key) }
        else -> value
    }

    private fun normalizeMap(value: Map<*, *>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(value.size)
        val sources = HashMap<String, String>(value.size)
        for ((k, v) in value.entries) {
            if (v == null) continue
            val oldKey = k.toString()
            val newKey = KEY_ALIASES[oldKey] ?: oldKey
            val normalized = normalize(v, newKey)
            if (out.containsKey(newKey) && out[newKey] != normalized) {
                throw IllegalArgumentException(
                    "报文同时携带 ${sources[newKey]} 与 $oldKey（归一为 $newKey）且取值不同，无法确定以哪个为准",
                )
            }
            sources.putIfAbsent(newKey, oldKey)
            out[newKey] = normalized
        }
        return out
    }
}

private class FlexibleInstantDeserializer : JsonDeserializer<Instant>() {
    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): Instant? {
        val value = p.valueAsString?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(value) }.getOrElse {
            runCatching { OffsetDateTime.parse(value).toInstant() }.getOrElse {
                LocalDateTime.parse(value).atZone(ZoneId.of("Asia/Shanghai")).toInstant()
            }
        }
    }
}
