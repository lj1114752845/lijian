package com.ljq.nursing.modules.nursetask.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/**
 * 护理任务状态操作：取消/作废、指派清理、打回、完成/拒药。
 * 读路径见 [NurseTaskReader]，写路径见 [NurseTaskWriter]；
 * 对外仍由 [NurseTaskJdbcRepository] 门面统一暴露。
 *
 * 逾期不是状态：本类没有任何「改成已超时」的写操作，逾期由读路径按 due_time 实时判定。
 */
@Repository
class NurseTaskStatusOps(
	private val jdbc: JdbcTemplate,
	private val reader: NurseTaskReader,
) {
	/**
	 * HIS/外部取消：待办·未执行(-1/5) → 已取消(2)；已完成(1) → 已执行作废(4)。
	 * @return 受影响行数
	 */
	fun cancelBySourceExact(sourceType: String, sourceRefId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = CASE WHEN status = ${NurseTaskStatus.DONE}
					THEN ${NurseTaskStatus.DONE_CANCELLED} ELSE ${NurseTaskStatus.CANCELLED} END,
				list_open = 0,
				list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ? AND source_ref_id = ? AND status IN (${NurseTaskStatus.CANCELLABLE_SQL_IN})
			""".trimIndent(),
			at,
			at,
			actor.empNo,
			actor.name,
			sourceType,
			sourceRefId.trim(),
		)
	}

	/** 台账关闭只取消未执行任务；已完成记录必须保留，不能被后续切批/出院改成已执行作废。 */
	fun cancelPendingBySourceExact(sourceType: String, sourceRefId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ${NurseTaskStatus.CANCELLED},
				list_open = 0,
				list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ? AND source_ref_id = ?
				AND status IN (${NurseTaskStatus.PENDING}, ${NurseTaskStatus.SKIP})
			""".trimIndent(),
			at,
			at,
			actor.empNo,
			actor.name,
			sourceType,
			sourceRefId.trim(),
		)
	}

	/** 停嘱/作废：按 payload.hisOrderId 作废 HIS_EXEC（待办→2、已完成→4）。 */
	fun cancelOpenHisExecByHisOrderId(hisOrderId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		val oid = hisOrderId.trim()
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = CASE WHEN status = ${NurseTaskStatus.DONE}
					THEN ${NurseTaskStatus.DONE_CANCELLED} ELSE ${NurseTaskStatus.CANCELLED} END,
				list_open = 0,
				list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ?
				AND status IN (${NurseTaskStatus.CANCELLABLE_SQL_IN})
				AND (
					JSON_UNQUOTE(JSON_EXTRACT(payload, '$.hisOrderId')) = ?
					OR JSON_EXTRACT(payload, '$.hisOrderId') = ?
				)
			""".trimIndent(),
			at,
			at,
			actor.empNo,
			actor.name,
			NurseTaskSourceTypes.HIS_EXEC,
			oid,
			oid,
		)
	}

	/**
	 * 转科：清空该就诊未完成（status = -1）任务上的责任人，避免旧病区指派锁死新病区。
	 * @return 影响行数
	 */
	fun clearAssigneeByCureNo(cureNo: String, actor: AuditActor): Int {
		val cure = cureNo.trim()
		if (cure.isEmpty()) return 0
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				assignee_emp_no = NULL, assignee_name = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE UPPER(cure_no) = UPPER(?)
				AND status = ${NurseTaskStatus.PENDING}
				AND NULLIF(TRIM(assignee_emp_no), '') IS NOT NULL
			""".trimIndent(),
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			cure,
		)
	}

	/** 已完成任务打回待办：保留 content，可改写 payload（打回原因、上次证据）。 */
	fun reopenDoneById(id: String, payload: String?, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ${NurseTaskStatus.PENDING},
				list_open = 1,
				list_rank_time = COALESCE(create_time, ?),
				payload = ?,
				complete_time = NULL, complete_by = NULL, complete_name = NULL,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${NurseTaskStatus.DONE}
			""".trimIndent(),
			at,
			payload,
			at,
			actor.empNo,
			actor.name,
			id.trim(),
		)
	}

	/** 按外部来源完成未完成任务（status = -1）。 */
	fun completeBySource(sourceType: String, sourceRefId: String, actor: AuditActor): Int {
		val row = reader.findBySource(sourceType, sourceRefId) ?: return 0
		if (!NurseTaskStatus.isOpen(row.status)) return 0
		return complete(row.id, actor)
	}

	/** 拒药/挂起：待办 → SKIP(5)，并写入 payload。 */
	fun markSkipped(id: String, payload: String?, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ${NurseTaskStatus.SKIP},
				list_open = 0,
				list_rank_time = ?,
				payload = COALESCE(?, payload),
				complete_time = ?, complete_by = ?, complete_name = ?,
				executor_emp_no = COALESCE(executor_emp_no, ?),
				executor_name = COALESCE(executor_name, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
			""".trimIndent(),
			at,
			payload,
			at,
			actor.empNo,
			actor.name,
			actor.empNo,
			actor.name,
			at,
			actor.empNo,
			actor.name,
			id.trim(),
		)
	}

	/** 拒药/挂起：待办 → SKIP(5)。 */
	fun skip(id: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ${NurseTaskStatus.SKIP},
				list_open = 0,
				list_rank_time = ?,
				complete_time = ?, complete_by = ?, complete_name = ?,
				executor_emp_no = COALESCE(executor_emp_no, ?),
				executor_name = COALESCE(executor_name, ?),
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
			""".trimIndent(),
			at, at, actor.empNo, actor.name, actor.empNo, actor.name, at, actor.empNo, actor.name, id,
		)
	}

	/**
	 * 完成任务：待办(-1) → 已完成(1)。
	 * 「超时完成」不落库：读路径按 `complete_time > due_time` 判定（[NurseTaskStatus.isDoneLate]）。
	 */
	fun complete(id: String, actor: AuditActor, sourceRecordId: String? = null): Int {
		val recordId = sourceRecordId?.trim()?.ifBlank { null }
		val at = Timestamp.from(actor.at)
		return if (recordId != null) {
			jdbc.update(
				"""
				UPDATE lmn_nurse_task SET
					status = ${NurseTaskStatus.DONE},
					list_open = 0,
					list_rank_time = ?,
					source_record_id = COALESCE(source_record_id, ?),
					complete_time = ?, complete_by = ?, complete_name = ?,
					executor_emp_no = COALESCE(executor_emp_no, ?),
					executor_name = COALESCE(executor_name, ?),
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
				""".trimIndent(),
				at,
				recordId,
				at,
				actor.empNo,
				actor.name,
				actor.empNo,
				actor.name,
				at,
				actor.empNo,
				actor.name,
				id,
			)
		} else {
			jdbc.update(
				"""
				UPDATE lmn_nurse_task SET
					status = ${NurseTaskStatus.DONE},
					list_open = 0,
					list_rank_time = ?,
					complete_time = ?, complete_by = ?, complete_name = ?,
					executor_emp_no = COALESCE(executor_emp_no, ?),
					executor_name = COALESCE(executor_name, ?),
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
				""".trimIndent(),
				at,
				at,
				actor.empNo,
				actor.name,
				actor.empNo,
				actor.name,
				at,
				actor.empNo,
				actor.name,
				id,
			)
		}
	}
}