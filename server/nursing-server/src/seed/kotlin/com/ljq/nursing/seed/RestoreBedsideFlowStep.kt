package com.ljq.nursing.seed

import java.io.File

/** 从 restore/lmn_bedside_flow_step.sql 重灌床旁流程步骤；用法：gradlew restoreBedsideFlowStep。 */
fun main() {
    SeedDb.open(RestoreBedsideFlowStep::class.java).use { conn ->
        val file = File(resolveRestoreDir(), "lmn_bedside_flow_step.sql")
        require(file.isFile) { "缺少 ${file.absolutePath}" }
        conn.createStatement().use { st ->
            st.execute("SET NAMES utf8mb4")
        }
        runSqlScript(conn, file.readText(Charsets.UTF_8))
        println("已还原 lmn_bedside_flow_step ← ${file.name}")
    }
}

private object RestoreBedsideFlowStep
