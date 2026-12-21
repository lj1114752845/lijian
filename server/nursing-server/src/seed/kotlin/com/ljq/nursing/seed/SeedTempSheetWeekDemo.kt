package com.ljq.nursing.seed

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.ljq.nursing.common.id.TimeOrderedUuid
import java.sql.Connection
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 给当前在院病人灌一周体温单演示数据（覆盖多种体征/日项/异常态）。
 *
 * 默认周起始：2026-09-24；可用 `-DcureNo=ZY…` 指定病人。
 * 运行：`gradlew seedTempSheetWeekDemo`
 */
fun main() {
	val zone = ZoneId.of("Asia/Shanghai")
	val weekStart = LocalDate.parse(
		System.getProperty("weekStart")?.trim()?.takeIf { it.isNotEmpty() } ?: "2026-09-24",
	)
	val cureOverride = System.getProperty("cureNo")?.trim().orEmpty()
	val mapper = jacksonObjectMapper()

	SeedDb.open(SeedTempSheetWeekDemo::class.java).use { conn ->
		conn.autoCommit = false
		val visit = resolveVisit(conn, cureOverride)
		val admitAt = LocalDateTime.of(weekStart.year, weekStart.month, weekStart.dayOfMonth, 14, 15)

		conn.prepareStatement(
			"""
			UPDATE lmn_visit SET
				in_time = ?, ward_in_time = COALESCE(ward_in_time, ?),
				status = 'IN', update_time = ?, update_by = 'SEED', update_name = 'seedTempSheetWeekDemo'
			WHERE id = ?
			""".trimIndent(),
		).use { ps ->
			val ts = Timestamp.valueOf(admitAt)
			ps.setTimestamp(1, ts)
			ps.setTimestamp(2, ts)
			ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now(zone)))
			ps.setLong(4, visit.visitId)
			ps.executeUpdate()
		}

		val from = Timestamp.valueOf(weekStart.atStartOfDay())
		val to = Timestamp.valueOf(weekStart.plusDays(7).atStartOfDay())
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

		val hours = listOf(2, 6, 10, 14, 18, 22)
		fun at(dayOffset: Int, hour: Int, minute: Int = 0): Timestamp =
			Timestamp.valueOf(weekStart.plusDays(dayOffset.toLong()).atTime(hour, minute))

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
				ps.setTimestamp(i++, Timestamp.valueOf(LocalDateTime.now(zone)))
				ps.setString(i++, "SEED")
				ps.setString(i, "seedTempSheetWeekDemo")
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
			painAfter: Double? = null,
			status: String? = null,
		) {
			val t = at(day, hour)
			val gid = TimeOrderedUuid.next()
			if (!status.isNullOrBlank() && status != "none") {
				put(t, "status", status, groupId = gid)
				return
			}
			if (temp != null || temp2 != null) {
				put(
					t,
					"temp",
					temp?.toString(),
					temp2?.toString(),
					route,
					groupId = gid,
				)
			}
			put(t, "pulse", pulse?.toString(), groupId = gid)
			put(t, "hr", hr?.toString(), groupId = gid)
			put(t, "resp", resp?.toString(), groupId = gid)
			if (sbp != null || dbp != null) put(t, "bp", sbp?.toString(), dbp?.toString(), groupId = gid)
			if (pain != null || painAfter != null) {
				put(t, "pain", pain?.toString(), painAfter?.toString(), groupId = gid)
			}
		}

		fun dayItem(
			day: Int,
			stool: String? = null,
			urineMl: String? = null,
			weight: String? = null,
			weightNote: String? = null,
			height: String? = null,
			allergy: String? = null,
		) {
			val t = at(day, 0)
			val gid = TimeOrderedUuid.next()
			put(t, "stool", stool, groupId = gid)
			put(t, "urine", urineMl, groupId = gid)
			put(t, "weight", weight, weightNote, groupId = gid)
			put(t, "height", height, groupId = gid)
			put(t, "allergy", allergy, groupId = gid)
		}

		// —— Day0 9/24 入院：午后起测；发热+降温复测；口/腋/肛途径 ——
		slot(0, 14, temp = 37.8, pulse = 92, hr = 92, resp = 20, route = "oral", pain = 4.0)
		slot(0, 18, temp = 38.6, temp2 = 37.5, pulse = 104, hr = 104, resp = 22, route = "axillary", pain = 3.0, sbp = 128, dbp = 82)
		slot(0, 22, temp = 37.4, pulse = 88, hr = 88, resp = 18, route = "rectal")
		dayItem(
			0,
			stool = "1",
			urineMl = "1800",
			weight = "65.5",
			height = "172",
			allergy = "青霉素",
		)
		put(at(0, 14, 15), "event", "入院")

		// —— Day1 9/25：全时点趋稳；血压/疼痛；灌肠大便 ——
		hours.forEachIndexed { i, h ->
			val temp = 37.2 - i * 0.08
			slot(
				1, h,
				temp = temp,
				pulse = 84 - i,
				hr = 84 - i,
				resp = 18,
				route = if (i % 2 == 0) "axillary" else "oral",
				pain = if (i == 2) 5.0 else if (i == 3) 2.0 else null,
				painAfter = if (i == 2) 2.0 else null,
				sbp = if (i == 2) 132 else null,
				dbp = if (i == 2) 86 else null,
			)
		}
		dayItem(1, stool = "1/E", urineMl = "2100", weight = "65.0")

		// —— Day2 9/26：低体温 + 不升/拒测/外出/测不出；手术日由下方 lmn_surgery 台账推算 ——
		slot(2, 2, temp = 34.5, pulse = 66, hr = 66, resp = 16, route = "axillary")
		slot(2, 6, temp = 36.2, pulse = 70, hr = 70, resp = 18)
		slot(2, 10, status = "not_rising")
		slot(2, 14, status = "refused")
		slot(2, 18, status = "out")
		slot(2, 22, status = "unmeasurable")
		dayItem(2, stool = "0", urineMl = "900", weight = "64.8", weightNote = "卧床")
		put(at(2, 9, 30), "event", "手术")

		// —— Day3 9/27：脉搏短绌（心率>脉率）——
		slot(3, 2, temp = 36.8, pulse = 76, hr = 76, resp = 18)
		slot(3, 6, temp = 37.0, pulse = 80, hr = 80, resp = 18)
		slot(3, 10, temp = 37.4, pulse = 88, hr = 112, resp = 20, pain = 6.0, sbp = 118, dbp = 74)
		slot(3, 14, temp = 37.6, pulse = 90, hr = 120, resp = 22, pain = 4.0)
		slot(3, 18, temp = 37.2, pulse = 84, hr = 108, resp = 20)
		slot(3, 22, temp = 36.9, pulse = 78, hr = 78, resp = 18)
		dayItem(3, stool = "2", urineMl = "1600")

		// —— Day4 9/28：短绌延续后恢复；高痛后缓解 ——
		slot(4, 2, temp = 37.0, pulse = 82, hr = 104, resp = 20)
		slot(4, 6, temp = 37.2, pulse = 86, hr = 110, resp = 20, pain = 7.0, painAfter = 3.0)
		slot(4, 10, temp = 37.5, pulse = 92, hr = 118, resp = 22, sbp = 142, dbp = 90)
		slot(4, 14, temp = 37.1, pulse = 84, hr = 84, resp = 18, pain = 2.0)
		slot(4, 18, temp = 36.8, pulse = 76, hr = 76, resp = 18)
		slot(4, 22, temp = 36.7, pulse = 74, hr = 74, resp = 18)
		dayItem(4, stool = "※", urineMl = "1200", weight = "64.2", weightNote = "卧床")

		// —— Day5 9/29：再次高热降温；过敏药；灌肠后大便 ——
		slot(5, 2, temp = 36.9, pulse = 78, hr = 78, resp = 18)
		slot(5, 6, temp = 37.3, pulse = 86, hr = 86, resp = 20, route = "oral")
		slot(5, 10, temp = 38.8, temp2 = 37.6, pulse = 108, hr = 108, resp = 24, route = "axillary", pain = 5.0)
		slot(5, 14, temp = 38.2, temp2 = 37.2, pulse = 100, hr = 100, resp = 22, sbp = 126, dbp = 80)
		slot(5, 18, temp = 37.5, pulse = 90, hr = 90, resp = 20)
		slot(5, 22, temp = 37.0, pulse = 82, hr = 82, resp = 18, route = "rectal")
		dayItem(5, stool = "E/1", urineMl = "2000", allergy = "青霉素,头孢")

		// —— Day6 9/30：恢复常态；留一空时点（10 点不填）——
		slot(6, 2, temp = 36.6, pulse = 72, hr = 72, resp = 18)
		slot(6, 6, temp = 36.7, pulse = 74, hr = 74, resp = 18)
		// 10 点故意留空
		slot(6, 14, temp = 36.8, pulse = 76, hr = 76, resp = 18, sbp = 120, dbp = 76)
		slot(6, 18, temp = 36.7, pulse = 74, hr = 74, resp = 18, pain = 1.0)
		slot(6, 22, temp = 36.6, pulse = 72, hr = 72, resp = 18)
		dayItem(6, stool = "1", urineMl = "1900", weight = "64.5")

		// 手术日：9/26 计划手术 → 体温单手术日/术后日数由 lmn_surgery 台账推算（usp_temp_sheet_week）
		val surgeryAt = at(2, 9, 30)
		conn.prepareStatement(
			"DELETE FROM lmn_nurse_task WHERE cure_no = ? AND source_type = 'SURGERY' AND source_ref_id LIKE ?",
		).use { ps ->
			ps.setString(1, visit.cureNo)
			ps.setString(2, "%:SEED-TEMP-SUR-%")
			ps.executeUpdate()
		}
		conn.prepareStatement(
			"DELETE FROM lmn_surgery WHERE cure_no = ? AND his_surgery_id = ?",
		).use { ps ->
			ps.setString(1, visit.cureNo)
			ps.setString(2, "SEED-TEMP-SUR-1")
			ps.executeUpdate()
		}
		val nowTs = Timestamp.valueOf(LocalDateTime.now(zone))
		conn.prepareStatement(
			"""
			INSERT INTO lmn_surgery (
				his_surgery_id, cure_no, patient_id, visit_id, ward_code, surgery_name,
				scheduled_time, status, source_event,
				first_received_at, last_received_at, create_time, create_by, create_name
			) VALUES (?,?,?,?,NULL,?,?, -1, 'SURGERY_SCHEDULED', ?,?,?, 'SEED','seedTempSheetWeekDemo')
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, "SEED-TEMP-SUR-1")
			ps.setString(2, visit.cureNo)
			ps.setString(3, visit.patientId)
			ps.setLong(4, visit.visitId)
			ps.setString(5, "演示手术")
			ps.setTimestamp(6, surgeryAt)
			ps.setTimestamp(7, nowTs)
			ps.setTimestamp(8, nowTs)
			ps.setTimestamp(9, nowTs)
			ps.executeUpdate()
		}
		// 术前任务投影已退役（his_surgery 进废弃清单）：手术只留台账，交班手术重点读 lmn_surgery；
		// 术前动作演示由规则 HIS_SURGERY_PRE_OP → PRE_OP_CARE 护理包派生。

		// 出入量演示（周汇总若布局有底栏会显示）
		put(at(1, 12), "io", "1500", "IN", remark = "静脉+口服")
		put(at(1, 12, 1), "io", "1100", "OUT", remark = "尿+引流")
		put(at(3, 12), "io", "2200", "IN")
		put(at(3, 12, 1), "io", "1800", "OUT")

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
			root.putNull("wardCode")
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
				) VALUES (?,?,?,?,?,NULL,?,?,?,?,NULL,?,?,?)
				""".trimIndent(),
			).use { ps ->
				var i = 1
				ps.setString(i++, TimeOrderedUuid.next())
				ps.setString(i++, gid)
				ps.setLong(i++, visit.visitId)
				ps.setString(i++, visit.cureNo)
				ps.setString(i++, visit.patientId)
				ps.setString(i++, kind)
				ps.setTimestamp(i++, time)
				ps.setDate(i++, if (kind == "DAY") java.sql.Date.valueOf(time.toLocalDateTime().toLocalDate()) else null)
				ps.setString(i++, mapper.writeValueAsString(root))
				ps.setTimestamp(i++, Timestamp.valueOf(LocalDateTime.now(zone)))
				ps.setString(i++, "SEED")
				ps.setString(i, "seedTempSheetWeekDemo")
				ps.executeUpdate()
			}
		}

		conn.commit()
		println("== seedTempSheetWeekDemo ok ==")
		println("  cureNo=${visit.cureNo}")
		println("  patientId=${visit.patientId} name=${visit.patientName}")
		println("  weekStart=$weekStart (admit $admitAt)")
		println("  open: /clinical/vitals?cureNo=${visit.cureNo} 周起始选 $weekStart")
	}
}

private data class VisitRow(
	val visitId: Long,
	val cureNo: String,
	val patientId: String,
	val patientName: String,
)

private fun resolveVisit(conn: Connection, cureOverride: String): VisitRow {
	if (cureOverride.isNotEmpty()) {
		conn.prepareStatement(
			"""
			SELECT v.id, v.cure_no, v.patient_id, COALESCE(p.name, '') AS patient_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.cure_no = ?
			LIMIT 1
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, cureOverride)
			ps.executeQuery().use { rs ->
				if (!rs.next()) error("cureNo=$cureOverride 不存在")
				return VisitRow(
					rs.getLong("id"),
					rs.getString("cure_no"),
					rs.getString("patient_id"),
					rs.getString("patient_name"),
				)
			}
		}
	}
	conn.createStatement().use { st ->
		st.executeQuery(
			"""
			SELECT v.id, v.cure_no, v.patient_id, COALESCE(p.name, '') AS patient_name
			FROM lmn_visit v
			LEFT JOIN lmn_patient p ON p.patient_id = v.patient_id
			WHERE v.status = 'IN'
			ORDER BY v.in_time DESC, v.id DESC
			LIMIT 1
			""".trimIndent(),
		).use { rs ->
			if (!rs.next()) error("没有在院就诊；请先经 HIS/mock 推入院")
			return VisitRow(
				rs.getLong("id"),
				rs.getString("cure_no"),
				rs.getString("patient_id"),
				rs.getString("patient_name"),
			)
		}
	}
}

private object SeedTempSheetWeekDemo
