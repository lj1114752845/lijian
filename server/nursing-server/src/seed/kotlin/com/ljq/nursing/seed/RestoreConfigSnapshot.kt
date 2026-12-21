package com.ljq.nursing.seed

import java.io.File

/**
 * 仅从 `build/config-snapshot` 还原配置（含用户/角色/范围），不清非超管。
 * 运行：gradlew restoreConfigSnapshot
 */
fun main() {
	val dir = File("build/config-snapshot")
	require(dir.isDirectory) { "缺少 ${dir.absolutePath}，无法还原" }
	SeedDb.open(RestoreConfigSnapshot::class.java).use { conn ->
		conn.autoCommit = true
		ConfigSnapshot.restore(conn, dir)
		println("已从 ${dir.absolutePath} 还原配置（含用户），未执行 purgeNonAdminUsers")
	}
}

private object RestoreConfigSnapshot
