package com.ljq.nursing.modules.care.api.dto

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.annotation.JsonDeserialize

/** 归档响应：可选措施勾选提示 */
data class CareMeasurePromptVo(
	val ruleCode: String,
	val tplCode: String,
	val tplName: String,
	val reason: String? = null,
	val items: List<CareMeasureItemVo> = emptyList(),
)

data class CareMeasureItemVo(
	val itemCode: String,
	val itemName: String,
	val freq: String? = null,
	val execType: String = "patrol",
	val execLimit: Int? = null,
	val exists: Boolean = false,
	val executed: Boolean = false,
	val active: Boolean = false,
	val activeFreq: String? = null,
	val activeExecLimit: Int? = null,
)

/** 勾选的一条措施；freq/生成次数空则用模板默认值，ST 忽略生成次数。 */
data class ApplyCareMeasureItemRequest(
	val itemCode: String,
	val freq: String? = null,
	@param:JsonDeserialize(using = StrictIntegerDeserializer::class)
	val generateCount: Int? = null,
)

/** 护士勾选措施后开计划 */
data class ApplyCareMeasuresRequest(
	val patientId: String,
	val cureNo: String,
	val visitId: String? = null,
	val tplCode: String,
	val items: List<ApplyCareMeasureItemRequest> = emptyList(),
	val sourceRuleCode: String? = null,
	val sourceRecordId: String? = null,
	val sourceSheetCode: String? = null,
	val reason: String? = null,
)

data class ApplyCareMeasuresVo(
	val planId: String?,
	val appliedItemCodes: List<String> = emptyList(),
)

/** 次数只接受 JSON 整数，禁止 Jackson 把 1.5 静默截断为 1。 */
class StrictIntegerDeserializer : ValueDeserializer<Int?>() {
	override fun deserialize(parser: JsonParser, ctxt: DeserializationContext): Int? {
		if (parser.currentToken() == JsonToken.VALUE_NULL) return null
		if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
			return ctxt.reportInputMismatch(this, "执行次数须为整数")
		}
		return parser.intValue
	}
}
