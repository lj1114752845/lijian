package com.ljq.nursing.modules.handover.infra

import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.LocalDateTime

@Repository
class HandPatientModelJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class ModelRow(
		val code: String,
		val name: String,
		val fieldsJson: String,
		val defaultJson: String?,
	)

	data class RuleRow(
		val modelCode: String,
		val priority: Int,
		val matchJson: String,
		val wardCode: String,
	)

	data class ModelManageRow(
		val id: Long,
		val code: String,
		val name: String,
		val fieldsJson: String,
		val defaultJson: String?,
		val sortOrder: Int,
		val enabled: Int,
	)

	data class RuleManageRow(
		val id: Long,
		val modelCode: String,
		val priority: Int,
		val matchJson: String,
		val wardCode: String,
		val enabled: Int,
	)

	fun findEnabledModels(): Map<String, ModelRow> {
		val sql = """
			SELECT code, name, fields_json, default_json
			FROM lmn_hand_patient_model
			WHERE enabled = 1
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql) { rs, _ ->
			ModelRow(
				code = rs.getString("code") ?: "",
				name = rs.getString("name") ?: "",
				fieldsJson = rs.getString("fields_json") ?: "[]",
				defaultJson = rs.getString("default_json"),
			)
		}.associateBy { it.code }
	}

	/**
	 * 全院（ward_code 空）+ 指定病区编码规则，按 priority 降序。
	 */
	fun findEnabledRules(wardCodes: List<String>): List<RuleRow> {
		val codes = wardCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		val sql = if (codes.isEmpty()) {
			"""
			SELECT model_code, priority, match_json, ward_code
			FROM lmn_hand_patient_model_rule
			WHERE enabled = 1 AND ward_code = ''
			ORDER BY priority DESC, id
			""".trimIndent()
		} else {
			val placeholders = codes.joinToString(",") { "?" }
			"""
			SELECT model_code, priority, match_json, ward_code
			FROM lmn_hand_patient_model_rule
			WHERE enabled = 1 AND (ward_code = '' OR ward_code IN ($placeholders))
			ORDER BY priority DESC, id
			""".trimIndent()
		}
		val args = if (codes.isEmpty()) emptyArray<Any>() else codes.toTypedArray()
		return jdbc.query(sql, { rs, _ ->
			RuleRow(
				modelCode = rs.getString("model_code") ?: "",
				priority = rs.getInt("priority"),
				matchJson = rs.getString("match_json") ?: "true",
				wardCode = rs.getString("ward_code") ?: "",
			)
		}, *args)
	}

	fun findAllModels(): List<ModelManageRow> {
		return jdbc.query(
			"""
			SELECT id, code, name, fields_json, default_json, sort_order, enabled
			FROM lmn_hand_patient_model
			ORDER BY sort_order, id
			""".trimIndent(),
		) { rs, _ -> mapModelManage(rs) }
	}

	fun findModelById(id: Long): ModelManageRow? {
		return jdbc.query(
			"""
			SELECT id, code, name, fields_json, default_json, sort_order, enabled
			FROM lmn_hand_patient_model WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapModelManage(rs) },
			id,
		).firstOrNull()
	}

	fun findModelByCode(code: String): ModelManageRow? {
		return jdbc.query(
			"""
			SELECT id, code, name, fields_json, default_json, sort_order, enabled
			FROM lmn_hand_patient_model WHERE code = ?
			""".trimIndent(),
			{ rs, _ -> mapModelManage(rs) },
			code,
		).firstOrNull()
	}

	fun insertModel(
		code: String,
		name: String,
		fieldsJson: String,
		defaultJson: String?,
		sortOrder: Int,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_hand_patient_model (
				code, name, fields_json, default_json, sort_order, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, code)
			ps.setString(2, name)
			ps.setString(3, fieldsJson)
			if (defaultJson == null) ps.setNull(4, java.sql.Types.LONGVARCHAR) else ps.setString(4, defaultJson)
			ps.setInt(5, sortOrder)
			ps.setInt(6, enabled)
			ps.setTimestamp(7, Timestamp.valueOf(now))
			ps.setString(8, operatorEmp)
			ps.setString(9, operatorName)
		}
	}

	fun updateModel(
		id: Long,
		name: String,
		fieldsJson: String,
		defaultJson: String?,
		sortOrder: Int,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_patient_model SET
				name = ?, fields_json = ?, default_json = ?, sort_order = ?, enabled = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			name,
			fieldsJson,
			defaultJson,
			sortOrder,
			enabled,
			Timestamp.valueOf(now),
			operatorEmp,
			operatorName,
			id,
		)
	}

	fun deleteModel(id: Long): Int =
		jdbc.update("DELETE FROM lmn_hand_patient_model WHERE id = ?", id)

	fun findAllRules(wardCode: String? = null): List<RuleManageRow> {
		val filter = wardCode?.trim()
		return if (filter.isNullOrEmpty()) {
			jdbc.query(
				"""
				SELECT id, model_code, priority, match_json, ward_code, enabled
				FROM lmn_hand_patient_model_rule
				ORDER BY ward_code, priority DESC, id
				""".trimIndent(),
			) { rs, _ -> mapRuleManage(rs) }
		} else {
			jdbc.query(
				"""
				SELECT id, model_code, priority, match_json, ward_code, enabled
				FROM lmn_hand_patient_model_rule
				WHERE ward_code = ?
				ORDER BY priority DESC, id
				""".trimIndent(),
				{ rs, _ -> mapRuleManage(rs) },
				filter,
			)
		}
	}

	fun findRuleById(id: Long): RuleManageRow? {
		return jdbc.query(
			"""
			SELECT id, model_code, priority, match_json, ward_code, enabled
			FROM lmn_hand_patient_model_rule WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapRuleManage(rs) },
			id,
		).firstOrNull()
	}

	fun countRulesByModelCode(modelCode: String): Int {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_hand_patient_model_rule WHERE model_code = ?",
			Int::class.javaObjectType,
			modelCode,
		) ?: 0
	}

	fun insertRule(
		modelCode: String,
		priority: Int,
		matchJson: String,
		wardCode: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Long {
		val sql = """
			INSERT INTO lmn_hand_patient_model_rule (
				model_code, priority, match_json, ward_code, enabled,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			bindRuleInsert(ps, modelCode, priority, matchJson, wardCode, enabled, now, operatorEmp, operatorName)
		}
	}

	fun updateRule(
		id: Long,
		modelCode: String,
		priority: Int,
		matchJson: String,
		wardCode: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	): Int {
		return jdbc.update(
			"""
			UPDATE lmn_hand_patient_model_rule SET
				model_code = ?, priority = ?, match_json = ?, ward_code = ?, enabled = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			modelCode,
			priority,
			matchJson,
			wardCode,
			enabled,
			Timestamp.valueOf(now),
			operatorEmp,
			operatorName,
			id,
		)
	}

	fun deleteRule(id: Long): Int =
		jdbc.update("DELETE FROM lmn_hand_patient_model_rule WHERE id = ?", id)

	private fun bindRuleInsert(
		ps: PreparedStatement,
		modelCode: String,
		priority: Int,
		matchJson: String,
		wardCode: String,
		enabled: Int,
		now: LocalDateTime,
		operatorEmp: String,
		operatorName: String,
	) {
		ps.setString(1, modelCode)
		ps.setInt(2, priority)
		ps.setString(3, matchJson)
		ps.setString(4, wardCode)
		ps.setInt(5, enabled)
		ps.setTimestamp(6, Timestamp.valueOf(now))
		ps.setString(7, operatorEmp)
		ps.setString(8, operatorName)
	}

	private fun mapModelManage(rs: ResultSet) = ModelManageRow(
		id = rs.getLong("id"),
		code = rs.getString("code") ?: "",
		name = rs.getString("name") ?: "",
		fieldsJson = rs.getString("fields_json") ?: "[]",
		defaultJson = rs.getString("default_json"),
		sortOrder = rs.getInt("sort_order"),
		enabled = rs.getInt("enabled"),
	)

	private fun mapRuleManage(rs: ResultSet) = RuleManageRow(
		id = rs.getLong("id"),
		modelCode = rs.getString("model_code") ?: "",
		priority = rs.getInt("priority"),
		matchJson = rs.getString("match_json") ?: "true",
		wardCode = rs.getString("ward_code") ?: "",
		enabled = rs.getInt("enabled"),
	)
}
