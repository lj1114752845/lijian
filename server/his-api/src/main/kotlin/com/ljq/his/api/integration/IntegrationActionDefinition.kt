package com.ljq.his.api.integration

import com.ljq.his.api.Direction
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/**
 * 出站投递策略。
 *
 * ACK_FIRST：只有当 adapter 返回业务 ACCEPTED 或幂等 DUPLICATE 才算 HIS 已确认；
 * HTTP 2xx、已入队、后台重试或最终一致均不算确认。当前仅此一种策略。
 */
enum class DeliveryPolicy { ACK_FIRST }

/**
 * 一个标准 action 的契约定义：由 direction + category + code 唯一确定。
 *
 * 构造时强制校验：category、code 非空，contractVersion 大于 0，
 * 且出站方向必须声明 ACK_FIRST 策略。
 *
 * @param P 该 action 的载荷类型，须实现 IntegrationPayload。
 * @param R 该 action 的回执类型，须实现 IntegrationReceipt。
 * @param category 业务类别。
 * @param code 动作码；开放类别固定为 *，并置 openAction = true。
 * @param direction 消息流向，参与注册键。
 * @param messageKind 消息种类。
 * @param contractVersion 契约版本，默认应为 1。
 * @param payloadType data 字段的运行时类型，由 Registry.validate 校验。
 * @param receiptType 回执的运行时类型。
 * @param deliveryPolicy 投递策略；出站必须为 ACK_FIRST。
 * @param description 说明，默认取 code。
 * @param openAction 是否为开放类别（出站类别或 CUSTOM 入站）。
 * @param requiredFields 必填字段集合，当前仅作声明，未参与 validate 校验。
 */
data class IntegrationActionDefinition<P : IntegrationPayload, R : IntegrationReceipt>(
	val category: String,
	val code: String,
	val direction: Direction,
	val messageKind: MessageKind,
	val contractVersion: Int,
	val payloadType: KClass<P>,
	val receiptType: KClass<R>,
	val deliveryPolicy: DeliveryPolicy? = null,
	val description: String = "",
	val openAction: Boolean = false,
	val requiredFields: Set<String> = emptySet(),
) {
	init {
		require(category.isNotBlank()) { "action.category 不能为空" }
		require(code.isNotBlank()) { "action.code 不能为空" }
		require(contractVersion > 0) { "contractVersion 必须大于 0" }
		require(direction != Direction.OUT || deliveryPolicy == DeliveryPolicy.ACK_FIRST) {
			"出站 action 必须 ACK-first: $category/$code"
		}
	}
}

/**
 * category/action/Payload/Receipt 的唯一注册入口与查询校验器。
 *
 * 固定动作按 Key 精确注册；开放类别（出站类别或 CUSTOM 入站）按 Key(category, "*", direction) 注册。
 * 初始化时把 IntegrationActionDefaults 中的生产契约全部注册进来；查找时先精确匹配，
 * 未命中再回退到开放类别并把定义中的 code 改写为实际 action。
 */
object IntegrationRegistry {
	/** 契约注册键：category、action 均按 trim + 大写归一化，direction 参与区分。 */
	private data class Key(val category: String, val action: String, val direction: Direction)

	private val actions = ConcurrentHashMap<Key, IntegrationActionDefinition<*, *>>()
	private val openCategories = ConcurrentHashMap<Key, IntegrationActionDefinition<*, *>>()

	init {
		IntegrationActionDefaults.all.forEach { definition ->
			if (definition.openAction) registerOpenCategory(definition) else register(definition)
		}
	}

	/**
	 * 注册一个固定动作契约，重复注册同一键会抛异常。
	 *
	 * @param action 必须是非开放动作（openAction = false）。
	 */
	fun register(action: IntegrationActionDefinition<*, *>) {
		require(!action.openAction) { "开放 action 契约不能按固定动作注册" }
		val key = key(action.category, action.code, action.direction)
		require(!actions.containsKey(key)) { "重复注册 Integration action: $key" }
		actions[key] = action
	}

	/** 批量注册固定动作契约，逐个调用 [register]。 */
	fun registerAll(items: Collection<IntegrationActionDefinition<*, *>>) = items.forEach(::register)

	/**
	 * 注册一个开放类别契约。
	 *
	 * 仅允许出站类别或 CUSTOM 入站类别，且 code 必须为 *；重复注册同一键会抛异常。
	 */
	private fun registerOpenCategory(definition: IntegrationActionDefinition<*, *>) {
		val outbound = definition.direction == Direction.OUT
		val customInbound = definition.direction == Direction.IN && definition.category == IntegrationCategories.CUSTOM
		require(definition.openAction && (outbound || customInbound) && definition.code == "*") {
			"开放 action 契约只用于出站类别或 CUSTOM 入站类别，且 code 必须为 *"
		}
		val key = key(definition.category, "*", definition.direction)
		require(!openCategories.containsKey(key)) { "重复注册开放 Integration category: $key" }
		openCategories[key] = definition
	}

	/**
	 * 按归一化后的 category + action + direction 查找契约定义。
	 *
	 * 查找顺序：先精确匹配固定动作；未命中时回退到同类别的开放定义，
	 * 并把返回定义的 code 改为传入的实际 action；都未命中返回 null。
	 * CUSTOM 入站的 action 必须以下划线前缀 CUSTOM_ 开头，否则抛异常。
	 *
	 * @return 命中的定义；开放类别命中时其 code 为实际 action。
	 */
	fun find(category: String, action: String, direction: Direction): IntegrationActionDefinition<*, *>? {
		val normalizedCategory = category.trim().uppercase()
		val normalizedAction = action.trim().uppercase()
		if (normalizedCategory == IntegrationCategories.CUSTOM && direction == Direction.IN) {
			require(normalizedAction.startsWith("CUSTOM_")) { "CUSTOM action 必须以 CUSTOM_ 开头: $normalizedAction" }
		}
		return actions[key(normalizedCategory, normalizedAction, direction)]
			?: openCategories[key(normalizedCategory, "*", direction)]?.copy(code = normalizedAction)
	}

	/**
	 * 与 [find] 相同，但未注册时抛出 IllegalArgumentException。
	 *
	 * @return 命中的契约定义。
	 */
	fun require(category: String, action: String, direction: Direction): IntegrationActionDefinition<*, *> {
		val definition = find(category, action, direction)
			?: throw IllegalArgumentException("未注册的 Integration action: $category/$action/$direction")
		return definition
	}

	/** 返回全部已注册的固定动作，按 category、code、direction 名称排序；不含开放类别。 */
	fun all(): Collection<IntegrationActionDefinition<*, *>> =
		actions.values.sortedWith(compareBy({ it.category }, { it.code }, { it.direction.name }))

	/**
	 * 校验一条标准消息与其注册契约是否一致。
	 *
	 * 依次校验：action 已注册、契约版本等于注册版本、data 是注册的 payloadType 实例。
	 * 任一不符抛 IllegalArgumentException。注意不校验 requiredFields 与 receiptType。
	 */
	fun validate(message: IntegrationMessage<IntegrationPayload>) {
		val definition = require(message.category, message.action, message.direction)
		require(message.contractVersion == definition.contractVersion) {
			"action ${message.category}/${message.action} 契约版本不符: ${message.contractVersion} != ${definition.contractVersion}"
		}
		require(definition.payloadType.isInstance(message.data)) {
			"action ${message.category}/${message.action} 需要 ${definition.payloadType.qualifiedName}，实际为 ${message.data::class.qualifiedName}"
		}
	}

	/** 生成归一化注册键：category、action 均 trim + 大写。 */
	private fun key(category: String, action: String, direction: Direction) =
		Key(category.trim().uppercase(), action.trim().uppercase(), direction)
}

/** 生产默认契约集合：入站注册目录 + 出站注册目录，供 IntegrationRegistry 初始化。 */
private object IntegrationActionDefaults {
	/** 全部生产契约定义，初始化时由 Registry 逐个注册。 */
	val all: List<IntegrationActionDefinition<*, *>> =
		integrationInboundDefinitions() + integrationOutboundDefinitions()
}
