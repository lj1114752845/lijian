package com.ljq.nursing.modules.bedlayout.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

@Repository
class BedCardLayoutJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class LayoutRow(
		val id: String,
		val layoutType: String,
		val code: String,
		val scope: String,
		val wardCode: String,
		val name: String?,
		val isDefault: Boolean,
		val layoutJson: String,
		val version: Int,
	)

	fun find(layoutType: String, scope: String, wardCode: String, code: String): LayoutRow? {
		return jdbc.query(
			"""
			SELECT id, layout_type, code, scope, ward_code, name, is_default, layout_json, version
			FROM lmn_ui_layout
			WHERE layout_type = ? AND scope = ? AND ward_code = ? AND code = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			layoutType,
			scope,
			wardCode,
			code,
		).firstOrNull()
	}

	fun findDefault(layoutType: String, scope: String, wardCode: String): LayoutRow? {
		return jdbc.query(
			"""
			SELECT id, layout_type, code, scope, ward_code, name, is_default, layout_json, version
			FROM lmn_ui_layout
			WHERE layout_type = ? AND scope = ? AND ward_code = ? AND is_default = 1
			ORDER BY code
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			layoutType,
			scope,
			wardCode,
		).firstOrNull()
	}

	fun listByType(layoutType: String): List<LayoutRow> =
		jdbc.query(
			"""
			SELECT id, layout_type, code, scope, ward_code, name, is_default, layout_json, version
			FROM lmn_ui_layout
			WHERE layout_type = ?
			ORDER BY CASE scope WHEN 'GLOBAL' THEN 0 ELSE 1 END, ward_code, is_default DESC, code, id
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			layoutType,
		)

	fun delete(layoutType: String, scope: String, wardCode: String, code: String): Int =
		jdbc.update(
			"""
			DELETE FROM lmn_ui_layout
			WHERE layout_type = ? AND scope = ? AND ward_code = ? AND code = ?
			""".trimIndent(),
			layoutType,
			scope,
			wardCode,
			code,
		)

	fun clearDefault(layoutType: String, scope: String, wardCode: String) {
		jdbc.update(
			"""
			UPDATE lmn_ui_layout SET is_default = 0
			WHERE layout_type = ? AND scope = ? AND ward_code = ? AND is_default = 1
			""".trimIndent(),
			layoutType,
			scope,
			wardCode,
		)
	}

	fun markDefault(layoutType: String, scope: String, wardCode: String, code: String): Int =
		jdbc.update(
			"""
			UPDATE lmn_ui_layout SET is_default = 1
			WHERE layout_type = ? AND scope = ? AND ward_code = ? AND code = ?
			""".trimIndent(),
			layoutType,
			scope,
			wardCode,
			code,
		)

	fun upsert(
		layoutType: String,
		code: String,
		scope: String,
		wardCode: String,
		name: String?,
		isDefault: Boolean,
		layoutJson: String,
		actor: AuditActor,
	): LayoutRow {
		val existing = find(layoutType, scope, wardCode, code)
		if (existing != null) {
			jdbc.update(
				"""
				UPDATE lmn_ui_layout SET name = ?, is_default = ?, layout_json = ?, version = version + 1,
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ?
				""".trimIndent(),
				name,
				if (isDefault) 1 else 0,
				layoutJson,
				Timestamp.from(actor.at),
				actor.empNo,
				actor.name,
				existing.id,
			)
			return find(layoutType, scope, wardCode, code)
				?: throw BizException.conflict("布局写入后未找到：$layoutType/$scope/$wardCode/$code")
		}
		val id = TimeOrderedUuid.next()
		jdbc.update(
			"""
			INSERT INTO lmn_ui_layout (
				id, layout_type, code, scope, ward_code, name, is_default, layout_json, version,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,1,?,?,?)
			""".trimIndent(),
			id,
			layoutType,
			code,
			scope,
			wardCode,
			name,
			if (isDefault) 1 else 0,
			layoutJson,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
		return find(layoutType, scope, wardCode, code)
			?: throw BizException.conflict("布局写入后未找到：$layoutType/$scope/$wardCode/$code")
	}

	private fun mapRow(rs: java.sql.ResultSet) = LayoutRow(
		id = rs.getString("id"),
		layoutType = rs.getString("layout_type"),
		code = rs.getString("code"),
		scope = rs.getString("scope"),
		wardCode = rs.getString("ward_code"),
		name = rs.getString("name"),
		isDefault = rs.getInt("is_default") == 1,
		layoutJson = rs.getString("layout_json"),
		version = rs.getInt("version"),
	)
}
