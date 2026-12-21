package com.ljq.nursing.modules.sheetassessment.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class SheetAssessmentJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class RecordRow(
		val id: String,
		val sheetCode: String,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val recordTime: Instant?,
		val submitTime: Instant?,
		val score: BigDecimal,
		val status: Int,
		val signerId: String?,
		val signerName: String?,
		val signTime: Instant?,
		val detailsJson: String?,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
	)

	data class DetailRow(
		val recordId: String,
		val fieldCode: String,
		val mappingCode: String?,
		val value: String?,
		val text: String?,
		val additionalText: String?,
		val score: BigDecimal,
	)

	fun findByCureNo(
		cureNo: String,
		sheetCode: String? = null,
		status: Int? = null,
		from: Instant? = null,
		to: Instant? = null,
		includeDetails: Boolean = false,
	): List<RecordRow> {
		val columns = if (includeDetails) RECORD_OPEN_COLS else RECORD_SUMMARY_COLS
		val sql = StringBuilder(
			"""
			SELECT $columns
			FROM lmn_sheet_record
			WHERE cure_no = ?
			""".trimIndent(),
		)
		val args = mutableListOf<Any>(cureNo)
		if (!sheetCode.isNullOrBlank()) {
			sql.append(" AND sheet_code = ?")
			args.add(sheetCode.trim())
		}
		if (status != null) {
			sql.append(" AND status = ?")
			args.add(status)
		}
		if (from != null) {
			sql.append(" AND record_time >= ?")
			args.add(Timestamp.from(from))
		}
		if (to != null) {
			sql.append(" AND record_time <= ?")
			args.add(Timestamp.from(to))
		}
		sql.append(" ORDER BY create_time DESC, id DESC")
		return jdbc.query(sql.toString(), { rs, _ -> mapRecord(rs, includeDetailsJson = includeDetails) }, *args.toTypedArray())
	}

	/**
	 * 按业务时间窗筛文书行（半开区间 [from, to)）。
	 * 先按 cure_no + sheet_code 走主表索引，再 LEFT JOIN 行时间明细（不按 mapping 扫全库）。
	 * 业务时点 = 项内日期时间；没有则用归档时间 submit_time。
	 */
	/**
	 * 先按 cure_no + sheet_code 走主表索引，再 LEFT JOIN **时间项**明细（field_code，默认 REC_TIME）。
	 * 业务时点 = 项内日期时间；没有则用归档时间 submit_time。
	 * 不按 mapping_code 关联（mapping 取值已清空）。
	 */
	fun findByCureNoBizTimeWindow(
		cureNo: String,
		sheetCode: String,
		fromInclusive: Instant,
		toExclusive: Instant,
		timeFieldCode: String,
		status: Int? = null,
	): List<RecordRow> {
		val timeField = timeFieldCode.trim()
		if (timeField.isEmpty()) {
			throw IllegalArgumentException("timeFieldCode 不能为空")
		}
		val innerAt = """
			COALESCE(
				STR_TO_DATE(TRIM(d_time.value), '%Y-%m-%d %H:%i:%s'),
				STR_TO_DATE(TRIM(d_time.value), '%Y-%m-%d %H:%i'),
				STR_TO_DATE(TRIM(d_time.value), '%Y-%m-%d'),
				r.submit_time
			)
		""".trimIndent()
		val sql = StringBuilder(
			"""
			SELECT $RECORD_SUMMARY_COLS_R
			FROM lmn_sheet_record r
			LEFT JOIN lmn_sheet_record_detail d_time
			  ON d_time.record_id = r.id
			 AND d_time.field_code = ?
			WHERE r.cure_no = ?
			  AND r.sheet_code = ?
			  AND $innerAt >= ?
			  AND $innerAt < ?
			""".trimIndent(),
		)
		val args = mutableListOf<Any>(timeField)
		args.add(cureNo.trim())
		args.add(sheetCode.trim())
		args.add(Timestamp.from(fromInclusive))
		args.add(Timestamp.from(toExclusive))
		if (status != null) {
			sql.append(" AND r.status = ?")
			args.add(status)
		}
		sql.append(" ORDER BY $innerAt ASC, r.id ASC")
		return jdbc.query(sql.toString(), { rs, _ -> mapRecord(rs, includeDetailsJson = false) }, *args.toTypedArray())
	}

	fun findById(id: String): RecordRow? {
		val sql = """
			SELECT $RECORD_OPEN_COLS
			FROM lmn_sheet_record
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRecord(rs, includeDetailsJson = true) }, id).firstOrNull()
	}

	/** 批量按 id 打开记录（含 details_json）；空入参直接空表。 */
	fun findByIds(ids: Collection<String>): List<RecordRow> {
		val distinct = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (distinct.isEmpty()) return emptyList()
		val placeholders = distinct.joinToString(",") { "?" }
		val sql = """
			SELECT $RECORD_OPEN_COLS
			FROM lmn_sheet_record
			WHERE id IN ($placeholders)
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapRecord(rs, includeDetailsJson = true) }, *distinct.toTypedArray())
	}

	/** 最近一次归档（status=2）的 cure+文书快照，供流程步骤完成时抽数。 */
	fun findLatestArchived(cureNo: String, sheetCode: String): RecordRow? {
		val sql = """
			SELECT $RECORD_OPEN_COLS
			FROM lmn_sheet_record
			WHERE cure_no = ? AND sheet_code = ? AND status = 2
			ORDER BY COALESCE(submit_time, record_time, create_time) DESC, id DESC
			LIMIT 1
		""".trimIndent()
		return jdbc.query(
			sql,
			{ rs, _ -> mapRecord(rs, includeDetailsJson = true) },
			cureNo.trim(),
			sheetCode.trim(),
		).firstOrNull()
	}

	fun findDetails(recordId: String): List<DetailRow> {
		val sql = """
			SELECT record_id, field_code, mapping_code, value, text, additional_text, score
			FROM lmn_sheet_record_detail
			WHERE record_id = ?
			ORDER BY field_code
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			DetailRow(
				recordId = rs.getString("record_id"),
				fieldCode = rs.getString("field_code"),
				mappingCode = rs.getString("mapping_code"),
				value = rs.getString("value"),
				text = rs.getString("text"),
				additionalText = rs.getString("additional_text"),
				score = rs.getBigDecimal("score") ?: BigDecimal.ZERO,
			)
		}, recordId)
	}

	fun findDetailsForRecords(recordIds: List<String>): List<DetailRow> {
		if (recordIds.isEmpty()) return emptyList()
		return recordIds.chunked(200).flatMap { chunk ->
			val placeholders = chunk.joinToString(",") { "?" }
			jdbc.query(
				"""
				SELECT record_id, field_code, mapping_code, value, text, additional_text, score
				FROM lmn_sheet_record_detail
				WHERE record_id IN ($placeholders)
				ORDER BY record_id, field_code
				""".trimIndent(),
				{ rs, _ ->
					DetailRow(
						recordId = rs.getString("record_id"),
						fieldCode = rs.getString("field_code"),
						mappingCode = rs.getString("mapping_code"),
						value = rs.getString("value"),
						text = rs.getString("text"),
						additionalText = rs.getString("additional_text"),
						score = rs.getBigDecimal("score") ?: BigDecimal.ZERO,
					)
				},
				*chunk.toTypedArray(),
			)
		}
	}

	fun insertRecord(
		id: String,
		sheetCode: String,
		patientId: String,
		visitId: String?,
		cureNo: String,
		recordTime: Instant?,
		submitTime: Instant?,
		score: BigDecimal,
		status: Int,
		signerId: String?,
		signerName: String?,
		signTime: Instant?,
		detailsJson: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			INSERT INTO lmn_sheet_record (
				id, sheet_code, patient_id, visit_id, cure_no,
				record_time, submit_time, score, status,
				signer_id, signer_name, sign_time, details_json,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			id,
			sheetCode,
			patientId,
			visitId,
			cureNo,
			recordTime?.let { Timestamp.from(it) },
			submitTime?.let { Timestamp.from(it) },
			score,
			status,
			signerId,
			signerName,
			signTime?.let { Timestamp.from(it) },
			detailsJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun updateDraft(
		id: String,
		score: BigDecimal,
		recordTime: Instant?,
		detailsJson: String?,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_sheet_record SET score = ?, record_time = ?, details_json = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 1
			""".trimIndent(),
			score,
			recordTime?.let { Timestamp.from(it) },
			detailsJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	fun archive(
		id: String,
		score: BigDecimal,
		recordTime: Instant?,
		submitTime: Instant,
		signerId: String?,
		signerName: String?,
		signTime: Instant,
		detailsJson: String?,
		actor: AuditActor,
	): Int =
		jdbc.update(
			"""
			UPDATE lmn_sheet_record SET status = 2, score = ?, record_time = ?, submit_time = ?,
				signer_id = ?, signer_name = ?, sign_time = ?, details_json = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 1
			""".trimIndent(),
			score,
			recordTime?.let { Timestamp.from(it) },
			Timestamp.from(submitTime),
			signerId,
			signerName,
			Timestamp.from(signTime),
			detailsJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)

	/** 删除草稿（仅 status=1；归档拒删）。明细 FK ON DELETE CASCADE；返回影响行数供并发冲突判定。 */
	fun deleteDraft(id: String): Int {
		val key = id.trim()
		jdbc.update("DELETE FROM lmn_sheet_record_detail WHERE record_id = ?", key)
		return jdbc.update("DELETE FROM lmn_sheet_record WHERE id = ? AND status = 1", key)
	}

	/** 不良事件打回：已归档文书回到草稿，保留填写内容便于再改。 */
	fun revertArchivedToDraft(id: String, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_sheet_record SET
				status = 1,
				submit_time = NULL, signer_id = NULL, signer_name = NULL, sign_time = NULL,
				ca_sign_json = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 2
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id.trim(),
		)

	/** 明细全量对齐：先删后插 */
	fun replaceDetails(
		recordId: String,
		details: List<DetailWrite>,
		actor: AuditActor,
	) {
		jdbc.update("DELETE FROM lmn_sheet_record_detail WHERE record_id = ?", recordId)
		if (details.isEmpty()) return
		jdbc.batchUpdate(
			"""
			INSERT INTO lmn_sheet_record_detail (
				record_id, field_code, mapping_code, value, text, additional_text, score,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			details.map { d ->
				arrayOf<Any?>(
					recordId,
					d.fieldCode,
					d.mappingCode,
					d.value,
					d.text,
					d.additionalText,
					d.score,
					Timestamp.from(actor.at),
					actor.empNo,
					actor.name,
				)
			},
		)
	}

	data class DetailWrite(
		val fieldCode: String,
		val mappingCode: String?,
		val value: String?,
		val text: String?,
		val additionalText: String?,
		val score: BigDecimal,
	)

	private fun mapRecord(rs: ResultSet, includeDetailsJson: Boolean): RecordRow {
		return RecordRow(
			id = rs.getString("id"),
			sheetCode = rs.getString("sheet_code"),
			patientId = rs.getString("patient_id"),
			visitId = rs.getString("visit_id"),
			cureNo = rs.getString("cure_no"),
			recordTime = rs.getTimestamp("record_time")?.toInstant(),
			submitTime = rs.getTimestamp("submit_time")?.toInstant(),
			score = rs.getBigDecimal("score") ?: BigDecimal.ZERO,
			status = rs.getInt("status"),
			signerId = rs.getString("signer_id"),
			signerName = rs.getString("signer_name"),
			signTime = rs.getTimestamp("sign_time")?.toInstant(),
			detailsJson = if (includeDetailsJson) rs.getString("details_json") else null,
			createTime = AuditTimes.read(rs, rs.findColumn("create_time")),
			createBy = rs.getString("create_by"),
			createName = rs.getString("create_name"),
			updateTime = AuditTimes.read(rs, rs.findColumn("update_time")),
			updateBy = rs.getString("update_by"),
			updateName = rs.getString("update_name"),
		)
	}

	private companion object {
		/** 列表：不带整单快照，避免保存后刷历史拖全量 JSON */
		const val RECORD_SUMMARY_COLS = """
			id, sheet_code, patient_id, visit_id, cure_no,
			record_time, submit_time, score, status,
			signer_id, signer_name, sign_time,
			create_time, create_by, create_name, update_time, update_by, update_name
		"""

		/** 带主表别名 r，避免 JOIN 明细后列名冲突 */
		const val RECORD_SUMMARY_COLS_R = """
			r.id, r.sheet_code, r.patient_id, r.visit_id, r.cure_no,
			r.record_time, r.submit_time, r.score, r.status,
			r.signer_id, r.signer_name, r.sign_time,
			r.create_time, r.create_by, r.create_name, r.update_time, r.update_by, r.update_name
		"""

		/** 打开/回显：主表快照 details_json，不连明细表 */
		const val RECORD_OPEN_COLS = """
			id, sheet_code, patient_id, visit_id, cure_no,
			record_time, submit_time, score, status,
			signer_id, signer_name, sign_time, details_json,
			create_time, create_by, create_name, update_time, update_by, update_name
		"""
	}
}
