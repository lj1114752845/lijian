package com.ljq.nursing.seed

/**
 * 幂等写入演示混合检查表 CL_WARD_MIXED（检查项 + 自查项）。
 * 已存在则跳过，不碰计划/打分运行数据。
 *
 * 运行：gradlew seedQcMixedChecklist
 */
fun main() {
	SeedDb.open(SeedQcMixedChecklist::class.java).use { conn ->
		conn.autoCommit = false
		conn.createStatement().use { st ->
			var existingId: Long? = null
			st.executeQuery("SELECT id FROM lmn_qc_checklist WHERE code = 'CL_WARD_MIXED'").use { rs ->
				if (rs.next()) existingId = rs.getLong(1)
			}
			if (existingId != null) {
				println("CL_WARD_MIXED 已存在 id=$existingId，跳过")
				conn.rollback()
				return
			}
			println(">> 插入检查表 CL_WARD_MIXED")
			st.executeUpdate(
				"""
				INSERT INTO lmn_qc_checklist (
					code, name, mode, standard_ref, description, enabled,
					create_time, create_by, create_name
				) VALUES (
					'CL_WARD_MIXED', '病区护理质量综合检查', 'MIXED', '院内护理质控制度',
					'检查与自查混合：质控现场检查项由检查人交证打分；自查项由病区责任人在护理端交证后，质控再打分。', 1,
					CURRENT_TIMESTAMP, 'SYSTEM', '系统'
				)
				""".trimIndent(),
			)
			val inserted = st.executeUpdate(
				"""
				INSERT INTO lmn_qc_checklist_item (
					checklist_id, content, item_role, max_score, required, evidence_reqs, sort_order,
					create_time, create_by, create_name
				)
				SELECT c.id, x.content, x.item_role, x.max_score, x.required, x.evidence_reqs, x.sort_order,
					CURRENT_TIMESTAMP, 'SYSTEM', '系统'
				FROM lmn_qc_checklist c
				JOIN (
					SELECT '治疗室/处置室物表清洁、分区标识清晰' AS content, 'INSPECT' AS item_role,
						2 AS max_score, 1 AS required,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]' AS evidence_reqs, 10 AS sort_order
					UNION ALL SELECT '医嘱执行核对规范、签名及时', 'INSPECT', 2, 1,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 20
					UNION ALL SELECT '跌倒/坠床高危标识与床旁防护到位', 'INSPECT', 2, 1,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 30
					UNION ALL SELECT '抢救车封条完好、物品在有效期内（病区自查）', 'SELF', 2, 1,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 40
					UNION ALL SELECT '护理文书当日完成、关键节点可追溯（病区自查）', 'SELF', 2, 1,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 50
					UNION ALL SELECT '分级护理巡视记录与级别一致（病区自查）', 'SELF', 2, 1,
						'[{"name":"现场证据","requireNote":true,"requirePhoto":true}]', 60
				) x ON c.code = 'CL_WARD_MIXED'
				""".trimIndent(),
			)
			conn.commit()
			println("完成：CL_WARD_MIXED 条目 $inserted 条")
			st.executeQuery(
				"SELECT code, name, mode FROM lmn_qc_checklist WHERE code IN ('CL_WARD_WEEK','CL_HAND_HYGIENE','CL_WARD_MIXED') ORDER BY code",
			).use { rs ->
				while (rs.next()) {
					println("  ${rs.getString(1)} | ${rs.getString(2)} | ${rs.getString(3)}")
				}
			}
		}
	}
}

private object SeedQcMixedChecklist
