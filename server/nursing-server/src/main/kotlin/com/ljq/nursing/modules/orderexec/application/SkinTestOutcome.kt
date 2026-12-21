package com.ljq.nursing.modules.orderexec.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys

/**
 * 皮试结果契约（文书步骤 JSONata 求值后）。
 * 现行 result：NEG | POS | WEAK_POS（模板须直接产出，护理不再猜阴阳性别名）。
 */
object SkinTestOutcome {
	const val NEG = "NEG"
	const val POS = "POS"
	const val WEAK_POS = "WEAK_POS"

	private val LABELS = mapOf(
		NEG to "阴性",
		POS to "阳性",
		WEAK_POS to "弱阳性",
	)

	data class Parsed(
		val resultCode: String,
		val resultName: String,
		val hisOrderId: String?,
		val execPlanId: String?,
		val testTime: String?,
		val readTime: String?,
		val site: String?,
		val siteName: String?,
		val observeMin: String?,
		val reaction: String?,
		val remark: String?,
		val method: String?,
		val drugName: String?,
	)

	fun parse(
		extracted: Map<String, String?>?,
		payload: Map<String, Any?>,
	): Parsed {
		if (extracted == null) {
			throw BizException.badRequest("皮试结果步未配置抽数 JSONata 或抽数结果为空")
		}
		return parseFromExtract(extracted, payload)
	}

	/** 只认现行三码；非法返回 null。 */
	fun normalizeResult(raw: String?): Pair<String, String>? {
		val u = raw?.trim()?.uppercase().orEmpty()
		if (u.isEmpty()) return null
		val label = LABELS[u] ?: return null
		return u to label
	}

	private fun parseFromExtract(
		ex: Map<String, String?>,
		payload: Map<String, Any?>,
	): Parsed {
		fun f(key: String): String? = ex[key]?.trim()?.ifBlank { null }
		val result = normalizeResult(f("result"))
			?: throw BizException.badRequest("请填写皮试结果（NEG/POS/WEAK_POS）")
		val hisOrderId = firstNonBlank(
			f("hisOrderId"),
			payload[HisTaskPayloadKeys.HIS_ORDER_ID]?.toString(),
		)
		val execPlanId = firstNonBlank(
			f("execPlanId"),
			payload[HisTaskPayloadKeys.EXEC_PLAN_ID]?.toString(),
		)
		if (hisOrderId.isNullOrBlank() && execPlanId.isNullOrBlank()) {
			throw BizException.badRequest("皮试结果缺少医嘱号或执行计划号")
		}
		return Parsed(
			resultCode = result.first,
			resultName = result.second,
			hisOrderId = hisOrderId,
			execPlanId = execPlanId,
			testTime = f("testTime"),
			readTime = f("readTime"),
			site = firstNonBlank(f("site"), f("siteName")),
			siteName = firstNonBlank(f("siteName"), f("site")),
			observeMin = f("observeMin"),
			reaction = f("reaction"),
			remark = f("remark"),
			method = firstNonBlank(f("methodText"), f("method")),
			drugName = firstNonBlank(
				f("drugName"),
				payload[HisTaskPayloadKeys.ITEM_NAME]?.toString(),
			),
		)
	}

	private fun firstNonBlank(vararg values: String?): String? {
		for (v in values) {
			val t = v?.trim()?.ifBlank { null }
			if (t != null) return t
		}
		return null
	}
}
