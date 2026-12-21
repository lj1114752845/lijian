package com.ljq.nursing.seed

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * 幂等写入护理措施模板 + 触发规则 + 风险标元数据（第二步闭环配置）。
 * 不删患者计划/任务实例；仅覆盖种子侧 tpl/rule/RISK_TAG。
 * 规则列为现行 `branches_json`（有序短路分支）；不读旧 when/then。
 *
 * 运行：`gradlew seedCareRules`
 */
fun main() {
	SeedDb.open(SeedCareRules::class.java).use { conn ->
		seedCareRules(conn)
	}
}

/** 供 createSheetTables：快照未带回护理模板/规则时补种（幂等 upsert）。 */
internal fun seedCareRules(conn: Connection) {
	val prev = conn.autoCommit
	conn.autoCommit = false
	try {
		println("== seedCareRules：RISK_TAG + ADVERSE_EVENT_TYPE + care_tpl/item + care_rule ==")
		val tags = upsertRiskTags(conn)
		val aeTypes = upsertAdverseEventTypes(conn)
		val tpls = upsertCareTemplates(conn)
		val rules = upsertCareRules(conn)
		conn.commit()
		println("完成：RISK_TAG $tags，ADVERSE_EVENT_TYPE $aeTypes，模板 $tpls，规则 $rules")
	} catch (ex: Exception) {
		conn.rollback()
		throw ex
	} finally {
		conn.autoCommit = prev
	}
}

private object SeedCareRules

private val mapper = ObjectMapper()

/**
 * [bg] → reserved1 床卡底色；
 * [qcFullName] 非空 → reserved2=`QC`、unit=全称（高危个案名）；空 → 不入质控高危。
 */
private data class Tag(
	val code: String,
	val name: String,
	val sort: Int,
	val bg: String,
	val remark: String,
	val qcFullName: String? = null,
)
private data class Tpl(val code: String, val name: String, val memo: String, val sort: Int)
private data class TplItem(
	val id: String,
	val itemCode: String,
	val itemName: String,
	val freq: String?,
	val sort: Int,
	val execType: String = "patrol",
	val execRef: String? = null,
	val execAction: String? = null,
	val autoExec: Int = 0,
	/** 仅间隔措施：-1=不限，N≥1=累计生成上限；ST 为空。 */
	val execLimit: Int? = null,
	val evidenceReqs: String? = null,
)
private data class Rule(
	val code: String,
	val name: String,
	val sourceType: String,
	val sourceCode: String,
	val priority: Int,
	val branchesJson: String,
)

private fun upsertRiskTags(conn: Connection): Int {
	// remark：何时出现 + 业务来源（护理知识库评估/HIS 入站）；≤500 字
	val tags = listOf(
		Tag(
			"DANGER", "危", 10, "#C0392B",
			"病危。出现：HIS 就诊 dangerLevel=DANGER/危/病危（入院/更新同步写本标）。床卡危重筛选；交班重点。",
		),
		Tag(
			"SERIOUS", "重", 20, "#E67E22",
			"病重。出现：HIS dangerLevel=SERIOUS/重/病重。与 DANGER 互斥（HIS 源）；床卡病重筛选。",
		),
		Tag(
			"ALLERGY", "敏", 25, "#E74C3C",
			"过敏。出现：HIS PATIENT_ALLERGY 仍有有效条目，或护理端过敏史。给药/皮试前须核对（知识库皮试/给药）。",
		),
		Tag(
			"ISOLATION", "隔", 28, "#9B59B6",
			"隔离。出现：HIS PATIENT_ISOLATION isolationFlag=true（名称可用 isolationName）。感染防控；取消则清标。",
		),
		Tag(
			"FALL", "跌", 30, "#F1C40F",
			"跌倒风险。出现：Morse 中/高危或护理规则 FALL_* 自动打标。文书 RISK_FALL；对齐 NQI-07。",
			qcFullName = "跌倒",
		),
		Tag(
			"BED_FALL", "坠", 35, "#F39C12",
			"坠床风险。出现：坠床评估/规则打标。NQI-07 跌倒含坠床；与 FALL 可并存。",
			qcFullName = "坠床",
		),
		Tag(
			"PRESSURE", "压", 40, "#8E44AD",
			"压力性损伤风险。出现：Braden 风险或 PI_* 规则。文书 RISK_PI；对齐 NQI-08。",
			qcFullName = "压力性损伤",
		),
		Tag(
			"PIPE", "导管", 50, "#3498DB",
			"导管相关风险。出现：导管评估/规则。防非计划拔管；文书 RISK_TUBE；对齐 NQI-09/10。",
			qcFullName = "导管",
		),
		Tag(
			"RESTRAINT", "约", 55, "#7F8C8D",
			"身体约束。出现：约束评估/规则 RESTRAINT_*。文书 RISK_RESTRAINT；对齐 NQI-06（约束率）。",
			qcFullName = "身体约束",
		),
		Tag(
			"VTE", "栓", 56, "#922B21",
			"静脉血栓栓塞风险。出现：ASSESS_VTE / VTE_* 中高危。入院 24h 内必评（知识库评估）。",
			qcFullName = "静脉血栓",
		),
		Tag(
			"NUTRITION", "养", 57, "#27AE60",
			"营养风险。出现：NRS-2002≥3 或营养规则。提示启动营养支持评估（知识库 NRS-2002）。",
			qcFullName = "营养风险",
		),
		Tag(
			"PAIN", "痛", 58, "#E91E63",
			"中重度疼痛。出现：疼痛评分≥4（院配阈值）或 PAIN 规则。须复评与干预（知识库疼痛）。",
			qcFullName = "疼痛",
		),
		Tag(
			"SURGERY", "术", 60, "#1ABC9C",
			"手术相关。出现：HIS SURGERY_UPSERT 有未取消手术安排（同步写本标+术前准备任务）；全部取消则清标。",
		),
		Tag(
			"NPO", "禁", 70, "#16A085",
			"禁食禁饮。出现：禁食医嘱或术前禁食规则。手术日常见；恢复进食后清标。",
		),
		Tag(
			"ASPIRATION", "吸", 71, "#D35400",
			"误吸/吞咽风险。出现：意识障碍、鼻饲、吞咽评估阳性或规则打标。防误吸措施。",
			qcFullName = "误吸",
		),
		Tag(
			"WANDER", "走", 72, "#2980B9",
			"防走失。出现：认知障碍/老年高危或院配规则。须陪护与门禁留意（院配启用）。",
			qcFullName = "走失",
		),
		Tag(
			"SUICIDE", "自", 73, "#2C3E50",
			"防自杀/自伤。出现：精神科评估或院配高危规则。须按院内自杀防范制度执行。",
			qcFullName = "自杀/自伤",
		),
	)
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_metadata (
			enabled, category, code, name, unit, sort_order, reserved1, reserved2, remark,
			create_time, create_by, create_name
		) VALUES (1, 'RISK_TAG', ?, ?, ?, ?, ?, ?, ?, ?, 'SYSTEM', 'seedCareRules')
		ON DUPLICATE KEY UPDATE
			name = VALUES(name), unit = VALUES(unit), sort_order = VALUES(sort_order),
			reserved1 = VALUES(reserved1), reserved2 = VALUES(reserved2), remark = VALUES(remark),
			enabled = 1, update_time = VALUES(create_time), update_by = 'SYSTEM', update_name = 'seedCareRules'
		""".trimIndent(),
	).use { ps ->
		for (t in tags) {
			val qc = !t.qcFullName.isNullOrBlank()
			ps.setString(1, t.code)
			ps.setString(2, t.name)
			ps.setString(3, t.qcFullName)
			ps.setInt(4, t.sort)
			ps.setString(5, t.bg)
			ps.setString(6, if (qc) "QC" else null)
			ps.setString(7, t.remark)
			ps.setTimestamp(8, now)
			ps.executeUpdate()
		}
	}
	println("  + RISK_TAG upsert ${tags.size}")
	return tags.size
}

private fun upsertAdverseEventTypes(conn: Connection): Int {
	data class AeType(val code: String, val name: String, val sort: Int, val remark: String, val script: String)
	fun scriptOf(code: String): String =
		com.ljq.nursing.modules.sheet.application.extract.SheetExtractDefaults.ADVERSE_BY_TYPE[code]
			?: error("缺少不良事件默认抽数脚本：$code")
	val types = listOf(
		AeType("FALL", "跌倒", 10, "含坠床发生报告 AE_FALL / AE_BEDFALL；createAdverse.eventType=FALL", scriptOf("FALL")),
		AeType("PRESSURE", "压疮", 20, "AE_PI → PRESSURE", scriptOf("PRESSURE")),
		AeType(
			"UNPLANNED_EXTUBATION",
			"非计划拔管",
			30,
			"AE_TUBE → UNPLANNED_EXTUBATION",
			scriptOf("UNPLANNED_EXTUBATION"),
		),
		AeType("MED_ERROR", "给药错误", 40, "台账可选；默认无 AE_* 自动规则", scriptOf("MED_ERROR")),
		AeType("OTHER", "其他", 90, "AE_OTHER → OTHER", scriptOf("OTHER")),
	)
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_metadata (
			enabled, category, code, name, sort_order, reserved1, reserved2, remark,
			create_time, create_by, create_name
		) VALUES (1, 'ADVERSE_EVENT_TYPE', ?, ?, ?, ?, NULL, ?, ?, 'SYSTEM', 'seedCareRules')
		ON DUPLICATE KEY UPDATE
			name = VALUES(name), sort_order = VALUES(sort_order),
			reserved1 = VALUES(reserved1), remark = VALUES(remark),
			enabled = 1, update_time = VALUES(create_time), update_by = 'SYSTEM', update_name = 'seedCareRules'
		""".trimIndent(),
	).use { ps ->
		for (t in types) {
			ps.setString(1, t.code)
			ps.setString(2, t.name)
			ps.setInt(3, t.sort)
			ps.setString(4, t.script)
			ps.setString(5, t.remark)
			ps.setTimestamp(6, now)
			ps.executeUpdate()
		}
	}
	println("  + ADVERSE_EVENT_TYPE upsert ${types.size}（含按类型抽数脚本）")
	return types.size
}

private fun upsertCareTemplates(conn: Connection): Int {
	val packs = carePacks()
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_care_tpl (
			code, name, memo, ward_scope, enabled, sort_no,
			create_time, create_by, create_name
		) VALUES (?, ?, ?, '*', 1, ?, ?, 'SYSTEM', 'seedCareRules')
		ON DUPLICATE KEY UPDATE
			name = VALUES(name), memo = VALUES(memo),
			ward_scope = '*', enabled = 1, sort_no = VALUES(sort_no),
			update_time = VALUES(create_time), update_by = 'SYSTEM', update_name = 'seedCareRules'
		""".trimIndent(),
	).use { ps ->
		for ((tpl, _) in packs) {
			ps.setString(1, tpl.code)
			ps.setString(2, tpl.name)
			ps.setString(3, tpl.memo)
			ps.setInt(4, tpl.sort)
			ps.setTimestamp(5, now)
			ps.executeUpdate()
		}
	}
	for ((tpl, items) in packs) {
		conn.prepareStatement("DELETE FROM lmn_care_tpl_item WHERE tpl_code = ?").use { ps ->
			ps.setString(1, tpl.code)
			ps.executeUpdate()
		}
		conn.prepareStatement(
			"""
			INSERT INTO lmn_care_tpl_item (
				id, tpl_code, item_code, item_name, freq,
				exec_type, exec_ref, exec_action, auto_exec, exec_limit, evidence_reqs,
				enabled, sort_no, create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, 'SYSTEM', 'seedCareRules')
			""".trimIndent(),
		).use { ps ->
			for (it in items) {
				ps.setString(1, it.id)
				ps.setString(2, tpl.code)
				ps.setString(3, it.itemCode)
				ps.setString(4, it.itemName)
				ps.setString(5, it.freq)
				ps.setString(6, it.execType)
				ps.setString(7, it.execRef)
				ps.setString(8, it.execAction)
				ps.setInt(9, it.autoExec)
				if (it.execLimit == null) ps.setObject(10, null) else ps.setInt(10, it.execLimit)
				ps.setString(11, it.evidenceReqs)
				ps.setInt(12, it.sort)
				ps.setTimestamp(13, now)
				ps.executeUpdate()
			}
		}
		println("  + tpl ${tpl.code} items=${items.size}")
	}
	return packs.size
}

private fun upsertCareRules(conn: Connection): Int {
	val obsolete = listOf(
		"FALL_HIGH", "FALL_LOW", "BEDFALL_HIGH", "BEDFALL_LOW",
		"PI_HIGH", "PI_LOW", "TUBE_HIGH", "TUBE_LOW",
		"RESTRAINT_ON", "RESTRAINT_OFF", "VTE_HIGH", "VTE_LOW",
		"NUT_RISK_Y", "NUT_RISK_N", "PAIN_HIGH", "PAIN_LOW",
		// 皮试核对/结果已迁床旁 SKIN 步骤：不存在 taskType=his_skin_test 的护理任务，规则永不再命中
		"FLOW_SKIN_RESULT",
		// 已由逐 Action 规则替代，保留会让同一厂家事件重复触发
		"HIS_ALLERGY_TAG", "HIS_ISOLATION_TAG", "HIS_SURGERY_PRE_OP", "HIS_SURGERY_TAG",
	)
	conn.prepareStatement(
		"DELETE FROM lmn_care_rule WHERE code = ?",
	).use { ps ->
		for (code in obsolete) {
			ps.setString(1, code)
			ps.executeUpdate()
		}
	}
	println("  + 删除废弃规则 ${obsolete.size} 码")

	val rules = careRules()
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_care_rule (
			code, name, source_type, source_code, enabled, priority, ward_scope,
			branches_json, create_time, create_by, create_name
		) VALUES (?, ?, ?, ?, 1, ?, '*', ?, ?, 'SYSTEM', 'seedCareRules')
		ON DUPLICATE KEY UPDATE
			name = VALUES(name), source_type = VALUES(source_type), source_code = VALUES(source_code),
			enabled = 1, priority = VALUES(priority), ward_scope = '*',
			branches_json = VALUES(branches_json),
			update_time = VALUES(create_time), update_by = 'SYSTEM', update_name = 'seedCareRules'
		""".trimIndent(),
	).use { ps ->
		for (r in rules) {
			ps.setString(1, r.code)
			ps.setString(2, r.name)
			ps.setString(3, r.sourceType)
			ps.setString(4, r.sourceCode)
			ps.setInt(5, r.priority)
			ps.setString(6, r.branchesJson)
			ps.setTimestamp(7, now)
			ps.executeUpdate()
			println("  + rule ${r.code} ← ${r.sourceCode}")
		}
	}
	return rules.size
}

private fun patrol(
	id: String,
	code: String,
	name: String,
	freq: String,
	sort: Int,
	execLimit: Int? = null,
	evidenceReqs: String? = null,
	autoExec: Int = 0,
): TplItem {
	require(execLimit == null || execLimit == -1 || execLimit >= 1) {
		"$code 的生成次数须为 -1 或大于等于 1"
	}
	val limit = if (freq.trim().equals("ST", ignoreCase = true)) null else execLimit ?: -1
	return TplItem(id, code, name, freq, sort, "patrol", null, null, autoExec, limit, evidenceReqs)
}

private fun riskAuto(id: String, code: String, name: String, tag: String, sort: Int) =
	TplItem(id, code, name, null, sort, "risk_tag", tag, "set", 1)

private fun sheetAuto(id: String, code: String, name: String, sheet: String, sort: Int, action: String? = null) =
	TplItem(id, code, name, null, sort, "sheet", sheet, action, 1)

/** 宣教类：说明证据（可选拍照由院内再配） */
private const val EVIDENCE_NOTE =
	"""[{"name":"落实说明","requireNote":true,"requirePhoto":false,"requireVideo":false,"requireFile":false}]"""

private fun carePacks(): List<Pair<Tpl, List<TplItem>>> = listOf(
	Tpl("FALL_CARE", "跌倒防护", "默认打标；其余措施归档弹窗勾选", 10) to listOf(
		riskAuto("1111111111111111111111111111110a", "TAG_FALL", "跌倒风险标", "FALL", 5),
		patrol("11111111111111111111111111111111", "PATROL_FALL", "跌倒风险巡视", "q2h", 10),
		patrol("11111111111111111111111111111112", "USE_CANE", "使用拐杖/助行器", "ST", 20),
		patrol("11111111111111111111111111111113", "WHEELCHAIR", "轮椅协助活动", "ST", 30),
		patrol("11111111111111111111111111111114", "BED_RAIL", "床栏保护", "ST", 40),
		patrol("11111111111111111111111111111115", "NONSLIP_SHOES", "防滑鞋", "ST", 50),
		patrol("11111111111111111111111111111116", "CALL_BELL", "呼叫器置于伸手可及处", "ST", 60),
		patrol("11111111111111111111111111111117", "FALL_SIGN", "床头防跌倒警示标识", "ST", 70),
		patrol("11111111111111111111111111111118", "FAMILY_COMPANY", "家属陪伴", "ST", 80, evidenceReqs = EVIDENCE_NOTE),
		patrol("11111111111111111111111111111119", "HEALTH_EDU", "防跌倒健康教育", "ST", 90, evidenceReqs = EVIDENCE_NOTE),
	),
	Tpl("BEDFALL_CARE", "坠床防护", "默认打标；其余措施可选", 20) to listOf(
		riskAuto("2222222222222222222222222222220a", "TAG_BED_FALL", "坠床风险标", "BED_FALL", 5),
		patrol("22222222222222222222222222222201", "PATROL_BED", "坠床风险巡视", "q2h", 10),
		patrol("22222222222222222222222222222202", "BED_RAIL", "床栏拉起", "ST", 20),
		patrol("22222222222222222222222222222203", "LOW_BED", "低床位", "ST", 30),
		patrol("22222222222222222222222222222204", "FLOOR_MAT", "床旁垫", "ST", 40),
		patrol("22222222222222222222222222222205", "FAMILY_COMPANY", "陪护在床旁", "ST", 50),
		patrol("22222222222222222222222222222206", "CALL_BELL", "呼叫器可达", "ST", 60),
		patrol("22222222222222222222222222222207", "HEALTH_EDU", "防坠床宣教", "ST", 70),
	),
	Tpl("PI_CARE", "压疮防护", "默认打标；其余措施可选", 30) to listOf(
		riskAuto("3333333333333333333333333333330a", "TAG_PRESSURE", "压疮风险标", "PRESSURE", 5),
		patrol("33333333333333333333333333333301", "TURN", "定时翻身", "q2h", 10),
		patrol("33333333333333333333333333333302", "SKIN_CHECK", "皮肤观察", "q8h", 20),
		patrol("33333333333333333333333333333303", "PRESSURE_MAT", "减压床垫/敷料", "ST", 30),
		patrol("33333333333333333333333333333304", "SKIN_CARE", "皮肤清洁保湿", "ST", 40),
		patrol("33333333333333333333333333333305", "NUT_SUPPORT", "营养支持关注", "ST", 50),
		patrol("33333333333333333333333333333306", "DEVICE_PAD", "器械受压部位衬垫", "ST", 60),
		patrol("33333333333333333333333333333307", "HEALTH_EDU", "压疮预防宣教", "ST", 70),
	),
	Tpl("TUBE_CARE", "导管防护", "默认打标；其余措施可选", 40) to listOf(
		riskAuto("4444444444444444444444444444440a", "TAG_PIPE", "导管风险标", "PIPE", 5),
		patrol("44444444444444444444444444444401", "PATROL_TUBE", "管路巡视", "q2h", 10),
		patrol("44444444444444444444444444444402", "FIX_CHECK", "固定加固检查", "q8h", 20),
		patrol("44444444444444444444444444444403", "LENGTH_MARK", "记录外露长度", "ST", 30),
		patrol("44444444444444444444444444444404", "ID_MARK", "高危标识/班班交接", "ST", 40),
		patrol("44444444444444444444444444444405", "HEALTH_EDU", "防拔管宣教", "ST", 50),
		patrol("44444444444444444444444444444406", "HAND_PROTECT", "手部活动受限保护", "ST", 60),
	),
	Tpl("RESTRAINT_CARE", "约束观察", "默认打标；其余措施可选", 50) to listOf(
		riskAuto("5555555555555555555555555555550a", "TAG_RESTRAINT", "约束风险标", "RESTRAINT", 5),
		patrol("55555555555555555555555555555501", "SITE_OBS", "约束部位皮肤/循环观察", "q2h", 10),
		patrol("55555555555555555555555555555502", "NEED_REASSESS", "约束必要性再评估", "q4h", 20),
		patrol("55555555555555555555555555555503", "POSITION", "体位与舒适调整", "ST", 30),
		patrol("55555555555555555555555555555504", "FAMILY_INFORM", "约束告知复核", "ST", 40),
	),
	Tpl("VTE_CARE", "VTE 预防", "默认打标；其余措施可选", 60) to listOf(
		riskAuto("6666666666666666666666666666660a", "TAG_VTE", "VTE 风险标", "VTE", 5),
		patrol("66666666666666666666666666666601", "BASIC_PREV", "基础预防（活动/饮水指导）", "ST", 10),
		patrol("66666666666666666666666666666602", "MECH_PREV", "机械预防落实检查", "q8h", 20),
		patrol("66666666666666666666666666666603", "DRUG_OBS", "抗凝用药观察", "q8h", 30),
		patrol("66666666666666666666666666666604", "LEG_OBS", "下肢肿胀/疼痛观察", "q8h", 40),
		patrol("66666666666666666666666666666605", "HEALTH_EDU", "VTE 预防宣教", "ST", 50),
	),
	Tpl("NUT_CARE", "营养风险随访", "默认打标；其余措施可选", 70) to listOf(
		riskAuto("7777777777777777777777777777770a", "TAG_NUTRITION", "营养风险标", "NUTRITION", 5),
		patrol("77777777777777777777777777777701", "INTAKE_OBS", "进食/摄入观察", "q8h", 10),
		patrol("77777777777777777777777777777702", "WEIGHT_FOLLOW", "体重随访", "q24h", 20),
		patrol("77777777777777777777777777777703", "DIET_GUIDE", "饮食指导", "ST", 30),
		patrol("77777777777777777777777777777704", "NUT_CONSULT", "营养会诊提醒", "ST", 40),
	),
	Tpl("PAIN_CARE", "疼痛复评", "默认打标；复评为巡视措施", 80) to listOf(
		riskAuto("8888888888888888888888888888880a", "TAG_PAIN", "疼痛风险标", "PAIN", 5),
		patrol("88888888888888888888888888888801", "REASSESS_PAIN", "疼痛复评", "q30m", 10),
		patrol("88888888888888888888888888888802", "NONDRUG", "非药物止痛措施", "ST", 20),
		patrol("88888888888888888888888888888803", "NOTIFY_MD", "通知医师评估", "ST", 30),
		patrol("88888888888888888888888888888804", "POSITION", "体位调整", "ST", 40),
	),
	Tpl("ADMIT_CARE", "入院必评文书", "入院评估归档后默认派发必评文书任务", 90) to listOf(
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa01", "SHEET_FALL", "跌倒评估", "RISK_FALL", 10),
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa02", "SHEET_PI", "压疮评估", "RISK_PI", 20),
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa03", "SHEET_PAIN", "疼痛评估", "ASSESS_PAIN", 30),
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa04", "SHEET_NRS", "营养评估", "ASSESS_NRS2002", 40),
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa05", "SHEET_VTE", "VTE 评估", "ASSESS_VTE", 50),
		sheetAuto("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa06", "SHEET_ADL", "ADL 评估", "ASSESS_ADL", 60),
	),
	Tpl("SKIN_RESULT_CARE", "皮试结果", "皮试核对完成后推进床旁结果填报", 100) to listOf(
		sheetAuto(
			"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbb01",
			"FILL_SKIN_RESULT",
			"填写皮试结果",
			"SKIN_TEST",
			10,
			"his_skin_result",
		),
	),
	// 事件发生后复评（与 createAdverse 并列，由 AE_* 归档规则触发）
	Tpl("FALL_EVENT_CARE", "跌倒发生后复评", "发生报告归档后默认派发 Morse 复评", 110) to listOf(
		sheetAuto("cccccccccccccccccccccccccccccc01", "REASSESS_FALL", "跌倒风险评估（复评）", "RISK_FALL", 10),
	),
	Tpl("BEDFALL_EVENT_CARE", "坠床发生后复评", "发生报告归档后默认派发坠床复评", 120) to listOf(
		sheetAuto("cccccccccccccccccccccccccccccc02", "REASSESS_BEDFALL", "坠床风险评估（复评）", "RISK_BEDFALL", 10),
	),
	Tpl("PI_EVENT_CARE", "压疮发生后复评", "发生报告归档后默认派发 Braden 复评", 130) to listOf(
		sheetAuto("cccccccccccccccccccccccccccccc03", "REASSESS_PI", "压力性损伤评估（复评）", "RISK_PI", 10),
	),
	Tpl("TUBE_EVENT_CARE", "导管发生后复评", "发生报告归档后默认派发导管复评", 140) to listOf(
		sheetAuto("cccccccccccccccccccccccccccccc04", "REASSESS_TUBE", "导管风险评估（复评）", "RISK_TUBE", 10),
	),
	Tpl("TX_CARE", "输血巡视", "输血开始出站成功后默认派发单次巡视", 150) to listOf(
		patrol(
			"dddddddddddddddddddddddddddddd01",
			"PATROL_TX",
			"输血开始后巡视",
			"ST",
			10,
			autoExec = 1,
		),
	),
	Tpl("REHAB_CARE", "康复指导", "收到康复计划通知（CUSTOM）后默认派发康复指导措施", 170) to listOf(
		patrol(
			"ffffffffffffffffffffffffffffff01",
			"REHAB_EDU",
			"康复计划宣教与确认",
			"ST",
			10,
			autoExec = 1,
		),
		patrol(
			"ffffffffffffffffffffffffffffff02",
			"REHAB_TRAIN",
			"康复训练落实与观察",
			"q8h",
			20,
			autoExec = 1,
		),
	),
	Tpl("PRE_OP_CARE", "术前准备", "收到手术安排后默认派发术前准备措施", 160) to listOf(
		patrol(
			"eeeeeeeeeeeeeeeeeeeeeeeeeeeeee01",
			"PRE_OP_EDU",
			"术前宣教与知情确认",
			"ST",
			10,
			autoExec = 1,
		),
		patrol(
			"eeeeeeeeeeeeeeeeeeeeeeeeeeeeee02",
			"PRE_OP_SKIN",
			"手术区皮肤准备（备皮）",
			"ST",
			20,
			autoExec = 1,
		),
		patrol(
			"eeeeeeeeeeeeeeeeeeeeeeeeeeeeee03",
			"PRE_OP_CHECK",
			"禁食禁饮与物品准备核查",
			"ST",
			30,
			autoExec = 1,
			evidenceReqs = EVIDENCE_NOTE,
		),
	),
)

private fun open(tpl: String, reason: String): ArrayNode =
	mapper.createArrayNode().apply {
		addObject().put("type", "applyTpl").put("tpl", tpl).put("reason", reason)
	}

private fun clear(tpl: String, reason: String): ArrayNode =
	mapper.createArrayNode().apply {
		addObject().put("type", "stopTpl").put("tpl", tpl).put("reason", reason)
	}

private fun tagSet(code: String): ArrayNode =
	mapper.createArrayNode().apply {
		addObject().put("type", "riskTag").put("code", code).put("action", "set")
	}

private fun tagClear(code: String): ArrayNode =
	mapper.createArrayNode().apply {
		addObject().put("type", "riskTag").put("code", code).put("action", "clear")
	}

private fun branches(vararg pairs: Pair<String, ArrayNode>): String {
	val arr = mapper.createArrayNode()
	for ((whenExpr, then) in pairs) {
		val o = mapper.createObjectNode()
		o.put("when", whenExpr)
		o.set<JsonNode>("then", then)
		arr.add(o)
	}
	return mapper.writeValueAsString(arr)
}

private fun careRules(): List<Rule> {
	/** 发生报告归档：质控立案 + 可选复评模板 */
	fun adverseThen(eventType: String, title: String, tpl: String?): ArrayNode =
		mapper.createArrayNode().apply {
			addObject()
				.put("type", "createAdverse")
				.put("eventType", eventType)
				.put("title", title)
				.put("submit", true)
			if (!tpl.isNullOrBlank()) {
				addObject().put("type", "applyTpl").put("tpl", tpl).put("reason", "发生后复评")
			}
		}
	fun tagActions(vararg pairs: Pair<String, String>): ArrayNode =
		mapper.createArrayNode().apply {
			for ((code, action) in pairs) {
				addObject().put("type", "riskTag").put("code", code).put("action", action)
			}
		}
	val levelHigh = """Item.LEVEL.Value in ["M", "H"]"""
	val levelLow = """${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in ["M", "H"])"""
	val dangerBranches = branches(
		"""Data.dangerKind = "DANGER"""" to tagActions("DANGER" to "set", "SERIOUS" to "clear"),
		"""Data.dangerKind = "SERIOUS"""" to tagActions("SERIOUS" to "set", "DANGER" to "clear"),
		"""Data.dangerKind = "NONE"""" to tagActions("DANGER" to "clear", "SERIOUS" to "clear"),
	)
	return listOf(
		Rule(
			"FALL", "跌倒风险→开停措施", "SHEET", "RISK_FALL", 100,
			branches(levelHigh to open("FALL_CARE", "跌倒中高危"), levelLow to clear("FALL_CARE", "跌倒非中高危")),
		),
		Rule(
			"BEDFALL", "坠床风险→开停措施", "SHEET", "RISK_BEDFALL", 100,
			branches(levelHigh to open("BEDFALL_CARE", "坠床中高危"), levelLow to clear("BEDFALL_CARE", "坠床非中高危")),
		),
		Rule(
			"PI", "压疮风险→开停措施", "SHEET", "RISK_PI", 100,
			branches(levelHigh to open("PI_CARE", "压疮中高危"), levelLow to clear("PI_CARE", "压疮非中高危")),
		),
		Rule(
			"TUBE", "导管风险→开停措施", "SHEET", "RISK_TUBE", 100,
			branches(levelHigh to open("TUBE_CARE", "导管滑脱中高危"), levelLow to clear("TUBE_CARE", "导管非中高危")),
		),
		Rule(
			"AE_FALL", "跌倒发生报告→质控+复评", "SHEET", "AE_FALL", 100,
			branches("true" to adverseThen("FALL", "跌倒发生报告", "FALL_EVENT_CARE")),
		),
		Rule(
			"AE_BEDFALL", "坠床发生报告→质控+复评", "SHEET", "AE_BEDFALL", 100,
			branches("true" to adverseThen("FALL", "坠床发生报告", "BEDFALL_EVENT_CARE")),
		),
		Rule(
			"AE_PI", "压疮发生报告→质控+复评", "SHEET", "AE_PI", 100,
			branches("true" to adverseThen("PRESSURE", "压力性损伤发生报告", "PI_EVENT_CARE")),
		),
		Rule(
			"AE_TUBE", "导管发生报告→质控+复评", "SHEET", "AE_TUBE", 100,
			branches("true" to adverseThen("UNPLANNED_EXTUBATION", "非计划拔管发生报告", "TUBE_EVENT_CARE")),
		),
		Rule(
			"AE_OTHER", "其它发生报告→质控", "SHEET", "AE_OTHER", 100,
			branches("true" to adverseThen("OTHER", "其它不良事件发生报告", null)),
		),
		Rule(
			"RESTRAINT", "约束→开停观察", "SHEET", "RISK_RESTRAINT", 100,
			branches(
				"""Item.REASSESS.Value = "Y"""" to open("RESTRAINT_CARE", "继续约束"),
				"""Item.REASSESS.Value = "N"""" to clear("RESTRAINT_CARE", "解除约束"),
			),
		),
		Rule(
			"VTE", "VTE风险→开停措施", "SHEET", "ASSESS_VTE", 100,
			branches(levelHigh to open("VTE_CARE", "VTE中高危"), levelLow to clear("VTE_CARE", "VTE非中高危")),
		),
		Rule(
			"NUT", "营养风险→开停措施", "SHEET", "ASSESS_NRS2002", 100,
			branches(
				"""Item.LEVEL.Value = "Y"""" to open("NUT_CARE", "营养风险"),
				"""Item.LEVEL.Value = "N"""" to clear("NUT_CARE", "暂无营养风险"),
			),
		),
		Rule(
			"PAIN", "疼痛→开停复评", "SHEET", "ASSESS_PAIN", 100,
			branches(
				"""Item.LEVEL.Value in ["MOD", "SEVERE"]""" to open("PAIN_CARE", "中重度疼痛"),
				"""${'$'}exists(Item.LEVEL.Value) and ${'$'}not(Item.LEVEL.Value in ["MOD", "SEVERE"])""" to
					clear("PAIN_CARE", "疼痛已缓解或轻度"),
			),
		),
		Rule(
			"ADMIT_FOLLOWUP",
			"入院评估归档→开必评文书包",
			"SHEET",
			"NQI_ADMISSION",
			100,
			branches("true" to open("ADMIT_CARE", "入院必评")),
		),
		// —— 标准入站动作衍生：按明确 Action 订阅，不使用厂家 Action ——
		*surgeryRules(),
		*isolationRules(),
		*allergyRules(),
		Rule(
			"HIS_DANGER_ADMIT",
			"入院危重→危/重标",
			"HIS",
			"VISIT_ADMITTED",
			100,
			dangerBranches,
		),
		Rule(
			"HIS_DANGER_UPDATE",
			"更新危重→危/重标",
			"HIS",
			"VISIT_INFO_UPDATED",
			100,
			dangerBranches,
		),
		Rule(
			"HIS_TX_START",
			"输血开始→单次巡视",
			"HIS_OUT",
			"BLOOD_TRANSFUSION_STARTED",
			100,
			branches(
				"""Data.outcome.statusCode = "START"""" to open("TX_CARE", "输血开始后巡视"),
			),
		),
		// CUSTOM 长尾通道演示：HIS 康复通知（NI0002）不落业务表，规则监听开康复指导包
		Rule(
			"CUSTOM_REHAB_NOTICE",
			"康复通知→康复指导",
			"HIS",
			"CUSTOM_REHAB_NOTICE",
			100,
			branches(
				"""${'$'}exists(Data.planName)""" to open("REHAB_CARE", "收到康复计划通知"),
			),
		),
	)
}

private fun surgeryRules(): Array<Rule> = listOf(
	"SURGERY_SCHEDULED",
	"SURGERY_RESCHEDULED",
	"SURGERY_INFO_UPDATED",
	"SURGERY_STARTED",
	"SURGERY_COMPLETED",
	"SURGERY_CANCELLED",
	"SURGERY_REOPENED",
).flatMap { action ->
	listOf(
		Rule(
			"HIS_SURGERY_TAG_$action",
			"$action→术标",
			"HIS",
			action,
			100,
			branches(
				"""Data.hasOpenSurgery = true""" to tagSet("SURGERY"),
				"""Data.hasOpenSurgery = false""" to tagClear("SURGERY"),
			),
		),
		Rule(
			"HIS_SURGERY_PRE_OP_$action",
			"$action→术前准备",
			"HIS",
			action,
			110,
			branches(
				"""Data.created = true""" to open("PRE_OP_CARE", "收到手术安排，派术前准备措施"),
				"""Data.hasOpenSurgery = false""" to clear("PRE_OP_CARE", "手术关闭，停术前准备"),
			),
		),
	)
}.toTypedArray()

private fun isolationRules(): Array<Rule> = listOf(
	"ISOLATION_STARTED",
	"ISOLATION_UPDATED",
	"ISOLATION_ENDED",
).map { action ->
	Rule(
		"HIS_ISOLATION_TAG_$action",
		"$action→隔标",
		"HIS",
		action,
		100,
		branches(
			"""Data.isolationFlag = true""" to tagSet("ISOLATION"),
			"""Data.isolationFlag = false""" to tagClear("ISOLATION"),
		),
	)
}.toTypedArray()

private fun allergyRules(): Array<Rule> = listOf(
	"ALLERGY_RECORDED",
	"ALLERGY_CORRECTED",
	"ALLERGY_SNAPSHOT_REPLACED",
).map { action ->
	Rule(
		"HIS_ALLERGY_TAG_$action",
		"$action→敏标",
		"HIS",
		action,
		100,
		branches(
			"""Data.hasActiveAllergy = true""" to tagSet("ALLERGY"),
			"""Data.hasActiveAllergy = false""" to tagClear("ALLERGY"),
		),
	)
}.toTypedArray()
