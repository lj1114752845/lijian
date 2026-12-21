package com.ljq.nursing.modules.his.application.sync

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.NursingTaskActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.his.api.integration.NursingTaskExecModes
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.nursetask.application.NurseTaskTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * HIS 下发任务/通知（通用入口，`HIS_TASK` 事件）。
 * 原 HisClinicalSyncService.applyHisTask，行为不变。
 */
@Service
class HisTaskSync(
	private val tasks: NurseTaskJdbcRepository,
	private val mapper: ObjectMapper,
	private val support: HisSyncSupport,
) {
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	/**
	 * HIS 下发任务/通知（通用入口，`HIS_TASK` 事件）：adapter 认为该厂家事件应进护理任务即映射到此码，
	 * 护理侧零改动接入。报文形状即契约：
	 * `{ cureNo必填, sourceRefId必填(厂家任务唯一号,幂等键), title必填, content?, planTime?, category? }`。
	 * 幂等写一条 `his_task` 任务；**无出站回写**，纯通知效果；规则引擎可监听 `HIS_TASK` 做提醒。
	 */
	@Transactional
	fun applyHisTask(body: JsonNode, action: String = NursingTaskActions.ASSIGNED): HisApplySummary {
		val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("cureNo 不能为空")
		val sourceRefId = HisJson.text(body, "sourceRefId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("sourceRefId 不能为空（HIS 任务唯一号，作幂等键）")
		val title = HisJson.text(body, "title")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("title 不能为空")
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val planTime = HisJson.parseInstant(HisJson.text(body, "planTime"))
			?: throw BizException.badRequest("planTime 不能为空")
		val content = HisJson.text(body, "content")
		val notice = resolveNoticeMode(body)
		// 纯告知任务不需要核对：即便 adapter 一并传了扫码，也不写入（不构成"降级"，本就不执行）
		val beforeComplete = if (notice) null else resolveBeforeComplete(body)
		val upsert = upsertTask(
			NurseTaskJdbcRepository.ExternalTaskInsert(
				taskType = NurseTaskTypes.HIS_TASK,
				title = title.take(200),
				content = content,
				usageText = null,
				freq = null,
				status = if (notice) NurseTaskStatus.NOT_REQUIRED else NurseTaskStatus.PENDING,
				patientId = visit.patientId,
				visitId = visit.visitId,
				cureNo = cureNo,
				wardCode = visit.wardCode,
				planTime = planTime,
				// 告知类不参与逾期：与手术通知一致，due_time 留空
				dueTime = if (notice) null else planTime.plusSeconds(24 * 3600),
				sourceType = NurseTaskSourceTypes.HIS_TASK,
				sourceRefId = sourceRefId,
				sourceEvent = action,
				payload = mapper.createObjectNode().apply {
					HisJson.text(body, "category")?.let { put("category", it) }
					if (notice) put(HisTaskPayloadKeys.EXEC_MODE, NursingTaskExecModes.NOTICE)
					if (beforeComplete != null) {
						set<JsonNode>(HisTaskPayloadKeys.BEFORE_COMPLETE, beforeComplete)
						put(HisTaskPayloadKeys.SCAN_SOURCE, "ADAPTER")
					}
				}.toString(),
			),
			notice = notice,
		)
		support.notifyTasks(cureNo, action)
		val base = when (upsert) {
			NurseTaskJdbcRepository.UpsertResult.CREATED -> HisApplySummary(created = 1)
			NurseTaskJdbcRepository.UpsertResult.UPDATED -> HisApplySummary(updated = 1)
			NurseTaskJdbcRepository.UpsertResult.SKIPPED -> HisApplySummary(skipped = 1)
		}
		return base.withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf("title" to title, "sourceRefId" to sourceRefId),
			),
		)
	}

	/**
	 * 落库入口选择 + 「无需执行 ⇄ 需执行」的性质改判。
	 *
	 * - NOTICE → `upsertNotice`（可刷新 -1/2/6，写 status=6）
	 * - EXECUTE → `upsertExternal`（只更新待办 -1）；若库里是 6（先前按告知落库），
	 *   该入口会 SKIPPED，此时再用 `upsertNotice` 把 6 刷回待办（其可刷新集合含 6）。
	 *
	 * 为什么允许 6 → -1 自动翻转（**不是遗漏，勿当 bug 修**）：
	 *   HIS 就是数据源，它重新推送即代表"这条任务的性质变了"。告知型(6)不是终态，
	 *   只是"当时不需要执行"，翻转回待办属于忠实跟随上游，护理侧不做二次判断。
	 *   execMode 由 adapter 按医院要求判定，adapter 改口径说明需求已衡量过；
	 *   批量翻转的代价是护士多看到几条待办，远小于"上游说要做、护理没给做"的漏执行风险。
	 *
	 * 为什么 2（已取消）重推不复活：
	 *   契约里只有 NURSING_TASK_CANCELLED，没有"取消后重开"的动作，取消后收到同号
	 *   assignment 只能视为重试/滞后重发，复活会掩盖真实的撤销意图。要重下达应换新号。
	 *
	 * 已完成(1)/已执行作废(4)/未执行(5) 一律不动：终态不因重推而回退。
	 */
	private fun upsertTask(
		insert: NurseTaskJdbcRepository.ExternalTaskInsert,
		notice: Boolean,
	): NurseTaskJdbcRepository.UpsertResult {
		if (notice) return tasks.upsertNotice(insert, actor)
		val result = tasks.upsertExternal(insert, actor)
		if (result != NurseTaskJdbcRepository.UpsertResult.SKIPPED) return result
		val existing = tasks.findBySource(insert.sourceType, insert.sourceRefId) ?: return result
		if (existing.status != NurseTaskStatus.NOT_REQUIRED) return result
		return tasks.upsertNotice(insert, actor)
	}

	/**
	 * adapter 定义的任务性质：NOTICE = 纯告知（无需执行）。
	 * 取值来自 payload.execMode；缺省视为 EXECUTE（与改造前一致），非法值直接拒收。
	 */
	private fun resolveNoticeMode(body: JsonNode): Boolean {
		val raw = HisJson.text(body, HisTaskPayloadKeys.EXEC_MODE)?.trim()?.uppercase()
			?.takeIf { it.isNotEmpty() }
			?: return false
		return when (raw) {
			NursingTaskExecModes.NOTICE -> true
			NursingTaskExecModes.EXECUTE -> false
			else -> throw BizException.badRequest("execMode 仅支持 EXECUTE 或 NOTICE：$raw")
		}
	}

	/**
	 * adapter 定义的前置扫码（任务级快照）。
	 *
	 * 语义（与系统配置 `TASK.his_task` 的关系）：
	 * - 不传 / 传空数组 → 返回 null，任务 payload 不写该键，完成时仍按系统配置，改造前行为不变；
	 * - 传了合法步骤 → 写入 payload，完成时优先生效（NurseTaskService 的既有优先级 chain）；
	 * - 传了非法步骤 → 抛 400 拒收，**不得**静默降级为「不扫码」（核对是护理安全控制点）。
	 */
	private fun resolveBeforeComplete(body: JsonNode): JsonNode? {
		val arr = body.path(HisTaskPayloadKeys.BEFORE_COMPLETE)
		if (arr.isMissingNode || arr.isNull) return null
		if (!arr.isArray) throw BizException.badRequest("beforeComplete 必须是数组")
		if (arr.isEmpty) return null
		val normalized = TaskExecSpec.normalize(
			mapper.writeValueAsString(mapOf(HisTaskPayloadKeys.BEFORE_COMPLETE to arr)),
		) ?: return null
		return mapper.readTree(normalized).get(HisTaskPayloadKeys.BEFORE_COMPLETE)
	}

	/**
	 * HIS 取消外部护理任务：按厂家任务唯一号取消未完成 `his_task`。
	 * 已完成/已取消任务保持原结论；无匹配任务记 skipped，不臆造新任务。
	 *
	 * 两段取消必须都走：`cancelBySourceExact` 认 -1/1/5（待办→2、已完成→4），
	 * `cancelNotice` 认 -1/6（含「无需执行」6）——只走前者会漏掉 adapter 下发为告知类的任务。
	 * 两条 SQL 在 -1 上重叠，第二次 affected=0，天然幂等。
	 */
	@Transactional
	fun cancelHisTask(body: JsonNode, action: String = NursingTaskActions.CANCELLED): HisApplySummary {
		val cureNo = HisJson.text(body, "visitNo")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("cureNo 不能为空")
		val sourceRefId = HisJson.text(body, "sourceRefId")?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("sourceRefId 不能为空（HIS 任务唯一号）")
		val visit = support.visitSnapshot(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val n = tasks.cancelBySourceExact(NurseTaskSourceTypes.HIS_TASK, sourceRefId, actor) +
			tasks.cancelNotice(NurseTaskSourceTypes.HIS_TASK, sourceRefId, actor)
		support.notifyTasks(cureNo, action)
		val base = if (n > 0) HisApplySummary(updated = n) else HisApplySummary(skipped = 1)
		return base.withTrigger(
			support.triggerOf(
				action,
				visit,
				cureNo,
				mapOf("sourceRefId" to sourceRefId, "cancelled" to true),
			),
		)
	}
}