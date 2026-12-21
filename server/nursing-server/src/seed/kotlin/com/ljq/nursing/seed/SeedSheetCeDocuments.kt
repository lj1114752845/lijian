package com.ljq.nursing.seed

import com.ljq.nursing.modules.sheet.application.ce.SheetCeDocumentBuilder
import java.sql.Connection
import java.sql.Timestamp
import java.time.Instant

/**
 * 为库内全部文书生成并写入 `ce_document`（按字段顺序挂载 CE 控件）。
 * 运行：`gradlew seedSheetCeDocuments`
 */
fun main() {
	SeedDb.open(SeedSheetCeDocuments::class.java).use { conn ->
		conn.autoCommit = false
		val n = seedAllSheetCeDocuments(conn)
		conn.commit()
		println("== seedSheetCeDocuments ok: updated $n sheet(s) ==")
	}
}

private object SeedSheetCeDocuments

internal fun seedAllSheetCeDocuments(conn: Connection): Int {
	data class SheetKey(val code: String, val name: String)

	val sheets = ArrayList<SheetKey>()
	conn.createStatement().use { st ->
		st.executeQuery(
			"SELECT code, name FROM lmn_sheet ORDER BY code",
		).use { rs ->
			while (rs.next()) {
				sheets += SheetKey(rs.getString(1), rs.getString(2) ?: "")
			}
		}
	}

	var updated = 0
	val now = Timestamp.from(Instant.now())
	for (s in sheets) {
		val fields = loadFields(conn, s.code)
		val json = SheetCeDocumentBuilder.buildJson(s.name, fields)
		conn.prepareStatement(
			"""
			UPDATE lmn_sheet
			SET ce_document = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE code = ?
			""".trimIndent(),
		).use { ps ->
			ps.setString(1, json)
			ps.setTimestamp(2, now)
			ps.setString(3, "SEED")
			ps.setString(4, "seedSheetCeDocuments")
			ps.setString(5, s.code)
			updated += ps.executeUpdate()
		}
		val bindable = fields.count { it.controlType in setOf(
			"Text", "Number", "Memo", "Date", "DateTime", "Time",
			"Bool", "Select", "Combobox", "MultiSelect", "Radio", "Checkbox",
		) }
		println("  ${s.code} fields=${fields.size} bindable=$bindable")
	}
	return updated
}

private fun loadFields(conn: Connection, code: String): List<SheetCeDocumentBuilder.Field> {
	data class ItemRow(
		val itemCode: String,
		val caption: String,
		val controlType: String,
		val groupName: String?,
		val sortOrder: Int,
		val fullRow: Boolean,
	)

	val items = ArrayList<ItemRow>()
	conn.prepareStatement(
		"""
		SELECT code, caption, control_type, group_name, sort_order, ext_properties
		FROM lmn_sheet_item
		WHERE sheet_code = ?
		ORDER BY sort_order, code
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, code)
		ps.executeQuery().use { rs ->
			while (rs.next()) {
				val ext = rs.getString(6)
				items += ItemRow(
					itemCode = rs.getString(1),
					caption = rs.getString(2) ?: rs.getString(1),
					controlType = rs.getString(3) ?: "Text",
					groupName = rs.getString(4),
					sortOrder = rs.getInt(5),
					fullRow = extContainsFlag(ext, "FullRow"),
				)
			}
		}
	}

	val optsByItem = HashMap<String, MutableList<Pair<String, String>>>()
	conn.prepareStatement(
		"""
		SELECT item_code, value, text
		FROM lmn_sheet_item_option
		WHERE sheet_code = ?
		ORDER BY item_code, sort_order, id
		""".trimIndent(),
	).use { ps ->
		ps.setString(1, code)
		ps.executeQuery().use { rs ->
			while (rs.next()) {
				val itemCode = rs.getString(1)
				val value = rs.getString(2) ?: ""
				val text = rs.getString(3) ?: value
				optsByItem.getOrPut(itemCode) { ArrayList() }.add(value to text)
			}
		}
	}

	return items.map { row ->
		SheetCeDocumentBuilder.Field(
			code = row.itemCode,
			caption = row.caption,
			controlType = row.controlType,
			groupName = row.groupName,
			options = optsByItem[row.itemCode].orEmpty(),
			fullRow = row.fullRow,
		)
	}
}

/** ext_properties 中 `"FullRow":1` / `"FullRow":true` 等视为整行。 */
private fun extContainsFlag(ext: String?, key: String): Boolean {
	if (ext.isNullOrBlank()) return false
	val re = Regex(""""$key"\s*:\s*(1|true|True)""")
	return re.containsMatchIn(ext)
}
