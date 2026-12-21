package com.ljq.nursing.modules.orderexec.domain

/**
 * 属性类医嘱：只写就诊（护理级别/饮食），不进 his_order / 医嘱列表 / 执行任务。
 * 现行 orderClass：DIET | NURSE_LEVEL（厂家中文码须在 his-adapter 转换）。
 */
object VisitAttrOrderClasses {
	fun isVisitAttr(orderClass: String?): Boolean {
		val upper = orderClass?.trim()?.uppercase().orEmpty()
		return upper == "DIET" || upper == "NURSE_LEVEL"
	}
}
