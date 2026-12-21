package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import java.time.Instant

/**
 * 标准业务载荷标记接口。
 *
 * 标准 action 的 data 必须是其在 IntegrationRegistry 注册的具体类型，
 * 不接受无约束 Map，也不承载厂家私有报文。具体实现见各 *Data / *Snapshot 类型。
 */
interface IntegrationPayload

/**
 * 标准业务回执标记接口。
 *
 * 表示 adapter 归一后的业务应答，厂家原始响应不属于该模型（原始应答体放在 DeliveryAck.rawResponse）。
 */
interface IntegrationReceipt

/** 空业务回执，用于不需要返回具体回执内容的出站 action。 */
object EmptyReceipt : IntegrationReceipt

/**
 * 聚合引用：标识本条消息所作用的业务对象。
 *
 * @param type 聚合类型，例如 ORDER、VISIT，不能为空。
 * @param id 聚合对象标识，不能为空。
 * @param sourceVersion 数据源版本号，可为空；用于标识版本而非数据库行号。
 */
data class AggregateRef(
    val type: String,
    val id: String,
    val sourceVersion: Long? = null,
) {
    init {
        require(type.isNotBlank()) { "aggregate.type 不能为空" }
        require(id.isNotBlank()) { "aggregate.id 不能为空" }
    }
}

/**
 * 患者与就诊上下文引用，全部字段可空。
 *
 * 通常至少提供 patientId 或 visitNo 之一；床旁执行类出站消息依赖 visitNo 与 patientId
 * 触发护理规则，缺失时规则发布会被跳过。
 */
data class SubjectRef(
    val patientId: String? = null,
    val visitId: String? = null,
    val visitNo: String? = null,
    val visitSqNo: String? = null,
    val visitTypeCode: String? = null,
    val visitTypeName: String? = null,
    val wardCode: String? = null,
    val wardName: String? = null,
    val deptCode: String? = null,
    val deptName: String? = null,
    val bedNo: String? = null,
)

/**
 * 消息种类。
 *
 * - EVENT：既成事实的通知（绝大多数入站消息及出站执行结果均为 EVENT）。
 * - COMMAND：要求接收方执行某个动作；当前生产契约尚未使用。
 */
enum class MessageKind { EVENT, COMMAND }

/**
 * 护理与厂家 adapter 之间唯一的标准消息模型，入站与出站共用。
 *
 * 路由由 direction + category + action 三元组决定，messageId 是幂等键，
 * data 是与该三元组注册的 payloadType 一致的强类型载荷。
 *
 * @param messageId 幂等键，不能为空；出站为跨进程稳定的业务键（如 BE-WORK:...），HTTP 请求号不得代替。
 * @param direction 消息流向，决定查找哪一侧的契约注册。
 * @param messageKind 消息种类，由构造方显式给出。
 * @param category 业务类别，不能为空；与 action 共同定位契约。
 * @param action 动作码，不能为空；开放类别下可为医院自定义字符串。
 * @param contractVersion 契约版本，默认 1，必须大于 0；由 Registry.validate 校验一致性。
 * @param occurredAt 业务发生时间（Instant），由消息构造方给出。
 * @param aggregate 本消息作用的聚合对象引用。
 * @param subject 患者/就诊上下文，可为空。
 * @param data 强类型业务载荷，须匹配注册类型。
 * @param correlationId 跨消息关联号，可为空。
 * @param hospitalCode 院区编码，可为空。
 */
data class IntegrationMessage<out P : IntegrationPayload>(
    val messageId: String,
    val direction: Direction,
    val messageKind: MessageKind,
    val category: String,
    val action: String,
    val contractVersion: Int = 1,
    val occurredAt: Instant,
    val aggregate: AggregateRef,
    val subject: SubjectRef? = null,
    val data: P,
    val correlationId: String? = null,
    val hospitalCode: String? = null,
) {
    init {
        require(messageId.isNotBlank()) { "messageId 不能为空" }
        require(category.isNotBlank()) { "category 不能为空" }
        require(action.isNotBlank()) { "action 不能为空" }
        require(contractVersion > 0) { "contractVersion 必须大于 0" }
    }
}

/**
 * 仅用于 adapter 与集成审计的技术上下文，不进入护理业务决策。
 *
 * @param adapterId adapter 标识，不能为空。
 * @param hospitalCode 院区编码，可为空。
 * @param vendorAction 对应厂家原始动作码，可为空。
 * @param protocol 协议标识，可为空。
 * @param endpointId 厂家端点标识，可为空。
 * @param rawRequestRef 原始请求引用，可为空。
 * @param rawResponseRef 原始应答引用，可为空。
 * @param receivedAt 接收时间，可为空。
 * @param attributes 扩展属性，默认空。
 */
data class AdapterContext(
    val adapterId: String,
    val hospitalCode: String? = null,
    val vendorAction: String? = null,
    val protocol: String? = null,
    val endpointId: String? = null,
    val rawRequestRef: String? = null,
    val rawResponseRef: String? = null,
    val receivedAt: Instant? = null,
    val attributes: Map<String, Any?> = emptyMap(),
) {
    init {
        require(adapterId.isNotBlank()) { "adapterId 不能为空" }
    }
}
