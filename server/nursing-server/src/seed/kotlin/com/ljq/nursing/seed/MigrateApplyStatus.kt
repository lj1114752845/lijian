package com.ljq.nursing.seed

import java.sql.Connection

/**
 * his_order 申请展示态列 + 报告 URL 列迁移（幂等）。
 * - his_order 补 apply_status / apply_status_raw（检查检验状态接入 CU0056/HIRP012、LI0044/HIRP003、标本事件 HIRP011）；
 * - his_lab_report 补 source_url（LI0046 报告 PDF 地址）；
 * - his_exam_report 补 report_image_url / image_no（CI0064 影像地址/影像号）。
 * 标准5态由 adapter 归一，原始码保留供查阅；URL 供 PC 预览，不存图像。只加列，不动既有数据。
 *
 * `gradlew migrateApplyStatus`
 */
private object MigrateApplyStatus

fun main() {
	SeedDb.open(MigrateApplyStatus::class.java).use { conn ->
		conn.autoCommit = false
		ensureColumn(conn, "his_order", "apply_status", "VARCHAR(16) NULL COMMENT '申请展示态（adapter归一）：APPLIED/SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED'", "apply_no")
		ensureColumn(conn, "his_order", "apply_status_raw", "VARCHAR(16) NULL COMMENT '申请状态原始码（HIRP012/003/011），供查阅'", "apply_status")
		ensureColumn(conn, "his_lab_report", "source_url", "VARCHAR(1000) NULL COMMENT '报告资源URL/PDF（院内域名，LI0046 sourceUrl），供预览不存图像'", "source_system")
		ensureColumn(conn, "his_exam_report", "report_image_url", "VARCHAR(1000) NULL COMMENT '报告图像位置URL（院内域名，CI0064 reportImageUrl），供预览不存图像'", "source_system")
		ensureColumn(conn, "his_exam_report", "image_no", "VARCHAR(64) NULL COMMENT '影像唯一号（CI0064 imageNo）'", "report_image_url")
		conn.commit()
		println("migrateApplyStatus done")
	}
}

private fun ensureColumn(conn: Connection, table: String, column: String, definition: String, after: String) {
	val exists = conn.prepareStatement(
		"SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() " +
			"AND table_name = ? AND column_name = ? LIMIT 1",
	).use { ps ->
		ps.setString(1, table)
		ps.setString(2, column)
		ps.executeQuery().use { it.next() }
	}
	if (exists) {
		println("  = $table.$column 已存在")
		return
	}
	conn.createStatement().use {
		it.execute("ALTER TABLE $table ADD COLUMN $column $definition AFTER $after")
	}
	println("  + $table.$column")
}
