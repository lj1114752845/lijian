package com.ljq.nursing.seed

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.modules.sheet.application.ce.SheetCeDocumentBuilder

import java.math.BigDecimal
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant

/**
 * 清空文书配置/填写数据后，按卫健委《护理专业医疗质量控制指标（2020年版）》等
 * 精简依据生成 SHEET_CATEGORY + 演示文书模板。
 *
 * 原则：不向每张表塞「患者信息」展示块。宿主注入 $Param 后，仅对文书里
 * **已设计且可推断**的项挂 SQL preload/dataExpr（如年龄段←AgeYears、入院日←AdmitDate）。
 * 脚本优先 SELECT；仅 SQL 表达不了时才用 JS:。
 *
 * CE 版式：对齐 ce-demo 流式纸质问卷（标题 / 【分组】 / 标签：控件；短项同行、长项独行），
 * 不用灰底表格。fullRow / Memo / 多选项独占一行。
 *
 * 知识库说明：仓库 护理知识库/；运行：gradlew seedNhcNursingSheets
 */
fun main() {
	SeedDb.open(SeedNhcNursingSheets::class.java).use { conn ->
		seedNhcNursingSheets(conn)
	}
}

/**
 * 供 createSheetTables：快照未带回文书时补种。
 * 会先清空文书五表 + SHEET_CATEGORY，仅在库内尚无文书时调用。
 */
internal fun seedNhcNursingSheets(conn: Connection) {
	val prev = conn.autoCommit
	conn.autoCommit = false
	try {
		println("== 清空文书五表 + SHEET_CATEGORY ==")
		SeedSheetOps.clearSheetTablesAndCategory(conn)
		println("== 写入 NHC 演示分类与文书 ==")
		val nCat = insertCategories(conn)
		val nMap = upsertSheetMappings(conn)
		val nSheet = insertDemoSheets(conn)
		conn.commit()
		println("完成：分类 $nCat，映射 $nMap，文书 $nSheet（详见 nhc-nursing-kb）")
	} catch (ex: Exception) {
		conn.rollback()
		throw ex
	} finally {
		conn.autoCommit = prev
	}
}

private object SeedNhcNursingSheets

private const val META_SHEET_CATEGORY = "SHEET_CATEGORY"
/** 模板级版式：预览隐藏下划线；纸质导出默认只读保护（院方可在设计器改） */
internal val EXT_TOP = """{"HideUnderlineInPreview":1,"PrintEditable":0}"""
/** TableSheet 子文书：记录与评估均不可见，仅随父单内嵌 */
internal val EXT_CHILD_SHEET = """{"HideUnderlineInPreview":1,"PrintEditable":0}"""

/** Kotlin 字符串里写脚本中的 $Data / $DATA（TableSheet 列投影） */
private const val DATA = "\$Data"
private const val DATA_TRIG = "\$DATA"

/** 事件上报：仅当 OCCURRED=Y 时显示并必填 */
private val SQL_UI_WHEN_OCCURRED =
	"""
	SELECT CASE WHEN @Item.OCCURRED.Value = 'Y' THEN 1 ELSE 0 END AS visible,
	       CASE WHEN @Item.OCCURRED.Value = 'Y' THEN 1 ELSE 0 END AS required
	""".trimIndent().replace("\n", " ")

/** 压疮新发：仅当 NEW_HAPU=Y 时显示并必填 */
private val SQL_UI_WHEN_NEW_HAPU =
	"""
	SELECT CASE WHEN @Item.NEW_HAPU.Value = 'Y' THEN 1 ELSE 0 END AS visible,
	       CASE WHEN @Item.NEW_HAPU.Value = 'Y' THEN 1 ELSE 0 END AS required
	""".trimIndent().replace("\n", " ")

private fun occurDetail(
	code: String,
	caption: String,
	type: String,
	group: String = "事件上报",
	options: List<Opt> = emptyList(),
	fullRow: Boolean = false): Item = Item(
	code = code,
	caption = caption,
	type = type,
	group = group,
	options = options,
	fullRow = fullRow,
	triggers = "OCCURRED",
	uiExpr = SQL_UI_WHEN_OCCURRED)

/** 分类仅用于分组展示；文书是否进记录/评估由 lmn_sheet 可见性标志决定，不再写 metadata.reserved1 */
private data class Cat(
	val code: String,
	val name: String,
	val sort: Int,
	val remark: String)

internal data class Opt(val value: String, val text: String, val score: Int = 0)

internal data class Item(
	val code: String,
	val caption: String,
	val type: String,
	val group: String,
	val options: List<Opt> = emptyList(),
	val fullRow: Boolean = false,
	/** 系统回填字段：只读，避免手改与床卡不一致 */
	val readOnly: Boolean = false,
	/** 归档/保存前校验必填（ext Required） */
	val required: Boolean = false,
	val preload: String? = null,
	val triggers: String? = null,
	val dataExpr: String? = null,
	/** 显隐/动态必填等（内部 SQL，如 @Item.OCCURRED.Value） */
	val uiExpr: String? = null,
	/** 可选保留字段（列仍落库，业务抽数不依赖） */
	val mappingCode: String? = null,
	/** TableSheet：子文书码（写入 ext.childSheetCode） */
	val childSheetCode: String? = null,
	/** 选项源：本地 SELECT（sql.js）；常配 triggerFields 随它项重载 */
	val optionSource: String? = null,
	/** 静态隐藏（ext Hide=1）；配合 uiExpr 动态显隐做测试 */
	val hide: Boolean = false,
	/** 隐藏即清空（ext HideClear=1） */
	val hideClear: Boolean = false,
	/** 自定义正则校验（ext CustomRegex / CustomRegexMessage） */
	val customRegex: String? = null,
	val customRegexMessage: String? = null,
	/** 后缀单位/后置文本（CE control.postText，随 hide 隐藏） */
	val unit: String? = null,
	/** 语音提取关键词（ext AsrKey）；为空时按标题去末尾括号生成 */
	val asrKey: String? = null)

/** Kotlin 字符串里写脚本中的 $Param / $now / $formatDate / $Score / $SCORE */
private const val P = "\$Param"
private const val NOW = "\$now"
private const val FMT = "\$formatDate"
internal const val SCORE = "\$Score"
internal const val SCORE_TRIGGER = "\$SCORE"

/** 从 $Param 原样回填 value+text（内部 SQL，实施可维护） */
private fun sqlFromParam(key: String): String =
	"SELECT $P.$key AS value, $P.$key AS text"

/** 新建时预填当天（Date）；可改，故不加 ReadOnly */
private val SQL_TODAY =
	"SELECT $FMT($NOW(), 'YYYY-MM-DD') AS value, $FMT($NOW(), 'YYYY-MM-DD') AS text"

/**
 * 跌倒表年龄段：由 $Param.AgeYears 推导（与选项 value/text 对齐）。
 * 空年龄不填，避免 CAST('')→0 误判为 &lt;65。
 */
private val SQL_AGE_BAND =
	"""
	SELECT CASE
	  WHEN $P.AgeYears IS NULL OR CAST($P.AgeYears AS TEXT) = '' THEN ''
	  WHEN CAST($P.AgeYears AS REAL) < 65 THEN '0'
	  WHEN CAST($P.AgeYears AS REAL) < 80 THEN '1'
	  ELSE '2'
	END AS value,
	CASE
	  WHEN $P.AgeYears IS NULL OR CAST($P.AgeYears AS TEXT) = '' THEN ''
	  WHEN CAST($P.AgeYears AS REAL) < 65 THEN '<65岁'
	  WHEN CAST($P.AgeYears AS REAL) < 80 THEN '65–79岁'
	  ELSE '≥80岁'
	END AS text
	""".trimIndent().replace("\n", " ")

/**
 * 按文书总分自动风险分层（triggerFields=$SCORE）。
 * Morse / 坠床 / 导管：分越高风险越高；[0, lowLt) 低危，[lowLt, midLt) 中危，其余高危。
 */
private fun sqlLevelByScoreAscending(lowLt: Int, midLt: Int): String =
	"""
	SELECT CASE
	  WHEN $SCORE < $lowLt THEN 'L'
	  WHEN $SCORE < $midLt THEN 'M'
	  ELSE 'H'
	END AS value,
	CASE
	  WHEN $SCORE < $lowLt THEN '低危'
	  WHEN $SCORE < $midLt THEN '中危'
	  ELSE '高危'
	END AS text
	""".trimIndent().replace("\n", " ")

/** Braden：分越低风险越高；未填满（总分&lt;6）不自动分层 */
private val SQL_LEVEL_BRADEN =
	"""
	SELECT CASE
	  WHEN $SCORE < 6 THEN ''
	  WHEN $SCORE <= 12 THEN 'H'
	  WHEN $SCORE <= 14 THEN 'M'
	  ELSE 'L'
	END AS value,
	CASE
	  WHEN $SCORE < 6 THEN ''
	  WHEN $SCORE <= 12 THEN '高危'
	  WHEN $SCORE <= 14 THEN '中危'
	  ELSE '低危'
	END AS text
	""".trimIndent().replace("\n", " ")

/** Barthel 指数：0–100；切档可院配覆盖 */
private val SQL_LEVEL_BARTHEL =
	"""
	SELECT CASE
	  WHEN $SCORE >= 100 THEN 'IND'
	  WHEN $SCORE >= 61 THEN 'MILD'
	  WHEN $SCORE >= 41 THEN 'MOD'
	  WHEN $SCORE >= 21 THEN 'SEV'
	  ELSE 'TOTAL'
	END AS value,
	CASE
	  WHEN $SCORE >= 100 THEN '完全自理'
	  WHEN $SCORE >= 61 THEN '轻度依赖'
	  WHEN $SCORE >= 41 THEN '中度依赖'
	  WHEN $SCORE >= 21 THEN '重度依赖'
	  ELSE '完全依赖'
	END AS text
	""".trimIndent().replace("\n", " ")

/** 疼痛 NRS：0 无痛；1–3 轻；4–6 中；7–10 重（≥4 常作干预阈值，院配可覆盖） */
private val SQL_LEVEL_PAIN =
	"""
	SELECT CASE
	  WHEN $SCORE <= 0 THEN 'NONE'
	  WHEN $SCORE <= 3 THEN 'MILD'
	  WHEN $SCORE <= 6 THEN 'MOD'
	  ELSE 'SEVERE'
	END AS value,
	CASE
	  WHEN $SCORE <= 0 THEN '无痛'
	  WHEN $SCORE <= 3 THEN '轻度'
	  WHEN $SCORE <= 6 THEN '中度'
	  ELSE '重度'
	END AS text
	""".trimIndent().replace("\n", " ")

/**
 * GCS：总分 3–15。≥13 轻度意识障碍参考；9–12 中度；≤8 重度/常按昏迷管理。
 * 有不可测（NT）项时总分不可靠，未满 3 分不自动分层。
 */
private val SQL_LEVEL_GCS =
	"""
	SELECT CASE
	  WHEN $SCORE < 3 THEN ''
	  WHEN $SCORE <= 8 THEN 'SEVERE'
	  WHEN $SCORE <= 12 THEN 'MOD'
	  ELSE 'MILD'
	END AS value,
	CASE
	  WHEN $SCORE < 3 THEN ''
	  WHEN $SCORE <= 8 THEN '重度（≤8 常按昏迷管理）'
	  WHEN $SCORE <= 12 THEN '中度意识障碍'
	  ELSE '轻度意识障碍/轻型伤情参考'
	END AS text
	""".trimIndent().replace("\n", " ")

/** NRS-2002：总分≥3 有营养风险（院配可覆盖阈值） */
private val SQL_LEVEL_NRS2002 =
	"""
	SELECT CASE
	  WHEN $SCORE >= 3 THEN 'Y'
	  ELSE 'N'
	END AS value,
	CASE
	  WHEN $SCORE >= 3 THEN '有营养风险'
	  ELSE '暂无营养风险'
	END AS text
	""".trimIndent().replace("\n", " ")

/** NRS-2002 年龄修正：≥70 岁 +1，由 $Param.AgeYears 推断 */
private val SQL_NRS_AGE =
	"""
	SELECT CASE
	  WHEN $P.AgeYears IS NULL OR CAST($P.AgeYears AS TEXT) = '' THEN ''
	  WHEN CAST($P.AgeYears AS REAL) >= 70 THEN '1'
	  ELSE '0'
	END AS value,
	CASE
	  WHEN $P.AgeYears IS NULL OR CAST($P.AgeYears AS TEXT) = '' THEN ''
	  WHEN CAST($P.AgeYears AS REAL) >= 70 THEN '≥70岁(+1分)'
	  ELSE '<70岁(0分)'
	END AS text
	""".trimIndent().replace("\n", " ")

/**
 * 仅给「表内已有且可推断」的项挂脚本，不追加患者信息展示项。
 */
private fun withInferredScripts(items: List<Item>): List<Item> {
	val dateCodes = setOf(
		"ASSESS_DATE", "CHECK_DATE", "EDU_DATE", "INFORM_DATE", "REC_DATE",
		"PAIN_DATE", "DISCHARGE_DATE", "TRANSFER_DATE")
	val dtNow =
		"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text"
	return items.map { item ->
		when {
			item.code == "REC_TIME" && item.preload == null ->
				item.copy(preload = dtNow)
			item.code == "IN_TIME" && item.preload == null ->
				item.copy(preload = dtNow)
			item.code in dateCodes && item.preload == null ->
				item.copy(preload = SQL_TODAY)
			item.code == "AGE_BAND" ->
				item.copy(
					readOnly = true,
					preload = SQL_AGE_BAND,
					triggers = "\$PARAM",
					dataExpr = SQL_AGE_BAND)
			item.code == "NRS_AGE" ->
				item.copy(
					readOnly = true,
					preload = SQL_NRS_AGE,
					triggers = "\$PARAM",
					dataExpr = SQL_NRS_AGE)
			item.code == "AGE_TEXT" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("AgeText"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("AgeText"))
			item.code == "GENDER" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("Gender"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("Gender"))
			item.code == "IN_DATE" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("AdmitDate"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("AdmitDate"))
			item.code == "DIAG" ->
				item.copy(
					readOnly = true,
					fullRow = true,
					preload = sqlFromParam("Diagnosis"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("Diagnosis"))
			item.code == "CUR_LEVEL" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("CareLevel"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("CareLevel"))
			item.code == "FROM_WARD" ->
				item.copy(
					preload = sqlFromParam("WardName"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("WardName"))
			item.code == "HIS_ORDER_ID" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("HisOrderId"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("HisOrderId"))
			item.code == "EXEC_PLAN_ID" ->
				item.copy(
					readOnly = true,
					preload = sqlFromParam("ExecPlanId"),
					triggers = "\$PARAM",
					dataExpr = sqlFromParam("ExecPlanId"))
			item.code == "DRUG_NAME" && item.preload == null ->
				item.copy(preload = sqlFromParam("ItemName"))
			item.code == "TEST_TIME" && item.preload == null ->
				item.copy(
					preload =
						"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text")
			else -> item
		}
	}
}

/** 语音可录入项：数字、单行文本、多行文本。 */
private val ASR_TYPES = setOf("Number", "Text", "Memo")

/** 语音提取关键词：标题去掉末尾括号单位，例如 体温(℃) → 体温。 */
internal fun asrKeyFromCaption(caption: String): String {
	val trimmed = caption.trim()
	return trimmed.replace(Regex("""\s*[（(][^（）()]*[）)]\s*$"""), "").trim().ifEmpty { trimmed }
}

private fun withAsrKeys(items: List<Item>): List<Item> =
	items.map { item ->
		if (item.type !in ASR_TYPES || item.asrKey != null) item
		else item.copy(asrKey = asrKeyFromCaption(item.caption))
	}

private fun jsonQuote(value: String): String {
	val sb = StringBuilder(value.length + 2)
	sb.append('"')
	for (c in value) {
		when (c) {
			'"' -> sb.append("\\\"")
			'\\' -> sb.append("\\\\")
			'\n' -> sb.append("\\n")
			'\r' -> sb.append("\\r")
			'\t' -> sb.append("\\t")
			'\b' -> sb.append("\\b")
			else -> if (c < ' ') sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
			else sb.append(c)
		}
	}
	sb.append('"')
	return sb.toString()
}

private fun buildItemExt(item: Item): String? {
	val parts = mutableListOf<String>()
	if (item.readOnly) parts += """"ReadOnly":1"""
	if (item.required) parts += """"Required":1"""
	if (item.fullRow) parts += """"FullRow":1"""
	if (item.hide) parts += """"Hide":1"""
	if (item.hideClear) parts += """"HideClear":1"""
	val child = item.childSheetCode?.trim()?.takeIf { it.isNotEmpty() }
	if (child != null) parts += """"childSheetCode":"$child""""
	val regex = item.customRegex?.trim()?.takeIf { it.isNotEmpty() }
	if (regex != null) {
		parts += """"CustomRegex":"${regex.replace("\\", "\\\\").replace("\"", "\\\"")}""""
		val msg = item.customRegexMessage?.trim()?.takeIf { it.isNotEmpty() }
		if (msg != null) parts += """"CustomRegexMessage":"${msg.replace("\"", "\\\"")}""""
	}
	val asrKey = item.asrKey?.trim()?.takeIf { it.isNotEmpty() }
	if (asrKey != null) parts += """"AsrKey":${jsonQuote(asrKey)}"""
	if (parts.isEmpty()) return null
	return parts.joinToString(prefix = "{", postfix = "}")
}

/**
 * 归档前必填默认：评分维度、评估日期/时机、告知与是否发生、核查核心项。
 * 只读自动分层（LEVEL+$SCORE）及床卡回填项不强制；表单签名项已去掉（归档走 CA）。
 */
private fun withRequiredDefaults(items: List<Item>): List<Item> {
	return items.map { item ->
		if (item.required || item.readOnly) item
		else if (shouldDefaultRequired(item)) item.copy(required = true)
		else item
	}
}

/** 表单内手写签名区：归档时 CA 签署，不在 CE 里填「护士签名」 */
private val FORM_SIGN_ITEM_CODES = setOf(
	"NURSE_SIGN", "FROM_SIGN", "TO_SIGN", "FAM_SIGN", "WITNESS_SIGN")

private fun withoutFormSignItems(items: List<Item>): List<Item> =
	items.filterNot { it.code in FORM_SIGN_ITEM_CODES || it.group == "签署" }

private val REQUIRED_BY_CODE = setOf(
	// 日期 / 时机
	"ASSESS_DATE", "CHECK_DATE", "PAIN_DATE", "EDU_DATE", "INFORM_DATE",
	"START_TIME", "REC_TIME", "DISCHARGE_DATE", "TRANSFER_DATE", "TIMING", "IN_TIME",
	// 风险闭环；发生报告字段在 AE_* 文书上必填
	"INFORM", "MEASURES", "PREVENT",
	"OCCUR_TIME", "SEVERITY", "DESC",
	// 导管 / 其它风险识别
	"TUBE_TYPE", "RISK_TYPE", "LINE_TYPE", "PLACE_DATE",
	// 约束
	"REASON", "ALT", "TYPE", "SITE_CHECK", "REASSESS",
	// 入院评估核心（床卡回填的 IN_DATE/GENDER/AGE/DIAG 为只读，不在此列）
	"ADMIT_WAY", "CONSCIOUS", "ALLERGY", "SKIN", "FOCUS", "CHIEF",
	"TEMP", "PULSE", "RESP_RATE", "BP", "BP_SYS", "BP_DIA", "SPO2", "PAIN",
	"DIET", "ADL_BRIEF", "TUBE", "RISK_HINT", "EDU_DONE",
	// 护理级别（非只读的 LEVEL）
	"CONDITION", "ADL", "LEVEL",
	// CRBSI / VAP 核查
	"HAND_HYGIENE", "ASEPTIC", "DRESSING", "SITE",
	"HOB", "ORAL", "CUFF", "COND", "SEDATION", "WEAN",
	// 宣教 / 告知（SIGNER=被告知人身份，非手写签名）
	"TOPIC", "METHOD", "AUDIENCE", "FEEDBACK", "ITEMS", "UNDERSTAND", "SIGNER",
	// 疼痛：性质必填；效果评价有措施后再填（不默认必填）
	"NATURE",
	// 出院 / 转科
	"OUT_WAY", "GUIDE", "CONDITION", "TO_WARD")

private fun shouldDefaultRequired(item: Item): Boolean {
	if (item.code in REQUIRED_BY_CODE) return true
	val g = item.group
	// Morse / Braden / Barthel / GCS / NRS-2002 / VTE 风险因子 / 坠床风险因素
	if (g.contains("评分") || g.contains("风险因子") || g.contains("风险因素")) return true
	return false
}

private fun insertCategories(conn: Connection): Int {
	val cats = listOf(
		Cat("RISK", "风险", 10, "NQI-06/07/08/09：跌倒、坠床、压力性损伤、导管滑脱、约束及其它风险（仅评估，不含发生）"),
		Cat("EVENT", "事件发生", 15, "临床事件发生报告；归档后规则生成质控不良事件"),
		Cat("QC", "质控整改", 18, "不良事件整改专用文书；评估隐藏，不进评估目录"),
		Cat("CATHETER", "导管", 20, "对齐 NQI-10 导管相关感染预防"),
		Cat("RESP", "呼吸机相关", 30, "对齐 NQI-11"),
		Cat("LEVEL", "护理级别", 40, "对齐 NQI-12 / 分级护理制度"),
		Cat("ASSESS", "综合评估", 50, "入院评估、ADL、疼痛、GCS、营养、VTE 等基础护理文书"),
		Cat("RECORD", "护理记录", 55, "一般/危重护理记录、出入量、皮试、出院/转科交接等"),
		Cat("EDU", "宣教告知", 60, "健康教育与安全告知"),
		Cat("HIDDEN", "隐藏类", 80, "子文书等；评估隐藏，不进评估目录"))
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_metadata (
			enabled, category, code, name, sort_order, reserved2, remark,
			create_time, create_by, create_name
		) VALUES (1, ?, ?, ?, ?, NULL, ?, ?, 'SYSTEM', 'NHC种子')
		""".trimIndent()).use { ps ->
		for (c in cats) {
			ps.setString(1, META_SHEET_CATEGORY)
			ps.setString(2, c.code)
			ps.setString(3, c.name)
			ps.setInt(4, c.sort)
			ps.setString(5, c.remark)
			ps.setTimestamp(6, now)
			ps.executeUpdate()
		}
	}
	return cats.size
}

private fun timingOpts() = listOf(
	Opt("ADM", "入院/转入"),
	Opt("CHG", "病情变化"),
	Opt("DRUG", "用药变更后"),
	Opt("SCH", "定期复评"),
	Opt("PRE", "检查/手术前"))

private fun levelOpts() = listOf(Opt("L", "低危"), Opt("M", "中危"), Opt("H", "高危"))

private fun yesNo() = listOf(Opt("N", "否"), Opt("Y", "是"))

/**
 * 出入量 24h 评估单（CE + TableSheet）。
 *
 * - 父单 IO_RECORD（RECORD）：评估日 / 汇总时点 + 内嵌明细表 + 底部合计/量差；走评估页 CE 填写
 * - 子单 IO_LINE（HIDDEN）：多行单次入出；Hidden 列供父单 $sum / $join
 * - 体温单拉数：时间窗按 field_code=REC_TIME；合计字段由 EXTRACT.IO_LINE 抽取
 *
 * 对齐护理知识库 01/09：入出项目、单位 ml、24h 汇总与出入差；大便不计入总出 ml。
 * 24h「大便」可手改（次数/性状文案，非毫升合计）；表内行变更时仍用 $join 预填。
 */
private const val IO_LINE_SHEET = "IO_LINE"
private const val IO_LINES_ITEM = "IO_LINES"

private fun ioInCategoryOpts() = listOf(
	Opt("WATER", "饮水"),
	Opt("FOOD", "食物含水"),
	Opt("INFUSION", "静脉输液"),
	Opt("BLOOD", "静脉输血"),
	Opt("NG", "鼻饲"),
	Opt("ORAL", "口服药液"),
	Opt("OTHER_IN", "其它入量"))

private fun ioOutCategoryOpts() = listOf(
	Opt("URINE", "尿量"),
	Opt("STOOL", "大便"),
	Opt("VOMIT", "呕吐物"),
	Opt("SPUTUM", "咯痰/咯血"),
	Opt("DRAIN", "引流液"),
	Opt("SWEAT", "汗液"),
	Opt("BLEED", "出血"),
	Opt("WOUND", "伤口渗液"),
	Opt("OTHER_OUT", "其它出量"))

/** ITEM 选项：本地 SQL，随 DIRECTION 重载（勿加 SerSQL:） */
private fun ioItemOptionSourceSql(): String {
	fun row(dir: String, opt: Opt, ord: Int): String =
		"SELECT '${opt.value}' AS value, '${opt.text.replace("'", "''")}' AS text, $ord AS ord WHERE @Item.DIRECTION.Value = '$dir'"
	val parts = mutableListOf<String>()
	var ord = 1
	for (o in ioInCategoryOpts()) {
		parts += row("IN", o, ord++)
	}
	ord = 100
	for (o in ioOutCategoryOpts()) {
		parts += row("OUT", o, ord++)
	}
	return "SELECT value, text FROM (${parts.joinToString(" UNION ALL ")}) ORDER BY ord"
}

/** 子文书：一行一事（入或出）；除说明外必填；Hidden 供父单汇总 */
private fun ioLineItems(): List<Item> {
	val lineTimeNow =
		"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text"
	val dirOpts = listOf(Opt("IN", "入量"), Opt("OUT", "出量"))
	val inMl =
		"""
		SELECT CASE WHEN @Item.DIRECTION.Value = 'IN' THEN @Item.AMT_ML.Value ELSE '' END AS value,
		       CASE WHEN @Item.DIRECTION.Value = 'IN' THEN @Item.AMT_ML.Value ELSE '' END AS text
		""".trimIndent().replace("\n", " ")
	val outMl =
		"""
		SELECT CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value <> 'STOOL'
		            THEN @Item.AMT_ML.Value ELSE '' END AS value,
		       CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value <> 'STOOL'
		            THEN @Item.AMT_ML.Value ELSE '' END AS text
		""".trimIndent().replace("\n", " ")
	val whenUrine =
		"""
		SELECT CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'URINE'
		            THEN @Item.AMT_ML.Value ELSE '' END AS value,
		       CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'URINE'
		            THEN @Item.AMT_ML.Value ELSE '' END AS text
		""".trimIndent().replace("\n", " ")
	val whenDrain =
		"""
		SELECT CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'DRAIN'
		            THEN @Item.AMT_ML.Value ELSE '' END AS value,
		       CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'DRAIN'
		            THEN @Item.AMT_ML.Value ELSE '' END AS text
		""".trimIndent().replace("\n", " ")
	/** 大便：优先说明（一次/人造肛门等），否则用量 */
	val stoolTxt =
		"""
		SELECT CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'STOOL' THEN
		         CASE WHEN CAST(@Item.NOTE.Value AS TEXT) <> '' AND @Item.NOTE.Value IS NOT NULL
		              THEN @Item.NOTE.Value ELSE @Item.AMT_ML.Value END
		       ELSE '' END AS value,
		       CASE WHEN @Item.DIRECTION.Value = 'OUT' AND @Item.ITEM.Value = 'STOOL' THEN
		         CASE WHEN CAST(@Item.NOTE.Value AS TEXT) <> '' AND @Item.NOTE.Value IS NOT NULL
		              THEN @Item.NOTE.Value ELSE @Item.AMT_ML.Value END
		       ELSE '' END AS text
		""".trimIndent().replace("\n", " ")
	val trig = "DIRECTION,ITEM,AMT_ML"
	return listOf(
		Item("LINE_TIME", "时间", "DateTime", "明细", required = true, preload = lineTimeNow),
		Item("DIRECTION", "方向", "Select", "明细", dirOpts, required = true),
		Item(
			"ITEM", "项目", "Select", "明细",
			required = true,
			triggers = "DIRECTION",
			optionSource = ioItemOptionSourceSql()),
		Item("AMT_ML", "量(ml)", "Number", "明细", required = true),
		Item("NOTE", "说明", "Text", "明细"),
		Item("IN_ML", "入量派生", "Hidden", "派生", triggers = trig, dataExpr = inMl),
		Item("OUT_ML", "出量ml派生", "Hidden", "派生", triggers = trig, dataExpr = outMl),
		Item("URINE_ML", "尿量派生", "Hidden", "派生", triggers = trig, dataExpr = whenUrine),
		Item("DRAINAGE_ML", "引流派生", "Hidden", "派生", triggers = trig, dataExpr = whenDrain),
		Item(
			"STOOL_TXT", "大便派生", "Hidden", "派生",
			triggers = "$trig,NOTE", dataExpr = stoolTxt))
}

/** 父文书：24h + 内嵌表 + 底部汇总 */
private fun ioRecordItems(): List<Item> {
	val assessDate =
		"SELECT $FMT($NOW(), 'YYYY-MM-DD') AS value, $FMT($NOW(), 'YYYY-MM-DD') AS text"
	val recTimeNow =
		"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text"
	val nurse = sqlFromParam("userName")
	val totalIn =
		"SELECT \$sum($DATA.$IO_LINES_ITEM.IN_ML.value) AS value, \$sum($DATA.$IO_LINES_ITEM.IN_ML.value) AS text"
	val totalOut =
		"SELECT \$sum($DATA.$IO_LINES_ITEM.OUT_ML.value) AS value, \$sum($DATA.$IO_LINES_ITEM.OUT_ML.value) AS text"
	val urineSum =
		"SELECT \$sum($DATA.$IO_LINES_ITEM.URINE_ML.value) AS value, \$sum($DATA.$IO_LINES_ITEM.URINE_ML.value) AS text"
	val drainSum =
		"SELECT \$sum($DATA.$IO_LINES_ITEM.DRAINAGE_ML.value) AS value, \$sum($DATA.$IO_LINES_ITEM.DRAINAGE_ML.value) AS text"
	val stoolJoin =
		"SELECT \$join($DATA.$IO_LINES_ITEM.STOOL_TXT.text, '、') AS value, \$join($DATA.$IO_LINES_ITEM.STOOL_TXT.text, '、') AS text"
	val balance =
		"""
		SELECT CASE
		  WHEN @Item.TOTAL_IN.Value IS NULL OR CAST(@Item.TOTAL_IN.Value AS TEXT) = '' THEN ''
		  WHEN @Item.TOTAL_OUT.Value IS NULL OR CAST(@Item.TOTAL_OUT.Value AS TEXT) = '' THEN @Item.TOTAL_IN.Value
		  ELSE CAST(@Item.TOTAL_IN.Value AS REAL) - CAST(@Item.TOTAL_OUT.Value AS REAL)
		END AS value,
		CASE
		  WHEN @Item.TOTAL_IN.Value IS NULL OR CAST(@Item.TOTAL_IN.Value AS TEXT) = '' THEN ''
		  WHEN @Item.TOTAL_OUT.Value IS NULL OR CAST(@Item.TOTAL_OUT.Value AS TEXT) = '' THEN @Item.TOTAL_IN.Value
		  ELSE CAST(@Item.TOTAL_IN.Value AS REAL) - CAST(@Item.TOTAL_OUT.Value AS REAL)
		END AS text
		""".trimIndent().replace("\n", " ")
	return listOf(
		Item("ASSESS_DATE", "评估日期", "Date", "基本信息", required = true, preload = assessDate),
		Item(
			"REC_TIME", "汇总时点", "DateTime", "基本信息",
			required = true, preload = recTimeNow
		),
		Item(
			IO_LINES_ITEM, "出入明细", "TableSheet", "出入明细",
			fullRow = true, childSheetCode = IO_LINE_SHEET),
		Item(
			"TOTAL_IN", "总入量(ml)", "Text", "24小时汇总",
			readOnly = true,
			triggers = "$DATA_TRIG.$IO_LINES_ITEM.IN_ML.value",
			dataExpr = totalIn
		),
		Item(
			"TOTAL_OUT", "总出量(ml)", "Text", "24小时汇总",
			readOnly = true,
			triggers = "$DATA_TRIG.$IO_LINES_ITEM.OUT_ML.value",
			dataExpr = totalOut
		),
		Item(
			"URINE_ML", "尿量(ml)", "Text", "24小时汇总",
			readOnly = true,
			triggers = "$DATA_TRIG.$IO_LINES_ITEM.URINE_ML.value",
			dataExpr = urineSum
		),
		Item(
			"STOOL", "大便", "Text", "24小时汇总",
			// 非毫升量化项：允许手改（如 1、E/1、※）；表内大便行变更时 $join 预填，不锁写
			triggers = "$DATA_TRIG.$IO_LINES_ITEM.STOOL_TXT.text",
			dataExpr = stoolJoin
		),
		Item(
			"DRAINAGE_ML", "引流量(ml)", "Text", "24小时汇总",
			readOnly = true,
			triggers = "$DATA_TRIG.$IO_LINES_ITEM.DRAINAGE_ML.value",
			dataExpr = drainSum
		),
		Item(
			"BALANCE", "出入差(ml)", "Text", "24小时汇总",
			readOnly = true,
			triggers = "TOTAL_IN,TOTAL_OUT",
			dataExpr = balance),
		Item("REMARK", "备注", "Memo", "其它", fullRow = true),
		Item(
			"NURSE_NAME", "护士", "Text", "其它",
			readOnly = true, preload = nurse, triggers = "\$PARAM", dataExpr = nurse))
}

private fun sqlNowMinute(): String =
	"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text"

/** 只读参数回填：新建预填，$Param 变化时重算（与床卡回填项一致）。 */
private fun readOnlyParam(
	code: String,
	caption: String,
	group: String,
	paramKey: String,
	type: String = "Text",
): Item = Item(
	code, caption, type, group,
	readOnly = true,
	preload = sqlFromParam(paramKey),
	triggers = "\$PARAM",
	dataExpr = sqlFromParam(paramKey))

/** 输血记录单：一次填写 = 一个血袋的输血执行记录。 */
private fun transfusionRecordItems(): List<Item> = listOf(
	readOnlyParam("TRANSFUSION_NO", "输血病例号", "关联信息", "TransfusionNo"),
	readOnlyParam("BAG_NO", "血袋号", "血液信息", "BagNo"),
	readOnlyParam("PRODUCT_NAME", "血液成分", "血液信息", "ProductName"),
	readOnlyParam("BLOOD_TYPE", "血型", "血液信息", "BloodType"),
	readOnlyParam("VOLUME", "血量", "血液信息", "Volume"),
	Item("START_TIME", "开始时间", "DateTime", "输注过程", required = true, preload = sqlFromParam("StartedAt")),
	Item("END_TIME", "结束时间", "DateTime", "输注过程", required = true, preload = sqlFromParam("EndedAt")),
	Item("REACTION", "有无输血反应", "Radio", "输注过程", yesNo(), required = true),
	Item("REACTION_DESC", "反应描述/处理", "Memo", "输注过程", fullRow = true),
	Item("VITALS", "生命体征", "Memo", "观察记录", fullRow = true),
	readOnlyParam("NURSE", "执行护士", "执行核对", "userName"),
	Item("CHECK_NURSE", "复核护士", "Text", "执行核对"),
	Item("REMARK", "备注", "Memo", "执行核对", fullRow = true))

/** 输血前评估：核收后、开始输注前完成。 */
private fun transfusionPreAssessItems(): List<Item> = listOf(
	readOnlyParam("TRANSFUSION_NO", "输血病例号", "关联信息", "TransfusionNo"),
	readOnlyParam("BAG_NO", "血袋号", "关联信息", "BagNo"),
	Item("ASSESS_TIME", "评估时间", "DateTime", "评估", required = true, preload = sqlNowMinute()),
	Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "收缩压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "舒张压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧饱和度(%)", "Number", "生命体征"),
	Item("TRANSFUSION_HX", "既往输血史", "Radio", "输血评估", yesNo()),
	Item("REACTION_HX", "既往输血反应史", "Radio", "输血评估", yesNo()),
	Item("REACTION_HX_DESC", "既往反应描述", "Memo", "输血评估", fullRow = true),
	Item("PURPOSE", "输血目的/指征", "Memo", "输血评估", required = true, fullRow = true),
	Item("CONSENT", "知情同意已签署", "Radio", "输血评估", yesNo(), required = true),
	readOnlyParam("NURSE", "评估护士", "执行核对", "userName"),
	Item("REMARK", "备注", "Memo", "执行核对", fullRow = true))

/** 输血中体征：输注过程中的时点体征与症状观察。 */
private fun transfusionVitalItems(): List<Item> = listOf(
	readOnlyParam("TRANSFUSION_NO", "输血病例号", "关联信息", "TransfusionNo"),
	readOnlyParam("BAG_NO", "血袋号", "关联信息", "BagNo"),
	Item("REC_TIME", "记录时间", "DateTime", "观察", required = true, preload = sqlNowMinute()),
	Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "收缩压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "舒张压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧饱和度(%)", "Number", "生命体征"),
	Item(
		"SYMPTOM", "症状/主诉", "Checkbox", "观察",
		listOf(
			Opt("NONE", "无"),
			Opt("CHILL", "寒战"),
			Opt("FEVER", "发热"),
			Opt("RASH", "皮疹"),
			Opt("DYSPNEA", "呼吸困难"),
			Opt("BACK_PAIN", "腰背痛"),
			Opt("OTHER", "其他"))),
	Item("HANDLE", "处理措施", "Memo", "观察", fullRow = true),
	readOnlyParam("NURSE", "记录护士", "执行核对", "userName"),
	Item("REMARK", "备注", "Memo", "执行核对", fullRow = true))

/** 输血后评估：结束后观察完成后填写疗效与反应。 */
private fun transfusionPostAssessItems(): List<Item> = listOf(
	readOnlyParam("TRANSFUSION_NO", "输血病例号", "关联信息", "TransfusionNo"),
	readOnlyParam("BAG_NO", "血袋号", "关联信息", "BagNo"),
	Item("ASSESS_TIME", "评估时间", "DateTime", "评估", required = true, preload = sqlNowMinute()),
	Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "收缩压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "舒张压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧饱和度(%)", "Number", "生命体征"),
	Item("INPUT_VOLUME", "实际输入量", "Text", "疗效评价"),
	Item(
		"EFFECT", "疗效评价", "Radio", "疗效评价",
		listOf(Opt("MARKED", "显效"), Opt("EFFECTIVE", "有效"), Opt("NONE", "无效"))),
	Item("REACTION", "有无输血反应", "Radio", "疗效评价", yesNo(), required = true),
	Item("REACTION_DESC", "反应描述/处理", "Memo", "疗效评价", fullRow = true),
	readOnlyParam("NURSE", "评估护士", "执行核对", "userName"),
	Item("REMARK", "备注", "Memo", "执行核对", fullRow = true))

/** 输血反应处置：独立入口填写，不进入线性主链。 */
private fun transfusionReactionItems(): List<Item> = listOf(
	readOnlyParam("TRANSFUSION_NO", "输血病例号", "关联信息", "TransfusionNo"),
	readOnlyParam("BAG_NO", "血袋号", "关联信息", "BagNo"),
	Item("REACTION_TIME", "发生时间", "DateTime", "反应信息", required = true, preload = sqlNowMinute()),
	Item(
		"REACTION_TYPE", "反应类型", "Select", "反应信息",
		listOf(
			Opt("FEVER", "发热反应"),
			Opt("ALLERGY", "过敏反应"),
			Opt("HEMOLYSIS", "溶血反应"),
			Opt("OVERLOAD", "循环超负荷"),
			Opt("INFECTION", "细菌污染"),
			Opt("OTHER", "其他")),
		required = true),
	Item(
		"SYMPTOM", "症状", "Checkbox", "反应信息",
		listOf(
			Opt("CHILL", "寒战"),
			Opt("FEVER", "发热"),
			Opt("RASH", "皮疹"),
			Opt("DYSPNEA", "呼吸困难"),
			Opt("BACK_PAIN", "腰背痛"),
			Opt("SHOCK", "血压下降/休克"),
			Opt("OTHER", "其他"))),
	Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "收缩压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "舒张压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧饱和度(%)", "Number", "生命体征"),
	Item("HANDLE", "处理措施", "Memo", "处置", required = true, fullRow = true),
	Item("REPORT_DOCTOR", "报告医生", "Text", "处置", required = true),
	// 条件显隐：仅溶血/细菌污染需保留血袋送检；其余类型隐藏（不强制必填）
	Item("KEEP_BAG", "血袋/输血器保留送检", "Radio", "处置", yesNo(),
		triggers = "REACTION_TYPE",
		uiExpr = "SELECT CASE WHEN @Item.REACTION_TYPE.Value IN ('HEMOLYSIS','INFECTION') THEN 1 ELSE 0 END AS visible",
		hideClear = true),
	Item(
		"OUTCOME", "转归", "Select", "处置",
		listOf(Opt("IMPROVED", "好转"), Opt("STABLE", "稳定"), Opt("WORSE", "加重"), Opt("DEAD", "死亡"), Opt("OTHER", "其他"))),
	readOnlyParam("NURSE", "记录人", "执行核对", "userName"),
	Item("CHECK_NURSE", "复核人", "Text", "执行核对"),
	Item("REMARK", "备注", "Memo", "执行核对", fullRow = true))

/**
 * 皮试单：一次填写 = 一次皮试执行结果。
 * 宿主可经 $Param 注入 HisOrderId / ExecPlanId / ItemName，便于与医嘱、执行计划对账回传。
 */
private fun skinTestRecordItems(): List<Item> {
	val dtNow =
		"SELECT $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS value, $FMT($NOW(), 'YYYY-MM-DD HH:mm') AS text"
	return listOf(
		Item(
			"HIS_ORDER_ID", "HIS医嘱号", "Text", "关联",
			required = true
		),
		Item(
			"EXEC_PLAN_ID", "执行计划号", "Text", "关联",
			required = true
		),
		Item(
			"DRUG_NAME", "皮试药物", "Text", "皮试信息",
			required = true
		),
		Item("DRUG_BATCH", "药品批号", "Text", "皮试信息"),
		Item(
			"METHOD",
			"皮试方法",
			"Radio",
			"皮试信息",
			listOf(Opt("ID", "皮内注射"), Opt("OTHER", "其它")),
			required = true
		),
		Item("DOSE", "剂量/浓度", "Text", "皮试信息"),
		Item(
			"SITE",
			"注射部位",
			"Select",
			"皮试信息",
			listOf(
				Opt("L_FOREARM", "左前臂"),
				Opt("R_FOREARM", "右前臂"),
				Opt("OTHER", "其它")),
			required = true
		),
		Item("TEST_TIME", "注射时间", "DateTime", "观察", required = true),
		Item(
			"OBSERVE_MIN",
			"观察时长(分)",
			"Select",
			"观察",
			listOf(Opt("15", "15"), Opt("20", "20"), Opt("30", "30")),
			required = true
		),
		Item(
			"READ_TIME", "判读时间", "DateTime", "观察",
			required = true, preload = dtNow
		),
		Item(
			"RESULT",
			"皮试结果",
			"Radio",
			"结果",
			listOf(Opt("NEG", "阴性"), Opt("POS", "阳性"), Opt("WEAK_POS", "弱阳性")),
			required = true
		),
		// 条件显隐：仅阳性/弱阳性才需局部反应描述；阴性隐藏并清空
		Item("REACTION", "局部反应描述", "Memo", "结果", fullRow = true,
			triggers = "RESULT",
			uiExpr = "SELECT CASE WHEN @Item.RESULT.Value IN ('POS','WEAK_POS') THEN 1 ELSE 0 END AS visible",
			hideClear = true),
		Item("REMARK", "备注", "Memo", "其它", fullRow = true))
}

private fun insertDemoSheets(conn: Connection): Int {
	var n = 0

	// —— 风险类（仅评估 + 措施；发生另见 EVENT/AE_*）——
	n += putSheet(
		conn, "RISK_FALL", "风险评估：跌倒", "RISK", 10,
		"NQI-07；Morse跌倒风险评估量表",
		listOf(
			Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
			Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
			Item(
				"FALL_HX",
				"跌倒史",
				"Radio",
				"Morse评分",
				listOf(Opt("0", "无（0分）", 0), Opt("25", "有（25分）", 25))),
			Item(
				"SECOND_DX",
				"超过一个疾病诊断",
				"Radio",
				"Morse评分",
				listOf(Opt("0", "无（0分）", 0), Opt("15", "有（15分）", 15))),
			Item(
				"WALK_AID",
				"使用行走辅助用具",
				"Select",
				"Morse评分",
				listOf(
					Opt("0", "不需要/卧床休息/护士协助（0分）", 0),
					Opt("15", "拐杖/手杖/助行器（15分）", 15),
					Opt("30", "依扶家具行走（30分）", 30))),
			Item(
				"IV_LOCK",
				"静脉输液/肝素锁",
				"Radio",
				"Morse评分",
				listOf(Opt("0", "无（0分）", 0), Opt("20", "有（20分）", 20))),
			Item(
				"GAIT",
				"步态",
				"Select",
				"Morse评分",
				listOf(
					Opt("0", "正常/卧床不能移动（0分）", 0),
					Opt("10", "虚弱（10分）", 10),
					Opt("20", "受损/残疾（20分）", 20))),
			Item(
				"MENTAL",
				"精神状态",
				"Radio",
				"Morse评分",
				listOf(
					Opt("0", "量力而行（0分）", 0),
					Opt("15", "高估自己或忘记限制（15分）", 15))),
			Item(
				"LEVEL",
				"风险分层（按总分）",
				"Radio",
				"评估结论",
				levelOpts(),
				readOnly = true,
				triggers = SCORE_TRIGGER,
				dataExpr = sqlLevelByScoreAscending(25, 45)
			),
			Item("ID_MARK", "高危标识", "Radio", "防范措施", yesNo()),
			Item(
				"MEASURES",
				"已落实措施",
				"Checkbox",
				"防范措施",
				listOf(
					Opt("ACCOMP", "陪护/陪伴"),
					Opt("SHOES", "防滑鞋"),
					Opt("AID", "助行器"),
					Opt("ROUNDS", "加强巡视"),
					Opt("EDU", "防跌倒宣教"),
					Opt("CALL", "呼叫铃可达"))),
			Item("INFORM", "已告知患者/家属", "Radio", "防范措施", yesNo())))
	n += putSheet(
		conn, "RISK_BEDFALL", "风险评估：坠床", "RISK", 20,
		"NQI-07（指标统计含坠床）；床旁坠床场景专表",
		listOf(
			Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
			Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
			Item(
				"BED_TYPE",
				"床单位",
				"Select",
				"风险因素",
				listOf(Opt("STD", "普通病床"), Opt("ICU", "监护床"), Opt("LOW", "低床"), Opt("OTHER", "其他"))),
			Item(
				"MOBILITY",
				"床上活动能力",
				"Select",
				"风险因素",
				listOf(
					Opt("0", "可自主安全移动（0分）", 0),
					Opt("15", "需协助（15分）", 15),
					Opt("30", "躁动/无保护意识（30分）", 30))),
			Item(
				"RAIL",
				"床栏使用",
				"Select",
				"风险因素",
				listOf(
					Opt("OK", "双床栏到位（0分）", 0),
					Opt("ONE", "单侧/不到位（15分）", 15),
					Opt("OFF", "未使用有指征（30分）", 30))),
			Item(
				"HEIGHT",
				"床高度适宜",
				"Radio",
				"风险因素",
				listOf(Opt("Y", "是（0分）", 0), Opt("N", "否（10分）", 10))),
			Item(
				"AGITATION",
				"躁动/意识障碍",
				"Radio",
				"风险因素",
				listOf(Opt("0", "无（0分）", 0), Opt("25", "有（25分）", 25))),
			Item(
				"NIGHT",
				"夜间如厕频繁",
				"Radio",
				"风险因素",
				listOf(Opt("0", "否（0分）", 0), Opt("15", "是（15分）", 15))),
			Item(
				"LEVEL",
				"风险分层（按总分）",
				"Radio",
				"评估结论",
				levelOpts(),
				readOnly = true,
				triggers = SCORE_TRIGGER,
				dataExpr = sqlLevelByScoreAscending(30, 55)
			),
			Item(
				"MEASURES",
				"已落实措施",
				"Checkbox",
				"防范措施",
				listOf(
					Opt("RAIL", "床栏拉起"),
					Opt("LOW", "低床位"),
					Opt("MAT", "床旁垫"),
					Opt("ACCOMP", "陪护在床旁"),
					Opt("ROUNDS", "加强巡视"),
					Opt("EDU", "防坠床宣教"),
					Opt("CALL", "呼叫铃可达"))),
			Item("INFORM", "已告知患者/家属", "Radio", "防范措施", yesNo())))
	n += putSheet(
		conn, "RISK_PI", "风险评估：压力性损伤", "RISK", 30,
		"NQI-08；Braden压疮风险评估量表",
		listOf(
			Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
			Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
			Item(
				"SENSORY",
				"感知能力",
				"Select",
				"Braden评分",
				listOf(
					Opt("4", "未受损（4分）", 4),
					Opt("3", "轻度受限（3分）", 3),
					Opt("2", "重度受限（2分）", 2),
					Opt("1", "完全受限（1分）", 1))),
			Item(
				"MOISTURE",
				"潮湿度",
				"Select",
				"Braden评分",
				listOf(
					Opt("4", "很少潮湿（4分）", 4),
					Opt("3", "有时潮湿（3分）", 3),
					Opt("2", "经常潮湿（2分）", 2),
					Opt("1", "持续潮湿（1分）", 1))),
			Item(
				"ACTIVITY",
				"活动能力",
				"Select",
				"Braden评分",
				listOf(
					Opt("4", "经常行走（4分）", 4),
					Opt("3", "偶尔行走（3分）", 3),
					Opt("2", "坐椅子（2分）", 2),
					Opt("1", "卧床（1分）", 1))),
			Item(
				"MOBILITY",
				"移动能力",
				"Select",
				"Braden评分",
				listOf(
					Opt("4", "不受限（4分）", 4),
					Opt("3", "轻度受限（3分）", 3),
					Opt("2", "重度受限（2分）", 2),
					Opt("1", "完全受限（1分）", 1))),
			Item(
				"NUTRITION",
				"营养",
				"Select",
				"Braden评分",
				listOf(
					Opt("4", "良好（4分）", 4),
					Opt("3", "充足（3分）", 3),
					Opt("2", "可能不足（2分）", 2),
					Opt("1", "非常差（1分）", 1))),
			Item(
				"FRICTION",
				"摩擦/剪切力",
				"Select",
				"Braden评分",
				listOf(
					Opt("3", "无明显问题（3分）", 3),
					Opt("2", "有潜在问题（2分）", 2),
					Opt("1", "有问题（1分）", 1))),
			Item(
				"DEVICE",
				"医疗器械相关受压（不计分）",
				"Radio",
				"皮肤观察",
				listOf(Opt("0", "无"), Opt("1", "有（面罩/导管/约束等）"))),
			Item(
				"LEVEL",
				"风险分层（按总分）",
				"Radio",
				"评估结论",
				levelOpts(),
				readOnly = true,
				triggers = SCORE_TRIGGER,
				dataExpr = SQL_LEVEL_BRADEN
			),
			Item(
				"STAGE_NOW",
				"现有损伤最高分期",
				"Select",
				"皮肤与损伤",
				listOf(
					Opt("0", "无"),
					Opt("1", "1期"),
					Opt("2", "2期"),
					Opt("3", "3期"),
					Opt("4", "4期"),
					Opt("U", "不可分期/深部组织损伤"))),
			Item(
				"SITES",
				"易损/已损部位",
				"Checkbox",
				"皮肤与损伤",
				listOf(
					Opt("SAC", "骶尾"),
					Opt("HEEL", "足跟"),
					Opt("HIP", "髋部"),
					Opt("OCC", "枕部"),
					Opt("EAR", "耳廓"),
					Opt("OTHER", "其他"))),
			Item(
				"MEASURES",
				"预防/处置措施",
				"Checkbox",
				"防范措施",
				listOf(
					Opt("TURN", "定时翻身（≤2h）"),
					Opt("MAT", "减压床垫/敷料"),
					Opt("SKIN", "皮肤清洁保湿"),
					Opt("NUT", "营养支持"),
					Opt("DEV", "器械减压/衬垫"),
					Opt("PHOTO", "创面记录/拍照"))),
			Item("INFORM", "已告知患者/家属", "Radio", "防范措施", yesNo())))
	n += putSheet(
		conn, "RISK_TUBE", "风险评估：导管", "RISK", 40,
		"NQI-09 非计划拔管/导管滑脱",
		listOf(
			Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
			Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
			Item(
				"TUBE_TYPE",
				"导管类型",
				"Select",
				"导管信息",
				listOf(
					Opt("ETT", "气管插管/切开"),
					Opt("NGT", "鼻胃/肠管"),
					Opt("CVC", "CVC/PICC"),
					Opt("UC", "尿管"),
					Opt("DRAIN", "引流管"),
					Opt("IV", "外周静脉"),
					Opt("OTHER", "其他"))),
			Item("PLACE_DATE", "置管/更换日期", "Date", "导管信息"),
			Item(
				"FIX",
				"固定情况",
				"Select",
				"风险评估",
				listOf(
					Opt("0", "牢固妥当（0分）", 0),
					Opt("10", "一般（10分）", 10),
					Opt("25", "松动需加固（25分）", 25))),
			Item(
				"AGITATION",
				"躁动/配合度",
				"Select",
				"风险评估",
				listOf(
					Opt("0", "配合（0分）", 0),
					Opt("15", "偶有躁动（15分）", 15),
					Opt("30", "明显躁动（30分）", 30))),
			Item(
				"AWARE",
				"对导管认知",
				"Radio",
				"风险评估",
				listOf(
					Opt("0", "理解配合（0分）", 0),
					Opt("10", "部分理解（10分）", 10),
					Opt("25", "不理解/抗拒（25分）", 25))),
			Item("SEDATION", "镇静/镇痛状态", "Text", "风险评估"),
			Item(
				"LEVEL",
				"滑脱风险分层（按总分）",
				"Radio",
				"评估结论",
				levelOpts(),
				readOnly = true,
				triggers = SCORE_TRIGGER,
				dataExpr = sqlLevelByScoreAscending(25, 45)
			),
			Item("ID_MARK", "高危标识/班班交接", "Radio", "防范措施", yesNo()),
			Item(
				"MEASURES",
				"已落实措施",
				"Checkbox",
				"防范措施",
				listOf(
					Opt("FIX", "双固定/加固"),
					Opt("LEN", "记录外露长度"),
					Opt("EDU", "防拔管宣教"),
					Opt("ROUNDS", "加强巡视"),
					Opt("REST", "必要约束（另表）"),
					Opt("HAND", "手部活动受限保护"))),
			Item("INFORM", "已告知患者/家属", "Radio", "防范措施", yesNo())))
	n += putSheet(
		conn, "RISK_OTHER", "风险评估：其它", "RISK", 50,
		"烫伤、误吸、走失等其它护理风险（演示）",
		listOf(
			Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
			Item("TIMING", "时机", "Select", "基本信息", timingOpts()),
			Item("RISK_TYPE", "风险类型", "Select", "风险识别", listOf(Opt("SCALD", "烫伤"), Opt("ASP", "误吸/窒息"), Opt("LOST", "走失/擅自离院"), Opt("SHARP", "锐器伤暴露风险"), Opt("OTHER", "其他（备注）"))),
			Item("FACTORS", "主要危险因素", "Checkbox", "风险识别", listOf(Opt("AGE", "高龄/小儿"), Opt("CONSC", "意识障碍"), Opt("SENS", "感觉障碍"), Opt("SWALLOW", "吞咽障碍"), Opt("MOB", "活动受限"), Opt("PSY", "精神行为异常"), Opt("ENV", "环境/用物隐患"))),
			Item("LEVEL", "风险分层", "Radio", "评估结论", levelOpts()),
			Item("MEASURES", "防控措施", "Checkbox", "防范措施", listOf(Opt("EDU", "风险告知与宣教"), Opt("ID", "标识警示"), Opt("ROUNDS", "加强巡视"), Opt("ENV", "环境整改"), Opt("ACCOMP", "陪护要求"), Opt("DEVICE", "辅助器具/保护用具"))),
			Item("INFORM", "已告知患者/家属", "Radio", "防范措施", yesNo())))
	// —— 事件发生报告（归档 → 规则 createAdverse → 质控台账）——
	val severityOpts = listOf(
		Opt("I", "I级警告"),
		Opt("II", "II级不良后果"),
		Opt("III", "III级未造成后果"),
		Opt("IV", "IV级隐患"))
	n += putSheet(
		conn, "AE_FALL", "事件发生报告：跌倒", "EVENT", 10,
		"跌倒发生事实；归档后进质控不良事件（FALL）",
		listOf(
			Item("OCCUR_TIME", "发生时间", "DateTime", "发生信息"),
			Item("OCCUR_PLACE", "发生地点", "Text", "发生信息"),
			Item(
				"INJURY",
				"伤害程度",
				"Select",
				"发生信息",
				listOf(Opt("0", "无伤害"), Opt("1", "轻度"), Opt("2", "中度"), Opt("3", "重度/危及生命"))),
			Item("SEVERITY", "不良事件等级", "Radio", "上报分级", severityOpts),
			Item("TITLE", "标题摘要", "Text", "上报分级"),
			Item("DESC", "经过描述", "Memo", "经过与处置", fullRow = true),
			Item("ACTION", "即时处置", "Memo", "经过与处置", fullRow = true)),
		)
	n += putSheet(
		conn, "AE_BEDFALL", "事件发生报告：坠床", "EVENT", 20,
		"坠床发生事实；归档后进质控（event_type=FALL）",
		listOf(
			Item("OCCUR_TIME", "发生时间", "DateTime", "发生信息"),
			Item(
				"INJURY",
				"伤害程度",
				"Select",
				"发生信息",
				listOf(Opt("0", "无伤害"), Opt("1", "轻度"), Opt("2", "中度"), Opt("3", "重度/危及生命"))),
			Item("SEVERITY", "不良事件等级", "Radio", "上报分级", severityOpts),
			Item("TITLE", "标题摘要", "Text", "上报分级"),
			Item("DESC", "经过描述", "Memo", "经过与处置", fullRow = true),
			Item("ACTION", "即时处置", "Memo", "经过与处置", fullRow = true)),
		)
	n += putSheet(
		conn, "AE_PI", "事件发生报告：压力性损伤", "EVENT", 30,
		"新发院内压力性损伤；归档后进质控（PRESSURE）",
		listOf(
			Item("OCCUR_TIME", "发现/发生时间", "DateTime", "发生信息"),
			Item(
				"NEW_STAGE",
				"新发分期",
				"Select",
				"发生信息",
				listOf(
					Opt("2", "2期"),
					Opt("3", "3期"),
					Opt("4", "4期"),
					Opt("U", "不可分期/深部"),
					Opt("1", "1期"))),
			Item("SEVERITY", "不良事件等级", "Radio", "上报分级", severityOpts),
			Item("TITLE", "标题摘要", "Text", "上报分级"),
			Item("DESC", "经过描述", "Memo", "经过与处置", fullRow = true),
			Item("ACTION", "即时处置", "Memo", "经过与处置", fullRow = true)),
		)
	n += putSheet(
		conn, "AE_TUBE", "事件发生报告：导管", "EVENT", 40,
		"非计划拔管/滑脱；归档后进质控（UNPLANNED_EXTUBATION）",
		listOf(
			Item("OCCUR_TIME", "发生时间", "DateTime", "发生信息"),
			Item(
				"OCCUR_TYPE",
				"发生类型",
				"Select",
				"发生信息",
				listOf(
					Opt("SELF", "自行拔除"),
					Opt("SLIP", "滑脱"),
					Opt("BLOCK", "堵塞提前拔"),
					Opt("INF", "感染提前拔"),
					Opt("QUAL", "质量问题提前拔"))),
			Item("SEVERITY", "不良事件等级", "Radio", "上报分级", severityOpts),
			Item("TITLE", "标题摘要", "Text", "上报分级"),
			Item("DESC", "经过描述", "Memo", "经过与处置", fullRow = true),
			Item("ACTION", "即时处置", "Memo", "经过与处置", fullRow = true)),
		)
	n += putSheet(
		conn, "AE_OTHER", "事件发生报告：其它", "EVENT", 50,
		"其它护理不良事件发生报告；归档后进质控（OTHER）",
		listOf(
			Item("OCCUR_TIME", "发生时间", "DateTime", "发生信息"),
			Item(
				"RISK_TYPE",
				"事件类型",
				"Select",
				"发生信息",
				listOf(Opt("SCALD", "烫伤"), Opt("ASP", "误吸/窒息"), Opt("LOST", "走失/擅自离院"), Opt("SHARP", "锐器伤"), Opt("OTHER", "其他"))),
			Item("SEVERITY", "不良事件等级", "Radio", "上报分级", severityOpts),
			Item("TITLE", "标题摘要", "Text", "上报分级"),
			Item("DESC", "经过描述", "Memo", "经过与处置", fullRow = true),
			Item("ACTION", "即时处置", "Memo", "经过与处置", fullRow = true)),
		)
	n += putSheet(
		conn, "RISK_RESTRAINT", "身体约束评估与观察记录表", "RISK", 60,
		"NQI-06",
		listOf(
			Item("START_TIME", "开始约束时间", "DateTime", "约束信息"),
			Item("REASON", "约束指征", "Checkbox", "约束信息", listOf(Opt("AGIT", "躁动/自伤风险"), Opt("TUBE", "保护导管"), Opt("FALL", "防坠床"), Opt("OTHER", "其他（备注）"))),
			Item("ALT", "已尝试的替代措施", "Checkbox", "约束信息", listOf(Opt("ACCOMP", "陪护/陪伴"), Opt("REORIENT", "解释安抚"), Opt("ENV", "环境调整"), Opt("MED", "遵嘱药物"), Opt("NONE", "紧急直接约束"))),
			Item("TYPE", "约束方式", "Select", "约束信息", listOf(Opt("WRIST", "腕带"), Opt("VEST", "背心"), Opt("MITT", "约束手套"), Opt("OTHER", "其他"))),
			Item("SITE_CHECK", "局部皮肤/循环", "Radio", "巡视观察", listOf(Opt("OK", "正常"), Opt("RED", "发红"), Opt("SWELL", "肿胀"), Opt("CYAN", "紫绀/异常"))),
			Item("REASSESS", "是否继续约束", "Radio", "巡视观察", listOf(Opt("Y", "继续"), Opt("N", "解除"))),
			Item(
				"END_TIME",
				"解除时间",
				"DateTime",
				"巡视观察",
				triggers = "REASSESS",
				uiExpr =
					"""
					SELECT CASE WHEN @Item.REASSESS.Value = 'N' THEN 1 ELSE 0 END AS visible,
					       CASE WHEN @Item.REASSESS.Value = 'N' THEN 1 ELSE 0 END AS required
					""".trimIndent().replace("\n", " ")),
			Item("NOTE", "观察记录", "Memo", "巡视观察", fullRow = true)))

	n += putSheet(
		conn, "NQI_CRBSI", "导管相关血流感染预防核查表", "CATHETER", 10,
		"NQI-10",
		listOf(
			Item("CHECK_DATE", "核查日期", "Date", "基本信息"),
			Item("LINE_TYPE", "血管通路", "Select", "基本信息", listOf(Opt("CVC", "CVC"), Opt("PICC", "PICC"), Opt("PORT", "输液港"), Opt("OTHER", "其他"))),
			Item("HAND_HYGIENE", "操作前手卫生", "Radio", "预防措施", listOf(Opt("Y", "已执行"), Opt("N", "未执行"))),
			Item("ASEPTIC", "无菌操作", "Radio", "预防措施", listOf(Opt("Y", "符合"), Opt("N", "不符合"))),
			Item("DRESSING", "敷料情况", "Select", "预防措施", listOf(Opt("OK", "干燥完整"), Opt("LOOSE", "松脱"), Opt("WET", "渗湿/污染"), Opt("DUE", "到期需更换"))),
			Item("SITE", "穿刺点观察", "Select", "观察", listOf(Opt("OK", "无红肿渗出"), Opt("RED", "红肿"), Opt("PUS", "渗出/脓性"), Opt("OTHER", "其他异常"))),
			Item("FEVER", "体温/感染征象", "Text", "观察"),
			Item("ACTION", "处理措施", "Memo", "观察", fullRow = true)))
	n += putSheet(
		conn, "NQI_VAP", "呼吸机相关性肺炎预防核查表", "RESP", 10,
		"NQI-11",
		listOf(
			Item("CHECK_DATE", "核查日期", "Date", "基本信息"),
			Item("HOB", "床头抬高 30°–45°", "Radio", "集束化措施", listOf(Opt("Y", "是"), Opt("N", "否"), Opt("NA", "禁忌/不适用"))),
			Item("ORAL", "口腔护理落实", "Radio", "集束化措施", listOf(Opt("Y", "是"), Opt("N", "否"))),
			Item("CUFF", "气囊压监测", "Radio", "集束化措施", listOf(Opt("Y", "是"), Opt("N", "否"))),
			Item("COND", "管路冷凝水处理", "Radio", "集束化措施", listOf(Opt("Y", "规范"), Opt("N", "不规范"))),
			Item("SEDATION", "镇静评估/唤醒", "Radio", "集束化措施", listOf(Opt("Y", "已评估"), Opt("N", "未评估"), Opt("NA", "不适用"))),
			Item("WEAN", "撤机评估", "Radio", "集束化措施", listOf(Opt("Y", "已评估"), Opt("N", "未评估"))),
			Item("NOTE", "备注", "Memo", "结论", fullRow = true)))
	n += putSheet(
		conn, "NQI_CARE_LEVEL", "护理级别评定表", "LEVEL", 10,
		"NQI-12 / 分级护理制度；可与 Barthel 对照",
		listOf(
			Item("ASSESS_DATE", "评定日期", "Date", "基本信息"),
			Item("TIMING", "评定时机", "Select", "基本信息", timingOpts()),
			Item("CUR_LEVEL", "当前护理级别", "Text", "基本信息"),
			Item(
				"CONDITION",
				"病情要点",
				"Checkbox",
				"评定依据",
				listOf(
					Opt("UNSTABLE", "病情不稳定/危重"),
					Opt("OP", "大手术后"),
					Opt("SELF", "生活自理缺陷"),
					Opt("TREAT", "复杂治疗护理"),
					Opt("STABLE", "病情稳定"))),
			Item(
				"ADL",
				"生活自理能力",
				"Select",
				"评定依据",
				listOf(Opt("0", "完全自理"), Opt("1", "部分依赖"), Opt("2", "完全依赖"))),
			Item(
				"LEVEL",
				"本次评定护理级别",
				"Radio",
				"结论",
				listOf(
					Opt("1", "特级护理"),
					Opt("2", "一级护理"),
					Opt("3", "二级护理"),
					Opt("4", "三级护理"))
			),
			Item("CHANGE_REASON", "变更原因", "Memo", "结论", fullRow = true)))
	n += putSheet(
		conn, "NQI_ADMISSION", "入院护理评估单", "ASSESS", 10,
		"入院综合评估；对齐护理知识库09§2.1",
		listOf(
			Item("IN_DATE", "入院日期", "Date", "基本信息"),
			Item("IN_TIME", "入院时间", "DateTime", "基本信息"),
			Item(
				"ADMIT_WAY",
				"入院方式",
				"Select",
				"基本信息",
				listOf(
					Opt("WALK", "步行"),
					Opt("WHEEL", "轮椅"),
					Opt("STRETCHER", "平车"),
					Opt("ER", "急诊"),
					Opt("TRANSFER", "转科"),
					Opt("OTHER", "其他"))),
			Item("GENDER", "性别", "Text", "基本信息"),
			Item("AGE_TEXT", "年龄", "Text", "基本信息"),
			Item("DIAG", "主要诊断", "Text", "基本信息", fullRow = true),
			Item("CHIEF", "主诉", "Memo", "基本信息", fullRow = true),
			Item("ALLERGY", "过敏史", "Text", "基本信息", fullRow = true),
			Item("PAST_HX", "既往史（手术/外伤/传染病等）", "Memo", "基本信息", fullRow = true),
			Item(
				"CONSCIOUS",
				"意识",
				"Select",
				"生命体征与一般情况",
				listOf(
					Opt("CLEAR", "清醒"),
					Opt("DROWSY", "嗜睡"),
					Opt("STUPOR", "昏睡"),
					Opt("CONF", "意识模糊"),
					Opt("COMA", "昏迷"))),
			Item("TEMP", "体温(℃)", "Number", "生命体征与一般情况"),
			Item("PULSE", "脉搏(次/分)", "Number", "生命体征与一般情况"),
			Item("RESP_RATE", "呼吸(次/分)", "Number", "生命体征与一般情况"),
			Item("BP_SYS", "高压(mmHg)", "Number", "生命体征与一般情况"),
			Item("BP_DIA", "低压(mmHg)", "Number", "生命体征与一般情况"),
			Item("SPO2", "血氧(%)", "Number", "生命体征与一般情况"),
			Item("PAIN", "疼痛评分(0–10)", "Number", "生命体征与一般情况"),
			Item("HEIGHT", "身高(cm)", "Number", "生命体征与一般情况"),
			Item("WEIGHT", "体重(kg)", "Number", "生命体征与一般情况"),
			Item(
				"DIET",
				"饮食",
				"Select",
				"生活状态",
				listOf(Opt("N", "普食"), Opt("S", "软食"), Opt("L", "流质"), Opt("F", "禁食"), Opt("OTHER", "其他"))),
			Item("SLEEP", "睡眠", "Select", "生活状态", listOf(Opt("OK", "良好"), Opt("FAIR", "一般"), Opt("POOR", "差"))),
			Item(
				"ADL_BRIEF",
				"生活自理",
				"Select",
				"生活状态",
				listOf(Opt("FULL", "完全自理"), Opt("PART", "部分依赖"), Opt("DEP", "完全依赖"))),
			Item(
				"TUBE",
				"在用导管",
				"Checkbox",
				"导管与皮肤",
				listOf(
					Opt("NONE", "无"),
					Opt("IV", "外周静脉"),
					Opt("CVC", "中心静脉"),
					Opt("UC", "尿管"),
					Opt("NGT", "胃管"),
					Opt("OTHER", "其他"))),
			Item("SKIN", "皮肤完整性", "Radio", "导管与皮肤", listOf(Opt("OK", "完整"), Opt("BREAK", "破损/压红"))),
			Item("SKIN_NOTE", "皮肤补充说明", "Text", "导管与皮肤", fullRow = true),
			Item("SPECIALTY", "专科情况", "Memo", "专科与评估", fullRow = true),
			Item(
				"RISK_HINT",
				"已完成/待完成专项评估",
				"Checkbox",
				"专科与评估",
				listOf(
					Opt("FALL", "跌倒风险"),
					Opt("PI", "压疮风险"),
					Opt("PAIN", "疼痛评估"),
					Opt("NUT", "营养筛查"),
					Opt("VTE", "VTE风险"),
					Opt("ADL", "Barthel/级别"))),
			Item("FOCUS", "主要护理问题/重点", "Memo", "计划与宣教", fullRow = true),
			Item("MEASURE_DONE", "已采取护理措施", "Memo", "计划与宣教", fullRow = true),
			Item(
				"EDU_DONE",
				"已进行健康教育",
				"Checkbox",
				"计划与宣教",
				listOf(
					Opt("WARD", "病区环境/制度"),
					Opt("FALL", "防跌倒"),
					Opt("CALL", "呼叫铃使用"),
					Opt("DIET", "饮食注意事项"),
					Opt("OTHER", "其他")))))
	n += putSheet(
		conn, "ASSESS_ADL", "Barthel日常生活活动能力评定表", "ASSESS", 20,
		"Barthel指数；ADL",
		barthelAdlItems())
	n += putSheet(
		conn, "ASSESS_PAIN", "疼痛评估记录单", "ASSESS", 30,
		"NRS疼痛评估",
		painAssessItems())
	n += putSheet(
		conn, "ASSESS_NRS2002", "营养风险筛查表(NRS-2002)", "ASSESS", 40,
		"NRS-2002；营养筛查",
		nrs2002Items())
	n += putSheet(
		conn, "ASSESS_VTE", "VTE静脉血栓栓塞症风险评估表", "ASSESS", 50,
		"VTE风险；示意因子（院配量表可覆盖）",
		vteRiskItems())
	n += putSheet(
		conn, "ASSESS_GCS", "Glasgow昏迷评分表", "ASSESS", 60,
		"GCS；E/V/M",
		gcsAssessItems())
	n += putSheet(
		conn, "NQI_EDU", "住院患者健康教育记录单", "EDU", 10,
		"宣教记录",
		listOf(
			Item("EDU_DATE", "宣教日期", "Date", "基本信息"),
			Item("TOPIC", "宣教主题", "Checkbox", "内容", listOf(Opt("FALL", "防跌倒/坠床"), Opt("PI", "防压疮"), Opt("TUBE", "导管保护"), Opt("MED", "用药安全"), Opt("DIET", "饮食"), Opt("REHAB", "活动康复"), Opt("DISCHARGE", "出院指导"))),
			Item("METHOD", "方式", "Checkbox", "内容", listOf(Opt("ORAL", "口述"), Opt("WRITTEN", "书面"), Opt("DEMO", "示范"), Opt("VIDEO", "音视频"))),
			Item("AUDIENCE", "对象", "Checkbox", "内容", listOf(Opt("PT", "患者"), Opt("FAM", "家属/陪护"))),
			Item("FEEDBACK", "掌握情况", "Radio", "评价", listOf(Opt("GOOD", "掌握"), Opt("PART", "部分掌握"), Opt("POOR", "未掌握需再宣教"))),
			Item("NOTE", "记录", "Memo", "评价", fullRow = true)))
	n += putSheet(
		conn, "NQI_INFORM", "护理安全告知书", "EDU", 20,
		"安全告知",
		listOf(
			Item("INFORM_DATE", "告知日期", "Date", "基本信息"),
			Item("ITEMS", "已告知事项", "Checkbox", "告知内容", listOf(Opt("FALL", "防跌倒/坠床"), Opt("HOT", "防烫伤"), Opt("ASP", "防误吸"), Opt("TUBE", "防导管滑脱"), Opt("LEAVE", "请假/外出规定"), Opt("CALL", "呼叫铃使用"))),
			Item("UNDERSTAND", "患者/家属表示理解", "Radio", "确认", listOf(Opt("Y", "是"), Opt("N", "否"))),
			Item("SIGNER", "被告知人", "Radio", "确认", listOf(Opt("PT", "患者本人"), Opt("FAM", "家属/授权人")))))
	n += putSheet(
		conn, "NURSE_RECORD", "一般护理记录单", "RECORD", 5,
		"病情观察与措施；时点护理记录",
		nurseRecordItems())
	n += putSheet(
		conn, "CRITICAL_RECORD", "危重患者护理记录单", "RECORD", 8,
		"危重监护时点记录；含瞳孔/引流等",
		criticalRecordItems())
	n += putSheet(
		conn, IO_LINE_SHEET, "出入量明细行", "HIDDEN", 10,
		"IO_RECORD 内嵌子表；单次入出",
		ioLineItems(),
		sheetExt = EXT_CHILD_SHEET)
	n += putSheet(
		conn, "IO_RECORD", "出入量记录单", "RECORD", 10,
		"24h出入量；CE内嵌明细；底部合计/量差；评估页填写",
		ioRecordItems())
	n += putSheet(
		conn, "SKIN_TEST", "皮试单", "RECORD", 20,
		"药物皮试；医嘱/执行计划关联",
		skinTestRecordItems())
	n += putSheet(
		conn, "TRANSFUSION_RECORD", "输血记录单", "RECORD", 25,
		"输血执行记录；开始/结束时间、血袋、反应与生命体征",
		transfusionRecordItems())
	n += putSheet(
		conn, "DISCHARGE_RECORD", "出院护理记录单", "RECORD", 30,
		"出院评估与指导",
		dischargeRecordItems())
	n += putSheet(
		conn, "TRANSFER_HANDOVER", "转科护理交接单", "RECORD", 40,
		"转科/转运交接",
		transferHandoverItems())
	return n
}

/** Barthel 指数 10 项（0–100）；切档见 SQL_LEVEL_BARTHEL，院配可覆盖。 */
private fun barthelAdlItems(): List<Item> = listOf(
	Item("ASSESS_DATE", "评定日期", "Date", "基本信息"),
	Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
	Item(
		"FEEDING",
		"进食",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "依赖（0分）", 0), Opt("5", "需部分帮助（5分）", 5), Opt("10", "自理（10分）", 10))),
	Item(
		"BATHING",
		"洗澡",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "依赖（0分）", 0), Opt("5", "自理（5分）", 5))),
	Item(
		"GROOMING",
		"修饰",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "依赖（0分）", 0), Opt("5", "自理（5分）", 5))),
	Item(
		"DRESSING",
		"穿衣",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "依赖（0分）", 0), Opt("5", "需部分帮助（5分）", 5), Opt("10", "自理（10分）", 10))),
	Item(
		"BOWELS",
		"控制大便",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "失禁或昏迷（0分）", 0), Opt("5", "偶失禁（5分）", 5), Opt("10", "能控制（10分）", 10))),
	Item(
		"BLADDER",
		"控制小便",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "失禁或昏迷或导尿（0分）", 0), Opt("5", "偶失禁（5分）", 5), Opt("10", "能控制（10分）", 10))),
	Item(
		"TOILET",
		"用厕",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "依赖（0分）", 0), Opt("5", "需部分帮助（5分）", 5), Opt("10", "自理（10分）", 10))),
	Item(
		"TRANSFER",
		"床椅转移",
		"Radio",
		"Barthel评分",
		listOf(
			Opt("0", "完全依赖，无坐位平衡（0分）", 0),
			Opt("5", "需大量帮助（1–2人）（5分）", 5),
			Opt("10", "需少量帮助（10分）", 10),
			Opt("15", "自理（15分）", 15))),
	Item(
		"MOBILITY",
		"平地行走",
		"Radio",
		"Barthel评分",
		listOf(
			Opt("0", "不能步行（0分）", 0),
			Opt("5", "轮椅独立，包括转弯（5分）", 5),
			Opt("10", "需1人帮助步行（10分）", 10),
			Opt("15", "独立步行（可用助行器）（15分）", 15))),
	Item(
		"STAIRS",
		"上下楼梯",
		"Radio",
		"Barthel评分",
		listOf(Opt("0", "不能（0分）", 0), Opt("5", "需帮助（5分）", 5), Opt("10", "自理（10分）", 10))),
	Item(
		"LEVEL",
		"自理能力分层（按总分）",
		"Radio",
		"评定结论",
		listOf(
			Opt("IND", "完全自理"),
			Opt("MILD", "轻度依赖"),
			Opt("MOD", "中度依赖"),
			Opt("SEV", "重度依赖"),
			Opt("TOTAL", "完全依赖")),
		readOnly = true,
		triggers = SCORE_TRIGGER,
		dataExpr = SQL_LEVEL_BARTHEL),
	Item("NOTE", "备注", "Memo", "评定结论", fullRow = true))

/** 疼痛 NRS 记录：部位+性质+评分+措施+复评（知识库 02 §3）。 */
private fun painAssessItems(): List<Item> = listOf(
	Item("PAIN_DATE", "评估日期", "Date", "基本信息"),
	Item("REC_TIME", "评估时间", "DateTime", "基本信息", required = true),
	Item("TIMING", "评估时机", "Select", "基本信息", listOf(
		Opt("ADM", "入院首次"),
		Opt("POSTOP", "术后"),
		Opt("MED", "止痛药后"),
		Opt("CHG", "性质改变"),
		Opt("SCH", "定期复评"))),
	Item("SITE", "疼痛部位", "Text", "疼痛评估", required = true, fullRow = true),
	Item(
		"NATURE",
		"疼痛性质",
		"Checkbox",
		"疼痛评估",
		listOf(Opt("ACHE", "胀痛"), Opt("STAB", "刺痛"), Opt("BURN", "灼痛"), Opt("CRAMP", "绞痛"), Opt("OTHER", "其他"))),
	Item(
		"NRS",
		"NRS评分(0–10)",
		"Radio",
		"疼痛评估",
		(0..10).map { Opt(it.toString(), "${it}分", it) },
		required = true,
		fullRow = true),
	Item(
		"LEVEL",
		"疼痛分级（按评分）",
		"Radio",
		"疼痛评估",
		listOf(Opt("NONE", "无痛"), Opt("MILD", "轻度"), Opt("MOD", "中度"), Opt("SEVERE", "重度")),
		readOnly = true,
		triggers = SCORE_TRIGGER,
		dataExpr = SQL_LEVEL_PAIN),
	Item("DURATION", "持续时间", "Text", "疼痛评估"),
	Item("SYMPTOM", "伴随症状", "Text", "疼痛评估", fullRow = true),
	Item(
		"MEASURES",
		"处理措施",
		"Checkbox",
		"处理与复评",
		listOf(Opt("DRUG", "药物止痛"), Opt("NONDRUG", "非药物措施"), Opt("POS", "体位调整"), Opt("NOTIFY", "已通知医师"), Opt("OTHER", "其他")),
		triggers = "NRS",
		uiExpr = "SELECT CASE WHEN @Item.NRS.Value != '0' THEN 1 ELSE 0 END AS visible",
		hideClear = true),
	// 条件显隐：NRS>0（有疼痛）才显示处理/效果/复评；无痛隐藏整组
	Item("EFFECT", "效果评价", "Radio", "处理与复评", listOf(Opt("GOOD", "缓解"), Opt("PART", "部分缓解"), Opt("POOR", "未缓解")),
		triggers = "NRS",
		uiExpr = "SELECT CASE WHEN @Item.NRS.Value != '0' THEN 1 ELSE 0 END AS visible",
		hideClear = true),
	Item("REASSESS_TIME", "计划复评时间", "DateTime", "处理与复评",
		triggers = "NRS",
		uiExpr = "SELECT CASE WHEN @Item.NRS.Value != '0' THEN 1 ELSE 0 END AS visible",
		hideClear = true),
	Item("NOTE", "备注", "Memo", "处理与复评", fullRow = true))

/**
 * NRS-2002：营养受损(0–3)+疾病严重度(0–3)+年龄修正(0/1)；≥3 有营养风险。
 * 营养受损取「最高档」勾选，勿多项相加（选项互斥 Radio）。
 */
private fun nrs2002Items(): List<Item> = listOf(
	Item("ASSESS_DATE", "筛查日期", "Date", "基本信息"),
	Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
	Item(
		"NUTR_STATUS",
		"营养状况受损",
		"Radio",
		"NRS-2002评分",
		listOf(
			Opt("0", "正常营养状况（0分）", 0),
			Opt("1", "体重下降>5%/3月 或 近1周进食约50%–75%（1分）", 1),
			Opt("2", "体重下降>5%/2月 或 BMI18.5–20.5且一般差 或 近1周进食约25%–50%（2分）", 2),
			Opt("3", "BMI<18.5且一般差 或 体重下降>15%/3月 或 近1周进食约0–25%（3分）", 3)),
		required = true),
	Item(
		"DISEASE",
		"疾病严重程度",
		"Radio",
		"NRS-2002评分",
		listOf(
			Opt("0", "正常营养需要（0分）", 0),
			Opt("1", "慢性病卧床等轻度增加（1分）", 1),
			Opt("2", "腹部大手术/脑卒中/重症肺炎等中度（2分）", 2),
			Opt("3", "ICU等重度增加（3分）", 3)),
		required = true),
	Item(
		"NRS_AGE",
		"年龄修正",
		"Radio",
		"NRS-2002评分",
		listOf(Opt("0", "<70岁(0分)", 0), Opt("1", "≥70岁(+1分)", 1))),
	Item(
		"LEVEL",
		"营养风险结论",
		"Radio",
		"筛查结论",
		listOf(Opt("N", "暂无营养风险"), Opt("Y", "有营养风险")),
		readOnly = true,
		triggers = SCORE_TRIGGER,
		dataExpr = SQL_LEVEL_NRS2002),
	Item("ACTION", "后续措施", "Memo", "筛查结论", fullRow = true))

/**
 * VTE 示意因子清单（非 Caprini/Padua 金标准）；切档与分值以院方选定量表为准。
 */
private fun vteRiskItems(): List<Item> = listOf(
	Item("ASSESS_DATE", "评估日期", "Date", "基本信息"),
	Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
	Item(
		"AGE",
		"年龄",
		"Radio",
		"风险因子",
		listOf(Opt("0", "<40岁（0分）", 0), Opt("1", "40–60岁（1分）", 1), Opt("2", ">60岁（2分）", 2))),
	Item(
		"BMI",
		"BMI",
		"Radio",
		"风险因子",
		listOf(
			Opt("0", "<25（0分）", 0),
			Opt("1", "25–29.9（1分）", 1),
			Opt("2", "≥30（2分）", 2))),
	Item(
		"BEDREST",
		"卧床",
		"Radio",
		"风险因子",
		listOf(
			Opt("0", "非卧床（0分）", 0),
			Opt("1", "轻度活动受限（1分）", 1),
			Opt("2", "大部分时间卧床（2分）", 2),
			Opt("3", "完全卧床（3分）", 3))),
	Item(
		"SURGERY",
		"手术",
		"Radio",
		"风险因子",
		listOf(
			Opt("0", "无（0分）", 0),
			Opt("1", "小手术（1分）", 1),
			Opt("2", "大手术（2分）", 2),
			Opt("3", "神经外科手术（3分）", 3))),
	Item("MALIGNANCY", "恶性肿瘤", "Radio", "风险因子", listOf(Opt("0", "无（0分）", 0), Opt("2", "有（2分）", 2))),
	Item("VTE_HX", "既往VTE史", "Radio", "风险因子", listOf(Opt("0", "无（0分）", 0), Opt("2", "有（2分）", 2))),
	Item("INFECTION", "急性感染/炎症", "Radio", "风险因子", listOf(Opt("0", "无（0分）", 0), Opt("1", "有（1分）", 1))),
	Item("HEART", "心功能不全", "Radio", "风险因子", listOf(Opt("0", "无（0分）", 0), Opt("1", "有（1分）", 1))),
	Item("RESP", "呼吸功能不全", "Radio", "风险因子", listOf(Opt("0", "无（0分）", 0), Opt("1", "有（1分）", 1))),
	Item(
		"LEVEL",
		"风险分层（按总分，示意切档）",
		"Radio",
		"评估结论",
		levelOpts(),
		readOnly = true,
		triggers = SCORE_TRIGGER,
		dataExpr = sqlLevelByScoreAscending(3, 5)
	),
	Item(
		"PREVENT",
		"预防措施",
		"Checkbox",
		"预防措施",
		listOf(Opt("BASIC", "基础预防"), Opt("MECH", "机械预防"), Opt("DRUG", "药物预防"), Opt("CONTRA", "抗凝禁忌已评估"))),
	Item("NOTE", "备注", "Memo", "评估结论", fullRow = true))

/**
 * GCS：E(1–4)+V(1–5)+M(1–6)=3–15。优先记 E_x V_y M_z。
 * NT（不可测）分值为 0，总分&lt;3 不自动分层；有不可测项时勿依赖自动分层做分诊。
 */
private fun gcsAssessItems(): List<Item> = listOf(
	Item("ASSESS_DATE", "评定日期", "Date", "基本信息"),
	Item("REC_TIME", "评定时间", "DateTime", "基本信息", required = true),
	Item("TIMING", "评估时机", "Select", "基本信息", timingOpts()),
	Item(
		"E",
		"睁眼反应(E)",
		"Radio",
		"GCS评分",
		listOf(
			Opt("4", "自动睁眼（4分）", 4),
			Opt("3", "呼之睁眼（3分）", 3),
			Opt("2", "刺痛睁眼（2分）", 2),
			Opt("1", "不睁眼（1分）", 1),
			Opt("NT", "不可测(NT)", 0)),
		required = true),
	Item(
		"V",
		"语言反应(V)",
		"Radio",
		"GCS评分",
		listOf(
			Opt("5", "回答正确（5分）", 5),
			Opt("4", "回答错误但能对话（4分）", 4),
			Opt("3", "不恰当词语（3分）", 3),
			Opt("2", "只能发音（2分）", 2),
			Opt("1", "无语言反应（1分）", 1),
			Opt("NT", "不可测(NT，如插管)", 0)),
		required = true),
	Item(
		"M",
		"运动反应(M)",
		"Radio",
		"GCS评分",
		listOf(
			Opt("6", "按指令动作（6分）", 6),
			Opt("5", "定位疼痛（5分）", 5),
			Opt("4", "躲避疼痛（4分）", 4),
			Opt("3", "疼痛屈曲/去皮质（3分）", 3),
			Opt("2", "疼痛伸展/去大脑（2分）", 2),
			Opt("1", "无运动反应（1分）", 1),
			Opt("NT", "不可测(NT)", 0)),
		required = true),
	Item(
		"LEVEL",
		"意识分层（按总分，有NT时勿依赖）",
		"Radio",
		"评定结论",
		listOf(
			Opt("MILD", "轻度意识障碍/轻型伤情参考"),
			Opt("MOD", "中度意识障碍"),
			Opt("SEVERE", "重度（≤8 常按昏迷管理）")),
		readOnly = true,
		triggers = SCORE_TRIGGER,
		dataExpr = SQL_LEVEL_GCS),
	Item("NT_REASON", "不可测原因", "Memo", "评定结论", fullRow = true),
	Item("NOTE", "备注", "Memo", "评定结论", fullRow = true))

/** 一般护理记录：时点观察 + 措施（知识库 09）。 */
private fun nurseRecordItems(): List<Item> = listOf(
	Item("REC_TIME", "记录时间", "DateTime", "记录信息", required = true),
	Item(
		"SHIFT",
		"班次",
		"Select",
		"记录信息",
		listOf(Opt("DAY", "白班"), Opt("EVE", "小夜"), Opt("NIGHT", "大夜")),
		required = true),
		Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP_RATE", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "高压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "低压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧(%)", "Number", "生命体征"),
	Item("CONSCIOUS", "意识", "Select", "病情观察", listOf(Opt("CLEAR", "清楚"), Opt("DROWSY", "嗜睡"), Opt("CONF", "意识模糊"), Opt("COMA", "昏迷"))),
	Item("PAIN", "疼痛(0–10)", "Number", "病情观察"),
	Item("OBSERVE", "病情观察", "Memo", "病情观察", required = true, fullRow = true),
	Item("MEASURE", "护理措施与效果", "Memo", "措施与效果", required = true, fullRow = true))

/** 危重患者护理记录（知识库 09 §2.2）：体征+瞳孔+引流/伤口+观察措施。 */
private fun criticalRecordItems(): List<Item> = listOf(
	Item("REC_TIME", "记录时间", "DateTime", "记录信息", required = true),
	Item(
		"SHIFT",
		"班次",
		"Select",
		"记录信息",
		listOf(Opt("DAY", "白班"), Opt("EVE", "小夜"), Opt("NIGHT", "大夜")),
		required = true),
	Item("TEMP", "体温(℃)", "Number", "生命体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "生命体征"),
	Item("RESP_RATE", "呼吸(次/分)", "Number", "生命体征"),
	Item("BP_SYS", "高压(mmHg)", "Number", "生命体征"),
	Item("BP_DIA", "低压(mmHg)", "Number", "生命体征"),
	Item("SPO2", "血氧(%)", "Number", "生命体征"),
	Item("GLU", "血糖(mmol/L)", "Number", "生命体征"),
	Item("CONSCIOUS", "意识", "Select", "神经系统", listOf(Opt("CLEAR", "清楚"), Opt("DROWSY", "嗜睡"), Opt("CONF", "意识模糊"), Opt("COMA", "昏迷"))),
	Item("GCS", "GCS(E+V+M)", "Number", "神经系统"),
	Item("PUPIL_L", "左瞳孔(mm)", "Number", "神经系统"),
	Item("PUPIL_R", "右瞳孔(mm)", "Number", "神经系统"),
	Item(
		"LIGHT_REFLEX",
		"对光反射",
		"Select",
		"神经系统",
		listOf(Opt("BOTH", "双侧灵敏"), Opt("SLUGGISH", "迟钝"), Opt("ABSENT", "消失"), Opt("UNEQUAL", "双侧不等"))),
	Item(
		"DRAIN",
		"引流管",
		"Checkbox",
		"引流与伤口",
		listOf(Opt("NONE", "无"), Opt("CHEST", "胸腔"), Opt("ABD", "腹腔"), Opt("WOUND", "伤口引流"), Opt("OTHER", "其他"))),
	Item("DRAIN_AMT", "引流液量/性状", "Text", "引流与伤口", fullRow = true),
	Item("WOUND", "伤口/敷料", "Text", "引流与伤口", fullRow = true),
	Item("PAIN", "疼痛(0–10)", "Number", "病情观察"),
	Item("OBSERVE", "病情变化与特殊检查/治疗", "Memo", "病情观察", required = true, fullRow = true),
	Item("MEASURE", "处理措施与效果", "Memo", "措施与效果", required = true, fullRow = true))

/** 出院护理记录（知识库 09 §2.5）。 */
private fun dischargeRecordItems(): List<Item> = listOf(
	Item("DISCHARGE_DATE", "出院日期", "Date", "基本信息", required = true),
	Item("REC_TIME", "出院时间", "DateTime", "基本信息", required = true),
	Item("DIAG", "主要诊断", "Text", "基本信息", fullRow = true),
	Item(
		"OUT_WAY",
		"出院方式",
		"Select",
		"出院时状况",
		listOf(Opt("WALK", "步行"), Opt("WHEEL", "轮椅"), Opt("STRETCHER", "平车"), Opt("OTHER", "其他")),
		required = true),
	Item("TEMP", "体温(℃)", "Number", "出院时状况", required = true),
	Item("PULSE", "脉搏(次/分)", "Number", "出院时状况", required = true),
	Item("RESP_RATE", "呼吸(次/分)", "Number", "出院时状况", required = true),
	Item("BP_SYS", "高压(mmHg)", "Number", "出院时状况", required = true),
	Item("BP_DIA", "低压(mmHg)", "Number", "出院时状况", required = true),
	Item("CONDITION", "一般状况", "Memo", "出院时状况", required = true, fullRow = true),
	Item(
		"GUIDE",
		"出院指导",
		"Checkbox",
		"出院指导",
		listOf(
			Opt("MED", "用药"),
			Opt("DIET", "饮食"),
			Opt("ACT", "活动"),
			Opt("REHAB", "康复"),
			Opt("WOUND", "伤口/管路"),
			Opt("FOLLOW", "复诊随访")),
		required = true),
	Item("MEDS", "出院带药要点", "Memo", "出院指导", fullRow = true),
	Item("FOLLOW_UP", "随访计划", "Text", "出院指导", fullRow = true),
	Item("NOTE", "其他说明", "Memo", "出院指导", fullRow = true))

/** 转科护理交接（知识库 09/10/11 交接要点）。 */
private fun transferHandoverItems(): List<Item> = listOf(
	Item("TRANSFER_DATE", "交接日期", "Date", "基本信息", required = true),
	Item("REC_TIME", "交接时间", "DateTime", "基本信息", required = true),
	Item("FROM_WARD", "转出病区", "Text", "基本信息"),
	Item("TO_WARD", "转入病区", "Text", "基本信息", required = true),
	Item("DIAG", "主要诊断", "Text", "基本信息", fullRow = true),
	Item("CONSCIOUS", "意识", "Select", "病情与体征", listOf(Opt("CLEAR", "清楚"), Opt("DROWSY", "嗜睡"), Opt("CONF", "意识模糊"), Opt("COMA", "昏迷"))),
	Item("TEMP", "体温(℃)", "Number", "病情与体征"),
	Item("PULSE", "脉搏(次/分)", "Number", "病情与体征"),
	Item("RESP_RATE", "呼吸(次/分)", "Number", "病情与体征"),
	Item("BP_SYS", "高压(mmHg)", "Number", "病情与体征"),
	Item("BP_DIA", "低压(mmHg)", "Number", "病情与体征"),
	Item("SPO2", "血氧(%)", "Number", "病情与体征"),
	Item(
		"TUBE",
		"在用导管",
		"Checkbox",
		"管路与皮肤",
		listOf(Opt("NONE", "无"), Opt("IV", "外周静脉"), Opt("CVC", "中心静脉"), Opt("UC", "尿管"), Opt("NGT", "胃管"), Opt("DRAIN", "引流"), Opt("OTHER", "其他"))),
	Item("SKIN", "皮肤情况", "Radio", "管路与皮肤", listOf(Opt("OK", "完整"), Opt("RISK", "高危/压红"), Opt("WOUND", "破损/伤口"))),
	Item("DRUGS", "特殊用药/输液", "Memo", "交接要点", fullRow = true),
	Item("FOCUS", "病情要点与注意事项", "Memo", "交接要点", required = true, fullRow = true))

internal fun putSheet(
	conn: Connection,
	code: String,
	name: String,
	category: String,
	sortOrder: Int,
	tags: String,
	items: List<Item>,
	sheetExt: String = EXT_TOP,
	recordVisible: Int = if (category.equals("RECORD", ignoreCase = true)) 1 else 0,
	assessHidden: Int = if (
		category.equals("HIDDEN", ignoreCase = true) || category.equals("QC", ignoreCase = true)
	) 1 else 0): Int {
	insertSheetRow(conn, code, name, category, sortOrder, tags, sheetExt, recordVisible, assessHidden)
	val allItems = withAsrKeys(withRequiredDefaults(withInferredScripts(withoutFormSignItems(items))))
	var order = 10
	for (item in allItems) {
		insertItemRow(conn, code, item, order)
		var optOrd = 10
		for (opt in item.options) {
			insertOptionRow(conn, code, item.code, opt.value, opt.text, optOrd, opt.score)
			optOrd += 10
		}
		order += 10
	}
	writeSheetCeDocument(conn, code, name, allItems)
	println("  + $code ($category) items=${allItems.size}")
	return 1
}

/** 种子写入时同步挂载 CE 版式（conceptId = item.code）；TableSheet 另插表头表 */
private fun writeSheetCeDocument(conn: Connection, code: String, name: String, items: List<Item>) {
	val fields = items
		.filter { it.type !in setOf("TableSheet", "Hidden", "DataSource") }
		.map { item ->
			SheetCeDocumentBuilder.Field(
				code = item.code,
				caption = item.caption,
				controlType = item.type,
				groupName = item.group,
				options = item.options.map { it.value to it.text },
				fullRow = item.fullRow,
				unit = item.unit)
		}
	var json = SheetCeDocumentBuilder.buildJson(name, fields)
	val tables = items.filter { it.type == "TableSheet" && !it.childSheetCode.isNullOrBlank() }
	if (tables.isNotEmpty()) {
		json = injectTableSheetsIntoCe(json, tables)
	}
	conn.prepareStatement(
		"UPDATE lmn_sheet SET ce_document = ? WHERE code = ?").use { ps ->
		ps.setString(1, json)
		ps.setString(2, code)
		ps.executeUpdate()
	}
}

/**
 * CE 设计态 TableSheet：插在「基本信息」后、「24小时汇总」前。
 * TableSheet 项本身不进 Builder，须手写【出入明细】标题 + 表头表。
 */
private fun injectTableSheetsIntoCe(json: String, tables: List<Item>): String {
	val mapper = ObjectMapper()
	val root = mapper.readTree(json) as ObjectNode
	val main = root.get("main") as? ArrayNode ?: return json
	for (table in tables) {
		val child = table.childSheetCode!!.trim()
		val cols = tableSheetHeaderColumns(child)
		val groupTitle = "【${table.group.trim().ifBlank { "出入明细" }}】"
		var insertAt = -1
		for (i in 0 until main.size()) {
			val v = main.get(i).path("value").asText("")
			if (v == "【24小时汇总】" || v == "【其它】") {
				insertAt = i
				break
			}
		}
		if (insertAt < 0) insertAt = main.size()
		var at = insertAt
		main.insert(at++, textCeNode(mapper, "\n"))
		main.insert(at++, textCeNode(mapper, groupTitle, size = 13, bold = true))
		main.insert(at++, textCeNode(mapper, "\n"))
		main.insert(at++, buildCeTableSheetHeader(mapper, table.code, child, cols))
		main.insert(at, textCeNode(mapper, "\n"))
	}
	return mapper.writeValueAsString(root)
}

private fun tableSheetHeaderColumns(childSheetCode: String): List<Pair<String, String>> =
	when (childSheetCode) {
		IO_LINE_SHEET -> listOf(
			"LINE_TIME" to "时间",
			"DIRECTION" to "方向",
			"ITEM" to "项目",
			"AMT_ML" to "量(ml)",
			"NOTE" to "说明")
		else -> emptyList()
	}

private fun textCeNode(
	mapper: ObjectMapper,
	value: String,
	size: Int? = null,
	bold: Boolean? = null): ObjectNode =
	mapper.createObjectNode().apply {
		put("value", value)
		if (size != null) put("size", size)
		if (bold == true) put("bold", true)
	}

private fun buildCeTableSheetHeader(
	mapper: ObjectMapper,
	parentItemCode: String,
	childSheetCode: String,
	columns: List<Pair<String, String>>): ObjectNode {
	val cols = columns.ifEmpty { listOf("COL" to "列") }
	val n = cols.size
	val total = 794 - 120 - 120
	val base = total / n
	val rem = total - base * n
	val table = mapper.createObjectNode()
	table.put("type", "table")
	table.put("value", "")
	val ext = table.putObject("extension")
	ext.put("tableSheet", 1)
	ext.put("parentItemCode", parentItemCode)
	ext.put("childSheetCode", childSheetCode)
	val colgroup = table.putArray("colgroup")
	for (i in cols.indices) {
		colgroup.addObject().put("width", base + if (i < rem) 1 else 0)
	}
	val trList = table.putArray("trList")
	val tr = trList.addObject()
	tr.put("height", 36)
	tr.put("pagingRepeat", true)
	val tdList = tr.putArray("tdList")
	for ((_, caption) in cols) {
		val td = tdList.addObject()
		td.put("colspan", 1)
		td.put("rowspan", 1)
		td.put("deletable", false)
		val cell = td.putArray("value")
		cell.addObject().put("value", caption)
	}
	return table
}

private fun insertSheetRow(
	conn: Connection,
	code: String,
	name: String,
	category: String,
	sortOrder: Int,
	tags: String,
	sheetExt: String = EXT_TOP,
	recordVisible: Int = 0,
	assessHidden: Int = 0) {
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sheet (code, name, category, enabled, sort_order, tags, record_visible, assess_hidden, ext_properties, create_time, create_by, create_name) VALUES (?, ?, ?, 1, ?, ?, ?, ?, ?, ?, 'SYSTEM', 'NHC种子')
		""".trimIndent()).use { ps ->
		ps.setString(1, code)
		ps.setString(2, name)
		ps.setString(3, category)
		ps.setInt(4, sortOrder)
		ps.setString(5, tags)
		ps.setInt(6, recordVisible)
		ps.setInt(7, assessHidden)
		ps.setString(8, sheetExt)
		ps.setTimestamp(9, now)
		ps.executeUpdate()
	}
}

private fun insertItemRow(
	conn: Connection,
	sheetCode: String,
	item: Item,
	sortOrder: Int) {
	val now = Timestamp.from(Instant.now())
	val ext = buildItemExt(item)
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sheet_item (sheet_code, code, caption, control_type, sort_order, group_name, mapping_code, option_source_script, preload_script, trigger_fields, ui_expr, data_expr, on_click_script, ext_properties, create_time, create_by, create_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, 'SYSTEM', 'NHC种子')
		""".trimIndent()).use { ps ->
		ps.setString(1, sheetCode)
		ps.setString(2, item.code)
		ps.setString(3, item.caption)
		ps.setString(4, item.type)
		ps.setInt(5, sortOrder)
		ps.setString(6, item.group)
		if (item.mappingCode == null) ps.setNull(7, Types.VARCHAR) else ps.setString(7, item.mappingCode)
		if (item.optionSource == null) ps.setNull(8, Types.VARCHAR) else ps.setString(8, item.optionSource)
		if (item.preload == null) ps.setNull(9, Types.VARCHAR) else ps.setString(9, item.preload)
		if (item.triggers == null) ps.setNull(10, Types.VARCHAR) else ps.setString(10, item.triggers)
		if (item.uiExpr == null) ps.setNull(11, Types.VARCHAR) else ps.setString(11, item.uiExpr)
		if (item.dataExpr == null) ps.setNull(12, Types.VARCHAR) else ps.setString(12, item.dataExpr)
		if (ext == null) ps.setNull(13, Types.VARCHAR) else ps.setString(13, ext)
		ps.setTimestamp(14, now)
		ps.executeUpdate()
	}
}

private fun insertOptionRow(
	conn: Connection,
	sheetCode: String,
	itemCode: String,
	value: String,
	text: String,
	sortOrder: Int,
	score: Int) {
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sheet_item_option (sheet_code, item_code, value, text, parent, sort_order, is_default, weighted_score, allow_additional, ext_properties, create_time, create_by, create_name) VALUES (?, ?, ?, ?, NULL, ?, 0, ?, 0, NULL, ?, 'SYSTEM', 'NHC种子')
		""".trimIndent()).use { ps ->
		ps.setString(1, sheetCode)
		ps.setString(2, itemCode)
		ps.setString(3, value)
		ps.setString(4, text)
		ps.setInt(5, sortOrder)
		ps.setBigDecimal(6, BigDecimal.valueOf(score.toLong()))
		ps.setTimestamp(7, now)
		ps.executeUpdate()
	}
}

/**
 * 增量覆盖出入量父单 + 子表配置（会清这两张模板的填写数据）。
 * 由 SeedIoRecordSheetKt.main / gradlew seedIoRecordSheet 调用。
 */
internal fun upsertIoRecordSheet(conn: Connection): Int {
	ensureRecordCategory(conn)
	ensureSheetCategory(conn, "HIDDEN", "隐藏类", 80, "子文书等；评估隐藏，不进评估目录")
	upsertSheetMappings(conn)
	clearSheetConfig(conn, IO_LINE_SHEET)
	clearSheetConfig(conn, "IO_RECORD")
	var n = 0
	n += putSheet(
		conn,
		IO_LINE_SHEET,
		"出入量明细行",
		"HIDDEN",
		10,
		"IO_RECORD 内嵌子表；单次入出",
		ioLineItems(),
		sheetExt = EXT_CHILD_SHEET)
	n += putSheet(
		conn,
		"IO_RECORD",
		"出入量记录单",
		"RECORD",
		10,
		"24h出入量；CE内嵌明细；底部合计/量差；评估页填写",
		ioRecordItems())
	return n
}

/** 质控检查整改专用文书（仅 CHECK；分类 QC）。 */
private fun insertQcCheckSheets(conn: Connection): Int {
	var n = 0
	n += putSheet(
		conn, "QC_CK_SITE", "检查整改现场核查记录", "QC", 50,
		"检查问题：现场隐患与环境核查",
		listOf(
			Item("CHECK_TIME", "核查时间", "DateTime", "核查信息", required = true),
			Item("CHECK_PLACE", "核查地点", "Text", "核查信息", required = true),
			Item(
				"HAZARDS",
				"发现隐患",
				"Checkbox",
				"现场情况",
				listOf(
					Opt("ENV", "环境设施"),
					Opt("EQUIP", "用物设备"),
					Opt("FLOW", "流程执行"),
					Opt("STAFF", "人员配合"),
					Opt("ID", "标识警示"),
					Opt("OTHER", "其他（备注）")),
				required = true),
			Item("FINDINGS", "核查经过与问题描述", "Memo", "现场情况", required = true, fullRow = true),
			Item(
				"FIXED",
				"当场是否整改",
				"Radio",
				"处理结论",
				listOf(Opt("Y", "已当场整改"), Opt("PART", "部分整改"), Opt("N", "未整改待跟进")),
				required = true),
			Item("NEXT", "后续要求", "Memo", "处理结论", fullRow = true)),
		)
	n += putSheet(
		conn, "QC_CK_EDU", "检查整改宣教记录", "QC", 60,
		"检查问题：病区宣教与培训落实",
		listOf(
			Item("EDU_TIME", "宣教时间", "DateTime", "宣教信息", required = true),
			Item(
				"AUDIENCE",
				"宣教对象",
				"Checkbox",
				"宣教信息",
				listOf(Opt("STAFF", "病区护士"), Opt("HEAD", "护士长"), Opt("OTHER", "其他")),
				required = true),
			Item("CONTENT", "宣教要点", "Memo", "内容", required = true, fullRow = true),
			Item(
				"FEEDBACK",
				"对象反馈",
				"Radio",
				"效果",
				listOf(Opt("OK", "理解配合"), Opt("PART", "部分理解"), Opt("POOR", "理解不足需再教")),
				required = true),
			Item("REMARK", "备注", "Memo", "效果", fullRow = true)),
		)
	n += putSheet(
		conn, "QC_CK_MEASURE", "检查整改措施落实记录", "QC", 70,
		"检查问题：责任落实与完成确认",
		listOf(
			Item("DONE_TIME", "落实时间", "DateTime", "落实信息", required = true),
			Item(
				"ITEMS",
				"已落实内容",
				"Checkbox",
				"落实信息",
				listOf(
					Opt("TRAIN", "培训考核"),
					Opt("FLOW", "流程修订"),
					Opt("ENV", "环境改造"),
					Opt("EQUIP", "物资设备"),
					Opt("ID", "标识警示"),
					Opt("PATROL", "加强巡视"),
					Opt("EDU", "宣教告知"),
					Opt("OTHER", "其他")),
				required = true),
			Item("DETAIL", "落实经过", "Memo", "落实信息", required = true, fullRow = true),
			Item(
				"RESULT",
				"完成结论",
				"Radio",
				"结论",
				listOf(Opt("DONE", "已按要求落实"), Opt("PART", "部分落实"), Opt("PEND", "仍待完成")),
				required = true),
			Item("REMARK", "备注", "Memo", "结论", fullRow = true)),
		)
	return n
}

/** 由 SeedQcCheckSheetsKt.main / gradlew seedQcCheckSheets 调用。 */
internal fun upsertQcCheckSheets(conn: Connection): Int {
	ensureSheetCategory(
		conn, "QC", "质控整改", 18, "质控整改专用文书；评估隐藏，不进评估目录")
	for (code in listOf("QC_CK_SITE", "QC_CK_EDU", "QC_CK_MEASURE")) {
		clearSheetConfig(conn, code)
	}
	val n = insertQcCheckSheets(conn)
	return n
}

/** 增量覆盖一般护理记录单：高压/低压分列、体征 Number。 */
internal fun upsertNurseRecordSheet(conn: Connection): Int {
	ensureRecordCategory(conn)
	clearSheetConfig(conn, "NURSE_RECORD")
	val n = putSheet(
		conn,
		"NURSE_RECORD",
		"一般护理记录单",
		"RECORD",
		5,
		"病情观察与措施；时点护理记录",
		nurseRecordItems())
	return n
}

/**
 * 增量覆盖「疼痛评估记录单」配置（不清空其它文书）。
 * 由 SeedVisibilityUpgradeKt.main / gradlew seedVisibilityUpgrade 调用。
 */
internal fun upsertPainAssessSheet(conn: Connection): Int {
	clearSheetConfig(conn, "ASSESS_PAIN")
	return putSheet(
		conn, "ASSESS_PAIN", "疼痛评估记录单", "ASSESS", 30,
		"NRS疼痛评估",
		painAssessItems())
}

/**
 * 增量覆盖「皮试单」配置（不清空其它文书）。
 * 由 SeedSkinTestSheetKt.main / gradlew seedSkinTestSheet 调用。
 */
internal fun upsertSkinTestSheet(conn: Connection): Int {
	ensureHiddenCategory(conn)
	upsertSheetMappings(conn)
	clearSheetConfig(conn, "SKIN_TEST")
	val n = putSheet(
		conn,
		"SKIN_TEST",
		"皮试单",
		"HIDDEN",
		20,
		"药物皮试；医嘱/执行计划关联",
		skinTestRecordItems())
	return n
}

/**
 * 增量覆盖「输血记录单」配置（不清空其它文书）。
 * 由 SeedTransfusionRecordSheetKt.main / gradlew seedTransfusionRecordSheet 调用。
 */
internal fun upsertTransfusionRecordSheet(conn: Connection): Int {
	ensureHiddenCategory(conn)
	upsertSheetMappings(conn)
	clearSheetConfig(conn, "TRANSFUSION_RECORD")
	val n = putSheet(
		conn,
		"TRANSFUSION_RECORD",
		"输血记录单",
		"HIDDEN",
		25,
		"输血执行记录；开始/结束时间、血袋、反应与生命体征",
		transfusionRecordItems())
	return n
}

/**
 * 增量覆盖输血流程文书（输血前评估 / 输血中体征 / 输血后评估 / 输血反应），
 * 供流程 RECORD 节点按 ui_options.sheetCode 直接打开；不清空其它文书。
 */
internal fun upsertTransfusionFlowSheets(conn: Connection): Int {
	ensureHiddenCategory(conn)
	upsertSheetMappings(conn)
	var n = 0
	clearSheetConfig(conn, "TRANSFUSION_PRE_ASSESS")
	n += putSheet(
		conn, "TRANSFUSION_PRE_ASSESS", "输血前评估", "HIDDEN", 26,
		"输血前评估；生命体征、输血史/反应史、目的与知情同意",
		transfusionPreAssessItems())
	clearSheetConfig(conn, "TRANSFUSION_VITAL")
	n += putSheet(
		conn, "TRANSFUSION_VITAL", "输血中体征", "HIDDEN", 27,
		"输血中体征；时点生命体征与症状观察",
		transfusionVitalItems())
	clearSheetConfig(conn, "TRANSFUSION_POST_ASSESS")
	n += putSheet(
		conn, "TRANSFUSION_POST_ASSESS", "输血后评估", "HIDDEN", 28,
		"输血后评估；体征、输入量、疗效与反应",
		transfusionPostAssessItems())
	clearSheetConfig(conn, "TRANSFUSION_REACTION")
	n += putSheet(
		conn, "TRANSFUSION_REACTION", "输血反应处置", "HIDDEN", 29,
		"输血反应处置；类型、症状、处理、报告与转归",
		transfusionReactionItems())
	return n
}

private fun ensureHiddenCategory(conn: Connection) {
	ensureSheetCategory(conn, "HIDDEN", "隐藏类", 80, "子文书等；评估隐藏，不进评估目录")
}

private fun ensureRecordCategory(conn: Connection) {
	ensureSheetCategory(conn, "RECORD", "护理记录", 55, "一般/危重护理记录、皮试、出院/转科交接等")
}

internal fun ensureSheetCategory(
	conn: Connection,
	code: String,
	name: String,
	sortOrder: Int,
	remark: String) {
	val exists =
		conn.prepareStatement(
			"""
			SELECT 1 FROM lmn_sys_metadata
			WHERE category = ? AND code = ? LIMIT 1
			""".trimIndent()).use { ps ->
			ps.setString(1, META_SHEET_CATEGORY)
			ps.setString(2, code)
			ps.executeQuery().use { it.next() }
		}
	if (exists) return
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_metadata (
			enabled, category, code, name, sort_order, reserved2, remark,
			create_time, create_by, create_name
		) VALUES (1, ?, ?, ?, ?, NULL, ?, ?, 'SYSTEM', '文书分类种子')
		""".trimIndent()).use { ps ->
		ps.setString(1, META_SHEET_CATEGORY)
		ps.setString(2, code)
		ps.setString(3, name)
		ps.setInt(4, sortOrder)
		ps.setString(5, remark)
		ps.setTimestamp(6, now)
		ps.executeUpdate()
	}
	println("  + SHEET_CATEGORY.$code")
}

internal fun upsertSheetMappings(conn: Connection): Int {
	// 历史 SHEET_MAPPING 元数据清理；mapping_code 列保留、取值清空（抽数走 EXTRACT / Item 项码）。
	conn.prepareStatement("DELETE FROM lmn_sys_metadata WHERE category = 'SHEET_MAPPING'").use { ps ->
		val n = ps.executeUpdate()
		if (n > 0) println("  - SHEET_MAPPING legacy $n")
	}
	conn.prepareStatement("UPDATE lmn_sheet_item SET mapping_code = NULL WHERE mapping_code IS NOT NULL").use { ps ->
		val n = ps.executeUpdate()
		if (n > 0) println("  - sheet_item.mapping_code cleared $n")
	}
	return 0
}

internal fun clearSheetConfig(conn: Connection, sheetCode: String) {
	listOf(
		"""
		DELETE FROM lmn_sheet_record_detail
		WHERE record_id IN (SELECT id FROM lmn_sheet_record WHERE sheet_code = '$sheetCode')
		""".trimIndent(),
		"DELETE FROM lmn_sheet_record WHERE sheet_code = '$sheetCode'",
		"DELETE FROM lmn_sheet_item_option WHERE sheet_code = '$sheetCode'",
		"DELETE FROM lmn_sheet_item WHERE sheet_code = '$sheetCode'",
		"DELETE FROM lmn_sheet WHERE code = '$sheetCode'").forEach { sql ->
		val n = conn.createStatement().use { it.executeUpdate(sql) }
		println("$sql → $n")
	}
}
