package com.ljq.nursing.modules.notice.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.notice.domain.AppNoticeLevels
import com.ljq.nursing.modules.notice.domain.AppNoticeScopes
import com.ljq.nursing.modules.user.infra.insertWithIdentity
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class AppNoticeJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class Row(
		val id: Long,
		val title: String,
		val content: String?,
		val bizType: String?,
		val bizRefId: String?,
		val wardCode: String?,
		val planNo: String?,
		val scope: String,
		val level: String,
		val screenEnabled: Boolean = false,
		val readAt: Instant?,
		val ackAt: Instant?,
		val withdrawnAt: Instant?,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
	)

	/**
	 * 写入正文；同 (biz_type, biz_ref_id) 已存在则返回已有 id（业务通知幂等）。
	 * 手工广播可不带 biz，每次新建。
	 */
	fun insertNotice(
		title: String,
		content: String?,
		bizType: String?,
		bizRefId: String?,
		wardCode: String?,
		planNo: String?,
		scope: String,
		actor: AuditActor,
		level: String = AppNoticeLevels.NORMAL,
		screenEnabled: Boolean = false,
	): Long {
		val biz = bizType?.trim()?.ifBlank { null }
		val ref = bizRefId?.trim()?.ifBlank { null }
		if (biz != null && ref != null) {
			findIdByBiz(biz, ref)?.let { return it }
		}
		val lv = AppNoticeLevels.normalize(level) ?: AppNoticeLevels.NORMAL
		return try {
			jdbc.insertWithIdentity(
				"""
				INSERT INTO lmn_app_notice (
					title, content, biz_type, biz_ref_id, ward_code, plan_no, scope, level, screen_enabled,
					create_time, create_by, create_name
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
			) { ps ->
				ps.setString(1, title.trim())
				ps.setString(2, content?.trim()?.ifBlank { null })
				ps.setString(3, biz)
				ps.setString(4, ref)
				ps.setString(5, wardCode?.trim()?.ifBlank { null })
				ps.setString(6, planNo?.trim()?.ifBlank { null })
				ps.setString(7, scope.trim().uppercase())
				ps.setString(8, lv)
				ps.setBoolean(9, screenEnabled)
				ps.setTimestamp(10, Timestamp.from(actor.at))
				ps.setString(11, actor.empNo)
				ps.setString(12, actor.name)
			}
		} catch (_: DuplicateKeyException) {
			if (biz != null && ref != null) {
				findIdByBiz(biz, ref) ?: throw DuplicateKeyException("通知已存在")
			} else {
				throw DuplicateKeyException("通知已存在")
			}
		}
	}

	fun findIdByBiz(bizType: String, bizRefId: String): Long? {
		return jdbc.query(
			"SELECT id FROM lmn_app_notice WHERE biz_type = ? AND biz_ref_id = ? LIMIT 1",
			{ rs, _ -> rs.getLong(1) },
			bizType.trim(),
			bizRefId.trim(),
		).firstOrNull()
	}

	/** 指定收件人；已存在忽略。 */
	fun addRecipient(noticeId: Long, empNo: String) {
		val emp = empNo.trim()
		if (emp.isEmpty()) return
		try {
			jdbc.update(
				"INSERT INTO lmn_app_notice_recipient (notice_id, emp_no) VALUES (?, ?)",
				noticeId,
				emp,
			)
		} catch (_: DuplicateKeyException) {
			// ignore
		}
	}

	fun addRecipients(noticeId: Long, empNos: Collection<String>) {
		val emps = empNos
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinctBy { it.uppercase() }
		if (emps.isEmpty()) return
		jdbc.batchUpdate(
			"INSERT IGNORE INTO lmn_app_notice_recipient (notice_id, emp_no) VALUES (?, ?)",
			emps.map { arrayOf<Any>(noticeId, it) },
		)
	}

	/**
	 * 收件箱可见性：ALL 全员 / LIST 点名 / **WARD 按病区匹配**（不写 recipient 行）；
	 * 已撤回的一律不可见。`wardCode` 为当前护士工作病区，由调用方先做数据范围校验。
	 */
	fun listVisibleForEmp(
		empNo: String,
		wardCode: String? = null,
		limit: Int = 50,
		/** 游标：只取 id 小于此值的通知（配合 ORDER BY id DESC 向前翻页）；null 为首页 */
		beforeId: Long? = null,
		/** 大屏模式：只返回勾选「发往大屏」的通知 */
		screenOnly: Boolean = false,
	): List<Row> {
		val key = empNo.trim()
		if (key.isEmpty()) return emptyList()
		val ward = wardCode?.trim()?.ifBlank { null }
		val lim = limit.coerceIn(1, 100)
		val screenClause = if (screenOnly) " AND n.screen_enabled = 1" else ""
		// 大屏是展示端，不是发送人的个人收件箱：同账号发出的通知也应上屏
		val selfClause = if (screenOnly) "" else SELF_EXCLUDE_CLAUSE
		val beforeClause = if (beforeId != null) " AND n.id < ?" else ""
		val args = arrayListOf<Any?>(key, AppNoticeScopes.ALL, key, ward, AppNoticeScopes.WARD, ward)
		if (!screenOnly) args += key
		if (beforeId != null) args += beforeId
		args += lim
		return jdbc.query(
			"""
			${SELECT_COLS}
			FROM lmn_app_notice n
			LEFT JOIN lmn_app_notice_read rd
				ON rd.notice_id = n.id AND rd.emp_no = ?
			WHERE (n.scope = ?
			   OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			   )
			   OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  $selfClause
			  AND n.withdrawn_at IS NULL
			  $screenClause
			  $beforeClause
			ORDER BY n.id DESC
			LIMIT ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			*args.toTypedArray(),
		)
	}

	fun countUnread(empNo: String, wardCode: String? = null, screenOnly: Boolean = false): Int {
		val key = empNo.trim()
		if (key.isEmpty()) return 0
		val ward = wardCode?.trim()?.ifBlank { null }
		val screenClause = if (screenOnly) " AND n.screen_enabled = 1" else ""
		val selfClause = if (screenOnly) "" else SELF_EXCLUDE_CLAUSE
		val args = arrayListOf<Any?>(
			AppNoticeScopes.ALL,
			key,
			ward,
			AppNoticeScopes.WARD,
			ward,
		)
		if (!screenOnly) args += key
		args += key
		return jdbc.queryForObject(
			"""
			SELECT COUNT(1)
			FROM lmn_app_notice n
			WHERE (n.scope = ?
			   OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			   )
			   OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  $selfClause
			  AND n.withdrawn_at IS NULL
			  $screenClause
			  AND NOT EXISTS (
				SELECT 1 FROM lmn_app_notice_read rd
				WHERE rd.notice_id = n.id AND rd.emp_no = ?
			  )
			""".trimIndent(),
			Int::class.java,
			*args.toTypedArray(),
		) ?: 0
	}

	/** 待确认的重要消息（强制弹窗队列，按 id 升序先来先弹）。 */
	fun listPendingAck(
		empNo: String,
		wardCode: String? = null,
		limit: Int = 20,
		screenOnly: Boolean = false,
	): List<Row> {
		val key = empNo.trim()
		if (key.isEmpty()) return emptyList()
		val ward = wardCode?.trim()?.ifBlank { null }
		val screenClause = if (screenOnly) " AND n.screen_enabled = 1" else ""
		val selfClause = if (screenOnly) "" else SELF_EXCLUDE_CLAUSE
		val args = arrayListOf<Any?>(
			key,
			AppNoticeLevels.IMPORTANT,
			AppNoticeScopes.ALL,
			key,
			ward,
			AppNoticeScopes.WARD,
			ward,
		)
		if (!screenOnly) args += key
		args += limit.coerceIn(1, 50)
		return jdbc.query(
			"""
			${SELECT_COLS}
			FROM lmn_app_notice n
			LEFT JOIN lmn_app_notice_read rd
				ON rd.notice_id = n.id AND rd.emp_no = ?
			WHERE n.level = ?
			  AND n.withdrawn_at IS NULL
			  AND (n.scope = ?
			   OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			   )
			   OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  $selfClause
			  AND (rd.ack_at IS NULL)
			  $screenClause
			ORDER BY n.id ASC
			LIMIT ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			*args.toTypedArray(),
		)
	}

	fun countPendingAck(empNo: String, wardCode: String? = null, screenOnly: Boolean = false): Int {
		val key = empNo.trim()
		if (key.isEmpty()) return 0
		val ward = wardCode?.trim()?.ifBlank { null }
		val screenClause = if (screenOnly) " AND n.screen_enabled = 1" else ""
		val selfClause = if (screenOnly) "" else SELF_EXCLUDE_CLAUSE
		val args = arrayListOf<Any?>(
			AppNoticeLevels.IMPORTANT,
			AppNoticeScopes.ALL,
			key,
			ward,
			AppNoticeScopes.WARD,
			ward,
		)
		if (!screenOnly) args += key
		args += key
		return jdbc.queryForObject(
			"""
			SELECT COUNT(1)
			FROM lmn_app_notice n
			WHERE n.level = ?
			  AND n.withdrawn_at IS NULL
			  AND (n.scope = ?
			   OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			   )
			   OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  $selfClause
			  AND NOT EXISTS (
					SELECT 1 FROM lmn_app_notice_read rd
					WHERE rd.notice_id = n.id AND rd.emp_no = ? AND rd.ack_at IS NOT NULL
			  )
			  $screenClause
			""".trimIndent(),
			Int::class.java,
			*args.toTypedArray(),
		) ?: 0
	}

	/** 我发出的通知（发送记录/统计入口）。 */
	fun listSentBy(empNo: String, limit: Int = 50): List<Row> {
		val key = empNo.trim()
		if (key.isEmpty()) return emptyList()
		return jdbc.query(
			"""
			${SELECT_COLS}
			FROM lmn_app_notice n
			LEFT JOIN lmn_app_notice_read rd ON 1 = 0
			WHERE n.create_by = ?
			ORDER BY n.id DESC
			LIMIT ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			key,
			limit.coerceIn(1, 100),
		)
	}

	fun findById(id: Long): Row? {
		return jdbc.query(
			"""
			${SELECT_COLS}
			FROM lmn_app_notice n
			LEFT JOIN lmn_app_notice_read rd ON 1 = 0
			WHERE n.id = ?
			""".trimIndent(),
			{ rs, _ -> mapRow(rs) },
			id,
		).firstOrNull()
	}

	fun isVisibleTo(noticeId: Long, empNo: String, wardCode: String? = null, screenOnly: Boolean = false): Boolean {
		val key = empNo.trim()
		if (key.isEmpty()) return false
		val ward = wardCode?.trim()?.ifBlank { null }
		val screenClause = if (screenOnly) " AND n.screen_enabled = 1" else ""
		val selfClause = if (screenOnly) "" else " AND (n.create_by IS NULL OR UPPER(n.create_by) <> UPPER(?))"
		val args = arrayListOf<Any?>(
			noticeId,
			AppNoticeScopes.ALL,
			key,
			ward,
			AppNoticeScopes.WARD,
			ward,
		)
		if (!screenOnly) args += key
		val n = jdbc.queryForObject(
			"""
			SELECT COUNT(1) FROM lmn_app_notice n
			WHERE n.id = ?
			  AND n.withdrawn_at IS NULL
			  AND (n.scope = ?
			    OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			    )
			    OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  $selfClause
			  $screenClause
			""".trimIndent(),
			Int::class.java,
			*args.toTypedArray(),
		) ?: 0
		return n > 0
	}

	fun markRead(noticeId: Long, empNo: String, at: Instant): Int {
		val key = empNo.trim()
		if (key.isEmpty()) return 0
		return try {
			jdbc.update(
				"""
				INSERT INTO lmn_app_notice_read (notice_id, emp_no, read_at)
				VALUES (?, ?, ?)
				""".trimIndent(),
				noticeId,
				key,
				Timestamp.from(at),
			)
		} catch (_: DuplicateKeyException) {
			0
		}
	}

	/**
	 * 重要消息确认：幂等。首次写 ack_at，重复调用只补 read_at、不改 ack_at。
	 * 返回受影响行数；已确认过返回 0（调用方据此判断是否需要重推 SSE）。
	 */
	fun ack(noticeId: Long, empNo: String, at: Instant): Int {
		val key = empNo.trim()
		if (key.isEmpty()) return 0
		val ts = Timestamp.from(at)
		return jdbc.update(
			"""
			INSERT INTO lmn_app_notice_read (notice_id, emp_no, read_at, ack_at)
			VALUES (?, ?, ?, ?)
			ON DUPLICATE KEY UPDATE
				ack_at = COALESCE(ack_at, VALUES(ack_at)),
				read_at = COALESCE(read_at, VALUES(read_at))
			""".trimIndent(),
			noticeId,
			key,
			ts,
			ts,
		)
	}

	fun findAckAt(noticeId: Long, empNo: String): Instant? = jdbc.query(
		"SELECT ack_at FROM lmn_app_notice_read WHERE notice_id = ? AND emp_no = ?",
		{ rs, _ -> rs.getTimestamp("ack_at")?.toInstant() },
		noticeId,
		empNo.trim(),
	).firstOrNull()

	fun markAllRead(empNo: String, at: Instant, wardCode: String? = null): Int {
		val key = empNo.trim()
		if (key.isEmpty()) return 0
		val ward = wardCode?.trim()?.ifBlank { null }
		return jdbc.update(
			"""
			INSERT INTO lmn_app_notice_read (notice_id, emp_no, read_at)
			SELECT n.id, ?, ?
			FROM lmn_app_notice n
			WHERE (n.scope = ?
			   OR EXISTS (
					SELECT 1 FROM lmn_app_notice_recipient r
					WHERE r.notice_id = n.id AND r.emp_no = ?
			   )
			   OR (? IS NOT NULL AND n.scope = ? AND n.ward_code = ?))
			  AND (n.create_by IS NULL OR UPPER(n.create_by) <> UPPER(?))
			  AND n.withdrawn_at IS NULL
			  AND NOT EXISTS (
				SELECT 1 FROM lmn_app_notice_read rd
				WHERE rd.notice_id = n.id AND rd.emp_no = ?
			  )
			""".trimIndent(),
			key,
			Timestamp.from(at),
			AppNoticeScopes.ALL,
			key,
			ward,
			AppNoticeScopes.WARD,
			ward,
			key,
			key,
		)
	}

	/** 撤回：仅未撤回的可撤；返回受影响行数（0 = 已撤/不存在）。 */
	fun withdraw(noticeId: Long, byEmpNo: String, at: Instant): Int = jdbc.update(
		"""
		UPDATE lmn_app_notice SET withdrawn_at = ?, withdraw_by = ?
		WHERE id = ? AND withdrawn_at IS NULL
		""".trimIndent(),
		Timestamp.from(at),
		byEmpNo.trim(),
		noticeId,
	)

	fun countRead(noticeId: Long): Int = jdbc.queryForObject(
		"SELECT COUNT(1) FROM lmn_app_notice_read WHERE notice_id = ?",
		Int::class.java,
		noticeId,
	) ?: 0

	fun countAcked(noticeId: Long): Int = jdbc.queryForObject(
		"SELECT COUNT(1) FROM lmn_app_notice_read WHERE notice_id = ? AND ack_at IS NOT NULL",
		Int::class.java,
		noticeId,
	) ?: 0

	fun listRecipients(noticeId: Long): List<String> = jdbc.query(
		"SELECT emp_no FROM lmn_app_notice_recipient WHERE notice_id = ? ORDER BY emp_no",
		{ rs, _ -> rs.getString(1) },
		noticeId,
	)

	data class ReceiptRow(
		val empNo: String,
		val name: String?,
		val readAt: Instant?,
		val ackAt: Instant?,
	)

	/** 实际回执行（已读/已确认），带用户姓名；回执以 read 表为准，不受收件范围变动影响。 */
	fun listReceipts(noticeId: Long): List<ReceiptRow> = jdbc.query(
		"""
		SELECT rd.emp_no, u.name AS user_name, rd.read_at, rd.ack_at
		FROM lmn_app_notice_read rd
		LEFT JOIN lmn_sys_user u ON u.emp_no = rd.emp_no
		WHERE rd.notice_id = ?
		ORDER BY rd.ack_at ASC, rd.read_at ASC, rd.emp_no ASC
		""".trimIndent(),
		{ rs, _ ->
			ReceiptRow(
				empNo = rs.getString("emp_no"),
				name = rs.getString("user_name"),
				readAt = rs.getTimestamp("read_at")?.toInstant(),
				ackAt = rs.getTimestamp("ack_at")?.toInstant(),
			)
		},
		noticeId,
	)

	/** 指定人员的工号+姓名（回执明细用）。 */
	fun listRecipientUsers(noticeId: Long): List<Pair<String, String>> = jdbc.query(
		"""
		SELECT r.emp_no, COALESCE(NULLIF(u.name, ''), r.emp_no) AS user_name
		FROM lmn_app_notice_recipient r
		LEFT JOIN lmn_sys_user u ON u.emp_no = r.emp_no
		WHERE r.notice_id = ?
		ORDER BY r.emp_no
		""".trimIndent(),
		{ rs, _ -> rs.getString("emp_no") to rs.getString("user_name") },
		noticeId,
	)

	/** 全院在职护理账号（工号+姓名），用于 ALL 范围回执的未确认名单。 */
	fun listClinicalUsers(): List<Pair<String, String>> = jdbc.query(
		"""
		SELECT emp_no, COALESCE(NULLIF(name, ''), emp_no) AS user_name
		FROM lmn_sys_user
		WHERE status = 1 AND account_realm = 'CLINICAL'
		ORDER BY emp_no
		""".trimIndent(),
		{ rs, _ -> rs.getString("emp_no") to rs.getString("user_name") },
	)

	/**
	 * 病区护士列表（工号+姓名），供「指定人员」下拉多选。
	 * 口径 = 病区 scope + 在职护理账号；**不按角色码过滤**（角色可配置，写死会漏掉自定义护士角色）。
	 */
	fun listWardNurses(
		wardCode: String,
		excludeEmpNo: String? = null,
	): List<Pair<String, String>> {
		val ward = wardCode.trim()
		if (ward.isEmpty()) return emptyList()
		val exclude = excludeEmpNo?.trim()?.ifBlank { null }
		return jdbc.query(
			"""
			SELECT DISTINCT u.emp_no, u.name
			FROM lmn_sys_user u
			JOIN lmn_sys_user_scope s ON s.user_id = u.id AND s.scope_type = 'WARD' AND s.scope_code = ?
			WHERE u.status = 1 AND u.account_realm = 'CLINICAL'
			  AND (? IS NULL OR UPPER(u.emp_no) <> UPPER(?))
			ORDER BY u.emp_no
			""".trimIndent(),
			{ rs, _ -> rs.getString(1) to rs.getString(2) },
			ward,
			exclude,
			exclude,
		)
	}

	/** 指定收件人中有几个确实属于该病区（用于 LIST 越界校验）。 */
	fun countNursesInWard(wardCode: String, empNos: Collection<String>): Int {
		val ward = wardCode.trim()
		val emps = empNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ward.isEmpty() || emps.isEmpty()) return 0
		val marks = emps.joinToString(",") { "?" }
		return jdbc.queryForObject(
			"""
			SELECT COUNT(DISTINCT u.emp_no)
			FROM lmn_sys_user u
			JOIN lmn_sys_user_scope s ON s.user_id = u.id AND s.scope_type = 'WARD' AND s.scope_code = ?
			WHERE u.status = 1 AND u.emp_no IN ($marks)
			""".trimIndent(),
			Int::class.java,
			*(listOf(ward) + emps).toTypedArray(),
		) ?: 0
	}

	/**
	 * 病区下拉：数据范围内可选的启用病区（护理病区 code → 名称）。
	 * `all=true` 取全部；否则取 wards 内的病区 + depts（科室）下的子病区；两者都空返回空。
	 * 范围口径与 BedService.allowedWards 一致（改规则时两边一起改）。
	 */
	fun listWardOptionsFor(
		all: Boolean,
		wardCodes: Collection<String>,
		deptCodes: Collection<String>,
	): List<Pair<String, String>> {
		val select = """
			SELECT w.code, w.name
			FROM lmn_sys_dept w
			LEFT JOIN lmn_sys_dept p ON p.id = w.parent_id
			WHERE w.enabled = 1 AND UPPER(w.type) = 'WARD'
		""".trimIndent()
		val orderBy = "ORDER BY COALESCE(p.sort_order, 9999), w.sort_order, w.id"
		val rowMapper = { rs: ResultSet, _: Int -> rs.getString(1) to rs.getString(2) }
		if (all) {
			return jdbc.query("$select $orderBy", rowMapper)
		}
		val wards = wardCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		val depts = deptCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (wards.isEmpty() && depts.isEmpty()) return emptyList()
		val clauses = ArrayList<String>()
		val args = ArrayList<Any?>()
		if (wards.isNotEmpty()) {
			clauses += "w.code IN (${wards.joinToString(",") { "?" }})"
			args.addAll(wards)
		}
		if (depts.isNotEmpty()) {
			clauses += "p.code IN (${depts.joinToString(",") { "?" }})"
			args.addAll(depts)
		}
		return jdbc.query(
			"$select AND (${clauses.joinToString(" OR ")}) $orderBy",
			rowMapper,
			*args.toTypedArray(),
		)
	}

	/** 病区护士数（在职、护理账号、病区 scope）。用于发送前预览。 */
	fun countWardNurses(wardCode: String, excludeEmpNo: String? = null): Int {
		val ward = wardCode.trim()
		if (ward.isEmpty()) return 0
		val exclude = excludeEmpNo?.trim()?.ifBlank { null }
		return jdbc.queryForObject(
			"""
			SELECT COUNT(DISTINCT u.id)
			FROM lmn_sys_user u
			JOIN lmn_sys_user_scope s ON s.user_id = u.id AND s.scope_type = 'WARD' AND s.scope_code = ?
			WHERE u.status = 1 AND u.account_realm = 'CLINICAL'
			  AND (? IS NULL OR UPPER(u.emp_no) <> UPPER(?))
			""".trimIndent(),
			Int::class.java,
			ward,
			exclude,
			exclude,
		) ?: 0
	}

	/** 全院护理账号数。仅 `notice:send-all` 且 `dataScope.all` 可查；默认排除发送人自己。 */
	fun countClinicalUsers(excludeEmpNo: String? = null): Int = jdbc.queryForObject(
		"""
		SELECT COUNT(1) FROM lmn_sys_user
		WHERE status = 1 AND account_realm = 'CLINICAL'
		  AND (? IS NULL OR UPPER(emp_no) <> UPPER(?))
		""".trimIndent(),
		Int::class.java,
		excludeEmpNo?.trim()?.ifBlank { null },
		excludeEmpNo?.trim()?.ifBlank { null },
	) ?: 0

	private fun mapRow(rs: ResultSet) = Row(
		id = rs.getLong("id"),
		title = rs.getString("title"),
		content = rs.getString("content"),
		bizType = rs.getString("biz_type"),
		bizRefId = rs.getString("biz_ref_id"),
		wardCode = rs.getString("ward_code"),
		planNo = rs.getString("plan_no"),
		scope = rs.getString("scope"),
		level = rs.getString("level") ?: AppNoticeLevels.NORMAL,
		screenEnabled = rs.getBoolean("screen_enabled"),
		readAt = rs.getTimestamp("read_at")?.toInstant(),
		ackAt = rs.getTimestamp("ack_at")?.toInstant(),
		withdrawnAt = rs.getTimestamp("withdrawn_at")?.toInstant(),
		createTime = rs.getTimestamp("create_time")?.toInstant(),
		createBy = rs.getString("create_by"),
		createName = rs.getString("create_name"),
	)

	private companion object {
		/** 收件箱/已发送共用的列；`rd` 恒存在（不需要已读时用 `ON 1 = 0` 关联）。 */
		/** 个人收件箱排除本人发送；大屏模式不拼此条件 */
		private const val SELF_EXCLUDE_CLAUSE =
			" AND (n.create_by IS NULL OR UPPER(n.create_by) <> UPPER(?))"

		const val SELECT_COLS = """
			SELECT n.id, n.title, n.content, n.biz_type, n.biz_ref_id, n.ward_code, n.plan_no,
				n.scope, n.level, n.screen_enabled, rd.read_at, rd.ack_at, n.withdrawn_at, n.create_time,
				n.create_by, n.create_name
		"""
	}
}
