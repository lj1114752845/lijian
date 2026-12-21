package com.ljq.his.adapter.neusoftmock

/**
 * 护理内部输血事件码 → HIS 模拟器 HIRP014 事件码。
 * 护理流程里「步骤码即出站码」，厂家编码差异全部收敛在 adapter。
 *
 * HIRP014 字典：1 知情同意 / 2 用血核准 / 3 配血 / 6 发血 / 9 血袋核收 / 10 床旁输注 /
 * 11 输血巡回开始 / 14 输血开始后15分钟 / 15 输血结束 / 16 输血结束后15分钟 /
 * 17 填写输血记录 / 12 血袋回收 / 13 血袋销毁。
 *
 * PRE_ASSESS / VITAL / POST_ASSESS 为文书节点，HIS 模拟器预集成表暂无对应编号，
 * 这里先占用 mock 扩展码 18/19/20；REACTION HIS 模拟器走独立的「注册输血不良反应」服务，
 * HIRP014 无编码，暂用 mock 扩展码 21，真实项目按院方接口表调整。
 * 未映射的内部码原样透传，adapter 不认识的码由接收方忽略。
 */
object NeusoftBloodEventCodes {
	private val VENDOR_CODES = mapOf(
		"RECEIVE" to "9",
		"START" to "10",
		"TOUR" to "11",
		"RECYCLE" to "12",
		"DESTROY" to "13",
		"OBSERVE" to "14",
		"END" to "15",
		// 中止输血复用 END(15)：HIRP014 无独立中止事件
		"ABORT" to "15",
		"POST_OBSERVE" to "16",
		"RECORD" to "17",
		// 文书节点（mock 扩展码；真实厂家未配置时按院方接口表映射或忽略）
		"PRE_ASSESS" to "18",
		"VITAL" to "19",
		"POST_ASSESS" to "20",
		// 输血反应：HIS 模拟器走「注册输血不良反应」服务，HIRP014 无对应码
		"REACTION" to "21",

	)

	fun toVendor(code: String?): String {
		val key = code?.trim()?.uppercase().orEmpty()
		if (key.isEmpty()) return ""
		return VENDOR_CODES[key] ?: key
	}
}
