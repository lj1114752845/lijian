package com.ljq.nursing.seed

/**
 * danger_level 标准码迁移（幂等）。
 *
 * 内部只允许 DANGER（危）/ SERIOUS（重）/ NULL；历史中文或厂家杂码一次性换算。
 * 涉及 lmn_visit 与 lmn_hand_patient 快照，并补 lmn_visit 的 CHECK 约束。
 *
 * `gradlew migrateDangerLevel`
 */
private object MigrateDangerLevel

private const val DANGER_ALIASES = "'DANGER','CRITICAL','危','病危','危重'"
private const val SERIOUS_ALIASES = "'SERIOUS','SEVERE','重','病重'"

fun main() {
	SeedDb.open(MigrateDangerLevel::class.java).use { conn ->
		conn.autoCommit = false
		conn.createStatement().use { st ->
			for (table in listOf("lmn_visit", "lmn_hand_patient")) {
				val toDanger = st.executeUpdate(
					"""
					UPDATE $table SET danger_level = 'DANGER'
					WHERE UPPER(TRIM(danger_level)) IN ($DANGER_ALIASES)
					""".trimIndent(),
				)
				val toSerious = st.executeUpdate(
					"""
					UPDATE $table SET danger_level = 'SERIOUS'
					WHERE UPPER(TRIM(danger_level)) IN ($SERIOUS_ALIASES)
					""".trimIndent(),
				)
				val toNull = st.executeUpdate(
					"""
					UPDATE $table SET danger_level = NULL
					WHERE danger_level IS NOT NULL
						AND UPPER(TRIM(danger_level)) NOT IN ($DANGER_ALIASES, $SERIOUS_ALIASES)
					""".trimIndent(),
				)
				println("$table danger=$toDanger serious=$toSerious cleared=$toNull")
			}

			val hasCheck = st.executeQuery(
				"""
				SELECT COUNT(1) FROM information_schema.table_constraints
				WHERE table_schema = DATABASE()
					AND table_name = 'lmn_visit'
					AND constraint_name = 'ck_lmn_visit_danger_level'
				""".trimIndent(),
			).use { rs -> if (rs.next()) rs.getInt(1) else 0 }
			if (hasCheck > 0) {
				println("check constraint already exists")
			} else {
				st.execute(
					"""
					ALTER TABLE lmn_visit
					ADD CONSTRAINT ck_lmn_visit_danger_level
					CHECK (danger_level IN ('DANGER', 'SERIOUS'))
					""".trimIndent(),
				)
				println("check constraint added")
			}
		}
		conn.commit()
		println("migrateDangerLevel done")
	}
}
