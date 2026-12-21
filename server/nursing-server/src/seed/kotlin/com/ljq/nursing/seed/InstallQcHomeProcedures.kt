package com.ljq.nursing.seed

/**
 * 仅安装/覆盖质控首页看板过程（usp_qc_home_*），不改表。
 * 用法：gradlew installQcHomeProcedures
 */
fun main() {
	SeedDb.open(InstallQcHomeProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"qc-home-procedures-mysql.sql",
			"质控首页过程（usp_qc_home_*）",
			InstallQcHomeProcedures::class.java,
		)
	}
}

private object InstallQcHomeProcedures
