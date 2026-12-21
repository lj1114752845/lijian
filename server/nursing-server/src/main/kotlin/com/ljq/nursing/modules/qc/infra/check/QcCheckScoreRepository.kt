package com.ljq.nursing.modules.qc.infra.check

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.qc.infra.QcCheckPlanJdbcRepository
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp

/** 检查条目得分读写（行契约仍在 [QcCheckPlanJdbcRepository]）。 */
@Repository
class QcCheckScoreRepository(
	private val jdbc: JdbcTemplate,
) {
	fun listScores(recordId: Long): List<QcCheckPlanJdbcRepository.ScoreRow> {
		val sql = """
			SELECT id, record_id, item_id, result, score, remark, evidence_forms
			FROM lmn_qc_check_score WHERE record_id = ?
			ORDER BY item_id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapScore(rs) }, recordId)
	}

	fun listScoresByRecordIds(recordIds: Collection<Long>): List<QcCheckPlanJdbcRepository.ScoreRow> {
		val keys = recordIds.distinct()
		if (keys.isEmpty()) return emptyList()
		val placeholders = keys.joinToString(",") { "?" }
		val sql = """
			SELECT id, record_id, item_id, result, score, remark, evidence_forms
			FROM lmn_qc_check_score
			WHERE record_id IN ($placeholders)
			ORDER BY record_id ASC, item_id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapScore(rs) }, *keys.toTypedArray())
	}

	fun findScoreById(id: Long): QcCheckPlanJdbcRepository.ScoreRow? {
		val sql = """
			SELECT id, record_id, item_id, result, score, remark, evidence_forms
			FROM lmn_qc_check_score WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapScore(rs) }, id).firstOrNull()
	}

	fun insertScore(recordId: Long, itemId: Long, evidenceForms: String?, actor: AuditActor): Long {
		return jdbc.insertWithIdentity(
			"""
			INSERT INTO lmn_qc_check_score (
				record_id, item_id, result, score, evidence_forms,
				create_time, create_by, create_name
			) VALUES (?, ?, NULL, 0, ?, ?, ?, ?)
			""".trimIndent(),
		) { ps ->
			ps.setLong(1, recordId)
			ps.setLong(2, itemId)
			ps.setString(3, evidenceForms)
			ps.setTimestamp(4, Timestamp.from(actor.at))
			ps.setString(5, actor.empNo)
			ps.setString(6, actor.name)
		}
	}

	fun updateScore(
		recordId: Long,
		itemId: Long,
		result: String?,
		score: Int,
		remark: String?,
		evidenceForms: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_score
			SET result = ?, score = ?, remark = ?, evidence_forms = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE record_id = ? AND item_id = ?
			""".trimIndent(),
			result,
			score,
			remark,
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			recordId,
			itemId,
		)
	}

	fun saveScoreEvidenceForms(id: Long, evidenceForms: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_qc_check_score
			SET evidence_forms = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			evidenceForms,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun mapScore(rs: ResultSet) = QcCheckPlanJdbcRepository.ScoreRow(
		id = rs.getLong("id"),
		recordId = rs.getLong("record_id"),
		itemId = rs.getLong("item_id"),
		result = rs.getString("result"),
		score = rs.getInt("score"),
		remark = rs.getString("remark"),
		evidenceForms = rs.getString("evidence_forms"),
	)
}