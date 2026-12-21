package com.ljq.his.adapter.neusoftmock

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.HisIntegrationAdapter
import com.ljq.his.api.integration.AdapterContext
import com.ljq.his.api.integration.BloodEventReceipt
import com.ljq.his.api.integration.BloodEventReportData
import com.ljq.his.api.integration.DeliveryAck
import com.ljq.his.api.integration.DeliveryStatus
import com.ljq.his.api.integration.ExecutionReceipt
import com.ljq.his.api.integration.ExecutionReportData
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.IntegrationError
import com.ljq.his.api.integration.IntegrationMessage
import com.ljq.his.api.integration.IntegrationPayload
import com.ljq.his.api.integration.IntegrationReceipt
import com.ljq.his.api.integration.IntegrationRegistry
import com.ljq.his.api.integration.OrderActions
import com.ljq.his.api.integration.OrderReviewReceipt
import com.ljq.his.api.integration.OrderReviewSubmitData
import com.ljq.his.api.integration.ReviewResult
import com.ljq.his.api.integration.SkinTestResultData
import com.ljq.his.api.transport.InboundRawRequest
import java.time.Instant
import java.util.LinkedHashMap

/** HIS 模拟器联调包：护理标准消息与HIS 模拟器模拟服务之间的适配器。 */
class NeusoftMockHisIntegrationAdapter(
    private val props: NeusoftMockAdapterProperties,
    private val objectMapper: ObjectMapper,
    httpClient: NeusoftMockOutboundClient? = null,
) : HisIntegrationAdapter {
    private val inboundMapper = NeusoftMockInboundMapper(objectMapper, props.hospitalCode)
    private val http = httpClient ?: NeusoftMockOutboundClient(props)

    override fun inbound(raw: InboundRawRequest): List<IntegrationMessage<IntegrationPayload>> {
        val text = raw.bodyText.trim()
        if (text.isEmpty()) throw IllegalArgumentException("入站 body 为空")
        val root = try {
            objectMapper.readTree(text)
        } catch (ex: Exception) {
            throw IllegalArgumentException("入站 JSON 无法解析: ${ex.message}")
        }
        val hospitalHeader = headerIgnoreCase(raw.headers, "X-Hospital-Code")
        return inboundMapper.map(root, hospitalHeader)
    }

    override fun deliver(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt> {
        IntegrationRegistry.validate(message)
        return try {
            when (message.category) {
                IntegrationCategories.ORDER -> deliverOrderReview(message, context)
                IntegrationCategories.BLOOD -> deliverBlood(message, context)
                IntegrationCategories.MED_ORAL,
                IntegrationCategories.MED_INJECT,
                IntegrationCategories.INFUSION,
                IntegrationCategories.SKIN,
                IntegrationCategories.SPECIMEN,
                IntegrationCategories.CARE_OP,
                IntegrationCategories.CARE_OP_SCAN,
                -> deliverBedside(message, context)
                else -> unsupported(message)
            }
        } catch (ex: Exception) {
            failure(message, ex.message ?: ex.javaClass.simpleName)
        }
    }

    private fun deliverOrderReview(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt> {
        if (message.action != OrderActions.REVIEW_SUBMITTED) return unsupported(message)
        val data = message.data as OrderReviewSubmitData
        val payload = vendorPayload(message, context) + mapOf(
            "subject" to subjectOf(message),
            "actor" to actorOf(data.reviewer.empNo, data.reviewer.name),
            "refs" to mapOf(
                "hisOrderId" to data.orderId,
                "comboId" to data.comboId.orEmpty(),
                "recipeId" to data.recipeId.orEmpty(),
            ),
            "outcome" to mapOf(
                "statusCode" to data.result.name,
                "statusName" to if (data.result == ReviewResult.APPROVED) "已审核" else "已退回",
                "remark" to data.reason.orEmpty(),
            ),
        )
        return post(message, context, payload) {
            OrderReviewReceipt(data.orderId, data.reviewGeneration, data.result)
        }
    }

    private fun deliverBlood(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt> {
        val data = message.data as BloodEventReportData
        val vendorCode = NeusoftBloodEventCodes.toVendor(message.action).ifBlank { message.action }
        val payload = vendorPayload(message, context) + mapOf(
            "subject" to subjectOf(message),
            "refs" to mapOf(
                "transfusionId" to data.transfusionId,
                "bagId" to data.bagId,
                "bagNo" to data.bagNo,
                "requestNo" to data.requestNo,
                "donationCode" to data.donationCode,
                "issueNo" to data.issueNo,
                "outStoreNo" to data.outStoreNo,
            ),
            "event" to mapOf(
                "eventCode" to vendorCode,
                "eventName" to data.actionName,
                "eventAt" to data.eventAt,
            ),
            "actor" to actorOf(data.operator.empNo, data.operator.name),
            "otherActor" to data.otherOperator?.let { actorOf(it.empNo, it.name) },
            "details" to data.details,
            "remark" to data.remark,
            "outcome" to mapOf("statusCode" to vendorCode),
        )
        return post(message, context, payload) { BloodEventReceipt() }
    }

    private fun deliverBedside(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt> {
        val payload = when (val data = message.data) {
            is ExecutionReportData -> {
                val statusCode = NeusoftBedsideStepCodes.toStatus(message.action).ifBlank { message.action }
                vendorPayload(message, context) + mapOf(
                    "subject" to subjectOf(message),
                    "actor" to actorOf(data.executor.empNo, data.executor.name),
                    "refs" to mapOf(
                        "hisOrderId" to data.orderId,
                        "execPlanId" to data.execPlanId,
                    ),
                    "outcome" to mapOf(
                        "statusCode" to statusCode,
                        "statusName" to data.actionName,
                        "execTimes" to data.execTimes,
                        "remark" to data.remark,
                    ),
                    "details" to data.details,
                )
            }
            is SkinTestResultData -> {
                val statusCode = NeusoftBedsideStepCodes.toStatus(message.action).ifBlank { message.action }
                vendorPayload(message, context) + mapOf(
                    "subject" to subjectOf(message),
                    "actor" to actorOf(data.recorder.empNo, data.recorder.name),
                    "refs" to mapOf(
                        "hisOrderId" to data.orderId.orEmpty(),
                        "execPlanId" to data.execPlanId.orEmpty(),
                        "recordId" to data.recordId.orEmpty(),
                    ),
                    "outcome" to mapOf(
                        "statusCode" to statusCode,
                        "statusName" to data.actionName,
                        "result" to data.result,
                        "content" to data.reaction.orEmpty(),
                        "remark" to data.remark.orEmpty(),
                        "testTime" to data.testTime.orEmpty(),
                        "readTime" to data.readTime.orEmpty(),
                        "site" to data.site.orEmpty(),
                        "siteName" to data.siteName.orEmpty(),
                        "observeMin" to data.observeMin.orEmpty(),
                        "method" to data.method.orEmpty(),
                        "drugName" to data.drugName.orEmpty(),
                    ),
                )
            }
            else -> return unsupported(message)
        }
        return post(message, context, payload) {
            val execPlanId = when (val data = message.data) {
                is ExecutionReportData -> data.execPlanId
                is SkinTestResultData -> data.execPlanId.orEmpty()
                else -> ""
            }
            ExecutionReceipt(execPlanId)
        }
    }

    private fun vendorPayload(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): Map<String, Any?> = mapOf(
        "requestId" to message.messageId,
        "category" to message.category,
        "action" to message.action,
        "hospitalCode" to (context.hospitalCode ?: message.hospitalCode),
    )

    private fun subjectOf(message: IntegrationMessage<IntegrationPayload>): Map<String, Any?> = mapOf(
        "patientId" to message.subject?.patientId,
        "cureNo" to message.subject?.visitNo,
        "visitId" to message.subject?.visitId,
        "visitSqNo" to message.subject?.visitSqNo,
        "visitTypeCode" to message.subject?.visitTypeCode,
        "visitTypeName" to message.subject?.visitTypeName,
        "wardCode" to message.subject?.wardCode,
        "wardName" to message.subject?.wardName,
        "deptCode" to message.subject?.deptCode,
        "deptName" to message.subject?.deptName,
        "bedNo" to message.subject?.bedNo,
    )

    private fun actorOf(empNo: String, name: String): Map<String, Any?> = mapOf(
        "empNo" to empNo,
        "name" to name,
    )

    private fun post(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
        payload: Map<String, Any?>,
        receipt: () -> IntegrationReceipt,
    ): DeliveryAck<IntegrationReceipt> {
        val path = NeusoftMockOutboundRoutes.pathFor(message.category, message.action)
        val action = NeusoftMockOutboundRoutes.actionFor(message.category, message.action)
        val headers = mapOf(
            "methodName" to action,
            "X-HIP-Action" to action,
            "Content-Type" to "application/json",
        )
        return try {
            val result = http.postJson(path, LinkedHashMap(payload), headers)
            val httpOk = result.httpStatus in 200..299
            val ackError = if (httpOk) ackErrorOf(result.bodyText) else "HTTP ${result.httpStatus}"
            val duplicate = httpOk && isDuplicate(result.bodyText)
            val accepted = httpOk && ackError == null
            DeliveryAck(
                messageId = message.messageId,
                status = when {
                    accepted && duplicate -> DeliveryStatus.DUPLICATE
                    accepted -> DeliveryStatus.ACCEPTED
                    result.httpStatus in 400..499 -> DeliveryStatus.PERMANENT_FAILURE
                    else -> DeliveryStatus.RETRYABLE_FAILURE
                },
                ackId = message.messageId,
                confirmedAt = if (accepted) Instant.now() else null,
                receipt = if (accepted) receipt() else null,
                error = if (accepted) null else IntegrationError(
                    code = "DELIVERY_FAILED",
                    message = ackError.orEmpty(),
                    retryable = result.httpStatus !in 400..499,
                ),
                rawResponse = result.bodyText,
                httpStatus = result.httpStatus,
                vendorPath = path,
            )
        } catch (ex: Exception) {
            failure(message, ex.message ?: ex.javaClass.simpleName, path)
        }
    }

    private fun failure(
        message: IntegrationMessage<IntegrationPayload>,
        reason: String,
        path: String? = null,
    ): DeliveryAck<IntegrationReceipt> = DeliveryAck(
        messageId = message.messageId,
        status = DeliveryStatus.RETRYABLE_FAILURE,
        error = IntegrationError("DELIVERY_EXCEPTION", reason, true),
        vendorPath = path,
    )

    private fun unsupported(message: IntegrationMessage<IntegrationPayload>): DeliveryAck<IntegrationReceipt> = DeliveryAck(
        messageId = message.messageId,
        status = DeliveryStatus.UNSUPPORTED,
        error = IntegrationError(
            code = "UNSUPPORTED",
            message = "当前 adapter 未实现 ${message.category}/${message.action}",
            retryable = false,
        ),
    )

    private fun isDuplicate(bodyText: String?): Boolean {
        val root = runCatching { objectMapper.readTree(bodyText ?: "") }.getOrNull() ?: return false
        if (root.path("duplicate").asBoolean(false)) return true
        val code = root.path("code").asText("").trim()
        val ackCode = root.path("ackCode").asText("").trim()
        return code.equals("DUPLICATE", true) || ackCode.equals("AD", true) || ackCode.equals("DUPLICATE", true)
    }

    /** HTTP 2xx 也必须通过业务应答校验；空体、非对象或缺业务应答字段均失败。 */
    private fun ackErrorOf(bodyText: String?): String? {
        if (bodyText.isNullOrBlank()) return "HIS 应答体为空"
        val root = try {
            objectMapper.readTree(bodyText)
        } catch (_: Exception) {
            return "HIS 应答非 JSON"
        }
        if (root == null || !root.isObject) return "HIS 应答非 JSON 对象"
        val code = root.path("code").asText("").trim()
        val ackCode = root.path("ackCode").asText("").trim()
        val message = root.path("message").asText("").trim()
        val hasSuccess = root.path("success").isBoolean
        return when {
            code.equals("FAIL", true) || code.equals("FAILED", true) -> message.ifBlank { code }
            ackCode.isNotBlank() && !ackCode.equals("AA", true) &&
                !ackCode.equals("AD", true) && !ackCode.equals("DUPLICATE", true) -> message.ifBlank { "HIS 应答失败：$ackCode" }
            hasSuccess && !root.path("success").asBoolean() -> message.ifBlank { "HIS 应答失败" }
            code.isBlank() && ackCode.isBlank() && !hasSuccess && !root.path("duplicate").asBoolean(false) ->
                "HIS 应答缺少业务应答结构(code/ackCode/success)"
            else -> null
        }
    }

    private fun headerIgnoreCase(headers: Map<String, String>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}
