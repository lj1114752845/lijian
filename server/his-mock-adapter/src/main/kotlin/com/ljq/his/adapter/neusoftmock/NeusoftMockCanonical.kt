package com.ljq.his.adapter.neusoftmock

/**
 * 本联调包：厂家侧杂码 → 护理现行契约（只在 adapter 转换，护理不再猜）。
 * 正式院端 jar 应有同等映射表，字段名以各院文档为准。
 * 缺字段不臆造默认业务值（如空 orderClass→DRUG）。
 */
internal object NeusoftMockCanonical {
	/** 护理等级 → SPECIAL|I|II|III；无法识别则原样大写交下游（勿在护理再猜）。 */
	fun nurseLevel(raw: String?): String? {
		val s = raw?.trim().orEmpty()
		if (s.isEmpty()) return null
		return when (s.uppercase()) {
			"0", "特", "特级", "SPECIAL", "S" -> "SPECIAL"
			"1", "Ⅰ", "I", "一级" -> "I"
			"2", "Ⅱ", "II", "二级" -> "II"
			"3", "Ⅲ", "III", "三级" -> "III"
			else -> s.uppercase()
		}
	}

	/**
	 * 病情等级 → DANGER|SERIOUS；厂家中文/简写在此换算（护理侧只认标准码）。
	 * 空/普通/无 → ""（下游按显式空清除危重）；无法识别原样大写交下游兜底丢弃。
	 */
	fun dangerLevel(raw: String?): String? {
		val s = raw?.trim().orEmpty()
		if (s.isEmpty()) return null
		return when (s.uppercase()) {
			"DANGER", "危", "病危" -> "DANGER"
			"SERIOUS", "重", "病重" -> "SERIOUS"
			"普通", "无", "NONE", "0" -> ""
			else -> s.uppercase()
		}
	}

	/**
	 * 医嘱业务态 → NEW|VERIFIED|STOPPED|CANCELLED。
	 * 空串：仅 stop/cancle action 可推导；其余须显式 orderStatus。
	 */
	fun orderStatus(raw: String?, action: String): String {
		val fromAction = when (action) {
			"stopOrder" -> "STOPPED"
			"cancleOrder" -> "CANCELLED"
			else -> null
		}
		val s = raw?.trim()?.uppercase().orEmpty()
		if (s.isEmpty()) {
			return fromAction
				?: throw IllegalArgumentException("ORDER_UPSERT 须带 orderStatus")
		}
		return when (s) {
			"NEW" -> "NEW"
			"VERIFIED" -> "VERIFIED"
			"STOPPED" -> "STOPPED"
			"CANCELLED", "CANCEL", "CA", "DC", "VOID" -> "CANCELLED"
			else -> s
		}
	}

	/** 属性医嘱 orderClass → NURSE_LEVEL|DIET|原值；空则拒收。 */
	fun orderClass(raw: String?): String {
		val t = raw?.trim().orEmpty()
		if (t.isEmpty()) {
			throw IllegalArgumentException("ORDER_UPSERT 须带 orderClass")
		}
		if (t.equals("NURSE_LEVEL", ignoreCase = true) || t == "护理级别") return "NURSE_LEVEL"
		if (t.equals("DIET", ignoreCase = true) || t == "饮食") return "DIET"
		return t
	}

	/**
	 * 执行单护理治疗类别归一（分类归 adapter，护理只认 CARE_OP/CARE_OP_SCAN 两标准码）：
	 * 显式两码尊重之；其余治疗类（CARE/护理治疗等）按物品码有无分流（有码→CARE_OP_SCAN）。
	 * 非治疗类原样返回。"院内哪些项目计耗材码"属 adapter 知识，护理核心不判语义。
	 */
	fun execCareClass(raw: String?, hasBarcode: Boolean): String? {
		val t = raw?.trim()?.uppercase().orEmpty()
		if (t == "CARE_OP" || t == "CARE_OP_SCAN") return t
		if (t == "CARE" || t == "护理治疗" || t == "TREAT") {
			return if (hasBarcode) "CARE_OP_SCAN" else "CARE_OP"
		}
		return raw
	}

	/** 护理标准申请状态5态（检查/检验共用，落 his_order.apply_status）。 */
	private val APPLY_STATUSES = setOf("APPLIED", "SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED")

	/** 显式标准码尊重之；空→null；未知原样大写交下游（勿在护理再猜）。 */
	private fun applyStatus(raw: String?, map: Map<String, String>): String? {
		val s = raw?.trim()?.uppercase().orEmpty()
		if (s.isEmpty()) return null
		if (s in APPLY_STATUSES) return s
		return map[s] ?: s
	}

	/**
	 * 检查申请状态 HIRP012 → 标准5态。原始码由报文 applyStatusRaw 保留供查阅。
	 * 004预约/分诊·101暂离·102回病区→SCHEDULED；005叫号·063正在检查·007检查完成→IN_PROGRESS；
	 * 023出报告→COMPLETED；022取消分诊→CANCELLED。缴费018/退费021属收费域不改申请状态（原样透传）。
	 */
	fun examStatus(raw: String?): String? = applyStatus(
		raw,
		mapOf(
			"004" to "SCHEDULED", "101" to "SCHEDULED", "102" to "SCHEDULED",
			"005" to "IN_PROGRESS", "063" to "IN_PROGRESS", "007" to "IN_PROGRESS",
			"023" to "COMPLETED",
			"022" to "CANCELLED",
		),
	)

	/** 检验报告状态 HIRP003 → 标准态：01已审核→COMPLETED；02未审核·03撤销审核→IN_PROGRESS。 */
	fun labReportStatus(raw: String?): String? = applyStatus(
		raw,
		mapOf("01" to "COMPLETED", "02" to "IN_PROGRESS", "03" to "IN_PROGRESS"),
	)

	/**
	 * 标本事件 HIRP011 → 标准态：012条码打印→APPLIED；013采集~017核收→IN_PROGRESS；
	 * 018出结果→COMPLETED；019销毁·021条码删除→CANCELLED；020条码回退(不合格重采)→APPLIED。
	 */
	fun specimenEventStatus(raw: String?): String? = applyStatus(
		raw,
		mapOf(
			"012" to "APPLIED", "020" to "APPLIED",
			"013" to "IN_PROGRESS", "014" to "IN_PROGRESS", "015" to "IN_PROGRESS",
			"016" to "IN_PROGRESS", "017" to "IN_PROGRESS",
			"018" to "COMPLETED",
			"019" to "CANCELLED", "021" to "CANCELLED",
		),
	)
}
