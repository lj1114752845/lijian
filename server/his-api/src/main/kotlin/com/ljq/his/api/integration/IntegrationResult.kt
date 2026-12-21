package com.ljq.his.api.integration

import com.ljq.his.api.Direction

/**
 * 单条入站消息的处理终态。
 *
 * - APPLIED：已由标准 Binding 落库。
 * - RULE_ONLY：无业务 handler，交由护理规则决策（CUSTOM 常见）。
 * - RECEIVED：仅记录收到，未产生业务变更。
 * - IGNORED：adapter 显式忽略，护理不消费。
 * - DUPLICATE：messageId 已处理过，幂等命中。
 * - NO_CHANGE：数据无变化。
 * - REJECTED：入参或契约校验失败（业务或参数错误）。
 * - FAILED：系统内部失败，可重试。
 */
enum class InboundStatus {
    APPLIED,
    RULE_ONLY,
    RECEIVED,
    IGNORED,
    DUPLICATE,
    NO_CHANGE,
    REJECTED,
    FAILED,
}

/**
 * 出站投递的业务状态。
 *
 * 只有 ACCEPTED 与 DUPLICATE 表示 HIS 业务已确认；
 * 其余状态不得视为确认，护理业务须回滚并由操作人重新提交原动作。
 */
enum class DeliveryStatus {
    ACCEPTED,
    DUPLICATE,
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE,
    UNSUPPORTED,
}

/**
 * 标准错误对象。
 *
 * @param code 错误码，不能为空。
 * @param message 错误说明，不能为空；不得包含敏感信息。
 * @param retryable 是否可重试；参数/契约类错误应为 false。
 */
data class IntegrationError(
    val code: String,
    val message: String,
    val retryable: Boolean,
) {
    init {
        require(code.isNotBlank()) { "error.code 不能为空" }
        require(message.isNotBlank()) { "error.message 不能为空" }
    }
}

/**
 * 入站处理摘要回执：统计本次处理的新增、更新与跳过条数。
 *
 * @param created 新增条数。
 * @param updated 更新条数。
 * @param skipped 跳过条数。
 * @param details 附加明细，默认空。
 */
data class ProcessingReceipt(
    val created: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val details: Map<String, String> = emptyMap(),
) : IntegrationReceipt

/**
 * 单条入站消息的处理结果，由 HisInboundCallback 批量返回给 adapter。
 *
 * @param messageId 对应消息幂等键。
 * @param status 处理终态。
 * @param duplicate 是否幂等命中。
 * @param receipt 处理摘要，可为空。
 * @param error 错误信息，可为空。
 */
data class ProcessingResult(
    val messageId: String,
    val status: InboundStatus,
    val duplicate: Boolean = false,
    val receipt: ProcessingReceipt? = null,
    val error: IntegrationError? = null,
)

/**
 * 出站投递应答，adapter 对 deliver 的返回值。
 *
 * @param messageId 对应出站消息幂等键，须与请求一致。
 * @param status 业务投递状态。
 * @param ackId HIS 应答标识，可为空。
 * @param confirmedAt 业务确认时间，可为空。
 * @param receipt 业务回执，仅确认时给出。
 * @param error 错误信息，可为空。
 * @param rawResponse HIS 原始应答体（证据留存）：adapter 原样透传 HTTP body；无应答时为 null，不得用 receipt 摘要冒充。
 * @param httpStatus HTTP 状态码，可为空。
 * @param vendorPath 厂家接口路径，可为空。
 */
data class DeliveryAck<out R : IntegrationReceipt>(
    val messageId: String,
    val status: DeliveryStatus,
    val ackId: String? = null,
    val confirmedAt: java.time.Instant? = null,
    val receipt: R? = null,
    val error: IntegrationError? = null,
    /** HIS 原始应答体（证据留存）：adapter 原样透传 HTTP body；无应答时为 null，不得用 receipt 摘要冒充。 */
    val rawResponse: String? = null,
    val httpStatus: Int? = null,
    val vendorPath: String? = null,
) {
    /**
     * 是否已获 HIS 业务确认：仅 ACCEPTED 或幂等 DUPLICATE 为真。
     *
     * HTTP 2xx、已入队、技术投递成功均为 false。
     */
    val accepted: Boolean get() = status == DeliveryStatus.ACCEPTED || status == DeliveryStatus.DUPLICATE
}
