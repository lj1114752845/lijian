package com.ljq.his.adapter.neusoftmock

/**
 * 护理床旁步骤码 → ORDER_EXEC / SKIN_TEST 的 statusCode。
 * 护理侧「步骤码即出站码」，厂家 statusCode 差异全部收敛在 adapter；
 * 新增步骤若厂家接口表另有编码，在此追加映射即可，护理业务不改。
 *
 * 对接真实 HIS 模拟器医嘱执行事件（POOR_IN200901UV）时对应 HIRP020：
 * EXEC / START / RESULT → 22 医嘱执行、TOUR → 17 输液巡回、END → 18 输液结束；
 * 皮试核对（VERIFY）与双人核对属护理本地闸门，不出站。
 */
object NeusoftBedsideStepCodes {
	private val STATUS_CODES = mapOf(
		"EXEC" to "DONE",
		"START" to "STARTED",
		"END" to "DONE",
		"RESULT" to "DONE",
		"VERIFY" to "DONE",
		"TOUR" to "DONE",
	)

	fun toStatus(code: String?): String {
		val key = code?.trim()?.uppercase().orEmpty()
		if (key.isEmpty()) return ""
		return STATUS_CODES[key] ?: key
	}
}
