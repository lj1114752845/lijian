package com.ljq.nursing.modules.nursetask.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.Instant

/**
 * 护理任务仓储门面：公开签名保持不变，内部按操作委托——
 * 读路径 [NurseTaskReader]、写路径 [NurseTaskWriter]、状态操作 [NurseTaskStatusOps]。
 * TaskRow / ExternalTaskInsert / UpsertResult 为本域共享契约，保留在本文件。
 */
@Repository
class NurseTaskJdbcRepository(
	private val jdbc: JdbcTemplate,
) {
	private val reader = NurseTaskReader(jdbc)
	private val writer = NurseTaskWriter(jdbc, reader)
	private val statusOps = NurseTaskStatusOps(jdbc, reader)

	data class TaskRow(
		val id: String,
		val careItemId: String?,
		val taskType: String,
		val title: String,
		val content: String?,
		val usageText: String?,
		val freq: String?,
		val status: Int,
		/** 物化排序：1=待办（status = -1）置顶 */
		val listOpen: Int = NurseTaskStatus.listOpenFlag(status),
		val listRankTime: Instant? = null,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val wardCode: String? = null,
		val bedNo: String? = null,
		val patientName: String? = null,
		val planTime: Instant?,
		val dueTime: Instant?,
		val assigneeEmpNo: String? = null,
		val assigneeName: String? = null,
		val executorEmpNo: String?,
		val executorName: String?,
		val sourceType: String,
		val sourceRefId: String?,
		val sourceEvent: String?,
		val sourceRecordId: String?,
		val sourceSubCode: String?,
		val sheetCode: String?,
		val payload: String?,
		val completeTime: Instant?,
		val completeBy: String?,
		val completeName: String?,
		val createTime: Instant?,
		val createBy: String?,
		val createName: String?,
		val updateTime: Instant?,
		val updateBy: String?,
		val updateName: String?,
	)

	data class ExternalTaskInsert(
		val taskType: String,
		val title: String,
		val content: String?,
		val usageText: String?,
		val freq: String?,
		val status: Int = NurseTaskStatus.PENDING,
		val patientId: String,
		val visitId: String?,
		val cureNo: String,
		val wardCode: String? = null,
		val planTime: Instant?,
		val dueTime: Instant?,
		val assigneeEmpNo: String? = null,
		val assigneeName: String? = null,
		val sourceType: String,
		val sourceRefId: String,
		val sourceEvent: String? = null,
		val sourceSubCode: String? = null,
		val sheetCode: String? = null,
		val payload: String? = null,
	)

	enum class UpsertResult { CREATED, UPDATED, SKIPPED }

	/**
	 * 按病人查任务。
	 * [viewerEmpNo] 非空时：有指派仅本人可见，无指派该病人页仍可见。
	 */
	fun findByCureNo(
		cureNo: String,
		status: Int? = null,
		sourceType: String? = null,
		taskType: String? = null,
		viewerEmpNo: String? = null,
		limit: Int? = null,
	): List<TaskRow> = reader.findByCureNo(cureNo, status, sourceType, taskType, viewerEmpNo, limit)

	/**
	 * 按病区查任务：
	 * 1) 有就诊号：经 lmn_visit 关联病区；
	 * 2) 无就诊号：用任务 ward_code 锚病区（检查整改等）。
	 * wardKeys 同时匹配 ward_code / 科室 code / his_code。keys 为空返回空。
	 */
	fun findByWardKeys(
		wardKeys: Collection<String>,
		status: Int? = null,
		cureNo: String? = null,
		sourceType: String? = null,
		taskType: String? = null,
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int? = null,
	): List<TaskRow> = reader.findByWardKeys(wardKeys, status, cureNo, sourceType, taskType, viewerEmpNo, myPatients, limit)

	fun findById(id: String): TaskRow? = reader.findById(id)

	/** 病区时间轴：当天起全部任务 + 更早未完成/无需执行 + 未排期未完成；cureNos 为空即整病区。 */
	fun findTimelineByWardKeys(
		wardKeys: Collection<String>,
		historyFloor: Instant,
		cureNos: Collection<String> = emptyList(),
		viewerEmpNo: String? = null,
		myPatients: Boolean = false,
		limit: Int = 2000,
	): List<TaskRow> =
		reader.findTimelineByWardKeys(wardKeys, historyFloor, cureNos, viewerEmpNo, myPatients, limit)

	/**
	 * 按 source_type + source_ref_id 插入或更新未完成任务。
	 * @return CREATED / UPDATED / SKIPPED（已完成等终态不覆盖）
	 */
	fun upsertExternal(task: ExternalTaskInsert, actor: AuditActor): UpsertResult = writer.upsertExternal(task, actor)

	/** 告知类任务（无需执行）upsert：允许刷新无需执行/已取消的行，已完成不覆盖。 */
	fun upsertNotice(task: ExternalTaskInsert, actor: AuditActor): UpsertResult = writer.upsertNotice(task, actor)

	/** 告知类任务取消：待办/无需执行 → 已取消(2)。 */
	fun cancelNotice(sourceType: String, sourceRefId: String, actor: AuditActor): Int =
		writer.cancelNotice(sourceType, sourceRefId, actor)

	fun cancelPendingByCareItemIds(itemIds: Collection<String>, actor: AuditActor): Int =
		writer.cancelPendingByCareItemIds(itemIds, actor)

	/** 出院关闭护理规则派生的未执行文书任务，已完成历史保持原状。 */
	fun cancelUnexecutedSheetTasksByCureNo(cureNo: String, actor: AuditActor): Int =
		writer.cancelUnexecutedSheetTasksByCureNo(cureNo, actor)

	fun countDoneAndPendingByCareItemIds(careItemIds: Collection<String>): Map<String, CareItemTaskCounts> =
		reader.countDoneAndPendingByCareItemIds(careItemIds)

	fun countDoneByCareItemIds(careItemIds: Collection<String>): Map<String, Int> =
		reader.countDoneByCareItemIds(careItemIds)

	fun countExecutedByCareItemIds(careItemIds: Collection<String>): Map<String, Int> =
		reader.countExecutedByCareItemIds(careItemIds)

	fun lockByCareItemId(careItemId: String) = reader.lockByCareItemId(careItemId)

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
		dueTime: Instant,
		payload: String?,
		actor: AuditActor,
	): Int = writer.insertFirstCareTask(
		itemId, title, freq, patientId, visitId, cureNo, recordId, ruleCode,
		sheetCode, dueTime, payload, actor,
	)

	fun findBySource(sourceType: String, sourceRefId: String): TaskRow? = reader.findBySource(sourceType, sourceRefId)

	/**
	 * HIS/外部取消：待办·未执行 → 已取消(2)；已完成 → 已执行作废(4)。
	 * @return 受影响行数
	 */
	fun cancelBySourceExact(sourceType: String, sourceRefId: String, actor: AuditActor): Int =
		statusOps.cancelBySourceExact(sourceType, sourceRefId, actor)

	/** 台账关闭：仅未执行任务转为已取消，已完成任务保持原状。 */
	fun cancelPendingBySourceExact(sourceType: String, sourceRefId: String, actor: AuditActor): Int =
		statusOps.cancelPendingBySourceExact(sourceType, sourceRefId, actor)

	/** 停嘱/作废：按 payload.hisOrderId 作废 HIS_EXEC（待办→2、已完成→4）。 */
	fun cancelOpenHisExecByHisOrderId(hisOrderId: String, actor: AuditActor): Int =
		statusOps.cancelOpenHisExecByHisOrderId(hisOrderId, actor)

	fun listBySourcePrefix(sourceType: String, sourceRefPrefix: String): List<TaskRow> =
		reader.listBySourcePrefix(sourceType, sourceRefPrefix)

	fun updatePayload(id: String, payload: String?, actor: AuditActor): Int = writer.updatePayload(id, payload, actor)

	/**
	 * 证据「读-改-写」并发保护（CAS）：仅当 payload 仍等于读取时的快照才写入。
	 * 返回 0 = 期间已被他人修改，调用方应冲突重试，避免整包覆盖他人证据。
	 */
	fun updatePayloadIfUnchanged(id: String, expectedPayload: String?, payload: String?, actor: AuditActor): Int =
		writer.updatePayloadIfUnchanged(id, expectedPayload, payload, actor)

	/** 措施下未完成任务（高危加码打标用）。 */
	fun listOpenByCareItemId(careItemId: String): List<TaskRow> = reader.listOpenByCareItemId(careItemId)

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
	): Int = writer.markQcRiskOrigin(id, oneshot, measureId, payload, actor)

	/**
	 * 转科：清空该就诊未完成（status = -1）任务上的责任人，避免旧病区指派锁死新病区。
	 * @return 影响行数
	 */
	fun clearAssigneeByCureNo(cureNo: String, actor: AuditActor): Int = statusOps.clearAssigneeByCureNo(cureNo, actor)

	/** 已完成任务打回待办：保留 content，可改写 payload（打回原因、上次证据）。 */
	fun reopenDoneById(id: String, payload: String?, actor: AuditActor): Int = statusOps.reopenDoneById(id, payload, actor)

	fun findPatientValues(cureNo: String): Map<String, String> = reader.findPatientValues(cureNo)

	/** 列表扫码期望值：一次 IN 加载多就诊，避免按 cureNo N+1。 */
	fun findPatientValuesByCureNos(cureNos: Collection<String>): Map<String, Map<String, String>> =
		reader.findPatientValuesByCureNos(cureNos)

	/** 按外部来源完成未完成任务（status = -1）。 */
	fun completeBySource(sourceType: String, sourceRefId: String, actor: AuditActor): Int =
		statusOps.completeBySource(sourceType, sourceRefId, actor)

	/** 拒药/挂起：待办 → SKIP(5)，并写入 payload。 */
	fun markSkipped(id: String, payload: String?, actor: AuditActor): Int = statusOps.markSkipped(id, payload, actor)

	/** 拒药/挂起：待办 → SKIP(5)。 */
	fun skip(id: String, actor: AuditActor): Int = statusOps.skip(id, actor)

	fun complete(id: String, actor: AuditActor, sourceRecordId: String? = null): Int =
		statusOps.complete(id, actor, sourceRecordId)
}