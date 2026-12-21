package com.ljq.nursing.modules.upload.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class UploadResourceJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class ResourceRow(
		val id: String,
		val category: String,
		val fileName: String,
		val contentType: String,
		val sizeBytes: Long,
		val storagePath: String,
		val url: String,
		val wardCode: String?,
		val sha256: String?,
		val createBy: String,
		val createTime: Instant?,
	)

	fun insert(
		id: String,
		category: String,
		fileName: String,
		contentType: String,
		sizeBytes: Long,
		storagePath: String,
		url: String,
		wardCode: String?,
		sha256: String?,
		actor: AuditActor,
	) {
		jdbc.update(
			"""
			INSERT INTO lmn_upload_resource (
				id, category, file_name, content_type, size_bytes, storage_path, url, ward_code, sha256,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			id,
			category,
			fileName,
			contentType,
			sizeBytes,
			storagePath,
			url,
			wardCode?.ifBlank { null },
			sha256,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
		)
	}

	fun findById(id: String): ResourceRow? =
		jdbc.query(
			"""
			SELECT id, category, file_name, content_type, size_bytes, storage_path, url, ward_code, sha256,
				create_by, create_time
			FROM lmn_upload_resource WHERE id = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			id,
		).firstOrNull()

	fun findByUrl(url: String): ResourceRow? =
		jdbc.query(
			"""
			SELECT id, category, file_name, content_type, size_bytes, storage_path, url, ward_code, sha256,
				create_by, create_time
			FROM lmn_upload_resource WHERE url = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			url,
		).firstOrNull()

	fun listByCategory(category: String, wardCode: String?): List<ResourceRow> {
		val ward = wardCode?.trim().orEmpty()
		return if (ward.isEmpty()) {
			jdbc.query(
				"""
				SELECT id, category, file_name, content_type, size_bytes, storage_path, url, ward_code, sha256,
					create_by, create_time
				FROM lmn_upload_resource
				WHERE category = ?
				ORDER BY create_time DESC
				""".trimIndent(),
				{ rs, _ -> mapRow(rs) },
				category,
			)
		} else {
			jdbc.query(
				"""
				SELECT id, category, file_name, content_type, size_bytes, storage_path, url, ward_code, sha256,
					create_by, create_time
				FROM lmn_upload_resource
				WHERE category = ? AND (ward_code = ? OR ward_code IS NULL OR ward_code = '')
				ORDER BY create_time DESC
				""".trimIndent(),
				{ rs, _ -> mapRow(rs) },
				category,
				ward,
			)
		}
	}

	fun deleteById(id: String): Int =
		jdbc.update("DELETE FROM lmn_upload_resource WHERE id = ?", id)

	private fun mapRow(rs: ResultSet) = ResourceRow(
		id = rs.getString(1),
		category = rs.getString(2),
		fileName = rs.getString(3),
		contentType = rs.getString(4),
		sizeBytes = rs.getLong(5),
		storagePath = rs.getString(6),
		url = rs.getString(7),
		wardCode = rs.getString(8),
		sha256 = rs.getString(9),
		createBy = rs.getString(10) ?: "",
		createTime = rs.getTimestamp(11)?.toInstant(),
	)
}
