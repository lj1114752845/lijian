package com.ljq.nursing.seed

/**
 * 仅安装/覆盖体温单过程（usp_temp_sheet_week），不改表。
 * 用法：gradlew installTempSheetProcedures
 */
fun main() {
	SeedDb.open(InstallTempSheetProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"temp-sheet-procedures-mysql.sql",
			"体温单过程（usp_temp_sheet_week）",
			InstallTempSheetProcedures::class.java,
		)
	}
}

private object InstallTempSheetProcedures
