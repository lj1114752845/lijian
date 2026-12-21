package com.ljq.nursing.seed

/**
 * 仅安装/覆盖标签打印过程（usp_label_print_list），不改表。
 * 用法：gradlew installLabelProcedures
 */
fun main() {
	SeedDb.open(InstallLabelProcedures::class.java).use { conn ->
		ProcedureInstaller.install(
			conn,
			"label-procedures-mysql.sql",
			"标签打印过程（usp_label_print_list）",
			InstallLabelProcedures::class.java,
		)
	}
}

private object InstallLabelProcedures
