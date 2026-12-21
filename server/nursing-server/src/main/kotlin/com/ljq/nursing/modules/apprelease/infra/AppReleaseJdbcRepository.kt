package com.ljq.nursing.modules.apprelease.infra

import com.ljq.nursing.common.audit.AuditActor
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import org.springframework.stereotype.Repository
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant

@Repository
class AppReleaseJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val appId: String,
		val platform: String,
		val versionName: String,
		val versionCode: Int,
		val forceUpdate: Int,
		val apkUrl: String,
		val changelog: String?,
		val published: Int,
		val publishedAt: Instant?,
		val createTime: Instant,
		val createBy: String,
		val createName: String,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
	)

	fun listAll(): List<Row> =
		jdbc.query(
			"""
			SELECT * FROM lmn_app_release
			ORDER BY app_id ASC, platform ASC, version_code DESC, id DESC
			""".trimIndent(),
		) { rs, _ -> mapRow(rs) }

	fun findById(id: Long): Row? =
		jdbc.query(
			"SELECT * FROM lmn_app_release WHERE id = ?",
			{ rs, _ -> mapRow(rs) },
			id,
		).firstOrNull()

	fun findByAppPlatCode(appId: String, platform: String, versionCode: Int): Row? =
		jdbc.query(
			"""
			SELECT * FROM lmn_app_release
			WHERE app_id = ? AND platform = ? AND version_code = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			appId,
			platform,
			versionCode,
		).firstOrNull()

	fun findLatestPublished(appId: String, platform: String): Row? =
		jdbc.query(
			"""
			SELECT * FROM lmn_app_release
			WHERE app_id = ? AND platform = ? AND published = 1
			ORDER BY version_code DESC, id DESC
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			appId,
			platform,
		).firstOrNull()

	fun insert(
		appId: String,
		platform: String,
		versionName: String,
		versionCode: Int,
		forceUpdate: Boolean,
		apkUrl: String,
		changelog: String?,
		published: Boolean,
		actor: AuditActor,
	): Long {
		val now = Timestamp.from(Instant.now())
		val keys = GeneratedKeyHolder()
		jdbc.update({ con ->
			val ps = con.prepareStatement(
				"""
				INSERT INTO lmn_app_release (
					app_id, platform, version_name, version_code, force_update, apk_url, changelog,
					published, published_at,
					create_time, create_by, create_name
				) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
				""".trimIndent(),
				Statement.RETURN_GENERATED_KEYS,
			)
			var i = 1
			ps.setString(i++, appId)
			ps.setString(i++, platform)
			ps.setString(i++, versionName)
			ps.setInt(i++, versionCode)
			ps.setInt(i++, if (forceUpdate) 1 else 0)
			ps.setString(i++, apkUrl)
			ps.setString(i++, changelog)
			ps.setInt(i++, if (published) 1 else 0)
			ps.setTimestamp(i++, if (published) now else null)
			ps.setTimestamp(i++, now)
			ps.setString(i++, actor.empNo)
			ps.setString(i, actor.name)
			ps
		}, keys)
		return keys.key?.toLong() ?: error("insert app release failed")
	}

	fun update(
		id: Long,
		versionName: String,
		forceUpdate: Boolean,
		apkUrl: String,
		changelog: String?,
		published: Boolean,
		actor: AuditActor,
	): Int {
		val now = Timestamp.from(Instant.now())
		val existing = findById(id) ?: return 0
		val publishedAt = when {
			published && existing.published != 1 -> now
			published -> existing.publishedAt?.let { Timestamp.from(it) } ?: now
			else -> null
		}
		return jdbc.update(
			"""
			UPDATE lmn_app_release SET
				version_name = ?, force_update = ?, apk_url = ?, changelog = ?,
				published = ?, published_at = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			versionName,
			if (forceUpdate) 1 else 0,
			apkUrl,
			changelog,
			if (published) 1 else 0,
			publishedAt,
			now,
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun setPublished(id: Long, published: Boolean, actor: AuditActor): Int {
		val now = Timestamp.from(Instant.now())
		return jdbc.update(
			"""
			UPDATE lmn_app_release SET
				published = ?,
				published_at = CASE WHEN ? = 1 THEN COALESCE(published_at, ?) ELSE NULL END,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			if (published) 1 else 0,
			if (published) 1 else 0,
			now,
			now,
			actor.empNo,
			actor.name,
			id,
		)
	}

	fun delete(id: Long): Int =
		jdbc.update("DELETE FROM lmn_app_release WHERE id = ?", id)

	private fun mapRow(rs: java.sql.ResultSet): Row =
		Row(
			id = rs.getLong("id"),
			appId = rs.getString("app_id"),
			platform = rs.getString("platform"),
			versionName = rs.getString("version_name"),
			versionCode = rs.getInt("version_code"),
			forceUpdate = rs.getInt("force_update"),
			apkUrl = rs.getString("apk_url"),
			changelog = rs.getString("changelog"),
			published = rs.getInt("published"),
			publishedAt = rs.getTimestamp("published_at")?.toInstant(),
			createTime = rs.getTimestamp("create_time").toInstant(),
			createBy = rs.getString("create_by"),
			createName = rs.getString("create_name"),
			updateTime = rs.getTimestamp("update_time")?.toInstant(),
			updateBy = rs.getString("update_by"),
			updateName = rs.getString("update_name"),
		)
}
