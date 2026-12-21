package com.ljq.nursing.modules.transfusion.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.common.visit.VisitChargeFilter
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

/**
 * 血袋读写。`status` 是结论码（[BloodBagStatuses]），不带进度；
 * 进度只看 `current_action` 与四个时间戳，所有 mark* 都以时间戳做 CAS 守卫，
 * 命中 0 行即「状态已变化」，由服务层转冲突。末步（nextAction 为空）统一在同一个 UPDATE 里补结论码 1。
 */
@Repository
class BloodBagJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	data class BagRow(
		val id: String,
		val transfusionId: String,
		val transfusionNo: String,
		val category: String,
		val requestNo: String?,
		val cureNo: String,
		val patientId: String,
		val visitId: String?,
		val wardCode: String?,
		val bedNo: String?,
		val patientName: String?,
		val sex: String?,
		val ageText: String?,
		val transfusionStatus: String,
		val productSummary: String?,
		val totalVolume: String?,
		val transfusionStartedAt: Instant?,
		val transfusionEndedAt: Instant?,
		val transfusionReactionFlag: Int,
		val flowVersion: Int,
		val bagNo: String,
		val donationCode: String?,
		val issueNo: String?,
		val outStoreNo: String?,
		val productCode: String?,
		val productName: String,
		val abo: String?,
		val rh: String?,
		val volumeText: String?,
		val expireAt: Instant?,
		val crossmatchResult: String?,
		val receptorAbo: String?,
		val receptorRh: String?,
		/** 结论码：-1 未走完 / 1 已完成 / 2 未执行取消 / 3 执行中作废。 */
		val status: Int,
		val currentAction: String?,
		/** HIS 下发任务携带的计划输血时间。 */
		val planTime: Instant?,
		val issueTime: Instant?,
		val receivedAt: Instant?,
		val startedAt: Instant?,
		val endedAt: Instant?,
		val returnedAt: Instant?,
		val extJson: String?,
	) {
		/** 环节（推导，不落库）：ISSUED / RECEIVED / STARTED / ENDED / RETURNED。 */
		val stage: String
			get() = BloodBagStatuses.stage(receivedAt, startedAt, endedAt, returnedAt)

		/** 还没结论：可以继续执行主链步骤。 */
		val pending: Boolean
			get() = status == BloodBagStatuses.PENDING
	}

	data class Insert(
		val transfusionId: String,
		val bagNo: String,
		val donationCode: String?,
		val requestNo: String?,
		val issueNo: String?,
		val outStoreNo: String?,
		val productCode: String?,
		val productName: String,
		val abo: String?,
		val rh: String?,
		val volumeText: String?,
		val expireAt: Instant?,
		val crossmatchResult: String?,
		val receptorAbo: String?,
		val receptorRh: String?,
		val status: Int = BloodBagStatuses.PENDING,
		val currentAction: String? = "RECEIVE",
		val issueTime: Instant? = null,
		val extJson: String? = null,
	)

	private val select = """
		SELECT b.id, b.transfusion_id, t.transfusion_no, t.category, t.request_no, t.cure_no, t.patient_id, t.visit_id,
			t.ward_code, t.bed_no, t.patient_name, t.sex, t.age_text, t.status AS transfusion_status,
			t.product_summary, t.total_volume, t.started_at AS transfusion_started_at,
			t.ended_at AS transfusion_ended_at, t.reaction_flag AS transfusion_reaction_flag, t.flow_version, b.bag_no, b.donation_code, b.issue_no, b.out_store_no, b.product_code,
			b.product_name, b.abo, b.rh, b.volume_text, b.expire_at, b.crossmatch_result,
			b.receptor_abo, b.receptor_rh, b.status, b.current_action, b.plan_time,
			b.issue_time, b.received_at, b.started_at, b.ended_at, b.returned_at, b.ext_json
		FROM lmn_blood_bag b
		INNER JOIN lmn_blood_transfusion t ON t.id = b.transfusion_id
	""".trimIndent()

	fun findById(id: String): BagRow? =
		jdbc.query("$select WHERE b.id = ?", { rs, _ -> map(rs) }, id.trim()).firstOrNull()

	fun findByCaseAndBag(transfusionId: String, bagNo: String): BagRow? =
		jdbc.query(
			"$select WHERE b.transfusion_id = ? AND b.bag_no = ? LIMIT 1",
			{ rs, _ -> map(rs) },
			transfusionId.trim(),
			bagNo.trim(),
		).firstOrNull()

	fun findLatestByBagNo(cureNo: String, bagNo: String): BagRow? =
		jdbc.query(
			"$select WHERE t.cure_no = ? AND b.bag_no = ? ORDER BY b.create_time DESC LIMIT 1",
			{ rs, _ -> map(rs) },
			cureNo.trim(),
			bagNo.trim(),
		).firstOrNull()

	fun listByTransfusion(transfusionId: String): List<BagRow> =
		jdbc.query(
			"$select WHERE b.transfusion_id = ? ORDER BY b.create_time ASC, b.id ASC",
			{ rs, _ -> map(rs) },
			transfusionId.trim(),
		)

	/** [stage] 传 [BloodBagStatuses.STAGES] 之一，按时间戳筛环节；未知值不筛。 */
	fun listByWard(
		wardKeys: Collection<String>,
		stage: String?,
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int = 200,
	): List<BagRow> {
		val keys = wardKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (keys.isEmpty()) return emptyList()
		val args = mutableListOf<Any>()
		val ph = keys.joinToString(",") { "?" }
		args.addAll(keys)
		// 转科改造（方案B）：病区+在院合并进同一 EXISTS，按病人当前就诊病区过滤。
		val sql = StringBuilder(
			"$select WHERE EXISTS (" +
				" SELECT 1 FROM lmn_visit v" +
				" WHERE v.cure_no = t.cure_no COLLATE utf8mb4_unicode_ci" +
				" AND v.ward_code IN ($ph)" +
				" AND v.status IN (${VisitStatuses.ON_BED_SQL_IN})",
		)
		// 「我的管辖」：责护=本人或病人暂无责护（兜底）；关闭时不加条件
		if (myPatients) VisitChargeFilter.appendDutyNurse(sql, args, "v", viewerEmpNo)
		sql.append(")")
		sql.append(stagePredicate(stage))
		// 待执行（未开始）→ 输注中 → 其余；同一档内按发血时间。
		sql.append(
			" ORDER BY CASE WHEN b.started_at IS NULL THEN 0 WHEN b.ended_at IS NULL THEN 1 ELSE 2 END," +
				" b.issue_time IS NULL, b.issue_time ASC, b.create_time ASC LIMIT ?",
		)
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	fun listByCure(cureNo: String, stage: String?, limit: Int = 100): List<BagRow> {
		val args = mutableListOf<Any>(cureNo.trim())
		val sql = StringBuilder("$select WHERE t.cure_no = ?")
		sql.append(stagePredicate(stage))
		sql.append(" ORDER BY b.create_time DESC LIMIT ?")
		args.add(limit.coerceIn(1, 500))
		return jdbc.query(sql.toString(), { rs, _ -> map(rs) }, *args.toTypedArray())
	}

	/** 环节 → SQL 条件（无参数，纯时间戳判定，与 [BagRow.stage] 同源）。 */
	private fun stagePredicate(stage: String?): String = when (BloodBagStatuses.normalizeStage(stage)) {
		BloodBagStatuses.STAGE_ISSUED -> " AND b.received_at IS NULL AND b.started_at IS NULL"
		BloodBagStatuses.STAGE_RECEIVED -> " AND b.received_at IS NOT NULL AND b.started_at IS NULL"
		BloodBagStatuses.STAGE_STARTED -> " AND b.started_at IS NOT NULL AND b.ended_at IS NULL"
		BloodBagStatuses.STAGE_ENDED -> " AND b.ended_at IS NOT NULL AND b.returned_at IS NULL"
		BloodBagStatuses.STAGE_RETURNED -> " AND b.returned_at IS NOT NULL"
		else -> ""
	}

	fun insert(row: Insert, actor: AuditActor): String {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		jdbc.update(
			"""
			INSERT INTO lmn_blood_bag (
				id, transfusion_id, bag_no, donation_code, request_no, issue_no, out_store_no,
				product_code, product_name, abo, rh, volume_text, expire_at, crossmatch_result,
				receptor_abo, receptor_rh, status, current_action, issue_time, ext_json,
				create_time, create_by, create_name
			) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
			""".trimIndent(),
			id,
			row.transfusionId,
			row.bagNo.trim(),
			row.donationCode?.trim()?.takeIf { it.isNotEmpty() },
			row.requestNo?.trim()?.takeIf { it.isNotEmpty() },
			row.issueNo?.trim()?.takeIf { it.isNotEmpty() },
			row.outStoreNo?.trim()?.takeIf { it.isNotEmpty() },
			row.productCode?.trim()?.takeIf { it.isNotEmpty() },
			row.productName.trim(),
			row.abo?.trim()?.takeIf { it.isNotEmpty() },
			row.rh?.trim()?.takeIf { it.isNotEmpty() },
			row.volumeText?.trim()?.takeIf { it.isNotEmpty() },
			row.expireAt?.let { Timestamp.from(it) },
			row.crossmatchResult?.trim()?.takeIf { it.isNotEmpty() },
			row.receptorAbo?.trim()?.takeIf { it.isNotEmpty() },
			row.receptorRh?.trim()?.takeIf { it.isNotEmpty() },
			row.status,
			row.currentAction,
			row.issueTime?.let { Timestamp.from(it) },
			row.extJson,
			now, actor.empNo, actor.name,
		)
		return id
	}

	/** 重复发血只更新快照字段：仅未开始输注的袋（已发血/已核收）可改。 */
	fun updateIssue(row: BagRow, upd: Insert, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_blood_bag SET
				donation_code = COALESCE(?, donation_code), request_no = COALESCE(?, request_no),
				issue_no = COALESCE(?, issue_no), out_store_no = COALESCE(?, out_store_no),
				product_code = COALESCE(?, product_code), product_name = ?,
				abo = COALESCE(?, abo), rh = COALESCE(?, rh), volume_text = COALESCE(?, volume_text),
				expire_at = COALESCE(?, expire_at), crossmatch_result = COALESCE(?, crossmatch_result),
				receptor_abo = COALESCE(?, receptor_abo), receptor_rh = COALESCE(?, receptor_rh),
				issue_time = COALESCE(issue_time, ?), ext_json = COALESCE(?, ext_json),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING} AND started_at IS NULL
			""".trimIndent(),
			upd.donationCode?.trim()?.takeIf { it.isNotEmpty() },
			upd.requestNo?.trim()?.takeIf { it.isNotEmpty() },
			upd.issueNo?.trim()?.takeIf { it.isNotEmpty() },
			upd.outStoreNo?.trim()?.takeIf { it.isNotEmpty() },
			upd.productCode?.trim()?.takeIf { it.isNotEmpty() },
			upd.productName.trim(),
			upd.abo?.trim()?.takeIf { it.isNotEmpty() },
			upd.rh?.trim()?.takeIf { it.isNotEmpty() },
			upd.volumeText?.trim()?.takeIf { it.isNotEmpty() },
			upd.expireAt?.let { Timestamp.from(it) },
			upd.crossmatchResult?.trim()?.takeIf { it.isNotEmpty() },
			upd.receptorAbo?.trim()?.takeIf { it.isNotEmpty() },
			upd.receptorRh?.trim()?.takeIf { it.isNotEmpty() },
			upd.issueTime?.let { Timestamp.from(it) },
			upd.extJson,
			now, actor.empNo, actor.name, row.id,
		)
	}

	/** HIS 下发任务携带的计划输血时间。 */
	fun setPlanTime(id: String, at: Instant, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_bag SET plan_time = ?, update_time = ?, update_by = ?, update_name = ? WHERE id = ?",
			Timestamp.from(at), Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markReceived(id: String, at: Instant, nextAction: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ?, received_at = COALESCE(received_at, ?),
				current_action = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING}
				AND received_at IS NULL AND started_at IS NULL
			""".trimIndent(),
			conclusion(nextAction), Timestamp.from(at), nextAction,
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markStarted(id: String, at: Instant, nextAction: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ?, started_at = COALESCE(started_at, ?),
				current_action = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING} AND started_at IS NULL
			""".trimIndent(),
			conclusion(nextAction), Timestamp.from(at), nextAction,
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markEnded(id: String, at: Instant, nextAction: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ?, ended_at = COALESCE(ended_at, ?),
				current_action = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING}
				AND started_at IS NOT NULL AND ended_at IS NULL
			""".trimIndent(),
			conclusion(nextAction), Timestamp.from(at), nextAction,
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	fun markReturned(id: String, at: Instant, nextAction: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ?, returned_at = COALESCE(returned_at, ?),
				current_action = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING} AND returned_at IS NULL
				AND (started_at IS NULL OR ended_at IS NOT NULL)
			""".trimIndent(),
			conclusion(nextAction), Timestamp.from(at), nextAction,
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/**
	 * 只推进当前动作（观察/自定义执行/文书等不改变时间戳的步骤）。
	 * [nextAction] 为空即流程末步：同一个 UPDATE 补结论码 1，与床旁一致。
	 * 已取消/作废的血袋命中 0 行，服务层据此冲突。
	 */
	fun advanceAction(id: String, expectedAction: String, nextAction: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ?, current_action = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING} AND current_action = ?
			""".trimIndent(),
			conclusion(nextAction), nextAction,
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(), expectedAction.trim(),
		)

	/** 抽数快照回写（动态 action 为键，保留其它扩展键）。 */
	fun updateExtJson(id: String, extJson: String?, actor: AuditActor): Int =
		jdbc.update(
			"UPDATE lmn_blood_bag SET ext_json = ?, update_time = ?, update_by = ?, update_name = ? WHERE id = ?",
			extJson, Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/** HIS 停嘱：尚未开始输注的袋直接取消（未执行取消），current_action 留着供事后看清停在哪一步。 */
	fun cancelOpen(id: String, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ${BloodBagStatuses.CANCELLED},
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING} AND started_at IS NULL
			""".trimIndent(),
			Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/** 执行中作废：输注中（已开始未结束）被 HIS 停嘱/作废，终止血袋。 */
	fun markVoided(id: String, at: Instant, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_blood_bag SET status = ${BloodBagStatuses.VOIDED}, ended_at = COALESCE(ended_at, ?),
				current_action = NULL, update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${BloodBagStatuses.PENDING}
				AND started_at IS NOT NULL AND ended_at IS NULL
			""".trimIndent(),
			Timestamp.from(at), Timestamp.from(actor.at), actor.empNo, actor.name, id.trim(),
		)

	/**
	 * 病例内仍在输注链上的袋数——为 0 才允许病例收尾。
	 * 判定只看时间戳与是否中止：未结束、未回收、未取消/作废即为在链上。
	 */
	fun countActiveByCase(transfusionId: String): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_blood_bag WHERE transfusion_id = ?" +
				" AND status = ${BloodBagStatuses.PENDING}" +
				" AND ended_at IS NULL AND returned_at IS NULL",
			Int::class.java,
			transfusionId.trim(),
		) ?: 0

	/** 病例内停在某环节且未走完的袋数（多袋病例判断是否都核收完）。 */
	fun countByCaseStage(transfusionId: String, stage: String): Int {
		val cond = stagePredicate(stage)
		if (cond.isEmpty()) return 0
		return jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_blood_bag b WHERE b.transfusion_id = ?" +
				" AND b.status = ${BloodBagStatuses.PENDING}$cond",
			Int::class.java,
			transfusionId.trim(),
		) ?: 0
	}

	/** 末步（无后续步骤）即结论 1；否则仍是未走完。 */
	private fun conclusion(nextAction: String?): Int =
		if (nextAction == null) BloodBagStatuses.DONE else BloodBagStatuses.PENDING

	private fun map(rs: ResultSet): BagRow =
		BagRow(
			id = rs.getString("id"),
			transfusionId = rs.getString("transfusion_id"),
			transfusionNo = rs.getString("transfusion_no"),
			category = rs.getString("category"),
			requestNo = rs.getString("request_no"),
			cureNo = rs.getString("cure_no"),
			patientId = rs.getString("patient_id"),
			visitId = rs.getString("visit_id"),
			wardCode = rs.getString("ward_code"),
			bedNo = rs.getString("bed_no"),
			patientName = rs.getString("patient_name"),
			sex = rs.getString("sex"),
			ageText = rs.getString("age_text"),
			transfusionStatus = rs.getString("transfusion_status"),
			productSummary = rs.getString("product_summary"),
			totalVolume = rs.getString("total_volume"),
			transfusionStartedAt = rs.getTimestamp("transfusion_started_at")?.toInstant(),
			transfusionEndedAt = rs.getTimestamp("transfusion_ended_at")?.toInstant(),
			transfusionReactionFlag = rs.getInt("transfusion_reaction_flag"),
			flowVersion = rs.getInt("flow_version"),
			bagNo = rs.getString("bag_no"),
			donationCode = rs.getString("donation_code"),
			issueNo = rs.getString("issue_no"),
			outStoreNo = rs.getString("out_store_no"),
			productCode = rs.getString("product_code"),
			productName = rs.getString("product_name"),
			abo = rs.getString("abo"),
			rh = rs.getString("rh"),
			volumeText = rs.getString("volume_text"),
			expireAt = rs.getTimestamp("expire_at")?.toInstant(),
			crossmatchResult = rs.getString("crossmatch_result"),
			receptorAbo = rs.getString("receptor_abo"),
			receptorRh = rs.getString("receptor_rh"),
			status = rs.getInt("status"),
			currentAction = rs.getString("current_action"),
			planTime = rs.getTimestamp("plan_time")?.toInstant(),
			issueTime = rs.getTimestamp("issue_time")?.toInstant(),
			receivedAt = rs.getTimestamp("received_at")?.toInstant(),
			startedAt = rs.getTimestamp("started_at")?.toInstant(),
			endedAt = rs.getTimestamp("ended_at")?.toInstant(),
			returnedAt = rs.getTimestamp("returned_at")?.toInstant(),
			extJson = rs.getString("ext_json"),
		)
}
