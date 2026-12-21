package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.transfusion.application.TransfusionStatuses
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class TransfusionJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class TransfusionRow(
		val id: String,
		val transfusionNo: String,
		val requestNo: String?,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val bedNo: String?,
		val patientName: String?,
		val sex: String?,
		val ageText: String?,
		val productSummary: String?,
		val totalVolume: String?,
		val status: String,
		val category: String,
		val flowVersion: Int,
		val startedAt: Instant?,
		val endedAt: Instant?,
		val reactionFlag: Int,
		val source: String,
		val extJson: String?,
	)

	data class Insert(
		val requestNo: String?,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val bedNo: String?,
		val patientName: String?,
		val sex: String?,
		val ageText: String?,
		val productSummary: String?,
		val totalVolume: String?,
		val status: String = TransfusionStatuses.ISSUED,
		val category: String = "BLOOD",
		val flowVersion: Int = 1,
		val source: String = "HIS",
		val extJson: String? = null,
	)

	private val cols = """
		id, transfusion_no, request_no, cure_no, patient_id, visit_id, ward_code, bed_no,
		patient_name, sex, age_text, product_summary, total_volume, status, category, flow_version,
		started_at, ended_at, reaction_flag, source, ext_json
	""".trimIndent()

	fun findById(id: String): TransfusionRow? =
		jdbc.query("SELECT $cols FROM lmn_blood_transfusion WHERE id = ?", { rs, _ -> map(rs) }, id.trim())
			.firstOrNull()

	fun findActiveByCure(cureNo: String, requestNo: String?): TransfusionRow? {
		val args = mutableListOf<Any>(cureNo.trim())
		val sql = StringBuilder(
			"SELECT $cols FROM lmn_blood_transfusion WHERE cure_no = ? AND status IN ('ISSUED','RECEIVED','INFUSING')",
		)
		val req = requestNo?.trim()?.takeIf { it.isNotEmpty() }
		if (req != null) {
			sql.append(" AND request_no = ?")
			args.add(req)
		}
		sql.append(" ORDER BY create_time DESC LIMIT 1")
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray()).firstOrNull()
	}

	fun insert(row: Insert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_blood_transfusion (
				id, transfusion_no, request_no, cure_no, patient_id, visit_id, ward_code, bed_no,
				patient_name, sex, age_text, product_summary, total_volume, status, category, flow_version,
				reaction_flag, source, ext_json, create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0,?,?,?,?,?)
			""".trimIndent(),
			id,
			"BT-$id",
			row.requestNo?.trim()?.takeIf { it.isNotEmpty() },
			row.cureNo.trim(),
			row.patientId.trim(),
			row.visitId?.trim()?.takeIf { it.isNotEmpty() },
			row.wardCode?.trim()?.takeIf { it.isNotEmpty() },
			row.bedNo?.trim()?.takeIf { it.isNotEmpty() },
			row.patientName?.trim()?.takeIf { it.isNotEmpty() },
			row.sex?.trim()?.takeIf { it.isNotEmpty() },
			row.ageText?.trim()?.takeIf { it.isNotEmpty() },
			row.productSummary?.trim()?.takeIf { it.isNotEmpty() },
			row.totalVolume?.trim()?.takeIf { it.isNotEmpty() },
			row.status,
			row.category,
			row.flowVersion,
			row.source,
			row.extJson,
			now,
			actor.empNo,
			actor.name,
		)
		return id
	}

	fun updateProductSummary(id: String, productSummary: String?, totalVolume: String?, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_blood_transfusion SET
				product_summary = COALESCE(?, product_summary),
				total_volume = COALESCE(?, total_volume),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			productSummary?.trim()?.takeIf { it.isNotEmpty() },
			totalVolume?.trim()?.takeIf { it.isNotEmpty() },
			now, actor.empNo, actor.name, id.trim(),
		)
	}

	fun markStarted(id: String, at: Instant, actor: AuditActor): Int {
		val ts = Timestamp.from(at)
		return jdbc.update(
			"""
			UPDATE lmn_blood_transfusion SET
				status = 'INFUSING', started_at = COALESCE(started_at, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN ('ISSUED','RECEIVED')
			""".trimIndent(),
			ts, Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)
	}

	/** 多袋病例：全部袋核收后由 ISSUED 进入 RECEIVED；已在输注中则不回退。 */
	fun markReceived(id: String, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_transfusion SET status = 'RECEIVED', update_time = ?, update_by = ?, update_name = ? WHERE id = ? AND status = 'ISSUED'",
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/** 执行中作废：HIS 停/作废医嘱或执行单时终止正在输注的病例。 */
	fun markVoided(id: String, at: Instant, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_transfusion SET status = 'VOIDED', ended_at = COALESCE(ended_at, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN ('ISSUED','RECEIVED','INFUSING')
			""".trimIndent(),
			Timestamp.from(at), Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/** 取消：仅未开始的病例可取消，避免把已结束/已完成的病例回退。 */
	fun markCancelled(id: String, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_transfusion SET status = 'CANCELLED', update_time = ?, update_by = ?, update_name = ? WHERE id = ? AND status IN ('ISSUED','RECEIVED')",
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markEnded(id: String, at: Instant, actor: AuditActor): Int {
		val ts = Timestamp.from(at)
		return jdbc.update(
			"""
			UPDATE lmn_blood_transfusion SET
				status = 'ENDED', ended_at = COALESCE(ended_at, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = 'INFUSING'
			""".trimIndent(),
			ts, Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)
	}

	fun markCompleted(id: String, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_transfusion SET status = 'COMPLETED', update_time = ?, update_by = ?, update_name = ?" +
				" WHERE id = ? AND status IN ('ISSUED','RECEIVED','INFUSING','ENDED','REACTION','COMPLETED')",
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markReaction(id: String, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_transfusion SET reaction_flag = 1," +
				" status = CASE WHEN status IN ('ENDED','COMPLETED') THEN 'REACTION' ELSE status END," +
				" update_time = ?, update_by = ?, update_name = ? WHERE id = ? AND reaction_flag = 0",
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun listByWard(wardKeys: Collection<String>, status: String?, limit: Int = 200): List<TransfusionRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val args = mutableListOf<Any>()
		val ph = keys.joinToString(",") { "?" }
		args.addAll(keys)
		// 转科改造（方案B）：按病人当前就诊病区过滤；保持原「不限在院」语义。
		val sql = StringBuilder(
			"SELECT $cols FROM lmn_blood_transfusion t WHERE EXISTS (" +
				" SELECT 1 FROM lmn_visit v" +
				" WHERE v.cure_no = t.cure_no COLLATE utf8mb4_unicode_ci" +
				" AND v.ward_code IN ($ph))",
		)
		status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			sql.append(" AND status = ?")
			args.add(it.uppercase())
		}
		sql.append(" ORDER BY create_time DESC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	fun listByCure(cureNo: String, status: String?, limit: Int = 100): List<TransfusionRow> {
		val args = mutableListOf<Any>(cureNo.trim())
		val sql = StringBuilder("SELECT $cols FROM lmn_blood_transfusion WHERE cure_no = ?")
		status?.trim()?.takeIf { it.isNotEmpty() }?.let {
			sql.append(" AND status = ?")
			args.add(it.uppercase())
		}
		sql.append(" ORDER BY create_time DESC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	private fun map(rs: ResultSet): TransfusionRow =
		TransfusionRow(
			id = rs.getString("id"),
			transfusionNo = rs.getString("transfusion_no"),
			requestNo = rs.getString("request_no"),
			cureNo = rs.getString("cure_no"),
			patientId = rs.getString("patient_id"),
			visitId = rs.getString("visit_id"),
			wardCode = rs.getString("ward_code"),
			bedNo = rs.getString("bed_no"),
			patientName = rs.getString("patient_name"),
			sex = rs.getString("sex"),
			ageText = rs.getString("age_text"),
			productSummary = rs.getString("product_summary"),
			totalVolume = rs.getString("total_volume"),
			status = rs.getString("status"),
			category = rs.getString("category"),
			flowVersion = rs.getInt("flow_version"),
			startedAt = rs.getTimestamp("started_at")?.toInstant(),
			endedAt = rs.getTimestamp("ended_at")?.toInstant(),
			reactionFlag = rs.getInt("reaction_flag"),
			source = rs.getString("source"),
			extJson = rs.getString("ext_json"),
		)
}
