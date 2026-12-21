package com.ljq.nursing.seed

import com.ljq.nursing.modules.sheet.application.extract.SheetExtractDefaults
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * 写入 EXTRACT 抽数 JSONata **默认**表达式（仅当键不存在时插入）。
 * - **不覆盖**系统参数里院方已改的 cfg_value。  
 * - 清理历史 SHEET_MAPPING 元数据与 mapping_code 取值（列保留）。  
 *
 * 运行：`gradlew seedSheetExtract`
 */
fun main() {
	SeedDb.open(SeedSheetExtract::class.java).use { conn ->
		conn.autoCommit = false
		insertExtractIfAbsent(conn, SysConfigKeys.EXTRACT_IO_LINE, SheetExtractDefaults.IO_LINE, "出入量行抽数", 30)
		// 皮试随步骤配置、不良事件按类型元数据；清掉历史全局键，避免误以为仍生效
		conn.prepareStatement(
			"DELETE FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key IN ('SKIN_TEST', 'ADVERSE')",
		).use { ps ->
			ps.setString(1, SysConfigGroups.EXTRACT)
			val n = ps.executeUpdate()
			if (n > 0) println("  - EXTRACT legacy config removed $n")
		}
		conn.prepareStatement("DELETE FROM lmn_sys_metadata WHERE category = 'SHEET_MAPPING'").use { ps ->
			val n = ps.executeUpdate()
			if (n > 0) println("  - SHEET_MAPPING legacy metadata $n")
		}
		conn.prepareStatement("UPDATE lmn_sheet_item SET mapping_code = NULL WHERE mapping_code IS NOT NULL").use { ps ->
			val n = ps.executeUpdate()
			if (n > 0) println("  - sheet_item.mapping_code cleared $n")
		}
		conn.prepareStatement("UPDATE lmn_sheet_record_detail SET mapping_code = NULL WHERE mapping_code IS NOT NULL").use { ps ->
			val n = ps.executeUpdate()
			if (n > 0) println("  - record_detail.mapping_code cleared $n")
		}
		conn.commit()
		println("完成：EXTRACT 1 键（已有 cfg_value 不覆盖；SKIN_TEST/ADVERSE 已迁出）")
	}
}

/** 仅在键不存在时插入；存在则保留院方 cfg_value，最多刷新 name/remark/sort/enabled。 */
private fun insertExtractIfAbsent(
	conn: Connection,
	key: String,
	expr: String,
	name: String,
	sort: Int,
) {
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_config (
			enabled, cfg_group, cfg_key, cfg_value, name, remark, sort_no,
			create_time, create_by, create_name
		) VALUES (1, ?, ?, ?, ?, ?, ?, ?, 'SYSTEM', '系统初始化')
		ON DUPLICATE KEY UPDATE
			name = VALUES(name),
			remark = VALUES(remark),
			sort_no = VALUES(sort_no)
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, SysConfigGroups.EXTRACT)
		ps.setString(2, key)
		ps.setString(3, expr)
		ps.setString(4, name)
		ps.setString(5, "JSONata 对文书快照求值；输出对象字段见 docs/实施与AI/AI产品知识库/01-配置规范")
		ps.setInt(6, sort)
		ps.setTimestamp(7, now)
		ps.executeUpdate()
	}
}

private object SeedSheetExtract
