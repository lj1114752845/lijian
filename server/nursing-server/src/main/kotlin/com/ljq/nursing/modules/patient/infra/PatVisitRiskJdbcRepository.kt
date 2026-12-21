package com.ljq.nursing.modules.patient.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/** 就诊风险标明细 + 床卡 risk_tags 快照刷新 */
@Repository
class PatVisitRiskJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class RiskRow(
		val tagCode: String,
		val tagName: String?,
		val source: String?,
	)

	fun findVisitIdByCureNo(cureNo: String): Long? {
		val sql = "SELECT id FROM lmn_visit WHERE cure_no = ?"
		return jdbc.query(sql, { rs, _ -> rs.getLong("id") }, cureNo.trim()).firstOrNull()
	}

	/** 就诊号 → 患者号；无就诊返回 null。 */
	fun findPatientIdByCureNo(cureNo: String): String? {
		val sql = "SELECT patient_id FROM lmn_visit WHERE cure_no = ?"
		return jdbc.query(sql, { rs, _ -> rs.getString("patient_id") }, cureNo.trim())
			.firstOrNull()
			?.trim()
			?.takeIf { it.isNotEmpty() }
	}

	fun findWardCodeByCureNo(cureNo: String): String? {
		val sql = "SELECT ward_code FROM lmn_visit WHERE cure_no = ?"
		return jdbc.query(sql, { rs, _ -> rs.getString("ward_code") }, cureNo.trim())
			.firstOrNull()
			?.trim()
			?.takeIf { it.isNotEmpty() }
	}

	fun listByVisitId(visitId: Long): List<RiskRow> {
		val sql = """
			SELECT tag_code, tag_name, source FROM lmn_visit_risk
			WHERE visit_id = ? ORDER BY id ASC
		""".trimIndent()
		return jdbc.query(sql, { rs, _ ->
			RiskRow(
				tagCode = rs.getString("tag_code"),
				tagName = rs.getString("tag_name"),
				source = rs.getString("source"),
			)
		}, visitId)
	}

	/** 有则更新名称/来源，无则插入 */
	fun upsert(visitId: Long, tagCode: String, tagName: String, source: String, actor: AuditActor) {
		val updated = jdbc.update(
			"""
			UPDATE lmn_visit_risk SET tag_name = ?, source = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE visit_id = ? AND tag_code = ?
			""".trimIndent(),
			tagName,
			source,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			visitId,
			tagCode,
		)
		if (updated > 0) return
		jdbc.update(
			"""
			INSERT INTO lmn_visit_risk (
				visit_id, tag_code, tag_name, source,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			visitId,
			tagCode,
			tagName,
			source,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	/** 仅删除指定来源的标签（避免误删 HIS/手工） */
	fun deleteByVisitTagSource(visitId: Long, tagCode: String, source: String) {
		jdbc.update(
			"DELETE FROM lmn_visit_risk WHERE visit_id = ? AND tag_code = ? AND source = ?",
			visitId,
			tagCode,
			source,
		)
	}

	/** 按明细重算床卡快照（逗号拼接 tag_name，空名用 tag_code） */
	fun refreshVisitRiskTagsSnapshot(visitId: Long) {
		val names = listByVisitId(visitId).mapNotNull { r ->
			r.tagName?.trim()?.ifBlank { null } ?: r.tagCode.trim().ifBlank { null }
		}
		val snapshot = names.joinToString(",").ifBlank { null }
		jdbc.update("UPDATE lmn_visit SET risk_tags = ? WHERE id = ?", snapshot, visitId)
	}
}
