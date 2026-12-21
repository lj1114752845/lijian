package com.ljq.nursing.modules.integration.infra
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.Direction
import com.ljq.his.api.integration.AggregateRef
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.MessageKind
import com.ljq.his.api.integration.SubjectRef
import org.springframework.stereotype.Component
import java.time.Instant

/** 按 Action 注册类型持久化和恢复标准消息，厂家原始报文不参与编解码。 */
@Component
class IntegrationMessageCodec(
	mapper: ObjectMapper,
) {
	private val mapper = mapper.copy().registerModule(integrationInstantModule())
	fun encode(message: IntegrationMessage<IntegrationPayload>): String {
		IntegrationRegistry.validate(message)
		return mapper.writeValueAsString(message)
	}

	fun decode(raw: String): IntegrationMessage<IntegrationPayload> {
		val root = mapper.readTree(raw)
		val action = root.path("action").asText().trim()
		val category = root.path("category").asText().trim()
		val direction = Direction.valueOf(root.path("direction").asText())
		val definition = IntegrationRegistry.require(category, action, direction)
		val data = mapper.treeToValue(root.path("data"), definition.payloadType.java) as IntegrationPayload
		val aggregateNode = root.path("aggregate")
		val subjectNode = root.path("subject")
		return IntegrationMessage(
			messageId = root.path("messageId").asText(),
			direction = direction,
			messageKind = MessageKind.valueOf(root.path("messageKind").asText()),
			category = root.path("category").asText(),
			action = action,
			contractVersion = root.path("contractVersion").asInt(1),
			occurredAt = Instant.parse(root.path("occurredAt").asText()),
			aggregate = AggregateRef(
				type = aggregateNode.path("type").asText(),
				id = aggregateNode.path("id").asText(),
				sourceVersion = aggregateNode.path("sourceVersion").takeIf { it.isNumber }?.longValue(),
			),
			subject = if (subjectNode.isObject) {
				SubjectRef(
					patientId = nullableText(subjectNode, "patientId"),
					visitId = nullableText(subjectNode, "visitId"),
					visitNo = nullableText(subjectNode, "visitNo"),
					visitSqNo = nullableText(subjectNode, "visitSqNo"),
					visitTypeCode = nullableText(subjectNode, "visitTypeCode"),
					visitTypeName = nullableText(subjectNode, "visitTypeName"),
					wardCode = nullableText(subjectNode, "wardCode"),
					wardName = nullableText(subjectNode, "wardName"),
					deptCode = nullableText(subjectNode, "deptCode"),
					deptName = nullableText(subjectNode, "deptName"),
					bedNo = nullableText(subjectNode, "bedNo"),
				)
			} else {
				null
			},
			data = data,
			correlationId = nullableText(root, "correlationId"),
				hospitalCode = nullableText(root, "hospitalCode"),
		)
	}

	private fun nullableText(node: com.fasterxml.jackson.databind.JsonNode, field: String): String? {
		val value = node.path(field)
		if (value.isMissingNode || value.isNull) return null
		return value.asText().trim().ifBlank { null }
	}
}
