package com.ljq.nursing.seed

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.id.TimeOrderedUuid
import java.math.BigDecimal
import java.sql.Connection
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 给指定在院病人灌体温单 + 一般护理记录演示数据（须已由 HIS/mock 入院）。
 *
 * 默认：呼吸一病区（W01）张敏 · 近 14 天 · 每天若干时点体征 + 1 条一般护理记录。
 *
 * ```
 * ./gradlew seedPatientClinicalDemo
 * ./gradlew seedPatientClinicalDemo -PpatientName=张敏 -PwardCode=W01 -Pdays=14
 * ./gradlew seedPatientClinicalDemo -PcureNo=ZY20261012001 -Pdays=14
 * ```
 */
fun main() {
	val zone = ZoneId.of("Asia/Shanghai")
	val patientName = prop("patientName", "张敏")
	val wardCode = prop("wardCode", "W01")
	val wardName = prop("wardName", "")
	val cureOverride = prop("cureNo", "")
	val days = prop("days", "14").toIntOrNull()?.coerceIn(1, 60) ?: 14
	val endDate = prop("endDate", "").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }
		?: LocalDate.now(zone)
	val startDate = endDate.minusDays((days - 1).toLong())
	val mapper = jacksonObjectMapper()
	val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

	SeedDb.open(SeedPatientClinicalDemo::class.java).use { conn ->
		conn.autoCommit = false
		val visit = resolveVisit(conn, cureOverride, patientName, wardCode, wardName)
		val admitAt = startDate.atTime(9, 0)
		val now = LocalDateTime.now(zone)

		conn.prepareStatement(
			"""
			UPDATE lmn_visit SET
				in_time = LEAST(COALESCE(in_time, ?), ?),
				ward_in_time = COALESCE(ward_in_time, ?),
				status = 'IN', update_time = ?, update_by = 'SEED', update_name = 'seedPatientClinicalDemo'
			WHERE id = ?
			""".trimIndent(),
		).use { ps ->
			val admitTs = Timestamp.valueOf(admitAt)
			ps.setTimestamp(1, admitTs)
			ps.setTimestamp(2, admitTs)
			ps.setTimestamp(3, admitTs)
			ps.setTimestamp(4, Timestamp.valueOf(now))
			ps.setLong(5, visit.visitId)
			ps.executeUpdate()
		}

		val from = Timestamp.valueOf(startDate.atStartOfDay())
		val to = Timestamp.valueOf(endDate.plusDays(1).atStartOfDay())
		conn.prepareStatement(
			"""
			DELETE FROM lmn_vital_item
			WHERE group_id IN (
				SELECT group_id FROM lmn_vital_record
				WHERE cure_no = ? AND record_time >= ? AND record_time < ?
			)
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, visit.cureNo)
			ps.setTimestamp(2, from)
			ps.setTimestamp(3, to)
			ps.executeUpdate()
		}
		conn.prepareStatement(
			"DELETE FROM lmn_vital_record WHERE cure_no = ? AND record_time >= ? AND record_time < ?",
		).use { ps ->
			ps.setString(1, visit.cureNo)
			ps.setTimestamp(2, from)
			ps.setTimestamp(3, to)
			ps.executeUpdate()
		}
		conn.prepareStatement(
			"""
			DELETE FROM lmn_sheet_record
			WHERE cure_no = ? AND sheet_code = 'NURSE_RECORD'
				AND create_by = 'SEED' AND create_name = 'seedPatientClinicalDemo'
				AND record_time >= ? AND record_time < ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, visit.cureNo)
			ps.setTimestamp(2, from)
			ps.setTimestamp(3, to)
			ps.executeUpdate()
		}

		val hours = listOf(2, 6, 10, 14, 18, 22)
		fun at(dayOffset: Int, hour: Int, minute: Int = 0): Timestamp =
			Timestamp.valueOf(startDate.plusDays(dayOffset.toLong()).atTime(hour, minute))

		val groupMeta = linkedMapOf<String, Pair<Timestamp, String>>()
		val groupItems = linkedMapOf<String, MutableList<Map<String, String?>>>()
		val dayCodes = setOf("stool", "urine", "weight", "height", "allergy", "intake", "output", "drainage")

		fun put(
			time: Timestamp,
			code: String,
			value: String? = null,
			value1: String? = null,
			value2: String? = null,
			remark: String? = null,
			groupId: String = TimeOrderedUuid.next(),
		) {
			if (value.isNullOrBlank() && value1.isNullOrBlank() && value2.isNullOrBlank() && remark.isNullOrBlank()) {
				return
			}
			val kind = if (code.lowercase() in dayCodes) "DAY" else "SLOT"
			groupMeta.putIfAbsent(groupId, time to kind)
			groupItems.getOrPut(groupId) { ArrayList() } += mapOf(
				"code" to code, "value" to value, "value1" to value1,
				"value2" to value2, "remark" to remark,
				"value3" to null, "value4" to null,
			)
			conn.prepareStatement(
				"""
				INSERT INTO lmn_vital_item (
					id, group_id, item_code,
					value, value1, value2, value3, value4, remark,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
			).use { ps ->
				var i = 1
				ps.setString(i++, TimeOrderedUuid.next())
				ps.setString(i++, groupId)
				ps.setString(i++, code)
				ps.setString(i++, value)
				ps.setString(i++, value1)
				ps.setString(i++, value2)
				ps.setString(i++, null)
				ps.setString(i++, null)
				ps.setString(i++, remark)
				ps.setTimestamp(i++, Timestamp.valueOf(now))
				ps.setString(i++, "SEED")
				ps.setString(i, "seedPatientClinicalDemo")
				ps.executeUpdate()
			}
		}

		fun slot(
			day: Int,
			hour: Int,
			temp: Double? = null,
			temp2: Double? = null,
			route: String? = "axillary",
			pulse: Int? = null,
			hr: Int? = null,
			resp: Int? = null,
			sbp: Int? = null,
			dbp: Int? = null,
			pain: Double? = null,
			status: String? = null,
		) {
			val t = at(day, hour)
			val gid = TimeOrderedUuid.next()
			if (!status.isNullOrBlank() && status != "none") {
				put(t, "status", status, groupId = gid)
				return
			}
			if (temp != null || temp2 != null) {
				put(t, "temp", temp?.toString(), temp2?.toString(), route, groupId = gid)
			}
			put(t, "pulse", pulse?.toString(), groupId = gid)
			put(t, "hr", hr?.toString(), groupId = gid)
			put(t, "resp", resp?.toString(), groupId = gid)
			if (sbp != null || dbp != null) put(t, "bp", sbp?.toString(), dbp?.toString(), groupId = gid)
			if (pain != null) put(t, "pain", pain.toString(), groupId = gid)
		}

		fun dayItem(day: Int, stool: String, urine: String, weight: String? = null) {
			val t = at(day, 0)
			val gid = TimeOrderedUuid.next()
			put(t, "stool", stool, groupId = gid)
			put(t, "urine", urine, groupId = gid)
			put(t, "weight", weight, groupId = gid)
			if (day == 0) {
				put(t, "height", "162", groupId = gid)
				put(t, "allergy", "否认药物过敏", groupId = gid)
			}
		}

		var vitalSlots = 0
		for (d in 0 until days) {
			val pattern = d % 7
			when (pattern) {
				0 -> {
					slot(d, 10, temp = 37.6, pulse = 88, hr = 88, resp = 20, sbp = 122, dbp = 78, pain = 2.0)
					slot(d, 14, temp = 38.1, temp2 = 37.4, pulse = 96, hr = 96, resp = 22, pain = 3.0)
					slot(d, 18, temp = 37.3, pulse = 84, hr = 84, resp = 18, sbp = 118, dbp = 74)
					slot(d, 22, temp = 36.9, pulse = 78, hr = 78, resp = 18)
					dayItem(d, "1", "1800", "58.5")
					if (d == 0) put(at(0, 9, 5), "event", "入院")
				}
				1 -> {
					hours.forEachIndexed { i, h ->
						slot(
							d, h,
							temp = 36.8 + i * 0.05,
							pulse = 76 + i,
							hr = 76 + i,
							resp = 18,
							sbp = if (i == 2) 128 else null,
							dbp = if (i == 2) 80 else null,
						)
						vitalSlots++
					}
					dayItem(d, "1", "2000", "58.2")
				}
				2 -> {
					slot(d, 6, temp = 36.5, pulse = 72, hr = 72, resp = 16)
					slot(d, 10, status = "out")
					slot(d, 14, temp = 37.0, pulse = 80, hr = 80, resp = 18, sbp = 120, dbp = 76)
					slot(d, 18, temp = 36.8, pulse = 76, hr = 76, resp = 18)
					dayItem(d, "0", "1200", "58.0")
				}
				3 -> {
					slot(d, 10, temp = 37.4, pulse = 86, hr = 110, resp = 20, pain = 4.0, sbp = 132, dbp = 84)
					slot(d, 14, temp = 37.2, pulse = 84, hr = 108, resp = 20, pain = 2.0)
					slot(d, 18, temp = 36.9, pulse = 78, hr = 78, resp = 18)
					dayItem(d, "2", "1600")
				}
				4 -> {
					slot(d, 6, temp = 36.7, pulse = 74, hr = 74, resp = 18)
					slot(d, 10, temp = 36.9, pulse = 78, hr = 78, resp = 18, sbp = 118, dbp = 72)
					slot(d, 14, temp = 37.1, pulse = 82, hr = 82, resp = 18)
					slot(d, 22, temp = 36.6, pulse = 70, hr = 70, resp = 16)
					dayItem(d, "1/E", "1900", "57.8")
				}
				5 -> {
					slot(d, 10, temp = 38.4, temp2 = 37.5, pulse = 102, hr = 102, resp = 24, pain = 5.0)
					slot(d, 14, temp = 37.8, temp2 = 37.2, pulse = 94, hr = 94, resp = 20, sbp = 126, dbp = 80)
					slot(d, 18, temp = 37.2, pulse = 86, hr = 86, resp = 18)
					dayItem(d, "E/1", "2100")
				}
				else -> {
					slot(d, 6, temp = 36.6, pulse = 72, hr = 72, resp = 18)
					slot(d, 14, temp = 36.8, pulse = 76, hr = 76, resp = 18, sbp = 116, dbp = 70)
					slot(d, 18, temp = 36.7, pulse = 74, hr = 74, resp = 18, pain = 1.0)
					dayItem(d, "1", "1850", "58.1")
				}
			}
			if (pattern != 1) vitalSlots += when (pattern) {
				0 -> 4
				2, 3, 5 -> 3
				else -> 4
			}
		}

		ensureNurseRecordExists(conn)
		val observePool = listOf(
			"神志清楚，呼吸平稳，咳嗽咳痰，痰白易咳出。",
			"体温偏高，遵嘱物理降温后复测下降。",
			"夜间睡眠可，无胸闷气促主诉。",
			"饮食半流，进食可，无恶心呕吐。",
			"活动耐量尚可，床旁活动无不适。",
			"痰量减少，肺部听诊啰音较前减少。",
			"血压平稳，无头晕头痛。",
		)
		val measurePool = listOf(
			"按医嘱吸氧、雾化吸入，指导有效咳嗽排痰。",
			"物理降温、补液，监测体温变化并记录。",
			"协助翻身拍背，保持呼吸道通畅。",
			"健康宣教：低盐饮食、按时服药。",
			"观察输液通畅，无渗漏、无不良反应。",
			"加强口腔护理，鼓励饮水。",
			"按护理级别巡视，床头交接班。",
		)
		// 一天两次：白班（上午）+ 小夜（傍晚）各一条一般护理记录
		val twiceDaily = listOf(
			Triple("DAY", "白班", 10),
			Triple("EVE", "小夜", 18),
		)

		var nurseRecords = 0
		for (d in 0 until days) {
			for ((slotIdx, shiftDef) in twiceDaily.withIndex()) {
			val (shiftCode, shiftName, recHour) = shiftDef
			val recAt = startDate.plusDays(d.toLong()).atTime(recHour, 15 + (d % 3) * 5)
			val recTs = Timestamp.valueOf(recAt)
			val shift = shiftCode to shiftName
			val idx = d * twiceDaily.size + slotIdx
			val temp = 36.6 + (idx % 5) * 0.2
			val pulse = 72 + (idx % 8)
			val details = linkedMapOf(
				"REC_TIME" to cell(recAt.format(dtFmt), recAt.format(dtFmt)),
				"SHIFT" to cell(shift.first, shift.second),
				"TEMP" to cell(String.format("%.1f", temp), String.format("%.1f", temp)),
				"PULSE" to cell(pulse.toString(), pulse.toString()),
				"RESP_RATE" to cell((18 + idx % 3).toString(), (18 + idx % 3).toString()),
				"BP_SYS" to cell((118 + idx % 10).toString(), (118 + idx % 10).toString()),
				"BP_DIA" to cell((72 + idx % 6).toString(), (72 + idx % 6).toString()),
				"SPO2" to cell((96 + idx % 3).toString(), (96 + idx % 3).toString()),
				"CONSCIOUS" to cell("CLEAR", "清楚"),
				"PAIN" to cell((idx % 4).toString(), (idx % 4).toString()),
				"OBSERVE" to cell(observePool[idx % observePool.size], observePool[idx % observePool.size]),
				"MEASURE" to cell(measurePool[idx % measurePool.size], measurePool[idx % measurePool.size]),
			)
			val detailsJson = mapper.writeValueAsString(details)
			val recordId = TimeOrderedUuid.next()
			conn.prepareStatement(
				"""
				INSERT INTO lmn_sheet_record (
					id, sheet_code, patient_id, visit_id, cure_no,
					record_time, submit_time, score, status,
					signer_id, signer_name, sign_time, details_json,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
			).use { ps ->
				var i = 1
				ps.setString(i++, recordId)
				ps.setString(i++, "NURSE_RECORD")
				ps.setString(i++, visit.patientId)
				ps.setString(i++, visit.visitId.toString())
				ps.setString(i++, visit.cureNo)
				ps.setTimestamp(i++, recTs)
				ps.setTimestamp(i++, recTs)
				ps.setBigDecimal(i++, java.math.BigDecimal.ZERO)
				ps.setInt(i++, 2)
				ps.setString(i++, "SEED")
				ps.setString(i++, "seedPatientClinicalDemo")
				ps.setTimestamp(i++, recTs)
				ps.setString(i++, detailsJson)
				ps.setTimestamp(i++, Timestamp.valueOf(now))
				ps.setString(i++, "SEED")
				ps.setString(i, "seedPatientClinicalDemo")
				ps.executeUpdate()
			}
			conn.prepareStatement(
				"""
				INSERT INTO lmn_sheet_record_detail (
					record_id, field_code, mapping_code, value, text, additional_text, score,
					create_time, create_by, create_name
				) VALUES (?,?,NULL,?,?,NULL,0,?,?,?)
				""".trimIndent(),
			).use { ps ->
				for ((code, cell) in details) {
					ps.setString(1, recordId)
					ps.setString(2, code)
					ps.setString(3, cell["value"] as String?)
					ps.setString(4, cell["text"] as String?)
					ps.setTimestamp(5, Timestamp.valueOf(now))
					ps.setString(6, "SEED")
					ps.setString(7, "seedPatientClinicalDemo")
					ps.addBatch()
				}
				ps.executeBatch()
			}
			nurseRecords++
			}
		}

		// 项明细只存值；归属与时点写总表 lmn_vital_record（group_id 关联）
		groupMeta.forEach { (gid, meta) ->
			val (time, kind) = meta
			val items = groupItems[gid].orEmpty()
			if (items.isEmpty()) return@forEach
			val root = mapper.createObjectNode()
			root.put("groupId", gid)
			root.put("kind", kind)
			root.put("visitId", visit.visitId)
			root.put("cureNo", visit.cureNo)
			root.put("patientId", visit.patientId)
			root.put("wardCode", visit.wardCode)
			root.put("recordTime", time.toInstant().toString())
			if (kind == "DAY") {
				root.put("recordDate", time.toLocalDateTime().toLocalDate().toString())
			} else {
				root.putNull("recordDate")
			}
			val arr = root.putArray("items")
			for (item in items) {
				val o = arr.addObject()
				o.put("code", item["code"]?.lowercase())
				o.put("value", item["value"])
				o.put("value1", item["value1"])
				o.put("value2", item["value2"])
				o.put("value3", item["value3"])
				o.put("value4", item["value4"])
				o.put("remark", item["remark"])
			}
			conn.prepareStatement(
				"""
				INSERT INTO lmn_vital_record (
					id, group_id, visit_id, cure_no, patient_id, ward_code,
					record_kind, record_time, record_date, items_json, ca_sign_json,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,NULL,?,?,?)
				""".trimIndent(),
			).use { ps ->
				var i = 1
				ps.setString(i++, TimeOrderedUuid.next())
				ps.setString(i++, gid)
				ps.setLong(i++, visit.visitId)
				ps.setString(i++, visit.cureNo)
				ps.setString(i++, visit.patientId)
				ps.setString(i++, visit.wardCode)
				ps.setString(i++, kind)
				ps.setTimestamp(i++, time)
				ps.setDate(i++, if (kind == "DAY") java.sql.Date.valueOf(time.toLocalDateTime().toLocalDate()) else null)
				ps.setString(i++, mapper.writeValueAsString(root))
				ps.setTimestamp(i++, Timestamp.valueOf(now))
				ps.setString(i++, "SEED")
				ps.setString(i, "seedPatientClinicalDemo")
				ps.executeUpdate()
			}
		}

		conn.commit()
		println("== seedPatientClinicalDemo ok ==")
		println("  patient=${visit.patientName} ward=${visit.wardCode}/${visit.wardName}")
		println("  cureNo=${visit.cureNo} visitId=${visit.visitId}")
		println("  range=$startDate .. $endDate ($days 天)")
		println("  vitals: slots≈$vitalSlots + day items; nurse records=$nurseRecords (NURSE_RECORD)")
		println("  open vitals: /clinical/vitals?cureNo=${visit.cureNo}")
	}
}

private fun prop(key: String, default: String): String =
	System.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
		?: System.getenv("SEED_${key.replace(Regex("([A-Z])"), "_$1").uppercase().removePrefix("_")}")
			?.trim()?.takeIf { it.isNotEmpty() }
		?: default

private fun cell(value: String, text: String): Map<String, Any?> =
	mapOf("value" to value, "text" to text, "score" to BigDecimal.ZERO)

private data class ClinicalVisit(
	val visitId: Long,
	val cureNo: String,
	val patientId: String,
	val patientName: String,
	val wardCode: String,
	val wardName: String,
)

private fun resolveVisit(
	conn: Connection,
	cureOverride: String,
	patientName: String,
	wardCode: String,
	wardName: String,
): ClinicalVisit {
	if (cureOverride.isNotEmpty()) {
		return queryVisit(
			conn,
			"""
			SELECT v.id, v.cure_no, v.patient_id, COALESCE(p.name, '') AS patient_name,
				COALESCE(v.ward_code, '') AS ward_code, COALESCE(v.ward_name, '') AS ward_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			LIMIT 1
			""".trimIndent(),
			cureOverride,
		) ?: error("cureNo=$cureOverride 不存在")
	}
	val sql = buildString {
		append(
			"""
			SELECT v.id, v.cure_no, v.patient_id, COALESCE(p.name, '') AS patient_name,
				COALESCE(v.ward_code, '') AS ward_code, COALESCE(v.ward_name, '') AS ward_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.status = 'IN'
			""".trimIndent(),
		)
		if (patientName.isNotEmpty()) append(" AND p.name = ?")
		if (wardCode.isNotEmpty()) append(" AND v.ward_code = ?")
		if (wardName.isNotEmpty()) append(" AND v.ward_name = ?")
		append(" ORDER BY v.in_time DESC, v.id DESC LIMIT 1")
	}
	val args = buildList {
		if (patientName.isNotEmpty()) add(patientName)
		if (wardCode.isNotEmpty()) add(wardCode)
		if (wardName.isNotEmpty()) add(wardName)
	}
	return queryVisit(conn, sql, *args.toTypedArray())
		?: error(
			"未找到在院病人" +
				(if (patientName.isNotEmpty()) " name=$patientName" else "") +
				(if (wardCode.isNotEmpty()) " wardCode=$wardCode" else "") +
				(if (wardName.isNotEmpty()) " wardName=$wardName" else "") +
				"；请先经 HIS/mock 推入院",
		)
}

private fun queryVisit(conn: Connection, sql: String, vararg args: Any): ClinicalVisit? {
	conn.prepareStatement(sql).use { ps ->
		args.forEachIndexed { i, v -> ps.setObject(i + 1, v) }
		ps.executeQuery().use { rs ->
			if (!rs.next()) return null
			return ClinicalVisit(
				visitId = rs.getLong("id"),
				cureNo = rs.getString("cure_no"),
				patientId = rs.getString("patient_id"),
				patientName = rs.getString("patient_name"),
				wardCode = rs.getString("ward_code"),
				wardName = rs.getString("ward_name"),
			)
		}
	}
}

private fun ensureNurseRecordExists(conn: Connection) {
	conn.prepareStatement(
		"""
		SELECT 1 FROM lmn_sheet
		WHERE code = 'NURSE_RECORD' AND enabled = 1
		LIMIT 1
		""".trimIndent(),
	).use { ps ->
		ps.executeQuery().use { rs ->
			if (!rs.next()) error("未找到启用的一般护理记录单 NURSE_RECORD；请先 restorePlatBaseline / 文书种子")
		}
	}
}

private object SeedPatientClinicalDemo
