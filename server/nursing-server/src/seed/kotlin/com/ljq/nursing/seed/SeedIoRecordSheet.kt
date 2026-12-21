package com.ljq.nursing.seed

import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * 覆盖出入量父单 IO_RECORD + 子表 IO_LINE 配置，并补齐 VITAL 抽数键。
 * 会清空这两张模板的填写数据。
 *
 * 运行：gradlew seedIoRecordSheet
 */
fun main() {
	SeedDb.open(SeedIoRecordSheet::class.java).use { conn ->
		conn.autoCommit = false
		println("== 覆盖出入量 IO_RECORD / IO_LINE + VITAL 抽数配置 ==")
		upsertSheetMappings(conn)
		upsertVitalIoPullConfig(conn)
		purgeUnusedVitalConfig(conn)
		val n = upsertIoRecordSheet(conn)
		conn.commit()
		println("完成：已写入文书 $n 张（父+子）；VITAL 仅保留文书码与时间映射")
	}
}

private fun upsertVitalIoPullConfig(conn: Connection) {
	val now = Timestamp.from(Instant.now())
	val rows = listOf(
		Cfg(SysConfigKeys.IO_SHEET_CODE, "IO_RECORD", "出入量文书码", "体温单从哪张文书抽合计", 20),
		Cfg(
			SysConfigKeys.IO_MAP_REC_TIME,
			"REC_TIME",
			"出入量时间项码",
			"按 field_code 关联明细；默认 REC_TIME；项内日期时间否则归档时间",
			21,
		),
	)
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_config (
			enabled, cfg_group, cfg_key, cfg_value, name, remark, sort_no,
			create_time, create_by, create_name
		) VALUES (1, ?, ?, ?, ?, ?, ?, ?, 'SYSTEM', '系统初始化')
		ON DUPLICATE KEY UPDATE
			cfg_value = IF(
				cfg_value IS NULL OR TRIM(cfg_value) = '' OR cfg_value = 'io_rec_time',
				VALUES(cfg_value),
				cfg_value
			),
			name = VALUES(name),
			remark = VALUES(remark),
			sort_no = VALUES(sort_no),
			enabled = 1
		""".trimIndent(),
	).use { ps ->
		for (r in rows) {
			ps.setString(1, SysConfigGroups.VITAL)
			ps.setString(2, r.key)
			ps.setString(3, r.value)
			ps.setString(4, r.name)
			ps.setString(5, r.remark)
			ps.setInt(6, r.sort)
			ps.setTimestamp(7, now)
			ps.executeUpdate()
		}
	}
	println("  + VITAL IO_* ${rows.size}")
	ensureEditWindowHours(conn)
}

private fun ensureEditWindowHours(conn: Connection) {
	val now = Timestamp.from(Instant.now())
	conn.prepareStatement(
		"""
		INSERT INTO lmn_sys_config (
			enabled, cfg_group, cfg_key, cfg_value, name, remark, sort_no,
			create_time, create_by, create_name
		) VALUES (1, ?, ?, '12', '体温单可编辑时限(小时)', '滑动窗；范围 1–168', 10, ?, 'SYSTEM', '系统初始化')
		ON DUPLICATE KEY UPDATE cfg_key = cfg_key
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, SysConfigGroups.VITAL)
		ps.setString(2, SysConfigKeys.EDIT_WINDOW_HOURS)
		ps.setTimestamp(3, now)
		ps.executeUpdate()
	}
}

private fun purgeUnusedVitalConfig(conn: Connection) {
	val keep = SysConfigKeys.VITAL_KEYS
	val placeholders = keep.joinToString(",") { "?" }
	conn.prepareStatement(
		"DELETE FROM lmn_sys_config WHERE cfg_group = ? AND cfg_key NOT IN ($placeholders)",
	).use { ps ->
		ps.setString(1, SysConfigGroups.VITAL)
		keep.forEachIndexed { i, k -> ps.setString(i + 2, k) }
		println("  - VITAL unused ${ps.executeUpdate()}")
	}
	conn.prepareStatement(
		"SELECT cfg_key FROM lmn_sys_config WHERE cfg_group = ? ORDER BY sort_no, cfg_key",
	).use { ps ->
		ps.setString(1, SysConfigGroups.VITAL)
		ps.executeQuery().use { rs ->
			val left = mutableListOf<String>()
			while (rs.next()) left.add(rs.getString(1))
			println("  = VITAL left ${left.joinToString()}")
		}
	}
}

private data class Cfg(
	val key: String,
	val value: String,
	val name: String,
	val remark: String,
	val sort: Int,
)

private object SeedIoRecordSheet
