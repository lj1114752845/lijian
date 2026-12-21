package com.ljq.nursing.seed

/**
 * 仅安装/覆盖质量指标过程（usp_qc_kpi_calc），不改表。
 * 用法：gradlew installQcKpiProcedures
 */
fun main() {
	SeedDb.open(InstallQcKpiProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"qc-kpi-procedures-mysql.sql",
			"质量指标过程（usp_qc_kpi_calc）",
			InstallQcKpiProcedures::class.java,
		)
	}
}

private object InstallQcKpiProcedures
