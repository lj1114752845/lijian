package com.ljq.nursing.modules.transfusion.application

import com.fasterxml.jackson.databind.JsonNode
import com.ljq.his.api.integration.BloodActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideWorkScope
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.transfusion.infra.BloodBagJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodCheckJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.BloodFlowStepJdbcRepository
import com.ljq.nursing.modules.transfusion.infra.TransfusionJdbcRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * 发血入站。护理不建申请、不做审批/配血/发血；只接收执行所需的最小字段。
 */
@Service
class TransfusionInboundService(
	private val transfusions: TransfusionJdbcRepository,
	private val bags: BloodBagJdbcRepository,
	private val checks: BloodCheckJdbcRepository,
	private val flow: BloodFlowConfigService,
	private val events: BloodEventService,
	private val scope: BedsideWorkScope,
	private val realtime: RealtimePublisher,
	transactionManager: PlatformTransactionManager,
) {
	/**
	 * 入站取消常由 HIS 外层事务调用。暂停外层事务才能把 END 回写放到所有本地事务之外；
	 * 全部 ACK 后用独立短事务落输血取消事实，避免外层未提交数据参与本地事务。
	 */
	private val outsideTransaction = TransactionTemplate(transactionManager).apply {
		propagationBehavior = TransactionDefinition.PROPAGATION_NOT_SUPPORTED
	}
	private val cancellationTransaction = TransactionTemplate(transactionManager).apply {
		propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
	}
	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")
	private val zone = ZoneId.of("Asia/Shanghai")

	fun applyIssue(body: JsonNode, action: String = BloodActions.ISSUED): HisApplySummary {
		val cureNo = text(body, "visitNo") ?: throw BizException.badRequest("visitNo 不能为空")
		val bagNo = text(body, "bagNo") ?: throw BizException.badRequest("bagNo 不能为空")
		val productName = text(body, "productName") ?: throw BizException.badRequest("productName 不能为空")
		val visit = scope.visitSnap(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val requestNo = text(body, "applyNo")
		val wardCode = text(body, "wardCode") ?: visit.wardCode
		val patient = scope.findPatientValues(cureNo)
		val issueTime = parseInstant(text(body, "issueTime")) ?: actor.at

		var created = 0
		var updated = 0
		val transfusion = transfusions.findActiveByCure(cureNo, requestNo) ?: run {
			val id = transfusions.insert(
				TransfusionJdbcRepository.Insert(
					requestNo = requestNo,
					cureNo = cureNo,
					patientId = visit.patientId,
					visitId = visit.visitId,
					wardCode = wardCode,
					bedNo = patient["bedNo"],
					patientName = patient["patientName"],
					sex = text(body, "sex"),
					ageText = text(body, "ageText"),
					productSummary = productName,
					totalVolume = text(body, "volumeText"),
					status = TransfusionStatuses.ISSUED,
					category = BloodFlowConfigService.CATEGORY,
					flowVersion = 1,
					source = "HIS",
				),
				actor,
			)
			created++
			transfusions.findById(id) ?: error("输血病例创建失败")
		}
		val firstAction = flow.firstPhase(BloodFlowConfigService.CATEGORY, transfusion.flowVersion)?.action
		// 核血在主链：启用时发血生成 ISSUE 核对，完成后进入下一步；HIS 直推任务可跳过该节点。
		val checkStep = flow.stepByAction(BloodFlowConfigService.CATEGORY, transfusion.flowVersion, BloodEventCodes.RECEIVE)
		val bagInsert = BloodBagJdbcRepository.Insert(
			transfusionId = transfusion.id,
			bagNo = bagNo,
			donationCode = text(body, "donationCode"),
			requestNo = requestNo,
			issueNo = text(body, "issueId") ?: "$cureNo:$bagNo",
			outStoreNo = text(body, "outStoreNo"),
			productCode = text(body, "productCode"),
			productName = productName,
			abo = text(body, "bloodType"),
			rh = text(body, "rh"),
			volumeText = text(body, "volumeText"),
			expireAt = parseInstant(text(body, "expireAt")),
			crossmatchResult = text(body, "crossmatchResult"),
			receptorAbo = text(body, "receptorBloodType"),
			receptorRh = text(body, "receptorRh"),
			currentAction = firstAction,
			issueTime = issueTime,
			extJson = null,
		)
		val existingBag = bags.findByCaseAndBag(transfusion.id, bagNo)
		val bagId = if (existingBag == null) {
			created++
			bags.insert(bagInsert, actor)
		} else {
			if (!existingBag.pending || existingBag.startedAt != null) {
				throw BizException.conflict(
					"血袋已 ${BloodBagStatuses.stateText(existingBag.status, existingBag.stage)}，不可再发血更新",
				)
			}
			updated += bags.updateIssue(existingBag, bagInsert, actor)
			existingBag.id
		}
		val bag = bags.findById(bagId) ?: error("血袋创建失败")
		// 核血节点在主链：启用时发血生成 ISSUE 核对；停用则只留发血数据，直接从下一步开始。
		if (checkStep != null) {
			val checkResult = checks.upsertIssue(
				BloodCheckJdbcRepository.Insert(
					transfusionId = transfusion.id,
					bagId = bag.id,
					checkType = BloodCheckTypes.ISSUE,
					cureNo = cureNo,
					patientId = visit.patientId,
					visitId = visit.visitId,
					wardCode = wardCode,
					title = "发血 · ${productName.take(160)}",
					barcode = bagNo,
					issueNo = bag.issueNo,
					planTime = issueTime,
				),
				actor,
			)
			if (checkResult.second) created++ else updated++
		}
		val totalVolumeText = totalVolumeText(bags.listByTransfusion(transfusion.id), text(body, "volumeText"))
		if (transfusion.productSummary != productName || transfusion.totalVolume != totalVolumeText) {
			transfusions.updateProductSummary(transfusion.id, productName, totalVolumeText, actor)
		}
		realtime.taskChanged(cureNo, op = action, taskId = bag.id, wardCode = wardCode)
		return HisApplySummary(created = created, updated = updated).withTrigger(
			HisRuleTrigger(
				eventCode = action,
				patientId = visit.patientId,
				visitId = visit.visitId,
				cureNo = cureNo,
				payload = mapOf(
					"bagNo" to bagNo,
					"productName" to productName,
					"requestNo" to requestNo,
					"wardCode" to wardCode,
				),
			),
		)
	}

	/**
	 * HIS 推送输血任务（BLOOD_TASK）：携带计划输血时间，并跳过主链核血节点。
	 * 用于 HIS 直推任务、不走护理发血核对的场景。
	 */
	fun applyTask(body: JsonNode, action: String = BloodActions.TASK_ASSIGNED): HisApplySummary {
		val cureNo = text(body, "visitNo") ?: throw BizException.badRequest("visitNo 不能为空")
		val bagNo = text(body, "bagNo") ?: throw BizException.badRequest("bagNo 不能为空")
		val visit = scope.visitSnap(cureNo)
			?: throw BizException.badRequest("就诊不存在或未同步：$cureNo")
		val bag = bags.findLatestByBagNo(cureNo, bagNo) ?: return HisApplySummary(skipped = 1)
		// 已取消/作废/已完成或已退回的袋不再接任务。
		if (!bag.pending || bag.returnedAt != null) return HisApplySummary(skipped = 1)
		// HIS 可随任务下发计划输血时间，PDA 直接展示。
		parseInstant(text(body, "transfusionTime"))?.let { bags.setPlanTime(bag.id, it, actor) }
		// HIS 直推任务即授权：未做的发血核对关闭，避免继续占用批量核对列表。
		checks.findByBagAndType(bag.id, BloodCheckTypes.ISSUE)
			?.takeIf { BloodCheckStatuses.isOpen(it.status) }
			?.let { checks.cancelOpen(it.id, actor) }
		// 核血仍在主链：HIS 直推任务时跳过核血节点，从下一个主链步骤继续。
		if (bag.currentAction?.trim()?.equals(BloodEventCodes.RECEIVE, ignoreCase = true) == true) {
			flow.nextPhase(BloodFlowConfigService.CATEGORY, bag.flowVersion, BloodEventCodes.RECEIVE)?.action
				?.let {
					if (bags.advanceAction(bag.id, BloodEventCodes.RECEIVE, it, actor) == 0) {
						throw BizException.conflict("血袋状态已变化，请刷新后重试")
					}
				}
		}
		realtime.taskChanged(cureNo, op = action, taskId = bag.id, wardCode = bag.wardCode)
		return HisApplySummary(updated = 1).withTrigger(
			HisRuleTrigger(
				eventCode = action,
				patientId = visit.patientId,
				visitId = visit.visitId,
				cureNo = cureNo,
				payload = mapOf(
					"bagNo" to bagNo,
					"taskNo" to text(body, "taskNo"),
					"wardCode" to bag.wardCode,
				),
			),
		)
	}

	private data class CancelPlan(
		val bag: BloodBagJdbcRepository.BagRow,
		val inProgress: Boolean,
		val cancelPayload: Map<String, Any?>,
		val endStep: BloodFlowStepJdbcRepository.StepRow?,
		val endPayload: Map<String, Any?>,
	)

	/**
	 * HIS 停止/作废输血医嘱或执行单：
	 * - 未开始 → 本地取消；
	 * - 执行中 → 事务外完成 END 回写，全部 ACK/LOCAL 后才作废并关闭核对。
	 * 任一血袋回写失败时整组不入库；操作方重放同一入站动作会复用原幂等键。
	 */
	fun cancelByHisOrder(cureNo: String, applyNo: String?, reason: String): Int {
		val cure = cureNo.trim()
		if (cure.isEmpty()) return 0
		return outsideTransaction.execute<Int> {
			val transfusion = transfusions.findActiveByCure(cure, applyNo) ?: return@execute 0
			val plans = bags.listByTransfusion(transfusion.id).mapNotNull { bag ->
				// 只处理还在链上的袋：有结论、已退回、已结束（未回收）的一律不动。
				if (!bag.pending || bag.returnedAt != null) return@mapNotNull null
				val inProgress = bag.startedAt != null && bag.endedAt == null
				if (!inProgress && bag.startedAt != null) return@mapNotNull null
				val cancelPayload = linkedMapOf<String, Any?>(
					"cancelReason" to reason,
					"cancelSource" to "HIS",
					"cancelStage" to if (inProgress) "IN_PROGRESS" else "BEFORE_START",
					"actionBeforeCancel" to bag.currentAction,
				)
				if (!inProgress) {
					return@mapNotNull CancelPlan(bag, false, cancelPayload, null, emptyMap())
				}
				val endStep = flow.stepByAction(
					BloodFlowConfigService.CATEGORY,
					bag.flowVersion,
					BloodEventCodes.END,
				) ?: throw BizException.conflict("未启用输血结束动作，不能自动作废执行中血袋")
				val endPayload = linkedMapOf<String, Any?>(
					"cancelReason" to reason,
					"cancelSource" to "HIS",
					"cancelStage" to "IN_PROGRESS",
					"actionBeforeCancel" to bag.currentAction,
					"terminationType" to "ABORTED",
					"abortMode" to "STOP",
					"abortReason" to reason,
				)
				CancelPlan(bag, true, cancelPayload, endStep, endPayload)
			}
			if (plans.isEmpty()) return@execute 0

			// 先完成全部远程回写；此时不写输血事件、核对或血袋状态。
			val acknowledgements = plans.map { plan ->
				if (plan.inProgress) {
					events.pushConfigured(
						bag = plan.bag,
						step = requireNotNull(plan.endStep),
						actor = actor,
						payload = plan.endPayload,
						remark = reason,
					)
				} else {
					null
				}
			}
			val counts = cancellationTransaction.execute<Pair<Int, Int>> {
				var cancelled = 0
				var voided = 0
				plans.forEachIndexed { index, plan ->
					events.recordLocal(plan.bag, BloodEventCodes.CANCEL, actor, payload = plan.cancelPayload)
					if (plan.inProgress) {
						events.recordConfigured(
							bag = plan.bag,
							step = requireNotNull(plan.endStep),
							actor = actor,
							pushed = acknowledgements[index],
							payload = plan.endPayload,
							remark = reason,
						)
					}
					checks.listByBag(plan.bag.id)
						.filter { BloodCheckStatuses.isOpen(it.status) }
						.forEach { check ->
							if (checks.cancelOpen(check.id, actor) == 0) {
								throw BizException.conflict("核对状态已变化，请刷新后重试")
							}
						}
					if (plan.inProgress) {
						if (bags.markVoided(plan.bag.id, actor.at, actor) == 0) {
							throw BizException.conflict("血袋状态已变化，请刷新后重试")
						}
						voided++
					} else {
						if (bags.cancelOpen(plan.bag.id, actor) == 0) {
							throw BizException.conflict("血袋状态已变化，请刷新后重试")
						}
						cancelled++
					}
				}
				if (voided > 0) {
					if (transfusions.markVoided(transfusion.id, actor.at, actor) == 0) {
						throw BizException.conflict("输血病例状态已变化，请刷新后重试")
					}
				} else if (cancelled > 0 && bags.countActiveByCase(transfusion.id) == 0) {
					val caseBags = bags.listByTransfusion(transfusion.id)
					val changed = if (caseBags.any { it.endedAt != null }) {
						transfusions.markEnded(transfusion.id, actor.at, actor)
					} else {
						transfusions.markCancelled(transfusion.id, actor)
					}
					if (changed == 0) throw BizException.conflict("输血病例状态已变化，请刷新后重试")
				}
				cancelled to voided
			} ?: error("输血取消短事务未执行")
			plans.forEach { plan ->
				realtime.taskChanged(
					cure,
					op = if (plan.inProgress) "BLOOD_VOID" else "BLOOD_CANCEL",
					taskId = plan.bag.id,
					wardCode = plan.bag.wardCode,
				)
			}
			counts.first + counts.second
		} ?: 0
	}

	/** 多袋病例：总量描述按有效袋数展示，避免只显示单袋血量；已取消袋不计入。 */
	private fun totalVolumeText(rows: List<BloodBagJdbcRepository.BagRow>, fallback: String?): String? {
		val valid = rows.filter { it.status != BloodBagStatuses.CANCELLED }
		if (valid.isEmpty()) return fallback
		val volumes = valid.mapNotNull { it.volumeText?.trim()?.takeIf { v -> v.isNotEmpty() } }.distinct()
		return when {
			valid.size == 1 -> volumes.firstOrNull() ?: fallback
			volumes.size == 1 -> "${valid.size}袋 · ${volumes.first()}"
			else -> "${valid.size}袋"
		}
	}

	private fun text(node: JsonNode, field: String): String? {
		val v = node.path(field)
		if (v.isMissingNode || v.isNull) return null
		val t = if (v.isNumber) v.asText() else v.asText("").trim()
		return t.ifBlank { null }
	}

	private fun parseInstant(raw: String?): Instant? {
		val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return runCatching { Instant.parse(v) }.getOrNull()
			?: runCatching { OffsetDateTime.parse(v).toInstant() }.getOrNull()
			?: runCatching { LocalDateTime.parse(v.replace(' ', 'T')).atZone(zone).toInstant() }.getOrNull()
	}
}
