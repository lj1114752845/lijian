package com.ljq.nursing.seed

/**
 * 仅安装/覆盖床位卡过程（usp_bed_board_list、usp_bed_board_recent_out、usp_bed_visit_by_cure），不改表。
 * 用法：gradlew installBedProcedures
 */
fun main() {
	SeedDb.open(InstallBedProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"bed-procedures-mysql.sql",
			"床位卡过程（usp_bed_board_list、usp_bed_board_recent_out、usp_bed_visit_by_cure）",
			InstallBedProcedures::class.java,
		)
	}
}

private object InstallBedProcedures
