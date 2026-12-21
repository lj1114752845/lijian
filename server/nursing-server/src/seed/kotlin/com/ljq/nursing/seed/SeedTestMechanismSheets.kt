package com.ljq.nursing.seed

/**
 * 数据基线·文书机制测试类（TEST）+ 按功能拆分的测试文书。
 * 每张文书聚焦一组 core 机制，dom-gui 与 CE 两轨共用同一配置，便于对照验证。
 * 幂等：可重复运行（先清 TEST_* 配置再写入）；不影响其它分类文书。
 *
 * 运行：gradlew seedTestSheets
 */
fun main() {
	SeedDb.open(SeedTestMechanismSheets::class.java).use { conn ->
		conn.autoCommit = false
		println("== 增量写入 TEST 类别 + 功能测试文书 ==")
		val n = upsertTestMechanismSheets(conn)
		conn.commit()
		println("完成：测试文书 $n 张（TEST 类别）")
	}
}

private object SeedTestMechanismSheets

private val TEST_SHEET_CODES = listOf(
	"TEST_VIS", "TEST_SCORE", "TEST_VALIDATE", "TEST_READONLY",
	"TEST_OPTSOURCE", "TEST_MEDIA", "TEST_IO_LINE",
)

internal fun upsertTestMechanismSheets(conn: java.sql.Connection): Int {
	// TEST 类别：仅分组；测试文书未评估隐藏，便于真机/PC 直接打开
	ensureSheetCategory(conn, "TEST", "测试类别", 90, "文书机制测试文书（dom/CE 两轨对照）")
	for (code in TEST_SHEET_CODES) clearSheetConfig(conn, code)
	var n = 0
	n += putSheet(conn, "TEST_VIS", "测试·显隐联动", "TEST", 10,
		"uiExpr 动态显隐 + HideClear + 静态 Hide（dom/CE 对照）", testVisItems())
	n += putSheet(conn, "TEST_SCORE", "测试·评分联动", "TEST", 20,
		"加权分 + dataExpr 链式 + preload + 自动总分", testScoreItems())
	n += putSheet(conn, "TEST_VALIDATE", "测试·校验机制", "TEST", 30,
		"必填/数字完整性/CustomRegex/选项补充说明", testValidateItems())
	n += putSheet(conn, "TEST_READONLY", "测试·只读与动态必填", "TEST", 40,
		"静态只读 + uiExpr 动态必填/只读", testReadonlyItems())
	n += putSheet(conn, "TEST_IO_LINE", "测试·子表明细行", "TEST", 50,
		"TEST_OPTSOURCE 内嵌子表", testIoLineItems(), sheetExt = EXT_CHILD_SHEET, assessHidden = 1)
	n += putSheet(conn, "TEST_OPTSOURCE", "测试·选项源与主子表", "TEST", 60,
		"optionSource 随项重载 + TableSheet 子表必填", testOptsourceItems())
	n += putSheet(conn, "TEST_MEDIA", "测试·媒体与预填", "TEST", 70,
		"Image/File 必填判空 + preload 预填", testMediaItems())
	return n
}

private fun testVisItems(): List<Item> = listOf(
	Item("TRIGGER", "触发项", "Select", "显隐",
		options = listOf(Opt("show", "显示"), Opt("hide", "隐藏")), required = true),
	// 多行前置/后置文本：隐藏时整块（含前后多行文本）收起，便于观察布局塌缩
	Item("DYN", "动态显隐字段\n第二行前置说明\n第三行前置说明", "Text", "显隐",
		triggers = "TRIGGER",
		uiExpr = "SELECT CASE WHEN @Item.TRIGGER.Value = 'hide' THEN 0 ELSE 1 END AS visible",
		hideClear = true,
		unit = "后置单位\n后置第二行"),
	Item("STATIC_HIDE", "静态隐藏字段\n前置第二行", "Text", "显隐", hide = true, unit = "后置行"),
)

private fun testScoreItems(): List<Item> = listOf(
	Item("S1", "评分项1", "Select", "评分",
		options = listOf(Opt("0", "无", 0), Opt("1", "轻度", 1), Opt("2", "重度", 2))),
	Item("S2", "评分项2", "Select", "评分",
		options = listOf(Opt("0", "无", 0), Opt("3", "有", 3))),
	Item("SUM", "合计分", "Number", "评分", readOnly = true,
		triggers = "S1,S2", dataExpr = "SELECT @Item.S1.Score + @Item.S2.Score AS value"),
	Item("PRE", "预填项", "Text", "评分", preload = "SELECT '5' AS value, '5' AS text"),
)

private fun testValidateItems(): List<Item> = listOf(
	Item("REQ", "必填文本", "Text", "校验", required = true),
	Item("NUM", "数字项", "Number", "校验"),
	Item("PHONE", "手机号", "Text", "校验",
		customRegex = "^1[0-9]{10}$", customRegexMessage = "须为11位手机号"),
	Item("SEL", "含其他选项", "Select", "校验",
		options = listOf(Opt("1", "选项一"), Opt("9", "其他", 0))),
)

private fun testReadonlyItems(): List<Item> = listOf(
	Item("RO", "静态只读", "Text", "只读", readOnly = true,
		preload = "SELECT '系统回填' AS value, '系统回填' AS text"),
	Item("MODE", "模式", "Select", "只读",
		options = listOf(Opt("a", "常规"), Opt("b", "加强")), required = true),
	Item("DYN_REQ", "动态必填", "Text", "只读",
		triggers = "MODE",
		uiExpr = "SELECT CASE WHEN @Item.MODE.Value = 'b' THEN 1 ELSE 0 END AS required"),
	Item("DYN_RO", "动态只读", "Text", "只读",
		triggers = "MODE",
		uiExpr = "SELECT CASE WHEN @Item.MODE.Value = 'b' THEN 1 ELSE 0 END AS readonly"),
)

private fun testIoLineItems(): List<Item> = listOf(
	Item("NAME", "明细名称", "Text", "明细", required = true),
	Item("QTY", "数量", "Number", "明细"),
)

private fun testOptsourceItems(): List<Item> = listOf(
	Item("DIR", "方向", "Select", "选项源",
		options = listOf(Opt("IN", "入"), Opt("OUT", "出")), required = true),
	Item("CAT", "类别(随方向重载)", "Select", "选项源",
		triggers = "DIR", optionSource = testOptSourceSql()),
	Item("LINES", "明细子表", "TableSheet", "选项源",
		childSheetCode = "TEST_IO_LINE", required = true),
)

private fun testOptSourceSql(): String {
	fun row(dir: String, v: String, t: String, ord: Int): String =
		"SELECT '$v' AS value, '$t' AS text, $ord AS ord WHERE @Item.DIR.Value = '$dir'"
	val parts = listOf(
		row("IN", "IN1", "入液", 1), row("IN", "IN2", "入食", 2),
		row("OUT", "OUT1", "尿量", 1), row("OUT", "OUT2", "引流", 2),
	)
	return "SELECT value, text FROM (${parts.joinToString(" UNION ALL ")}) ORDER BY ord"
}

private fun testMediaItems(): List<Item> = listOf(
	Item("IMG", "照片(必填)", "Image", "媒体", required = true),
	Item("FILE", "附件(选填)", "File", "媒体"),
	Item("PRE2", "预填文本", "Text", "媒体", preload = "SELECT 'prefill' AS value, 'prefill' AS text"),
)
