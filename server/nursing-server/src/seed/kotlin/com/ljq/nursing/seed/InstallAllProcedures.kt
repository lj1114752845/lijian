package com.ljq.nursing.seed

/**
 * 仅安装/覆盖全部业务存储过程（床位卡 / 体温单 / 标签 / 大屏），不改表。
 * 用法：gradlew installAllProcedures
 *
 * 用当前 JDBC 用户作为 DEFINER（种子禁止写 DEFINER，避免 dump 的 root@localhost 在 OB 上 1449）。
 */
fun main() {
	SeedDb.open(InstallAllProcedures::class.java).use { conn ->
		ProcedureInstaller.installAll(conn, InstallAllProcedures::class.java)
		println("全部业务存储过程已按种子重装（无 DEFINER）")
	}
}

private object InstallAllProcedures
