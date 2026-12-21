package com.ljq.nursing.modules.sheet.application.extract
/**
 * 文书抽数默认 JSONata（按文书**项码**取值）。
 * 步骤脚本随流程配置保存；未配置/求值失败由业务报错（无 mapping 回落）。
 */
object SheetExtractDefaults {

	/**
	 * 皮试结果步默认脚本：result 须为 NEG|POS|WEAK_POS（项码 RESULT.Value）。
	 * 其余字段按项码取值，保存在 SKIN.RESULT.ui_options.extractJsonata。
	 */
	val SKIN_TEST: String = """
		{
		  "result": Item.RESULT.Value,
		  "resultText": Item.RESULT.Text,
		  "hisOrderId": Item.HIS_ORDER_ID.Value,
		  "execPlanId": Item.EXEC_PLAN_ID.Value,
		  "drugName": Item.DRUG_NAME.Value,
		  "method": Item.METHOD.Value,
		  "methodText": Item.METHOD.Text,
		  "site": Item.SITE.Value,
		  "siteName": Item.SITE.Text,
		  "testTime": Item.TEST_TIME.Value,
		  "readTime": Item.READ_TIME.Value,
		  "observeMin": Item.OBSERVE_MIN.Value,
		  "reaction": Item.REACTION.Value,
		  "remark": Item.REMARK.Value
		}
	""".trimIndent()

	/**
	 * 不良事件：按事件类型（元数据 ADVERSE_EVENT_TYPE.code）分脚本，存该行 `reserved1`。
	 * 缺 occurredAt 时业务侧报错；未配置/求值失败同样报错，不回落全局。
	 * 类型专属字段拼进 description，便于质控台账一眼区分。
	 */
	val ADVERSE_BY_TYPE: Map<String, String> = mapOf(
		"FALL" to """
			{
			  "occurredAt": Item.OCCUR_TIME.Value,
			  "severity": Item.SEVERITY.Value,
			  "title": Item.TITLE.Value,
			  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.INJURY.Text ? "伤害程度：" & Item.INJURY.Text : ""),
			  "immediateAction": Item.ACTION.Value
			}
		""".trimIndent(),
		"PRESSURE" to """
			{
			  "occurredAt": Item.OCCUR_TIME.Value,
			  "severity": Item.SEVERITY.Value,
			  "title": Item.TITLE.Value,
			  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.NEW_STAGE.Text ? "新发分期：" & Item.NEW_STAGE.Text : ""),
			  "immediateAction": Item.ACTION.Value
			}
		""".trimIndent(),
		"UNPLANNED_EXTUBATION" to """
			{
			  "occurredAt": Item.OCCUR_TIME.Value,
			  "severity": Item.SEVERITY.Value,
			  "title": Item.TITLE.Value,
			  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.OCCUR_TYPE.Text ? "发生类型：" & Item.OCCUR_TYPE.Text : ""),
			  "immediateAction": Item.ACTION.Value
			}
		""".trimIndent(),
		"MED_ERROR" to """
			{
			  "occurredAt": Item.OCCUR_TIME.Value,
			  "severity": Item.SEVERITY.Value,
			  "title": Item.TITLE.Value,
			  "description": Item.DESC.Value,
			  "immediateAction": Item.ACTION.Value
			}
		""".trimIndent(),
		"OTHER" to """
			{
			  "occurredAt": Item.OCCUR_TIME.Value,
			  "severity": Item.SEVERITY.Value,
			  "title": Item.TITLE.Value,
			  "description": (Item.DESC.Value ? Item.DESC.Value & "；" : "") & (Item.RISK_TYPE.Text ? "事件类型：" & Item.RISK_TYPE.Text : ""),
			  "immediateAction": Item.ACTION.Value
			}
		""".trimIndent(),
	)

	/** 出入量父单 IO_RECORD 项码：REC_TIME / TOTAL_IN / TOTAL_OUT / URINE_ML / STOOL / DRAINAGE_ML */
	val IO_LINE: String = """
		{
		  "recTime": Item.REC_TIME.Value,
		  "totalIn": Item.TOTAL_IN.Value,
		  "totalOut": Item.TOTAL_OUT.Value,
		  "urine": Item.URINE_ML.Value,
		  "stool": Item.STOOL.Value,
		  "drainage": Item.DRAINAGE_ML.Value
		}
	""".trimIndent()
}
