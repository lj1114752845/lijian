package com.ljq.nursing.modules.nursetask.infra

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository.ExternalTaskInsert
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository.UpsertResult
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Timestamp

/**
 * 护理任务写路径：外部任务 upsert/插入、payload 更新与字段级合并、高危来源打标。
 * 读路径见 [NurseTaskReader]，状态操作见 [NurseTaskStatusOps]；
 * 对外仍由 [NurseTaskJdbcRepository] 门面统一暴露。
 */
@Repository
class NurseTaskWriter(
	private val jdbc: JdbcTemplate,
	private val reader: NurseTaskReader,
) {
	private val payloadMapper = ObjectMapper()

	companion object {
		/**
		 * 01-H3：护理侧 payload 进度键，HIS 重推字段级合并时保留（入站缺失则留旧值）。
		 * 与 BedsideWorkJdbcRepository.NURSING_PROGRESS_KEYS 同口径。
		 */
		private val NURSING_PROGRESS_KEYS = setOf(
			"infusionPhase", "skinPhase",
			"startedAt", "endedAt", "dripRate", "pumpRate",
			"startEmpNo", "startEmpName", "endEmpNo", "endEmpName",
			"sheetCode", "rejectReason",
			"parentTaskId", "evidenceForms", "measureId",
		)
	}

	/**
	 * 按 source_type + source_ref_id 插入或更新未完成任务。
	 * @return CREATED / UPDATED / SKIPPED（已完成等终态不覆盖）
	 */
	fun upsertExternal(task: ExternalTaskInsert, actor: AuditActor): UpsertResult {
		// source_ref_id 禁止空串（UK 对 NULL 不约束；空串会撞唯一键）
		if (task.sourceRefId.trim().isEmpty()) return UpsertResult.SKIPPED
		val existing = reader.findBySource(task.sourceType, task.sourceRefId.trim())
		if (existing == null) {
			insertExternalForce(task, actor) ?: return UpsertResult.SKIPPED
			return UpsertResult.CREATED
		}
		if (!NurseTaskStatus.isOpen(existing.status)) {
			return UpsertResult.SKIPPED
		}
		val now = Timestamp.from(actor.at)
		// HIS 重推不得清空护士指派/已绑文书（COALESCE 保留旧值），payload 字段级合并保留护理进度
		val mergedPayload = mergeExternalPayload(existing.payload, task.payload)
		val affected = jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				task_type = ?, title = ?, content = ?, usage_text = ?, freq = ?,
				patient_id = ?, visit_id = ?, cure_no = ?, ward_code = ?,
				plan_time = ?, due_time = ?,
				assignee_emp_no = COALESCE(?, assignee_emp_no), assignee_name = COALESCE(?, assignee_name),
				source_event = ?, source_sub_code = ?, sheet_code = COALESCE(?, sheet_code), payload = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
			""".trimIndent(),
			task.taskType,
			task.title,
			task.content,
			task.usageText,
			task.freq,
			task.patientId,
			task.visitId,
			task.cureNo,
			task.wardCode,
			task.planTime?.let { Timestamp.from(it) },
			task.dueTime?.let { Timestamp.from(it) },
			task.assigneeEmpNo,
			task.assigneeName,
			task.sourceEvent,
			task.sourceSubCode,
			task.sheetCode,
			mergedPayload,
			now,
			actor.empNo,
			actor.name,
			existing.id,
		)
		// 读-改-写间被并发完成/取消 → 守卫不命中，按终态不覆盖处理
		return if (affected > 0) UpsertResult.UPDATED else UpsertResult.SKIPPED
	}

	/**
	 * 告知类任务（无需执行）upsert：与 [upsertExternal] 不同，允许覆盖「无需执行(6)/已取消(2)」，
	 * 便于 HIS 重推刷新时间、取消后重新排期恢复展示；已完成/作废等仍不覆盖。
	 */
	fun upsertNotice(task: ExternalTaskInsert, actor: AuditActor): UpsertResult {
		if (task.sourceRefId.trim().isEmpty()) return UpsertResult.SKIPPED
		val existing = reader.findBySource(task.sourceType, task.sourceRefId.trim())
		if (existing == null) {
			insertExternalForce(task, actor) ?: return UpsertResult.SKIPPED
			return UpsertResult.CREATED
		}
		val now = Timestamp.from(actor.at)
		val rank = task.planTime?.let { Timestamp.from(it) } ?: now
		val affected = jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				task_type = ?, title = ?, content = ?, freq = ?,
				patient_id = ?, visit_id = ?, cure_no = ?, ward_code = ?,
				plan_time = ?, due_time = ?,
				status = ?, list_open = ?, list_rank_time = ?,
				source_event = ?, payload = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND status IN (${NurseTaskStatus.NOTICE_REFRESHABLE_SQL_IN})
			""".trimIndent(),
			task.taskType,
			task.title,
			task.content,
			task.freq,
			task.patientId,
			task.visitId,
			task.cureNo,
			task.wardCode,
			task.planTime?.let { Timestamp.from(it) },
			task.dueTime?.let { Timestamp.from(it) },
			task.status,
			NurseTaskStatus.listOpenFlag(task.status),
			rank,
			task.sourceEvent,
			task.payload,
			now,
			actor.empNo,
			actor.name,
			existing.id,
		)
		return if (affected > 0) UpsertResult.UPDATED else UpsertResult.SKIPPED
	}

	/** 出院关闭护理规则派生的未执行文书任务，已完成历史保持原状。 */
	fun cancelUnexecutedSheetTasksByCureNo(cureNo: String, actor: AuditActor): Int {
		val cure = cureNo.trim()
		if (cure.isEmpty()) return 0
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ?, list_open = 0, list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE cure_no = ? AND source_type = ?
				AND status IN (${NurseTaskStatus.UNEXECUTED_CANCELLABLE_SQL_IN})
			""".trimIndent(),
			NurseTaskStatus.CANCELLED,
			at,
			at,
			actor.empNo,
			actor.name,
			cure,
			NurseTaskSourceTypes.SHEET,
		)
	}

	fun cancelPendingByCareItemIds(itemIds: Collection<String>, actor: AuditActor): Int {
		val ids = itemIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		if (ids.isEmpty()) return 0
		val at = Timestamp.from(actor.at)
		val placeholders = ids.joinToString(",") { "?" }
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ?, list_open = 0, list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE status IN (${NurseTaskStatus.UNEXECUTED_CANCELLABLE_SQL_IN})
				AND care_item_id IN ($placeholders)
			""".trimIndent(),
			NurseTaskStatus.CANCELLED,
			at,
			at,
			actor.empNo,
			actor.name,
			*ids.toTypedArray(),
		)
	}

	fun insertFirstCareTask(
		itemId: String,
		title: String,
		freq: String?,
		patientId: String,
		visitId: String?,
		cureNo: String,
		recordId: String?,
		ruleCode: String?,
		sheetCode: String?,
		dueTime: java.time.Instant,
		payload: String?,
		actor: AuditActor,
	): Int {
		val pending = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_nurse_task WHERE care_item_id = ? AND status = ?",
			Int::class.javaObjectType,
			itemId.trim(),
			NurseTaskStatus.PENDING,
		) ?: 0
		if (pending > 0) return 0
		val now = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			INSERT INTO lmn_nurse_task (
				id, care_item_id, task_type, title, content, usage_text, freq, status,
				list_open, list_rank_time,
				patient_id, visit_id, cure_no, plan_time, due_time,
				source_type, source_ref_id,
				source_event, source_record_id, source_sub_code, sheet_code, payload,
				create_time, create_by, create_name
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, 'CARE_RULE', NULL, 'SHEET_ARCHIVED', ?, ?, ?, ?, ?, ?, ?)
			""".trimIndent(),
			TimeOrderedUuid.next(),
			itemId.trim(),
			NurseTaskTypes.PATROL,
			title,
			title,
			"床旁巡视",
			freq,
			NurseTaskStatus.PENDING,
			now,
			patientId,
			visitId,
			cureNo,
			now,
			Timestamp.from(dueTime),
			recordId,
			ruleCode,
			sheetCode,
			payload,
			now,
			actor.empNo,
			actor.name,
		)
	}

	/** 告知类任务取消：仅作用于待办/无需执行，已有结论（完成/作废等）不覆盖。 */
	fun cancelNotice(sourceType: String, sourceRefId: String, actor: AuditActor): Int {
		val at = Timestamp.from(actor.at)
		return jdbc.update(
			"""
			UPDATE lmn_nurse_task SET
				status = ?, list_open = 0, list_rank_time = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE source_type = ? AND source_ref_id = ? AND status IN (${NurseTaskStatus.NOTICE_CANCELLABLE_SQL_IN})
			""".trimIndent(),
			NurseTaskStatus.CANCELLED,
			at,
			at,
			actor.empNo,
			actor.name,
			sourceType,
			sourceRefId.trim(),
		)
	}

	/**
	 * 01-H3：外部重推 payload 字段级合并——HIS 来源键以入站为准覆盖，
	 * 护理侧进度键入站缺失时保留旧值；入站缺 payload 时整体保留旧载荷。
	 */
	private fun mergeExternalPayload(oldRaw: String?, incomingRaw: String?): String? {
		if (incomingRaw.isNullOrBlank()) return oldRaw
		val oldNode = parsePayloadObject(oldRaw) ?: return incomingRaw
		val incomingNode = parsePayloadObject(incomingRaw) ?: return incomingRaw
		// 护理侧进度键：evidenceForms 已交证据（CAS 写入）、measureId 高危、
		// parentTaskId 衍生任务关联等，HIS 重推不得抹掉
		for (key in NURSING_PROGRESS_KEYS) {
			val oldVal = oldNode.get(key)
			if (oldVal != null && !oldVal.isNull && incomingNode.get(key) == null) {
				incomingNode.set<JsonNode>(key, oldVal)
			}
		}
		return payloadMapper.writeValueAsString(incomingNode)
	}

	private fun parsePayloadObject(raw: String?): ObjectNode? {
		if (raw.isNullOrBlank()) return null
		return try {
			payloadMapper.readTree(raw) as? ObjectNode
		} catch (_: Exception) {
			null
		}
	}

	private fun insertExternalForce(task: ExternalTaskInsert, actor: AuditActor): String? {
		val id = TimeOrderedUuid.next()
		val now = Timestamp.from(actor.at)
		val rank = task.planTime?.let { Timestamp.from(it) } ?: now
		return try {
			jdbc.update(
				"""
				INSERT INTO lmn_nurse_task (
					id, care_item_id, task_type, title, content, usage_text, freq, status,
					list_open, list_rank_time,
					patient_id, visit_id, cure_no, ward_code, plan_time, due_time,
					assignee_emp_no, assignee_name,
					source_type, source_ref_id, source_event, source_record_id, source_sub_code, sheet_code, payload,
					create_time, create_by, create_name
				) VALUES (?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?)
				""".trimIndent(),
				id,
				task.taskType,
				task.title,
				task.content,
				task.usageText,
				task.freq,
				task.status,
				NurseTaskStatus.listOpenFlag(task.status),
				rank,
				task.patientId,
				task.visitId,
				task.cureNo,
				task.wardCode,
				task.planTime?.let { Timestamp.from(it) },
				task.dueTime?.let { Timestamp.from(it) },
				task.assigneeEmpNo,
				task.assigneeName,
				task.sourceType,
				task.sourceRefId.trim().ifBlank { null },
				task.sourceEvent,
				task.sourceSubCode,
				task.sheetCode,
				task.payload,
				now,
				actor.empNo,
				actor.name,
			)
			id
		} catch (_: DuplicateKeyException) {
			null
		}
	}

	fun updatePayload(id: String, payload: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_nurse_task SET payload = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ?
			""".trimIndent(),
			payload,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id.trim(),
		)

	/**
	 * 证据「读-改-写」并发保护（CAS）：仅当 payload 仍等于读取时的快照才写入。
	 * 返回 0 = 期间已被他人修改，调用方应冲突重试，避免整包覆盖他人证据。
	 */
	fun updatePayloadIfUnchanged(id: String, expectedPayload: String?, payload: String?, actor: AuditActor): Int =
		jdbc.update(
			"""
			UPDATE lmn_nurse_task SET payload = ?,
				update_time = ?, update_by = ?, update_name = ?
			WHERE id = ? AND payload <=> ?
			""".trimIndent(),
			payload,
			Timestamp.from(actor.at),
			actor.empNo,
			actor.name,
			id.trim(),
			expectedPayload,
		)

	/**
	 * 高危一次性：改 source 为 RISK_MEASURE + measureId，并写入 payload。
	 * 定时巡视多任务不可共用同一 source_ref，仅合并 payload。
	 */
	fun markQcRiskOrigin(
		id: String,
		oneshot: Boolean,
		measureId: Long,
		payload: String?,
		actor: AuditActor,
	): Int {
		val at = Timestamp.from(actor.at)
		return if (oneshot) {
			jdbc.update(
				"""
				UPDATE lmn_nurse_task SET
					source_type = ?, source_ref_id = ?, payload = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
				""".trimIndent(),
				NurseTaskSourceTypes.RISK_MEASURE,
				measureId.toString(),
				payload,
				at,
				actor.empNo,
				actor.name,
				id.trim(),
			)
		} else {
			jdbc.update(
				"""
				UPDATE lmn_nurse_task SET payload = ?,
					update_time = ?, update_by = ?, update_name = ?
				WHERE id = ? AND status = ${NurseTaskStatus.PENDING}
				""".trimIndent(),
				payload,
				at,
				actor.empNo,
				actor.name,
				id.trim(),
			)
		}
	}
}