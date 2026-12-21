package com.ljq.nursing.modules.sheet.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.audit.AuditTimes
import com.ljq.nursing.common.db.SqlPaging
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class SheetJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class SheetRow(
		val code: String,
		val name: String,
		val category: String?,
		val enabled: Int,
		val sortOrder: Int,
		val tags: String?,
		val extProperties: String?,
		val ceDocument: String? = null,
		val recordCeDocument: String? = null,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
		/** 1=护理记录页可见并可查询 */
		val recordVisible: Int = 0,
		/** 1=评估目录与评估历史不可见 */
		val assessHidden: Int = 0,
	)

	data class ItemRow(
		val sheetCode: String,
		val code: String,
		val caption: String,
		val controlType: String,
		val sortOrder: Int,
		val groupName: String?,
		val mappingCode: String?,
		val optionSourceScript: String?,
		val preloadScript: String?,
		val triggerFields: String?,
		val uiExpr: String?,
		val dataExpr: String?,
		val onClickScript: String?,
		val extProperties: String?,
		val createTime: Instant? = null,
		val createBy: String? = null,
		val createName: String? = null,
		val updateTime: Instant? = null,
		val updateBy: String? = null,
		val updateName: String? = null,
	)

	data class OptionRow(
		val id: Long,
		val sheetCode: String,
		val itemCode: String,
		val value: String,
		val text: String,
		val parent: String?,
		val sortOrder: Int,
		val isDefault: Int,
		val weightedScore: BigDecimal,
		val allowAdditional: Int,
		val extProperties: String?,
		val createTime: Instant? = null,
		val createBy: String? = null,
		val createName: String? = null,
		val updateTime: Instant? = null,
		val updateBy: String? = null,
		val updateName: String? = null,
	)

	private val sheetSelect = """
		code, name, category, enabled, sort_order, tags, record_visible, assess_hidden,
		ext_properties, ce_document, record_ce_document, create_time, create_by, create_name,
		update_time, update_by, update_name
	""".trimIndent()

	fun countSheets(category: String? = null, q: String? = null): Long {
		val sql = StringBuilder("SELECT COUNT(1) FROM lmn_sheet s WHERE 1 = 1")
		val args = mutableListOf<Any>()
		appendSheetFilters(sql, args, category, q)
		return jdbc.queryForObject(sql.toString(), Long::class.javaObjectType, *args.toTypedArray()) ?: 0L
	}

	fun findSheetCodes(
		category: String? = null,
		q: String? = null,
		offset: Int? = null,
		limit: Int? = null,
	): List<String> {
		val sql = StringBuilder(
			"""
			SELECT s.code
			FROM lmn_sheet s
			WHERE 1 = 1
			""".trimIndent(),
		)
		val args = mutableListOf<Any>()
		appendSheetFilters(sql, args, category, q)
		sql.append(" ORDER BY s.sort_order, s.code")
		if (offset != null && limit != null) {
			sql.append(SqlPaging.limitClause(offset, limit))
		}
		return jdbc.query(sql.toString(), { rs, _ -> rs.getString(1) ?: "" }, *args.toTypedArray())
			.filter { it.isNotBlank() }
	}

	private fun appendSheetFilters(
		sql: StringBuilder,
		args: MutableList<Any>,
		category: String?,
		q: String?,
	) {
		val cat = category?.trim()?.ifBlank { null }
		if (cat != null) {
			sql.append(" AND s.category = ?")
			args.add(cat)
		}
		val keyword = q?.trim()?.ifBlank { null }
		if (keyword != null) {
			val like = "%$keyword%"
			sql.append(" AND (s.code LIKE ? OR s.name LIKE ?)")
			args.add(like)
			args.add(like)
		}
	}

	fun findSheetsByCodes(codes: Collection<String>): List<SheetRow> {
		if (codes.isEmpty()) return emptyList()
		val placeholders = codes.joinToString(",") { "?" }
		val sql = """
			SELECT $sheetSelect
			FROM lmn_sheet
			WHERE code IN ($placeholders)
			ORDER BY sort_order, code
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapSheet(rs) }, *codes.toTypedArray())
	}

	fun findSheet(code: String): SheetRow? {
		val sql = """
			SELECT $sheetSelect
			FROM lmn_sheet
			WHERE code = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapSheet(rs) }, code).firstOrNull()
	}

	fun codeExists(code: String): Boolean {
		return jdbc.query(
			"SELECT 1 FROM lmn_sheet WHERE code = ?",
			{ _, _ -> 1 },
			code,
		).isNotEmpty()
	}

	/** 返回已存在的文书编码（去重、保序）。 */
	fun findExistingCodes(codes: Collection<String>): List<String> {
		val wanted = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (wanted.isEmpty()) return emptyList()
		val placeholders = wanted.joinToString(",") { "?" }
		val found = jdbc.query(
			"SELECT code FROM lmn_sheet WHERE code IN ($placeholders)",
			{ rs, _ -> rs.getString(1) },
			*wanted.toTypedArray(),
		).toHashSet()
		return wanted.filter { it in found }
	}

	fun insertSheet(
		code: String,
		name: String,
		category: String?,
		enabled: Int,
		sortOrder: Int,
		tags: String?,
		recordVisible: Int,
		assessHidden: Int,
		extProperties: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			INSERT INTO lmn_sheet (
				code, name, category, enabled, sort_order, tags, record_visible, assess_hidden,
				ext_properties, create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			code,
			name,
			category,
			enabled,
			sortOrder,
			tags,
			recordVisible,
			assessHidden,
			extProperties,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun updateSheet(
		code: String,
		name: String,
		category: String?,
		sortOrder: Int,
		tags: String?,
		recordVisible: Int,
		assessHidden: Int,
		extProperties: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sheet SET name = ?, category = ?, sort_order = ?, tags = ?,
				record_visible = ?, assess_hidden = ?,
				ext_properties = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE code = ?
			""".trimIndent(),
			name,
			category,
			sortOrder,
			tags,
			recordVisible,
			assessHidden,
			extProperties,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			code,
		)
	}

	fun updateCeDocument(code: String, ceDocument: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sheet SET ce_document = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE code = ?
			""".trimIndent(),
			ceDocument,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			code,
		)
	}

	fun updateRecordCeDocument(code: String, recordCeDocument: String?, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sheet SET record_ce_document = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE code = ?
			""".trimIndent(),
			recordCeDocument,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			code,
		)
	}

	fun updateSheetStatus(code: String, enabled: Int, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sheet SET enabled = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE code = ?
			""".trimIndent(),
			enabled,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			code,
		)
	}

	fun deleteSheet(code: String) {
		jdbc.update("DELETE FROM lmn_sheet WHERE code = ?", code)
	}

	fun countRecords(code: String): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sheet_record WHERE sheet_code = ?",
			Long::class.javaObjectType,
			code,
		) ?: 0
	}

	fun findItems(code: String, offset: Int? = null, limit: Int? = null): List<ItemRow> {
		val sql = StringBuilder(
			"""
			SELECT sheet_code, code, caption, control_type, sort_order,
				group_name, mapping_code, option_source_script, preload_script, trigger_fields,
				ui_expr, data_expr, on_click_script, ext_properties,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sheet_item
			WHERE sheet_code = ?
			ORDER BY sort_order, code
			""".trimIndent(),
		)
		if (offset != null && limit != null) {
			sql.append(SqlPaging.limitClause(offset, limit))
		}
		return jdbc.query(sql.toString(), { rs, _ -> mapItem(rs) }, code)
	}

	fun countItems(code: String): Long {
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_sheet_item WHERE sheet_code = ?",
			Long::class.javaObjectType,
			code,
		) ?: 0L
	}

	fun findItem(code: String, itemCode: String): ItemRow? {
		val sql = """
			SELECT sheet_code, code, caption, control_type, sort_order,
				group_name, mapping_code, option_source_script, preload_script, trigger_fields,
				ui_expr, data_expr, on_click_script, ext_properties,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sheet_item
			WHERE sheet_code = ? AND code = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapItem(rs) }, code, itemCode).firstOrNull()
	}

	fun optionCounts(code: String, itemCodes: Collection<String>? = null): Map<String, Int> {
		if (itemCodes != null && itemCodes.isEmpty()) return emptyMap()
		val sql = StringBuilder(
			"""
			SELECT item_code, COUNT(1)
			FROM lmn_sheet_item_option
			WHERE sheet_code = ?
			""".trimIndent(),
		)
		val args = mutableListOf<Any>(code)
		if (itemCodes != null) {
			val placeholders = itemCodes.joinToString(",") { "?" }
			sql.append(" AND item_code IN ($placeholders)")
			args.addAll(itemCodes)
		}
		sql.append(" GROUP BY item_code")
		val map = LinkedHashMap<String, Int>()
		jdbc.query(sql.toString(), { rs ->
			map[rs.getString(1)] = rs.getInt(2)
		}, *args.toTypedArray())
		return map
	}

	fun insertItem(row: ItemRow, actor: AuditActor) {
		jdbc.update(
			"""
			INSERT INTO lmn_sheet_item (
				sheet_code, code, caption, control_type, sort_order,
				group_name, mapping_code, option_source_script, preload_script, trigger_fields,
				ui_expr, data_expr, on_click_script, ext_properties,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			row.sheetCode,
			row.code,
			row.caption,
			row.controlType,
			row.sortOrder,
			row.groupName,
			row.mappingCode,
			row.optionSourceScript,
			row.preloadScript,
			row.triggerFields,
			row.uiExpr,
			row.dataExpr,
			row.onClickScript,
			row.extProperties,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun updateItem(row: ItemRow, actor: AuditActor) {
		jdbc.update(
			"""
			UPDATE lmn_sheet_item SET caption = ?, control_type = ?, sort_order = ?,
				group_name = ?, mapping_code = ?, option_source_script = ?, preload_script = ?, trigger_fields = ?,
				ui_expr = ?, data_expr = ?, on_click_script = ?, ext_properties = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE sheet_code = ? AND code = ?
			""".trimIndent(),
			row.caption,
			row.controlType,
			row.sortOrder,
			row.groupName,
			row.mappingCode,
			row.optionSourceScript,
			row.preloadScript,
			row.triggerFields,
			row.uiExpr,
			row.dataExpr,
			row.onClickScript,
			row.extProperties,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			row.sheetCode,
			row.code,
		)
	}

	fun deleteItem(code: String, itemCode: String) {
		jdbc.update(
			"DELETE FROM lmn_sheet_item WHERE sheet_code = ? AND code = ?",
			code,
			itemCode,
		)
	}

	fun deleteOptionsOfItem(code: String, itemCode: String) {
		jdbc.update(
			"DELETE FROM lmn_sheet_item_option WHERE sheet_code = ? AND item_code = ?",
			code,
			itemCode,
		)
	}

	fun findOptions(code: String, itemCode: String): List<OptionRow> {
		val sql = """
			SELECT id, sheet_code, item_code, value, text, parent, sort_order,
				is_default, weighted_score, allow_additional, ext_properties,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sheet_item_option
			WHERE sheet_code = ? AND item_code = ?
			ORDER BY sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapOption(rs) }, code, itemCode)
	}

	fun findAllOptions(code: String): List<OptionRow> {
		val sql = """
			SELECT id, sheet_code, item_code, value, text, parent, sort_order,
				is_default, weighted_score, allow_additional, ext_properties,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sheet_item_option
			WHERE sheet_code = ?
			ORDER BY item_code, sort_order, id
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapOption(rs) }, code)
	}

	fun findOption(id: Long): OptionRow? {
		val sql = """
			SELECT id, sheet_code, item_code, value, text, parent, sort_order,
				is_default, weighted_score, allow_additional, ext_properties,
				create_time, create_by, create_name, update_time, update_by, update_name
			FROM lmn_sheet_item_option
			WHERE id = ?
		""".trimIndent()
		return jdbc.query(sql, { rs, _ -> mapOption(rs) }, id).firstOrNull()
	}

	fun optionValueExists(
		sheetCode: String,
		itemCode: String,
		value: String,
		excludeId: Long? = null,
	): Boolean {
		return if (excludeId == null) {
			jdbc.query(
				"""
				SELECT 1 FROM lmn_sheet_item_option
				WHERE sheet_code = ? AND item_code = ? AND value = ?
				""".trimIndent(),
				{ _, _ -> 1 },
				sheetCode,
				itemCode,
				value,
			).isNotEmpty()
		} else {
			jdbc.query(
				"""
				SELECT 1 FROM lmn_sheet_item_option
				WHERE sheet_code = ? AND item_code = ? AND value = ? AND id <> ?
				""".trimIndent(),
				{ _, _ -> 1 },
				sheetCode,
				itemCode,
				value,
				excludeId,
			).isNotEmpty()
		}
	}

	fun insertOption(
		sheetCode: String,
		itemCode: String,
		value: String,
		text: String,
		parent: String?,
		sortOrder: Int,
		isDefault: Int,
		weightedScore: BigDecimal,
		allowAdditional: Int,
		extProperties: String?,
		actor: AuditActor,
	): Long {
		val sql = """
			INSERT INTO lmn_sheet_item_option (
				sheet_code, item_code, value, text, parent, sort_order,
				is_default, weighted_score, allow_additional, ext_properties,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent()
		return jdbc.insertWithIdentity(sql) { ps ->
			ps.setString(1, sheetCode)
			ps.setString(2, itemCode)
			ps.setString(3, value)
			ps.setString(4, text)
			ps.setString(5, parent)
			ps.setInt(6, sortOrder)
			ps.setInt(7, isDefault)
			ps.setBigDecimal(8, weightedScore)
			ps.setInt(9, allowAdditional)
			ps.setString(10, extProperties)
			ps.setTimestamp(11, Timestamp.from(actor.at))
			ps.setString(12, actor.empNo)
			ps.setString(13, actor.name)
		}
	}

	fun updateOption(
		id: Long,
		value: String,
		text: String,
		parent: String?,
		sortOrder: Int,
		isDefault: Int,
		weightedScore: BigDecimal,
		allowAdditional: Int,
		extProperties: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			UPDATE lmn_sheet_item_option SET value = ?, text = ?, parent = ?, sort_order = ?,
				is_default = ?, weighted_score = ?, allow_additional = ?, ext_properties = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			value,
			text,
			parent,
			sortOrder,
			isDefault,
			weightedScore,
			allowAdditional,
			extProperties,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun deleteOption(id: Long) {
		jdbc.update("DELETE FROM lmn_sheet_item_option WHERE id = ?", id)
	}

	/** 启用文书列表（一码一行）。 */
	fun findLookupEnabled(): List<SheetRow> {
		val sql = """
			SELECT $sheetSelect
			FROM lmn_sheet
			WHERE enabled = 1
			ORDER BY sort_order, code
		""".trimIndent()
		return jdbc.query(sql) { rs, _ -> mapSheet(rs) }
	}

	private fun mapSheet(rs: ResultSet): SheetRow {
		return SheetRow(
			code = rs.getString("code"),
			name = rs.getString("name"),
			category = rs.getString("category"),
			enabled = rs.getInt("enabled"),
			sortOrder = rs.getInt("sort_order"),
			tags = rs.getString("tags"),
			recordVisible = rs.getInt("record_visible"),
			assessHidden = rs.getInt("assess_hidden"),
			extProperties = rs.getString("ext_properties"),
			ceDocument = rs.getString("ce_document"),
			recordCeDocument = rs.getString("record_ce_document"),
			createTime = AuditTimes.read(rs, rs.findColumn("create_time")),
			createBy = rs.getString("create_by"),
			createName = rs.getString("create_name"),
			updateTime = AuditTimes.read(rs, rs.findColumn("update_time")),
			updateBy = rs.getString("update_by"),
			updateName = rs.getString("update_name"),
		)
	}

	private fun mapItem(rs: ResultSet): ItemRow {
		return ItemRow(
			sheetCode = rs.getString(1),
			code = rs.getString(2),
			caption = rs.getString(3),
			controlType = rs.getString(4),
			sortOrder = rs.getInt(5),
			groupName = rs.getString(6),
			mappingCode = rs.getString(7),
			optionSourceScript = rs.getString(8),
			preloadScript = rs.getString(9),
			triggerFields = rs.getString(10),
			uiExpr = rs.getString(11),
			dataExpr = rs.getString(12),
			onClickScript = rs.getString(13),
			extProperties = rs.getString(14),
			createTime = AuditTimes.read(rs, 15),
			createBy = rs.getString(16),
			createName = rs.getString(17),
			updateTime = AuditTimes.read(rs, 18),
			updateBy = rs.getString(19),
			updateName = rs.getString(20),
		)
	}

	private fun mapOption(rs: ResultSet): OptionRow {
		return OptionRow(
			id = rs.getLong(1),
			sheetCode = rs.getString(2),
			itemCode = rs.getString(3),
			value = rs.getString(4),
			text = rs.getString(5),
			parent = rs.getString(6),
			sortOrder = rs.getInt(7),
			isDefault = rs.getInt(8),
			weightedScore = rs.getBigDecimal(9) ?: BigDecimal.ZERO,
			allowAdditional = rs.getInt(10),
			extProperties = rs.getString(11),
			createTime = AuditTimes.read(rs, 12),
			createBy = rs.getString(13),
			createName = rs.getString(14),
			updateTime = AuditTimes.read(rs, 15),
			updateBy = rs.getString(16),
			updateName = rs.getString(17),
		)
	}
}
