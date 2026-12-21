package com.ljq.nursing.seed

/**
 * 数据基线·精神科专用评估（PSYCH 类别）：精神科病房最常用的四张他评量表。
 * - NOSIE-30 护士用住院病人观察量表：30 条 0–4 频度；7 因子按公开公式自动换算，病情总估计=128+积极-消极。
 * - NGASR 护士用自杀风险评估量表：15 条（5×3 分 + 10×1 分，0–25）；≤5 低 / 6–8 中 / 9–11 高 / ≥12 极高。
 * - BVC 布罗塞特暴力风险评估量表：6 条 0/1（T/CNAS 30—2023 中文版口径）；0 低 / 1–2 中 / ≥3 高。
 * - BPRS 简明精神病评定量表（18 项）：1–7 七级；总分 18–126 反映严重度。
 * 条目与计分依据公开量表资料（百科/医脉通/梅斯/护理团体标准）；院配可按本院版本覆盖。
 * 幂等：可重复运行（先清 PSYCH_* 配置再写入）；不影响其它分类文书。
 *
 * 运行：gradlew seedPsychSheets
 */
fun main() {
	SeedDb.open(SeedPsychSheets::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入 PSYCH 类别 + 精神科常用评估量表 ==")
		val n = upsertPsychSheets(conn)
		conn.commit()
		println("完成：精神科评估文书 $n 张（PSYCH 类别）")
	}
}

private object SeedPsychSheets

private val PSYCH_SHEET_CODES = listOf("PSYCH_NOSIE", "PSYCH_NGASR", "PSYCH_BVC", "PSYCH_BPRS")

internal fun upsertPsychSheets(conn: java.sql.Connection): Int {
	// PSYCH 类别：仅分组；精神科文书按未评估隐藏进评估目录，演示/实施可直接打开
	ensureSheetCategory(conn, "PSYCH", "精神科专用", 16, "精神科病房常用他评量表（NOSIE/NGASR/BVC/BPRS）")
	for (code in PSYCH_SHEET_CODES) clearSheetConfig(conn, code)
	var n = 0
	n += putSheet(conn, "PSYCH_NOSIE", "护士用住院病人观察量表(NOSIE-30)", "PSYCH", 10,
		"精神科护士观察量表；30条0-4频度；因子分与病情总估计自动换算", nosieItems())
	n += putSheet(conn, "PSYCH_NGASR", "护士用自杀风险评估量表(NGASR)", "PSYCH", 20,
		"15条加权(5×3分+10×1分)；总分0-25；低/中/高/极高自动分层", ngasrItems())
	n += putSheet(conn, "PSYCH_BVC", "布罗塞特暴力风险评估量表(BVC)", "PSYCH", 30,
		"6条0/1；预测24h暴力风险；0低1-2中≥3高（T/CNAS 30—2023）", bvcItems())
	n += putSheet(conn, "PSYCH_BPRS", "简明精神病评定量表(BPRS-18)", "PSYCH", 40,
		"18项1-7七级；总分18-126；评定最近一周精神症状", bprsItems())
	return n
}

/** NOSIE 频度 0–4：0无 1有时有 2常常 3经常 4一直是 */
private fun freqOpts(): List<Opt> = listOf(
	Opt("0", "0 无", 0), Opt("1", "1 有时有", 1), Opt("2", "2 常常", 2),
	Opt("3", "3 经常", 3), Opt("4", "4 一直是", 4),
)

private const val NOSIE_TRIGGER =
	"N01,N02,N03,N04,N05,N06,N07,N08,N09,N10,N11,N12,N13,N14,N15," +
	"N16,N17,N18,N19,N20,N21,N22,N23,N24,N25,N26,N27,N28,N29,N30"

// Score 是选项加权分值（weighted_score），运行时为数值、无需 CAST；
// 但字段不存在/未填时为 NULL，NULL 会把整式拖成 NULL，故 COALESCE 兜底 0
private fun nScore(code: String) = "COALESCE(@Item.$code.Score, 0)"

/** 因子分公式（单评定员×2 口径，来源：NOSIE 结果分析）。内部 SQL 为真 SQLite，括号/优先级正常。 */
private fun nosieFactor(expr: String): String = "SELECT ($expr) * 2 AS value"

private fun nosieItems(): List<Item> {
	val captions = listOf(
		"肮脏", "不耐烦", "哭泣", "对周围活动感兴趣", "不督促就一直坐着",
		"容易生气", "听到不存在的声音", "衣着保持整洁", "对人友好", "不如意便心烦",
		"拒绝做日常事务", "易激动发牢骚", "忘记事情", "问而不答", "对好笑的事发笑",
		"进食狼藉", "与人攀谈", "自觉抑郁沮丧", "谈论个人爱好", "看到不存在的东西",
		"提醒后才做事", "不督促便一直醒着", "自觉一无是处", "不太遵守医院规则", "难以完成简单任务",
		"自言自语", "行动缓慢", "无故发笑", "容易冒火", "保持自身整洁",
	)
	val items = ArrayList<Item>()
	items += Item("ASSESS_DATE", "评定日期", "Date", "评定信息", required = true)
	items += Item("OBS_WINDOW", "观察时间范围", "Text", "评定信息",
		preload = "SELECT '近3天' AS value, '近3天' AS text")
	captions.forEachIndexed { i, cap ->
		val code = "N%02d".format(i + 1)
		items += Item(code, "${i + 1}. $cap", "Radio", "观察条目(0-4频度)", options = freqOpts())
	}
	// 7 因子：社会能力/社会兴趣/个人整洁/激惹/精神病表现/迟缓/抑郁
	items += Item("F_SOC_CAP", "因子·社会能力", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("20 - ${nScore("N13")} - ${nScore("N14")} - ${nScore("N21")} - ${nScore("N24")} - ${nScore("N25")}"))
	items += Item("F_SOC_INT", "因子·社会兴趣", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("${nScore("N04")} + ${nScore("N09")} + ${nScore("N15")} + ${nScore("N17")} + ${nScore("N19")}"))
	items += Item("F_HYGIENE", "因子·个人整洁", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("8 + ${nScore("N08")} + ${nScore("N30")} - ${nScore("N01")} - ${nScore("N16")}"))
	items += Item("F_IRRIT", "因子·激惹", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("${nScore("N02")} + ${nScore("N06")} + ${nScore("N10")} + ${nScore("N11")} + ${nScore("N12")} + ${nScore("N29")}"))
	items += Item("F_PSYCH", "因子·精神病表现", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("${nScore("N07")} + ${nScore("N20")} + ${nScore("N26")} + ${nScore("N28")}"))
	items += Item("F_RETARD", "因子·迟缓", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("${nScore("N05")} + ${nScore("N22")} + ${nScore("N27")}"))
	items += Item("F_DEPRESS", "因子·抑郁", "Number", "因子分(自动)", readOnly = true,
		triggers = NOSIE_TRIGGER,
		dataExpr = nosieFactor("${nScore("N03")} + ${nScore("N18")} + ${nScore("N23")}"))
	// 汇总项为 Number（无选项、score 恒 0），故取 .Value；Value 为文本需 CAST 成数值
	items += Item("POS_TOTAL", "总积极因素", "Number", "汇总(自动)", readOnly = true,
		triggers = "F_SOC_CAP,F_SOC_INT,F_HYGIENE",
		dataExpr = "SELECT CAST(@Item.F_SOC_CAP.Value AS REAL) + CAST(@Item.F_SOC_INT.Value AS REAL) + CAST(@Item.F_HYGIENE.Value AS REAL) AS value")
	items += Item("NEG_TOTAL", "总消极因素", "Number", "汇总(自动)", readOnly = true,
		triggers = "F_IRRIT,F_PSYCH,F_RETARD,F_DEPRESS",
		dataExpr = "SELECT CAST(@Item.F_IRRIT.Value AS REAL) + CAST(@Item.F_PSYCH.Value AS REAL) + CAST(@Item.F_RETARD.Value AS REAL) + CAST(@Item.F_DEPRESS.Value AS REAL) AS value")
	items += Item("OVERALL", "病情总估计(128+积极-消极)", "Number", "汇总(自动)", readOnly = true,
		triggers = "POS_TOTAL,NEG_TOTAL",
		dataExpr = "SELECT 128 + CAST(@Item.POS_TOTAL.Value AS REAL) - CAST(@Item.NEG_TOTAL.Value AS REAL) AS value")
	items += Item("NOTE", "备注", "Memo", "备注", fullRow = true)
	return items
}

/** NGASR：有=权重分 / 无=0 */
private fun ynOpts(weight: Int): List<Opt> = listOf(Opt("1", "有", weight), Opt("0", "无", 0))

private const val NGASR_TRIGGER =
	"G01,G02,G03,G04,G05,G06,G07,G08,G09,G10,G11,G12,G13,G14,G15"

private val SQL_LEVEL_NGASR =
	"""
	SELECT CASE
	  WHEN $SCORE <= 5 THEN 'L'
	  WHEN $SCORE <= 8 THEN 'M'
	  WHEN $SCORE <= 11 THEN 'H'
	  ELSE 'V'
	END AS value,
	CASE
	  WHEN $SCORE <= 5 THEN '低风险'
	  WHEN $SCORE <= 8 THEN '中风险'
	  WHEN $SCORE <= 11 THEN '高风险'
	  ELSE '极高风险'
	END AS text
	""".trimIndent().replace("\n", " ")

private fun ngasrItems(): List<Item> {
	val rows = listOf(
		Triple("G01", "绝望感", 3),
		Triple("G02", "近期负性生活事件", 1),
		Triple("G03", "被害妄想或有被害内容的幻听", 1),
		Triple("G04", "情绪低落/兴趣丧失或愉快感缺乏", 3),
		Triple("G05", "人际和社会功能退缩", 1),
		Triple("G06", "言语流露自杀意图", 1),
		Triple("G07", "计划采取自杀行动", 3),
		Triple("G08", "自杀家族史", 1),
		Triple("G09", "近亲人死亡或重要的亲密关系丧失", 3),
		Triple("G10", "精神病史", 1),
		Triple("G11", "鳏夫/寡妇", 1),
		Triple("G12", "自杀未遂史", 3),
		Triple("G13", "社会-经济地位低下", 1),
		Triple("G14", "饮酒史或酒精滥用", 1),
		Triple("G15", "罹患晚期疾病", 1),
	)
	val items = ArrayList<Item>()
	items += Item("ASSESS_DATE", "评定日期", "Date", "评定信息", required = true)
	rows.forEachIndexed { i, (code, cap, w) ->
		items += Item(code, "${i + 1}. $cap", "Radio", "风险条目(有/无)", options = ynOpts(w))
	}
	items += Item("LEVEL", "自杀风险分层", "Select", "结论(自动)", readOnly = true,
		options = listOf(Opt("L", "低风险"), Opt("M", "中风险"), Opt("H", "高风险"), Opt("V", "极高风险")),
		triggers = SCORE_TRIGGER, dataExpr = SQL_LEVEL_NGASR)
	items += Item("INTERVENTION", "干预措施", "Memo", "干预", fullRow = true,
		triggers = SCORE_TRIGGER,
		uiExpr = "SELECT CASE WHEN $SCORE >= 6 THEN 1 ELSE 0 END AS visible",
		hideClear = true)
	items += Item("NOTE", "备注", "Memo", "备注", fullRow = true)
	return items
}

private const val BVC_TRIGGER = "B01,B02,B03,B04,B05,B06"

private val SQL_LEVEL_BVC =
	"""
	SELECT CASE
	  WHEN $SCORE < 1 THEN 'L'
	  WHEN $SCORE <= 2 THEN 'M'
	  ELSE 'H'
	END AS value,
	CASE
	  WHEN $SCORE < 1 THEN '低风险'
	  WHEN $SCORE <= 2 THEN '中风险'
	  ELSE '高风险'
	END AS text
	""".trimIndent().replace("\n", " ")

private fun bvcItems(): List<Item> = listOf(
	Item("ASSESS_DATE", "评估日期", "Date", "评估信息", required = true),
	Item("B01", "混乱：明显的混乱和定向力丧失（分不清时间/地点/人物）", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("B02", "易激惹：容易生气或恼怒，无法容忍别人的存在", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("B03", "喧闹：行为明显大声或吵闹（摔门、大声喊叫等）", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("B04", "言语威胁：用攻击性语言谩骂、诋毁或威胁伤害他人", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("B05", "身体威胁：有明显用肢体威胁他人的意图（攻击姿势、拽别人等）", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("B06", "攻击物件：故意破坏物品（摔杯子、砸家具等）", "Radio", "行为条目(有/无)",
		options = ynOpts(1)),
	Item("LEVEL", "暴力风险分层(24h)", "Select", "结论(自动)", readOnly = true,
		options = listOf(Opt("L", "低风险"), Opt("M", "中风险"), Opt("H", "高风险")),
		triggers = SCORE_TRIGGER, dataExpr = SQL_LEVEL_BVC),
	Item("PREVENT", "预防措施", "Memo", "干预", fullRow = true,
		triggers = SCORE_TRIGGER,
		uiExpr = "SELECT CASE WHEN $SCORE >= 1 THEN 1 ELSE 0 END AS visible",
		hideClear = true),
	Item("NOTE", "备注", "Memo", "备注", fullRow = true),
)

/** BPRS 1–7 七级：1无 2可疑/很轻 3轻 4中 5偏重 6重 7极重 */
private fun bprsOpts(): List<Opt> = listOf(
	Opt("1", "1 无", 1), Opt("2", "2 可疑/很轻", 2), Opt("3", "3 轻度", 3),
	Opt("4", "4 中度", 4), Opt("5", "5 偏重", 5), Opt("6", "6 重度", 6), Opt("7", "7 极重", 7),
)

private fun bprsItems(): List<Item> {
	val captions = listOf(
		"关心身体健康", "焦虑", "情感交流障碍", "概念紊乱", "罪恶观念", "紧张",
		"装相和作态", "夸大", "心境抑郁", "敌对性", "猜疑", "幻觉",
		"动作迟缓", "不合作", "不寻常思维内容", "情感平淡", "兴奋", "定向障碍",
	)
	val items = ArrayList<Item>()
	items += Item("ASSESS_DATE", "评定日期", "Date", "评定信息", required = true)
	captions.forEachIndexed { i, cap ->
		items += Item("P%02d".format(i + 1), "${i + 1}. $cap", "Radio", "症状条目(1-7)", options = bprsOpts())
	}
	items += Item("NOTE", "备注", "Memo", "备注", fullRow = true)
	return items
}
