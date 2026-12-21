package com.ljq.nursing.modules.surgery.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.surgery.application.SurgeryStatuses
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant

/**
 * 手术台账。一台手术一行，按 (cure_no, his_surgery_id) 幂等。
 *
 * - 取消/完成只改 status，不删行；同一就诊多次手术天然多行。
 * - `status` 是结论码（[SurgeryStatuses]）：-1 未结束 / 1 已完成 / 2 已取消；
 *   「手术中」由 `actual_start_time`（+ 未结束的结论码）表达，时间戳只补不清。
 * - 手术信息只存在本表；任务侧关联走规则派生 payload（surgeryId/surgeryName），无外键列。
 */
@Repository
class SurgeryJdbcRepository(private val jdbc: JdbcTemplate) {

	data class SurgeryUpsert(
		val hisSurgeryId: String,
		val cureNo: String,
		val patientId: String,
		val visitId: Long?,
		val wardCode: String?,
		val surgeryName: String,
		val scheduledTime: Instant?,
		val orName: String?,
		val surgeonName: String?,
		val preOpPrep: String?,
		/** 结论码（[SurgeryStatuses]）：-1 未结束 / 1 已完成 / 2 已取消。 */
		val status: Int,
		/** HIS 报「手术中」时记第一次听到的时刻；只写一次，环节由它推导。 */
		val startedAt: Instant? = null,
		/** HIS 报「已完成」时记的结束时刻；只写一次。 */
		val endedAt: Instant? = null,
		val statusReason: String? = null,
		/** 状态离开取消态（恢复排期等）时置 true：原因列落 NULL，不残留上次取消原因。 */
		val clearStatusReason: Boolean = false,
		val sourceEvent: String = "INTEGRATION",
		val payloadJson: String? = null,
	)

	/**
	 * 写入并返回本地主键；同 (cureNo, hisSurgeryId) 已存在则更新。
	 * 先 UPDATE 后 INSERT（而非先查再插）：同一台手术的排期/进行中两条报文并发到达时，
	 * 唯一键兜底，撞键后回退为更新，不会因并发首推把整条入站事务打失败。
	 */
	fun upsert(row: SurgeryUpsert, actor: AuditActor): Long {
		val now = Timestamp.from(actor.at)
		if (updateExisting(row, actor, now) == 0) {
			// affected=0 也可能是「行在、值完全没变」（同秒重复推），先确认再插
			findId(row.cureNo, row.hisSurgeryId)?.let { return it }
			try {
				insertNew(row, actor, now)
			} catch (_: DuplicateKeyException) {
				updateExisting(row, actor, now)
			}
		}
		return findId(row.cureNo, row.hisSurgeryId)
			?: throw BizException.conflict("手术台账写入失败：${row.cureNo}/${row.hisSurgeryId}")
	}

	private fun insertNew(row: SurgeryUpsert, actor: AuditActor, now: Timestamp): Int = jdbc.update(
		"""
		INSERT INTO lmn_surgery (
			his_surgery_id, cure_no, patient_id, visit_id, ward_code, surgery_name,
			scheduled_time, or_name, surgeon_name, pre_op_prep, status, status_reason,
			actual_start_time, actual_end_time,
			source_event, last_payload, first_received_at, last_received_at,
			create_time, create_by, create_name
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		""".trimIndent(),
		row.hisSurgeryId.trim(),
		row.cureNo.trim(),
		row.patientId,
		row.visitId,
		row.wardCode,
		row.surgeryName,
		row.scheduledTime?.let { Timestamp.from(it) },
		row.orName,
		row.surgeonName,
		row.preOpPrep,
		row.status,
		row.statusReason,
		row.startedAt?.let { Timestamp.from(it) },
		row.endedAt?.let { Timestamp.from(it) },
		row.sourceEvent,
		row.payloadJson,
		now,
		now,
		now,
		actor.empNo,
		actor.name,
	)

	/**
	 * 报文缺省的可选字段不清空既有值；status 以 HIS 最新推送为准，
	 * 但**已完成（DONE）不被旧排期回退**：HIS 重发旧 SCHEDULED/IN_PROGRESS 时保持 1。
	 * 取消态（CANCELLED）**有意不锁**：HIS 取消后重新排期是合法业务，允许新排期回到 -1；
	 * 若产品确认「取消不可恢复」，再在 CASE 中一并锁 2。
	 * 恢复排期（clearStatusReason）时原因列置 NULL，不残留上次取消原因。
	 */
	private fun updateExisting(row: SurgeryUpsert, actor: AuditActor, now: Timestamp): Int {
		val reasonExpr = if (row.clearStatusReason) "NULL" else "COALESCE(?, status_reason)"
		val args = buildList<Any?> {
			add(row.patientId)
			add(row.visitId)
			add(row.wardCode)
			add(row.surgeryName)
			add(row.scheduledTime?.let { Timestamp.from(it) })
			add(row.orName)
			add(row.surgeonName)
			add(row.preOpPrep)
			add(row.status)
			// 时间戳只补不清：HIS 重推排期不会把已记录的「手术中/已结束」时刻抹掉
			add(row.startedAt?.let { Timestamp.from(it) })
			add(row.endedAt?.let { Timestamp.from(it) })
			if (!row.clearStatusReason) add(row.statusReason)
			add(row.sourceEvent)
			add(row.payloadJson)
			add(now)
			add(now)
			add(actor.empNo)
			add(actor.name)
			add(row.cureNo.trim())
			add(row.hisSurgeryId.trim())
		}
		return jdbc.update(
			"""
			UPDATE lmn_surgery SET
				patient_id = ?, visit_id = COALESCE(?, visit_id), ward_code = COALESCE(?, ward_code),
				surgery_name = ?, scheduled_time = COALESCE(?, scheduled_time),
				or_name = COALESCE(?, or_name), surgeon_name = COALESCE(?, surgeon_name),
				pre_op_prep = COALESCE(?, pre_op_prep),
				status = CASE WHEN status = ${SurgeryStatuses.DONE} THEN ${SurgeryStatuses.DONE} ELSE ? END,
				actual_start_time = COALESCE(actual_start_time, ?),
				actual_end_time = COALESCE(actual_end_time, ?), status_reason = $reasonExpr,
				source_event = ?, last_payload = COALESCE(?, last_payload),
				last_received_at = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE cure_no = ? AND his_surgery_id = ?
			""".trimIndent(),
			*args.toTypedArray(),
		)
	}

	fun findId(cureNo: String, hisSurgeryId: String): Long? = jdbc.query(
		"SELECT id FROM lmn_surgery WHERE cure_no = ? AND his_surgery_id = ? LIMIT 1",
		{ rs, _ -> rs.getLong(1) },
		cureNo.trim(),
		hisSurgeryId.trim(),
	).firstOrNull()

	/** 取消只置状态，不动任务与历史；已取消的重复推不重复计数。 */
	fun cancel(cureNo: String, hisSurgeryId: String, reason: String?, actor: AuditActor): Int {
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_surgery SET
				status = ${SurgeryStatuses.CANCELLED}, status_reason = COALESCE(?, status_reason),
				last_received_at = ?, update_time = ?, update_by = ?, update_name = ?
			WHERE cure_no = ? AND his_surgery_id = ? AND status <> ${SurgeryStatuses.CANCELLED}
			""".trimIndent(),
			reason,
			now,
			now,
			actor.empNo,
			actor.name,
			cureNo.trim(),
			hisSurgeryId.trim(),
		)
	}

	/** 该就诊是否还有未结束的手术（排期/进行中）；取消一台不影响同就诊另一台。 */
	fun existsOpenByCureNo(cureNo: String): Boolean = jdbc.queryForObject(
		"""
		SELECT COUNT(*) FROM lmn_surgery
		WHERE cure_no = ? AND status = ${SurgeryStatuses.PENDING}
		""".trimIndent(),
		Int::class.java,
		cureNo.trim(),
	)?.let { it > 0 } ?: false

}
