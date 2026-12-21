package com.ljq.nursing.seed

/**
 * 仅安装/覆盖大屏假数据过程（usp_fake_dash_*），不改表；床位卡真实过程在 bed-procedures-mysql.sql。
 * 用法：gradlew installDashProcedures
 */
fun main() {
	SeedDb.open(InstallDashProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"dash-procedures-mysql.sql",
			"大屏假数据过程（usp_fake_dash_today_surgery / nurse_todo / bedside_todo / risk_stats）",
			InstallDashProcedures::class.java,
		)
	}
}

private object InstallDashProcedures
