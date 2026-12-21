package com.ljq.nursing.seed

/** 核对 seedPatientClinicalDemo 落库行数。`./gradlew verifyPatientClinicalDemo -PcureNo=ZY20261012001` */
fun main() {
	val cureNo = System.getProperty("cureNo")?.trim()?.takeIf { it.isNotEmpty() } ?: "ZY20261012001"
	SeedDb.open(VerifyPatientClinicalDemo::class.java).use { conn ->
		fun one(sql: String, vararg args: Any?): String {
			conn.prepareStatement(sql).use { ps ->
				args.forEachIndexed { i, v -> ps.setObject(i + 1, v) }
				ps.executeQuery().use { rs ->
					rs.next()
					val md = rs.metaData
					return (1..md.columnCount).joinToString(" | ") { i ->
						"${md.getColumnLabel(i)}=${rs.getString(i)}"
					}
				}
			}
		}
		println("cureNo=$cureNo")
		println(
			one(
				"""
				SELECT v.cure_no, p.name AS patient_name, v.ward_code, v.ward_name, v.in_time, v.status
				FROM lmn_visit v LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
				WHERE v.cure_no = ?
				""".trimIndent(),
				cureNo,
			),
		)
		println(
			one(
				"""
				SELECT COUNT(1) AS vital_rows, MIN(r.record_time) AS vital_min, MAX(r.record_time) AS vital_max
				FROM lmn_vital_item i
				INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
				WHERE r.cure_no = ?
				""".trimIndent(),
				cureNo,
			),
		)
		println(
			one(
				"""
				SELECT COUNT(1) AS nurse_rows, MIN(record_time) AS nurse_min, MAX(record_time) AS nurse_max
				FROM lmn_sheet_record
				WHERE cure_no = ? AND sheet_code = 'NURSE_RECORD' AND create_name = 'seedPatientClinicalDemo'
				""".trimIndent(),
				cureNo,
			),
		)
		println(
			one(
				"""
				SELECT COUNT(DISTINCT DATE(record_time)) AS nurse_days
				FROM lmn_sheet_record
				WHERE cure_no = ? AND sheet_code = 'NURSE_RECORD' AND create_name = 'seedPatientClinicalDemo'
				""".trimIndent(),
				cureNo,
			),
		)
	}
}

private object VerifyPatientClinicalDemo
