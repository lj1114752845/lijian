package com.ljq.nursing.modules.his.application.sync.execution

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.his.api.integration.ExecutionActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.application.BedsideOrderKinds
import com.ljq.nursing.modules.bedside.application.BedsideSourceTypes
import com.ljq.nursing.modules.bedside.application.BedsideWorkKinds
import com.ljq.nursing.modules.bedside.application.BedsideWorkStatuses
import com.ljq.nursing.modules.bedside.application.InfusionPhases
import com.ljq.nursing.modules.bedside.application.MedExecModeResolver
import com.ljq.nursing.modules.bedside.application.MedExecModes
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.modules.his.application.HisApplySummary
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.his.application.sync.HisJson
import com.ljq.nursing.modules.his.application.sync.HisSyncSupport
import com.ljq.nursing.modules.his.application.sync.VisitSnap
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.orderexec.domain.LongTempFlags
import com.ljq.nursing.modules.orderexec.domain.VisitAttrOrderClasses
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneId

/**
 * HIS 执行计划入站：逐计划归一为床旁作业或取消开放执行，并按就诊切片发送规则触发。
 */
@Service
class ExecutionPlanSync(
	private val tasks: NurseTaskJdbcRepository,
	private val bedsideWorks: BedsideWorkJdbcRepository,
	private val mapper: ObjectMapper,
	private val medExecModes: MedExecModeResolver,
	private val support: HisSyncSupport,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	companion object {
		/**
		 * 不生成床旁/护理任务的医嘱类别（执行计划直接跳过）。
		 * LAB 不在此列：ORDER_EXEC_PLAN → SPECIMEN（与 LAB_REQUEST/标本路径并存）。
		 */
		private val NON_EXEC_ORDER_CLASSES = setOf(
			"DIET",
			"NURSE_LEVEL",
			"TEXT",
			"EXAM",
			/** 用血医嘱仅镜像；执行由 BLOOD_ISSUE → lmn_blood_transfusion/bag */
			"BLOOD",
		)
	}

	@Transactional
	fun apply(body: JsonNode, action: String = ExecutionActions.PLAN_CREATED): HisApplySummary {
		val plans = body.path("plans")
		if (!plans.isArray || plans.isEmpty) {
			throw BizException.badRequest("plans 不能为空")
		}
		val counts = BatchCounts()
		val visitCache = HashMap<String, VisitSnap?>()
		val triggeredVisits = linkedMapOf<String, VisitSnap>()
		val planSlices = LinkedHashMap<String, MutableList<JsonNode>>()
		for (p in plans) {
			val execPlanId = requireText(p, "execPlanId", "plans[].execPlanId 不能为空")
			val hisOrderId = HisJson.text(p, "orderId")
			val status = (HisJson.text(p, "execStatus") ?: "PENDING").trim().uppercase()
			val cure = HisJson.text(p, "visitNo")
			if (status == "CANCEL" || status == "CANCELLED") {
				applyCancellation(p, execPlanId, hisOrderId, cure, counts, visitCache, planSlices, triggeredVisits)
				continue
			}
			if (cure.isNullOrBlank()) throw BizException.badRequest("plans[].cureNo 不能为空")
			val planned = HisJson.parseInstant(HisJson.text(p, "plannedExecTime"))
				?: throw BizException.badRequest("plans[].plannedExecTime 不能为空")
			val visit = support.visitSnapshot(cure, visitCache)
				?: throw BizException.badRequest("就诊不存在或未同步：$cure")
			triggeredVisits[cure] = visit
			planSlices.getOrPut(cure) { mutableListOf() }.add(p)
			val orderClass = HisJson.text(p, "orderClass")?.trim()?.uppercase().orEmpty()
			if (orderClass.isNotEmpty() &&
				(orderClass in NON_EXEC_ORDER_CLASSES || VisitAttrOrderClasses.isVisitAttr(orderClass))
			) {
				counts.skipped(cure)
				continue
			}
			applyExecutablePlan(
				p = p,
				execPlanId = execPlanId,
				hisOrderId = hisOrderId,
				cure = cure,
				planned = planned,
				visit = visit,
				orderClass = orderClass,
				counts = counts,
			)
		}
		notifyChanged(counts, action)
		val base = HisApplySummary(created = counts.created, updated = counts.updated, skipped = counts.skipped)
		if (triggeredVisits.isEmpty() || counts.created + counts.updated == 0) return base
		return base.withTriggers(
			triggeredVisits.map { (cure, visit) ->
				val perCure = counts.byCure[cure] ?: IntArray(3)
				support.triggerOf(
					action,
					visit,
					cure,
					mapOf(
						"plans" to planSlices[cure].orEmpty(),
						"created" to perCure[0],
						"updated" to perCure[1],
						"skipped" to perCure[2],
					),
				)
			},
		)
	}

	private fun applyCancellation(
		plan: JsonNode,
		execPlanId: String,
		hisOrderId: String?,
		cure: String?,
		counts: BatchCounts,
		visitCache: MutableMap<String, VisitSnap?>,
		planSlices: MutableMap<String, MutableList<JsonNode>>,
		triggeredVisits: MutableMap<String, VisitSnap>,
	) {
		val patientVisit = cure ?: throw BizException.badRequest("plans[].cureNo 不能为空")
		planSlices.getOrPut(patientVisit) { mutableListOf() }.add(plan)
		var changed = bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, execPlanId, actor) +
			tasks.cancelBySourceExact(NurseTaskSourceTypes.HIS_EXEC, execPlanId, actor)
		changed += removeComboInfusionMember(execPlanId = execPlanId, hisOrderId = null, cureNo = patientVisit)
		val orderIdForBlood = hisOrderId?.trim()?.takeIf { it.isNotEmpty() }
			?: bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, execPlanId)
				?.payload?.let { raw ->
					try {
						HisJson.text(mapper.readTree(raw), "hisOrderId")
					} catch (_: Exception) {
						null
					}
				}
		val cancelledBags = support.cancelBloodByOrder(orderIdForBlood, patientVisit)
		if (changed > 0 || cancelledBags > 0) counts.updated(patientVisit) else counts.skipped(patientVisit)
		if (visitCache[patientVisit] == null) {
			visitCache[patientVisit] = support.visitSnapshot(patientVisit, visitCache)
		}
		visitCache[patientVisit]?.let { triggeredVisits[patientVisit] = it }
	}

	private fun applyExecutablePlan(
		p: JsonNode,
		execPlanId: String,
		hisOrderId: String?,
		cure: String,
		planned: Instant,
		visit: VisitSnap,
		orderClass: String,
		counts: BatchCounts,
	) {
		val itemName = HisJson.text(p, "itemName") ?: "医嘱执行"
		val barcode = HisJson.text(p, "barcode")
		val barcodeSource = if (!barcode.isNullOrBlank()) "PLAN" else null
		val comboId = HisJson.text(p, "comboId")
		val priorityCode = HisJson.text(p, "priorityCode")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
		val skinRequired = p.has("skinTestRequired") && !p.path("skinTestRequired").isNull &&
			p.path("skinTestRequired").asBoolean(false)
		val bedsideKind = BedsideOrderKinds.classify(orderClass, skinRequired)
		val routeCode = HisJson.text(p, "routeCode")?.trim()?.takeIf { it.isNotEmpty() }
		val longTempFlag = LongTempFlags.canonicalOrNull(HisJson.text(p, "longTempFlag"))
		val medExecMode = if (bedsideKind == BedsideOrderKinds.MED_ADMIN) {
			if (longTempFlag == null) {
				throw BizException.badRequest("用药执行计划缺少 longTempFlag（须 LONG/TEMP）")
			}
			medExecModes.requireMode(routeCode)
		} else {
			null
		}
		if (bedsideKind == null) {
			bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, execPlanId, actor)
			counts.skipped(cure)
			return
		}
		if (hisOrderId.isNullOrBlank()) {
			throw BizException.badRequest("plans[].orderId 不能为空：执行单须携带上游医嘱号")
		}
		val workKind = resolveWorkKind(bedsideKind, medExecMode)
		val firstAction = support.firstAction(workKind)
			?: throw BizException.badRequest("流程 $workKind 未配置首步")
		val comboTrim = comboId?.trim()?.takeIf { it.isNotEmpty() }
		val mergeInfusion = workKind == BedsideWorkKinds.INFUSION && comboTrim != null
		val sourceRefId = if (mergeInfusion) comboInfusionSourceRef(checkNotNull(comboTrim), planned) else execPlanId
		val existingCombo = if (mergeInfusion) {
			bedsideWorks.findBySource(BedsideSourceTypes.HIS_EXEC, sourceRefId)
		} else {
			null
		}
		val member = mapper.createObjectNode().apply {
			put("execPlanId", execPlanId)
			put("hisOrderId", checkNotNull(hisOrderId))
			put("itemName", itemName)
		}
		val payload = if (existingCombo != null) {
			mergeInfusionComboPayload(existingCombo.payload, member, barcode, itemName)
		} else {
			buildPayload(p, execPlanId, checkNotNull(hisOrderId), itemName, barcode, barcodeSource, comboTrim,
				priorityCode, routeCode, medExecMode, longTempFlag, bedsideKind, firstAction, skinRequired,
				mergeInfusion, member)
		}
		upsertWork(
			workKind = workKind,
			cure = cure,
			planned = planned,
			visit = visit,
			itemName = itemName,
			payload = payload,
			mergeInfusion = mergeInfusion,
			comboTrim = comboTrim,
			barcode = barcode,
			existingCombo = existingCombo,
			firstAction = firstAction,
			sourceRefId = sourceRefId,
			counts = counts,
		)
	}

	private fun resolveWorkKind(bedsideKind: String, medExecMode: String?): String = when (bedsideKind) {
		BedsideOrderKinds.SKIN_TEST -> BedsideWorkKinds.SKIN
		BedsideOrderKinds.SPECIMEN -> BedsideWorkKinds.SPECIMEN
		BedsideOrderKinds.CARE_OP -> BedsideWorkKinds.CARE_OP
		BedsideOrderKinds.CARE_OP_SCAN -> BedsideWorkKinds.CARE_OP_SCAN
		else -> BedsideWorkKinds.fromMedExecMode(
			medExecMode ?: throw BizException.badRequest("无法识别执行单类型：$bedsideKind"),
		)
	}

	private fun buildPayload(
		p: JsonNode,
		execPlanId: String,
		hisOrderId: String,
		itemName: String,
		barcode: String?,
		barcodeSource: String?,
		comboId: String?,
		priorityCode: String?,
		routeCode: String?,
		medExecMode: String?,
		longTempFlag: String?,
		bedsideKind: String,
		firstAction: String,
		skinRequired: Boolean,
		mergeInfusion: Boolean,
		member: ObjectNode,
	): String = mapper.createObjectNode().apply {
		put(HisTaskPayloadKeys.HIS_ORDER_ID, hisOrderId)
		put(HisTaskPayloadKeys.EXEC_PLAN_ID, execPlanId)
		put(HisTaskPayloadKeys.ITEM_NAME, itemName)
		put(HisTaskPayloadKeys.SKIN_TEST_REQUIRED, skinRequired)
		HisJson.text(p, "specimenType")?.let { put("specimenType", it) }
		if (!barcode.isNullOrBlank()) put(HisTaskPayloadKeys.BARCODE, barcode)
		if (barcodeSource != null) put(HisTaskPayloadKeys.BARCODE_SOURCE, barcodeSource)
		if (comboId != null) put(HisTaskPayloadKeys.COMBO_ID, comboId)
		if (priorityCode != null) put(HisTaskPayloadKeys.PRIORITY_CODE, priorityCode)
		if (!routeCode.isNullOrBlank()) put(HisTaskPayloadKeys.ROUTE_CODE, routeCode)
		if (medExecMode != null) {
			put(HisTaskPayloadKeys.MED_EXEC_MODE, medExecMode)
			if (medExecMode == MedExecModes.INFUSION) put(HisTaskPayloadKeys.INFUSION_PHASE, InfusionPhases.PENDING_START)
		}
		if (longTempFlag != null) put(HisTaskPayloadKeys.LONG_TEMP_FLAG, longTempFlag)
		if (bedsideKind == BedsideOrderKinds.SKIN_TEST) put(HisTaskPayloadKeys.SKIN_PHASE, firstAction)
		if (mergeInfusion) putArray(HisTaskPayloadKeys.COMBO_MEMBERS).add(member)
	}.toString()

	private fun upsertWork(
		workKind: String,
		cure: String,
		planned: Instant,
		visit: VisitSnap,
		itemName: String,
		payload: String,
		mergeInfusion: Boolean,
		comboTrim: String?,
		barcode: String?,
		existingCombo: BedsideWorkRow?,
		firstAction: String,
		sourceRefId: String,
		counts: BatchCounts,
	) {
		val title = if (mergeInfusion) infusionComboTitle(payload, itemName) else itemName
		val bagBarcode = barcode?.trim()?.takeIf { it.isNotEmpty() } ?: existingCombo?.barcode
		when (
			bedsideWorks.upsert(
				BedsideWorkJdbcRepository.WorkInsert(
					category = workKind,
					status = BedsideWorkStatuses.PENDING,
					currentAction = firstAction,
					cureNo = cure,
					patientId = visit.patientId,
					visitId = visit.visitId,
					wardCode = visit.wardCode,
					title = title,
					barcode = bagBarcode,
					groupId = if (mergeInfusion) comboTrim else null,
					sourceType = BedsideSourceTypes.HIS_EXEC,
					sourceRefId = sourceRefId,
					payload = payload,
					planTime = planned,
					dueTime = planned.plusSeconds(2 * 3600),
				),
				actor,
			)
		) {
			BedsideWorkJdbcRepository.UpsertResult.CREATED -> counts.created(cure)
			BedsideWorkJdbcRepository.UpsertResult.UPDATED -> counts.updated(cure)
			BedsideWorkJdbcRepository.UpsertResult.SKIPPED -> counts.skipped(cure)
		}
	}

	private fun notifyChanged(counts: BatchCounts, action: String) {
		if (counts.created + counts.updated <= 0) return
		counts.byCure.forEach { (cure, values) ->
			if (values[0] + values[1] > 0) support.notifyTasks(cure, action)
		}
	}

	/** 成组输液作业幂等键：同 combo + 计划日 → 一条 INFUSION。 */
	private fun comboInfusionSourceRef(comboId: String, planned: Instant): String {
		val day = planned.atZone(zone).toLocalDate()
		return "COMBO:${comboId.trim()}:$day"
	}

	private fun mergeInfusionComboPayload(
		existingRaw: String?,
		member: ObjectNode,
		barcode: String?,
		fallbackTitle: String,
	): String {
		val root = try {
			if (existingRaw.isNullOrBlank()) mapper.createObjectNode()
			else mapper.readTree(existingRaw).deepCopy() as? ObjectNode ?: mapper.createObjectNode()
		} catch (_: Exception) {
			mapper.createObjectNode()
		}
		val members = root.withArray(HisTaskPayloadKeys.COMBO_MEMBERS)
		val planId = member.path("execPlanId").asText("").trim()
		var found = false
		for (i in 0 until members.size()) {
			if (members[i].path("execPlanId").asText("").trim() == planId) {
				members.set(i, member)
				found = true
				break
			}
		}
		if (!found) members.add(member)
		if (!barcode.isNullOrBlank()) {
			root.put(HisTaskPayloadKeys.BARCODE, barcode.trim())
			root.put(HisTaskPayloadKeys.BARCODE_SOURCE, "PLAN")
		}
		val names = members.mapNotNull { it.path("itemName").asText(null)?.trim()?.takeIf { name -> name.isNotEmpty() } }
		root.put(HisTaskPayloadKeys.ITEM_NAME, names.joinToString("+").ifBlank { fallbackTitle })
		root.put(HisTaskPayloadKeys.EXEC_PLAN_ID, members.firstOrNull()?.path("execPlanId")?.asText("").orEmpty())
		root.put(HisTaskPayloadKeys.HIS_ORDER_ID, members.firstOrNull()?.path("hisOrderId")?.asText("").orEmpty())
		return mapper.writeValueAsString(root)
	}

	private fun infusionComboTitle(payloadJson: String, fallback: String): String = try {
		val root = mapper.readTree(payloadJson)
		val members = root.path(HisTaskPayloadKeys.COMBO_MEMBERS)
		if (!members.isArray || members.isEmpty) return fallback
		val names = members.mapNotNull { it.path("itemName").asText(null)?.trim()?.takeIf { name -> name.isNotEmpty() } }
		when {
			names.isEmpty() -> fallback
			names.size == 1 -> "输液 · ${names[0]}"
			else -> "输液成组 · " + names.joinToString("+")
		}
	} catch (_: Exception) {
		fallback
	}

	/** 从 COMBO 作业剥成员：按 execPlanId 或 hisOrderId 精确匹配；无成员则取消作业。 */
	fun removeComboInfusionMember(execPlanId: String?, hisOrderId: String?, cureNo: String?): Int {
		val plan = execPlanId?.trim()?.takeIf { it.isNotEmpty() }
		val orderId = hisOrderId?.trim()?.takeIf { it.isNotEmpty() }
		if (plan == null && orderId == null) return 0
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		var changed = 0
		for (hit in bedsideWorks.listOpenComboByCureNo(cure, BedsideWorkKinds.INFUSION)) {
			val root = try {
				mapper.readTree(hit.payload).deepCopy() as? ObjectNode ?: continue
			} catch (_: Exception) {
				continue
			}
			val next = mapper.createArrayNode()
			var removed = false
			for (member in root.withArray(HisTaskPayloadKeys.COMBO_MEMBERS)) {
				val matched = (plan != null && member.path("execPlanId").asText("").trim() == plan) ||
					(orderId != null && member.path("hisOrderId").asText("").trim() == orderId)
				if (matched) removed = true else next.add(member)
			}
			if (!removed) continue
			if (next.isEmpty) {
				changed += bedsideWorks.cancelBySourceExact(BedsideSourceTypes.HIS_EXEC, hit.sourceRefId.trim(), actor)
				continue
			}
			root.set<JsonNode>(HisTaskPayloadKeys.COMBO_MEMBERS, next)
			val names = next.mapNotNull { it.path("itemName").asText(null)?.trim()?.takeIf { name -> name.isNotEmpty() } }
			root.put(HisTaskPayloadKeys.ITEM_NAME, names.joinToString("+"))
			root.put(HisTaskPayloadKeys.EXEC_PLAN_ID, next.firstOrNull()?.path("execPlanId")?.asText("").orEmpty())
			root.put(HisTaskPayloadKeys.HIS_ORDER_ID, next.firstOrNull()?.path("hisOrderId")?.asText("").orEmpty())
			val title = when {
				names.isEmpty() -> "输液成组"
				names.size == 1 -> "输液 · ${names[0]}"
				else -> "输液成组 · " + names.joinToString("+")
			}
			val keepBag = hit.barcode?.trim()?.takeIf { it.isNotEmpty() }
				?: root.path(HisTaskPayloadKeys.BARCODE).asText(null)?.trim()?.takeIf { it.isNotEmpty() }
			val updated = bedsideWorks.updateComboSummary(
				id = hit.id,
				barcode = keepBag,
				payload = mapper.writeValueAsString(root),
				title = title,
				actor = actor,
			)
			if (updated == 0) throw BizException.conflict("成组输液作业状态已变化，请重试")
			changed++
		}
		return changed
	}

	private fun requireText(node: JsonNode, field: String, message: String): String =
		HisJson.text(node, field)?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest(message)

	private class BatchCounts {
		var created = 0
		var updated = 0
		var skipped = 0
		val byCure = LinkedHashMap<String, IntArray>()

		fun created(cure: String) {
			created++
			getOrPut(cure)[0]++
		}

		fun updated(cure: String) {
			updated++
			getOrPut(cure)[1]++
		}

		fun skipped(cure: String) {
			skipped++
			getOrPut(cure)[2]++
		}

		private fun getOrPut(cure: String) = byCure.getOrPut(cure) { IntArray(3) }
	}
}
