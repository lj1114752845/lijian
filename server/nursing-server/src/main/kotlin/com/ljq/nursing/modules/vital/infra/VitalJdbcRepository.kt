package com.ljq.nursing.modules.vital.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.vital.api.dto.TempSheetDayVo
import com.ljq.nursing.modules.vital.api.dto.TempSheetEventVo
import com.ljq.nursing.modules.vital.api.dto.TempSheetHeaderVo
import com.ljq.nursing.modules.vital.api.dto.TempSheetSlotVo
import com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo
import org.springframework.jdbc.core.CallableStatementCallback
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@Repository
class VitalJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

	data class ItemRow(
		val id: String,
		val visitId: Long,
		val cureNo: String,
		val patientId: String,
		val recordTime: Instant,
		val itemCode: String,
		val value: String?,
		val value1: String?,
		val value2: String?,
		val value3: String?,
		val value4: String?,
		val remark: String?,
		val groupId: String?,
		val createTime: Instant?,
		val createName: String?,
		/** 来自总表：SLOT 录入模式 ROUTINE|FREE|H24；DAY 为空 */
		val entryMode: String? = null,
	)

	/** [fromInclusive, toExclusive) */
	fun listItemsInRange(cureNo: String, fromInclusive: Instant, toExclusive: Instant): List<ItemRow> =
		jdbc.query(
			"""
			SELECT i.id, r.visit_id, r.cure_no, r.patient_id, r.record_time, i.item_code,
				i.value, i.value1, i.value2, i.value3, i.value4, i.remark, i.group_id,
				i.create_time, i.create_name, r.entry_mode
			FROM lmn_vital_item i
			INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
			WHERE r.cure_no = ? AND r.record_time >= ? AND r.record_time < ?
			ORDER BY r.record_time ASC, i.item_code ASC, i.id ASC
			""".trimIndent(),
			{ rs, _ -> mapItem(rs) },
			cureNo.trim(),
			Timestamp.from(fromInclusive),
			Timestamp.from(toExclusive),
		)

	fun listItemsByGroupId(cureNo: String, groupId: String): List<ItemRow> =
		jdbc.query(
			"""
			SELECT i.id, r.visit_id, r.cure_no, r.patient_id, r.record_time, i.item_code,
				i.value, i.value1, i.value2, i.value3, i.value4, i.remark, i.group_id,
				i.create_time, i.create_name, r.entry_mode
			FROM lmn_vital_item i
			INNER JOIN lmn_vital_record r ON r.group_id = i.group_id
			WHERE r.cure_no = ? AND i.group_id = ?
			ORDER BY i.item_code ASC, i.id ASC
			""".trimIndent(),
			{ rs, _ -> mapItem(rs) },
			cureNo.trim(),
			groupId.trim(),
		)

	/**
	 * 删除同一逻辑记录（group_id）下的项：先删后插，保证只保留当前版。
	 * [itemCodes] 非空时只删这些 code（日项目只覆盖启用项）。
	 */
	fun deleteItemsByGroupId(
		groupId: String,
		itemCodes: Collection<String> = emptyList(),
	): Int {
		val gid = groupId.trim()
		if (gid.isEmpty()) return 0
		val codes = itemCodes.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
		if (codes.isEmpty()) {
			return jdbc.update(
				"DELETE FROM lmn_vital_item WHERE group_id = ?",
				gid,
			)
		}
		val placeholders = codes.joinToString(",") { "?" }
		val args = ArrayList<Any>(1 + codes.size)
		args += gid
		args.addAll(codes)
		return jdbc.update(
			"""
			DELETE FROM lmn_vital_item
			WHERE group_id = ?
				AND LOWER(item_code) IN ($placeholders)
			""".trimIndent(),
			*args.toTypedArray(),
		)
	}

	fun insertItem(
		groupId: String,
		itemCode: String,
		value: String?,
		value1: String?,
		value2: String?,
		value3: String?,
		value4: String?,
		remark: String?,
		actor: AuditActor,
	): String {
		val id = TimeOrderedUuid.next()
		val gid = groupId.trim()
		require(gid.isNotEmpty()) { "group_id required" }
		jdbc.update(
			"""
			INSERT INTO lmn_vital_item (
				id, group_id, item_code,
				value, value1, value2, value3, value4, remark,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id, gid, itemCode.trim(),
			value, value1, value2, value3, value4, remark,
			Timestamp.from(actor.at), actor.empNo, actor.name,
		)
		return id
	}

	/**
	 * 调用 [usp_temp_sheet_week]：四个结果集 header / days / slots / events。
	 * 契约见 classpath `db/temp-sheet-procedures-mysql.sql`。
	 * slots 按画布坐标 (day_index, slot) 返回该格全部历史组（含空格占位）；
	 * 此处折叠为「每坐标一行展示值 + slotGroupCount」。
	 * 每个结果集须当场读完再 moreResults（否则驱动会关掉未消费的 ResultSet）。
	 */
	fun loadTempSheetWeek(cureNo: String, startDate: LocalDate): TempSheetWeekVo {
		val cure = cureNo.trim()
		return jdbc.execute(
			{ conn: Connection ->
				val cs = conn.prepareCall("{call usp_temp_sheet_week(?,?)}")
				cs.setString(1, cure)
				cs.setDate(2, java.sql.Date.valueOf(startDate))
				cs
			},
			CallableStatementCallback { cs ->
				var hasRs = cs.execute()
				fun nextResultSet(): ResultSet {
					while (true) {
						if (hasRs) {
							val rs = cs.resultSet
							hasRs = false
							return rs
						}
						if (cs.updateCount == -1) {
							error("usp_temp_sheet_week 结果集不足")
						}
						hasRs = cs.moreResults
					}
				}

				val headerRs = nextResultSet()
				if (!headerRs.next()) {
					error("usp_temp_sheet_week 未返回页眉（就诊可能不存在）")
				}
				val header = TempSheetHeaderVo(
					hospitalName = headerRs.getString("hospital_name").orEmpty(),
					title = headerRs.getString("title").orEmpty().ifBlank { "体温单" },
					patientName = headerRs.getString("patient_name").orEmpty(),
					ageText = headerRs.getString("age_text").orEmpty(),
					gender = headerRs.getString("gender").orEmpty(),
					wardName = headerRs.getString("ward_name").orEmpty(),
					bedNo = headerRs.getString("bed_no").orEmpty(),
					inpatientNo = headerRs.getString("inpatient_no").orEmpty(),
				)
				val startEcho = headerRs.getDate("start_date")?.toLocalDate() ?: startDate
				val admitEcho = headerRs.getDate("admit_date")?.toLocalDate()
				val surgeryEcho = headerRs.getDate("surgery_date")?.toLocalDate()
				headerRs.close()
				hasRs = cs.moreResults

				val daysRaw = ArrayList<TempSheetDayVo>()
				val dayRs = nextResultSet()
				while (dayRs.next()) {
					val date = dayRs.getDate("date")?.toLocalDate()?.toString() ?: continue
					daysRaw += TempSheetDayVo(
						date = date,
						hospitalDay = dayRs.intOrNull("hospital_day"),
						postOpDay = dayRs.intOrNull("post_op_day"),
						stool = dayRs.getString("stool"),
						urineVolumeMl = dayRs.getBigDecimal("urine_volume_ml"),
						weightKg = dayRs.getBigDecimal("weight_kg"),
						weightNote = dayRs.getString("weight_note"),
						heightCm = dayRs.getBigDecimal("height_cm"),
						intakeMl = dayRs.getBigDecimal("intake_ml"),
						outputMl = dayRs.getBigDecimal("output_ml"),
						drainageMl = dayRs.getBigDecimal("drainage_ml"),
						allergyDrugs = dayRs.getString("allergy_drugs"),
					)
				}
				dayRs.close()
				hasRs = cs.moreResults

				val slotsByDate = linkedMapOf<String, MutableList<TempSheetSlotVo>>()
				val slotRs = nextResultSet()
				/**
				 * 过程按 create_time DESC 返回同格全部组；每组一行全量返回，
				 * 不再折叠为「每格一条」。recordedAt 供前端按真实时间落点。
				 * slotGroupCount = 同格组数（distinct group_id）。
				 */
				data class SlotRow(
					val date: String,
					val hour: Int,
					val groupId: String,
					val vo: TempSheetSlotVo,
				)
				val rows = ArrayList<SlotRow>()
				val groupIdsByCell = linkedMapOf<String, MutableSet<String>>()
				while (slotRs.next()) {
					val date = slotRs.getDate("date")?.toLocalDate()?.toString() ?: continue
					val hour = slotRs.getInt("hour")
					val groupId = slotRs.getString("group_id")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
					val recordedAt = slotRs.getTimestamp("record_time")
						?.toInstant()
						?.let { LocalDateTime.ofInstant(it, zone).toString() }
						?: continue
					val cellKey = "$date#$hour"
					groupIdsByCell.getOrPut(cellKey) { linkedSetOf() } += groupId
					val vo = TempSheetSlotVo(
						hour = hour,
						recordedAt = recordedAt,
						groupId = groupId,
						status = slotRs.getString("status")?.trim()?.ifBlank { null } ?: "none",
						temperature = slotRs.getBigDecimal("temperature"),
						temperature2 = slotRs.getBigDecimal("temperature2"),
						tempRoute = slotRs.getString("temp_route"),
						pulse = slotRs.intOrNull("pulse"),
						respiration = slotRs.intOrNull("respiration"),
						heartRate = slotRs.intOrNull("heart_rate"),
						painScore = slotRs.getBigDecimal("pain_score"),
						painScoreAfter = slotRs.getBigDecimal("pain_score_after"),
						sbp = slotRs.intOrNull("sbp"),
						dbp = slotRs.intOrNull("dbp"),
					)
					rows += SlotRow(date, hour, groupId, vo)
				}
				slotRs.close()
				hasRs = cs.moreResults

				for (row in rows) {
					val count = groupIdsByCell["${row.date}#${row.hour}"]?.size ?: 0
					slotsByDate.getOrPut(row.date) { ArrayList() }.add(
						row.vo.copy(slotGroupCount = count),
					)
				}
				val events = ArrayList<TempSheetEventVo>()
				val eventRs = nextResultSet()
				while (eventRs.next()) {
					val text = eventRs.getString("text")?.trim().orEmpty()
					if (text.isEmpty()) continue
					val date = eventRs.getDate("date")?.toLocalDate()?.toString() ?: continue
					events += TempSheetEventVo(
						date = date,
						hour = eventRs.getInt("hour"),
						text = text,
						recordedAt = eventRs.getTimestamp("record_time")
							?.toInstant()
							?.let { LocalDateTime.ofInstant(it, zone).toString() },
					)
				}
				eventRs.close()

				val days = daysRaw.map { d ->
					d.copy(slots = slotsByDate[d.date].orEmpty())
				}

				val pageIndex =
					if (admitEcho != null) {
						val days = java.time.temporal.ChronoUnit.DAYS.between(admitEcho, startEcho).toInt()
						(days / 7).coerceAtLeast(0)
					} else {
						0
					}

				TempSheetWeekVo(
					header = header,
					days = days,
					events = events,
					weekStart = startEcho.toString(),
					admitDate = admitEcho?.toString().orEmpty(),
					surgeryDate = surgeryEcho?.toString().orEmpty(),
					pageIndex = pageIndex,
				)
			},
		)
	}

	private fun ResultSet.intOrNull(column: String): Int? {
		val v = getObject(column) ?: return null
		return when (v) {
			is Number -> v.toInt()
			else -> null
		}
	}

	private fun mapItem(rs: ResultSet) = ItemRow(
		id = rs.getString("id"),
		visitId = rs.getLong("visit_id"),
		cureNo = rs.getString("cure_no"),
		patientId = rs.getString("patient_id"),
		recordTime = rs.getTimestamp("record_time").toInstant(),
		itemCode = rs.getString("item_code"),
		value = rs.getString("value"),
		value1 = rs.getString("value1"),
		value2 = rs.getString("value2"),
		value3 = rs.getString("value3"),
		value4 = rs.getString("value4"),
		remark = rs.getString("remark"),
		groupId = rs.getString("group_id"),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		createName = rs.getString("create_name"),
		entryMode = rs.getString("entry_mode"),
	)
}
