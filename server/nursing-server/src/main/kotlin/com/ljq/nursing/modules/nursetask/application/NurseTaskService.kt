package com.ljq.nursing.modules.nursetask.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.api.TimelineItemVo
import com.ljq.nursing.common.api.TimelineVo
import com.ljq.nursing.common.api.TimelineWindow
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.bed.application.WardScope
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.ljq.nursing.modules.care.application.CareBeforeComplete
import com.ljq.nursing.modules.care.application.CareEvidenceReqs
import com.ljq.nursing.common.exec.PcTaskCompleteGuard
import com.ljq.nursing.common.exec.TaskExecSpec
import com.ljq.nursing.modules.care.application.CareRuleEngine
import com.ljq.nursing.modules.care.application.TaskCompletion
import com.ljq.nursing.modules.sheet.application.SheetFillCell
import com.ljq.nursing.modules.his.application.HisTaskPayloadKeys
import com.ljq.nursing.modules.orderexec.domain.LongTempFlags
import com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteFailVo
import com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteItemDto
import com.ljq.nursing.modules.nursetask.api.dto.BatchCompleteResultVo
import com.ljq.nursing.modules.nursetask.api.dto.CompleteProofDto
import com.ljq.nursing.modules.nursetask.api.dto.NurseTaskIdVo
import com.ljq.nursing.modules.nursetask.api.dto.NurseTaskVo
import com.ljq.nursing.modules.nursetask.api.dto.TaskScanStepVo
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.care.application.AdverseEvidenceForm
import com.ljq.nursing.modules.care.application.EvidenceForms
import com.ljq.nursing.modules.qc.application.QcRiskTaskOrigin
import com.ljq.nursing.modules.qc.application.QcRiskTaskSync
import com.ljq.nursing.modules.qc.infra.QcRiskCaseJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcRiskMeasureJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.upload.infra.UploadResourceJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

@Service
class NurseTaskService(
	private val tasks: NurseTaskJdbcRepository,
	private val wardScope: WardScope,
	private val realtime: RealtimePublisher,
	private val careRules: CareRuleEngine,
	private val sysConfig: SysConfigService,
	private val sheets: SheetJdbcRepository,
	private val mapper: ObjectMapper,
	private val uploads: UploadResourceJdbcRepository,
	private val pcCompleteGuard: PcTaskCompleteGuard,
	private val qcRiskTaskSync: QcRiskTaskSync,
	private val qcRiskMeasures: QcRiskMeasureJdbcRepository,
	private val qcRiskCases: QcRiskCaseJdbcRepository,
	transactionManager: PlatformTransactionManager,
) {
	private val tx = TransactionTemplate(transactionManager).apply {
		isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
	}
	/**
	 * 列表：传 cureNo 按病人；传 wardCode 按病区（须在数据范围内）。
	 * 有指派仅本人可见；无指派：病人页该病人全员可见，病区页默认病区全员；
	 * [myPatients] 时病区无指派仅责护病人。
	 * HIS 任务由入站直写，列表不再惰性物化。
	 * 单次最多返回 [MAX_LIST_SIZE] 条（按库查询顺序截断），避免病区全量打爆内存；完整服务端分页另议。
	 */
	fun list(
		user: LoginUser,
		cureNo: String? = null,
		wardCode: String? = null,
		status: Int? = null,
		sourceType: String? = null,
		taskType: String? = null,
		myPatients: Boolean = false,
	): List<NurseTaskVo> {
		val cureKey = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val wardKey = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		if (cureKey == null && wardKey == null) {
			throw BizException.badRequest("诊疗号或病区不能为空")
		}
		val source = NurseTaskSourceTypes.normalize(sourceType)
			?: sourceType?.trim()?.takeIf { it.isNotEmpty() }?.let {
				throw BizException.badRequest("无效的 sourceType")
			}
		val type = NurseTaskTypes.normalize(taskType)
			?: taskType?.trim()?.takeIf { it.isNotEmpty() }?.let {
				throw BizException.badRequest("无效的 taskType")
			}
		val viewer = user.empNo.trim().takeIf { it.isNotEmpty() }

		val rowsRaw = if (cureKey != null && wardKey == null) {
			tasks.findByCureNo(cureKey, status, source, type, viewerEmpNo = viewer, limit = MAX_LIST_SIZE)
		} else {
			val wards = wardScope.allowedWards(user)
			if (wards.isEmpty() && !user.dataScope.all) {
				emptyList()
			} else {
				val focus = wards.find {
					it.code.equals(wardKey, ignoreCase = true) || it.hisCode.equals(wardKey, ignoreCase = true)
				}
				if (focus == null) {
					emptyList()
				} else {
					val keys = listOfNotNull(focus.code, focus.hisCode?.takeIf { it.isNotBlank() }).distinct()
					tasks.findByWardKeys(
						keys,
						status,
						cureKey,
						source,
						type,
						viewerEmpNo = viewer,
						myPatients = myPatients,
						limit = MAX_LIST_SIZE,
					)
				}
			}
		}
		return toVos(rowsRaw)
	}

	/**
	 * 时间轴（只读）：行=病人、列=实际有任务的整点小时（前端生成，空小时不展示）。
	 * 不限制未来时间，当天起的任务全部返回，保证远期「无需执行」不被丢弃；
	 * `cureNos` 为空即整个病区；`planTime` 为空的任务不回落 dueTime，原样返回（前端标「未排期」）。
	 */
	fun timeline(
		user: LoginUser,
		wardCode: String,
		cureNos: Collection<String> = emptyList(),
		myPatients: Boolean = false,
	): TimelineVo {
		val wardKey = wardCode.trim()
		if (wardKey.isEmpty()) throw BizException.badRequest("病区不能为空")
		val cureKeys = cureNos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
		val now = Instant.now()
		val start = TimelineWindow.startOfHour(now)
		val historyFloor = TimelineWindow.startOfDay(start)
		val focus = wardScope.allowedWards(user).find {
			it.code.equals(wardKey, ignoreCase = true) || it.hisCode.equals(wardKey, ignoreCase = true)
		} ?: return TimelineVo(start)
		val keys = listOfNotNull(focus.code, focus.hisCode?.takeIf { it.isNotBlank() }).distinct()
		val rows = tasks.findTimelineByWardKeys(
			keys,
			historyFloor,
			cureNos = cureKeys,
			viewerEmpNo = user.empNo.trim(),
			myPatients = myPatients,
		)
		val sheetNameCache = mutableMapOf<String, String?>()
		val items = rows.map { row ->
			TimelineItemVo(
				id = row.id,
				cureNo = row.cureNo,
				bedNo = row.bedNo,
				patientName = row.patientName,
				category = row.taskType,
				title = timelineTitle(row, sheetNameCache),
				status = row.status,
				planTime = row.planTime,
				assigneeName = row.assigneeName,
				overdue = row.status == NurseTaskStatus.PENDING &&
					row.dueTime?.let { it < now } == true,
			)
		}
		return TimelineVo(start, items)
	}

	/** 文书任务用「请填写文书《名称》」作 chip 文案，其余用任务标题。 */
	private fun timelineTitle(
		row: NurseTaskJdbcRepository.TaskRow,
		sheetNameCache: MutableMap<String, String?>,
	): String {
		val opensSheet =
			NurseTaskTypes.opensSheet(row.taskType) ||
				row.sourceType.equals(NurseTaskSourceTypes.SHEET, ignoreCase = true)
		if (!opensSheet) return row.title.trim()
		return displaySheetContent(row, sheetNameCache)?.trim().orEmpty().ifEmpty { row.title.trim() }
	}

	companion object {
		/** 病区任务列表硬上限（前端仍可本地切片）；超限需缩筛选或后续接分页。 */
		const val MAX_LIST_SIZE = 100

		/** 批量完成硬上限：每条含一次 HIS 出站 + 短事务，防单请求打爆连接与 HIS。 */
		const val MAX_BATCH_SIZE = 50
	}

	/**
	 * 完成任务：先 HIS 出站 ACK（无事务），再短事务落 DONE；失败则任务仍待办。
	 * 证据进度写入仍用短事务，不占出站连接。
	 */
	fun complete(
		id: String,
		operator: LoginUser,
		proofs: List<CompleteProofDto> = emptyList(),
		evidenceKey: String? = null,
		evidenceData: Map<String, Any?>? = null,
		@Suppress("UNUSED_PARAMETER") pharmBarcodeAck: Boolean? = null,
	): NurseTaskIdVo {
		val row = tasks.findById(id.trim()) ?: throw BizException.badRequest("任务不存在")
		pcCompleteGuard.assertWebMayCompleteNurseTask(
			hasCareEvidenceForms = readCareEvidenceForms(row.payload).isNotEmpty(),
		)
		NurseTaskTypes.assertCompletable(row.taskType)
		if (!NurseTaskStatus.canComplete(row.status)) {
			NurseTaskStatus.staleConflict(row.status)
		}
		assertAssigneeMayAct(row, operator)
		verifyProofs(row, proofs)
		val actor = AuditActor.of(operator)
		val evidenceReady = tx.execute {
			lockVisitForTaskCompletion(row)
			val current = tasks.findById(row.id) ?: throw BizException.badRequest("任务不存在")
			if (!NurseTaskStatus.canComplete(current.status)) NurseTaskStatus.staleConflict(current.status)
			assertAssigneeMayAct(current, operator)
			applyCareEvidenceIfNeeded(current, evidenceKey, evidenceDataToNode(evidenceData), actor)
		}
		if (!evidenceReady) {
			realtime.taskChanged(row.cureNo, op = "UPDATE", taskId = row.id, status = row.status)
			return NurseTaskIdVo(row.id, completed = false)
		}
		// 完成不再回写 HIS：医嘱/输血/危急值的 HIS 反馈统一由床旁步骤出站承担（见 OrderExecService.pushBedsideStep）
		tx.executeWithoutResult {
			lockVisitForTaskCompletion(row)
			val current = tasks.findById(row.id) ?: throw BizException.badRequest("任务不存在")
			if (!NurseTaskStatus.canComplete(current.status)) NurseTaskStatus.staleConflict(current.status)
			assertAssigneeMayAct(current, operator)
			verifyProofs(current, proofs)
			val riskMeasureId = resolveQcRiskMeasureId(current)
			val riskMeasure = riskMeasureId?.let { qcRiskMeasures.findById(it) }
			if (riskMeasure != null) qcRiskCases.lockById(riskMeasure.caseId)
			if (riskMeasureId != null) qcRiskMeasures.findByIdForUpdate(riskMeasureId)
			val n = tasks.complete(current.id, actor)
			if (n == 0) {
				val latest = tasks.findById(current.id) ?: throw BizException.badRequest("任务不存在")
				NurseTaskStatus.staleConflict(latest.status)
			}
			careRules.publishTaskCompleted(
				// 规则要看到「完成之后」的行：status=1、complete_time 已写
				tasks.findById(row.id) ?: row,
				operator,
				TaskCompletion(
					at = actor.at,
					by = actor.empNo,
					name = actor.name,
					proofs = proofs.map { mapOf("expect" to it.expect, "value" to it.value) },
					evidenceKey = evidenceKey,
					evidence = evidenceData ?: emptyMap(),
				),
			)
			if (riskMeasureId != null) {
				qcRiskTaskSync.onNurseTaskCompleted(riskMeasureId, actor, qcRiskMeasures, qcRiskCases)
			}
		}
		realtime.taskChanged(row.cureNo, op = "COMPLETE", taskId = row.id, status = NurseTaskStatus.DONE)
		return NurseTaskIdVo(row.id, completed = true)
	}

	private fun lockVisitForTaskCompletion(row: NurseTaskJdbcRepository.TaskRow) {
		val status = qcRiskCases.lockVisitStatus(row.cureNo)
		if (status.equals(VisitStatuses.OUT, ignoreCase = true) ||
			status.equals(VisitStatuses.CANCEL_WARD_IN, ignoreCase = true)
		) {
			throw BizException.conflict("就诊已出院，不能完成任务")
		}
	}

	private fun resolveQcRiskMeasureId(row: NurseTaskJdbcRepository.TaskRow): Long? {
		if (row.sourceType.equals(NurseTaskSourceTypes.RISK_MEASURE, ignoreCase = true)) {
			return row.sourceRefId?.trim()?.toLongOrNull()?.takeIf { it > 0 }
		}
		val payload = parsePayloadMap(row.payload) ?: return null
		val fromPayload = payload[QcRiskTaskOrigin.PAYLOAD_MEASURE_ID]
		val n = when (fromPayload) {
			is Number -> fromPayload.toLong()
			else -> fromPayload?.toString()?.trim()?.toLongOrNull()
		}
		return n?.takeIf { it > 0 }
	}

	/**
	 * 护理措施可选证据：payload.evidenceForms。
	 * @return true=可完结任务（无证或证已齐）；false=已写进度但仍有未交证据
	 */
	private fun applyCareEvidenceIfNeeded(
		row: NurseTaskJdbcRepository.TaskRow,
		evidenceKey: String?,
		evidenceData: JsonNode?,
		actor: AuditActor,
	): Boolean {
		val forms = readCareEvidenceForms(row.payload)
		if (forms.isEmpty()) {
			if (evidenceData != null && !evidenceData.isNull) {
				throw BizException.badRequest("本任务无需填写证据")
			}
			return true
		}
		if (EvidenceForms.ready(forms)) return true
		val key = evidenceKey?.trim()?.ifBlank { null }
			?: throw BizException.badRequest("该措施须提交完成证据")
		val idx = forms.indexOfFirst { it.key == key }
		if (idx < 0) throw BizException.badRequest("证据不存在")
		val form = forms[idx]
		val dataNode = coerceEvidenceData(evidenceData)
		val normalized = AdverseEvidenceForm.validateAndNormalizeData(
			form.config,
			dataNode,
			mapper,
		) { url ->
			uploads.findByUrl(url.trim())?.fileName?.trim()?.takeIf { it.isNotEmpty() }
		}
		val next = forms.toMutableList()
		next[idx] = form.copy(data = normalized, status = EvidenceForms.STATUS_DONE)
		val payloadJson = writeCareEvidencePayload(row.payload, next)
		// CAS：payload 已被他人改过则冲突，避免整包覆盖他人刚交的证据
		val n = tasks.updatePayloadIfUnchanged(row.id, row.payload, payloadJson, actor)
		if (n == 0) throw BizException.conflict("证据已被他人更新，请刷新后重试")
		return EvidenceForms.ready(next)
	}

	private fun readCareEvidenceForms(payload: String?): List<EvidenceForms.Form> {
		val text = payload?.trim().orEmpty()
		if (text.isEmpty()) return emptyList()
		return try {
			val root = mapper.readTree(text)
			val formsNode = root.get(CareEvidenceReqs.PAYLOAD_FORMS_KEY) ?: return emptyList()
			EvidenceForms.read(mapper.writeValueAsString(formsNode), mapper)
		} catch (ex: BizException) {
			throw ex
		} catch (_: Exception) {
			emptyList()
		}
	}

	private fun writeCareEvidencePayload(
		existingPayload: String?,
		forms: List<EvidenceForms.Form>,
	): String {
		val root: ObjectNode = try {
			val node = existingPayload?.trim()?.takeIf { it.isNotEmpty() }?.let { mapper.readTree(it) }
			if (node is ObjectNode) node.deepCopy() else mapper.createObjectNode()
		} catch (_: Exception) {
			mapper.createObjectNode()
		}
		val formsJson = EvidenceForms.write(forms, mapper)
			?: throw BizException.badRequest("证据数据不正确")
		root.set<JsonNode>(CareEvidenceReqs.PAYLOAD_FORMS_KEY, mapper.readTree(formsJson))
		return mapper.writeValueAsString(root)
	}

	/** 请求体 Map → JsonNode；非法结构当作填写不正确。 */
	private fun evidenceDataToNode(raw: Map<String, Any?>?): JsonNode? {
		if (raw == null) return null
		return try {
			mapper.valueToTree(raw)
		} catch (_: Exception) {
			throw BizException.badRequest("证据填写不正确")
		}
	}

	/** 证据 data：对象节点，或可解析为 JSON 的字符串。 */
	private fun coerceEvidenceData(raw: JsonNode?): JsonNode? {
		if (raw == null || raw.isNull) return null
		if (raw.isTextual) {
			val text = raw.asText().trim()
			if (text.isEmpty()) return null
			return try {
				mapper.readTree(text)
			} catch (_: Exception) {
				throw BizException.badRequest("证据填写不正确")
			}
		}
		return raw
	}

	/**
	 * 批量完成：逐条走与 [complete] 相同校验与落库；一条失败不影响其它条。
	 * 客户端负责按 scope 编排扫码后拼好各任务的完整 proofs。
	 */
	fun batchComplete(
		operator: LoginUser,
		items: List<BatchCompleteItemDto>,
	): BatchCompleteResultVo {
		if (items.isEmpty()) throw BizException.badRequest("批量完成列表不能为空")
		if (items.size > MAX_BATCH_SIZE) {
			throw BizException.badRequest("批量完成一次最多 $MAX_BATCH_SIZE 条，请分批提交")
		}
		val ok = mutableListOf<String>()
		val failed = mutableListOf<BatchCompleteFailVo>()
		for (item in items) {
			val id = item.id?.trim().orEmpty()
			if (id.isEmpty()) {
				failed += BatchCompleteFailVo(id = "", message = "任务 id 不能为空")
				continue
			}
			try {
				complete(id, operator, item.proofs.orEmpty())
				ok += id
			} catch (ex: BizException) {
				failed += BatchCompleteFailVo(id = id, message = ex.message ?: "完成失败")
			} catch (ex: Exception) {
				failed += BatchCompleteFailVo(id = id, message = ex.message ?: "完成失败")
			}
		}
		return BatchCompleteResultVo(ok = ok, failed = failed)
	}

	private fun verifyProofs(row: NurseTaskJdbcRepository.TaskRow, proofs: List<CompleteProofDto>) {
		val steps = resolveScanSteps(row)
			?: throw BizException.badRequest("执行校验配置无效")
		if (steps.isEmpty()) {
			if (NurseTaskTypes.requiresScanBeforeComplete(row.taskType)) {
				throw BizException.badRequest("执行校验未配置，无法完成该任务")
			}
			return
		}
		val values = tasks.findPatientValues(row.cureNo)
		val planBarcode = resolvePlanBarcode(row)
		val err = TaskExecSpec.verify(
			steps,
			proofs.map { TaskExecSpec.Proof(it.expect, it.value) },
		) { expect -> resolveExpected(expect, values, planBarcode) }
		if (err != null) throw BizException.badRequest(err)
	}

	private fun taskTypeConfigJson(taskType: String): String =
		sysConfig.getString(SysConfigGroups.TASK, SysConfigKeys.taskTypeKey(taskType), "")

	private fun scanJson(taskType: String): String = taskTypeConfigJson(taskType)

	/**
	 * 优先任务 payload.beforeComplete（措施开任务快照）；无该键则回落 TASK.{taskType}。
	 * 须扫码类型若库配置仍空，回落 [TaskScanDefaults]（与种子一致），避免列表/完成无步骤。
	 * 返回 null 表示配置损坏，不能当作「无需校验」。
	 */
	private fun resolveScanSteps(row: NurseTaskJdbcRepository.TaskRow): List<TaskExecSpec.Step>? {
		val fromPayload = CareBeforeComplete.loadStepsFromPayloadStrict(row.payload, mapper)
		if (fromPayload != null) return fromPayload
		val fromConfig = TaskExecSpec.loadSteps(scanJson(row.taskType)) ?: return null
		if (fromConfig.isNotEmpty()) return fromConfig
		if (!NurseTaskTypes.requiresScanBeforeComplete(row.taskType)) return fromConfig
		return TaskExecSpec.loadSteps(TaskScanDefaults.jsonFor(row.taskType.trim()))
	}

	/** 执行计划：条码在任务 payload.barcode（发药/输血已迁床旁，不再从护理任务解析）。 */
	private fun resolvePlanBarcode(row: NurseTaskJdbcRepository.TaskRow): String? {
		if (!row.sourceType.equals(NurseTaskSourceTypes.HIS_EXEC, ignoreCase = true)) return null
		return payloadText(row.payload, HisTaskPayloadKeys.BARCODE)
	}

	private fun payloadText(payload: String?, key: String): String? {
		if (payload.isNullOrBlank()) return null
		return try {
			val node = mapper.readTree(payload)
			val v = node.path(key)
			if (v.isMissingNode || v.isNull) null else v.asText("").trim().ifBlank { null }
		} catch (_: Exception) {
			null
		}
	}

	/** 列表 VO 暴露整包 payload；坏 JSON 视为 null。 */
	internal fun parsePayloadMap(payload: String?): Map<String, Any?>? {
		if (payload.isNullOrBlank()) return null
		return try {
			@Suppress("UNCHECKED_CAST")
			mapper.readValue(payload, Map::class.java) as? Map<String, Any?>
		} catch (_: Exception) {
			null
		}
	}

	/**
	 * 文书归档后关闭关联填写任务（`sheet`），并回写 [sheetRecordId]。
	 * 先出站 ACK，再短事务完成本地；HIS 未 ACK 则任务仍待办。
	 */
	fun completeSheetFillTask(
		taskId: String,
		operator: LoginUser,
		sheetRecordId: String? = null,
		@Suppress("UNUSED_PARAMETER") details: Map<String, SheetFillCell> = emptyMap(),
	): NurseTaskIdVo {
		val row = tasks.findById(taskId.trim()) ?: throw BizException.badRequest("关联任务不存在")
		val opensSheet =
			NurseTaskTypes.opensSheet(row.taskType) ||
				row.sourceType.equals(NurseTaskSourceTypes.SHEET, ignoreCase = true)
		if (!opensSheet) {
			throw BizException.badRequest("仅文书填写任务可随归档完成")
		}
		if (!NurseTaskStatus.canComplete(row.status)) {
			NurseTaskStatus.staleConflict(row.status)
		}
		val actor = AuditActor.of(operator)
		tx.executeWithoutResult {
			lockVisitForTaskCompletion(row)
			val current = tasks.findById(row.id) ?: throw BizException.badRequest("关联任务不存在")
			if (!NurseTaskTypes.opensSheet(current.taskType) &&
				!current.sourceType.equals(NurseTaskSourceTypes.SHEET, ignoreCase = true)
			) {
				throw BizException.badRequest("仅文书填写任务可随归档完成")
			}
			if (!NurseTaskStatus.canComplete(current.status)) NurseTaskStatus.staleConflict(current.status)
			assertAssigneeMayAct(current, operator)
			val n = tasks.complete(current.id, actor, sheetRecordId)
			if (n == 0) {
				val latest = tasks.findById(current.id) ?: throw BizException.badRequest("关联任务不存在")
				NurseTaskStatus.staleConflict(latest.status)
			}
			careRules.publishTaskCompleted(
				tasks.findById(row.id) ?: row,
				operator,
				TaskCompletion(at = actor.at, by = actor.empNo, name = actor.name),
			)
		}
		realtime.taskChanged(row.cureNo, op = "COMPLETE", taskId = row.id, status = NurseTaskStatus.DONE)
		return NurseTaskIdVo(row.id)
	}

	/** 有指派人时仅责任人可执行；无指派不限制。 */
	private fun assertAssigneeMayAct(row: NurseTaskJdbcRepository.TaskRow, operator: LoginUser) {
		val assignee = row.assigneeEmpNo?.trim()?.takeIf { it.isNotEmpty() } ?: return
		if (!assignee.equals(operator.empNo.trim(), ignoreCase = true)) {
			throw BizException.forbidden("该任务已指派给他人，仅责任人可完成")
		}
	}

	private fun resolveExpected(
		expect: String,
		patValues: Map<String, String>,
		planBarcode: String?,
	): String? {
		TaskExecSpec.patField(expect)?.let { return patValues[it] }
		when (TaskExecSpec.planField(expect)) {
			"barcode" -> return planBarcode
		}
		return null
	}

	private fun toVos(rows: List<NurseTaskJdbcRepository.TaskRow>): List<NurseTaskVo> {
		// 与 SQL 排序同口径（list_open → 加急/ST → list_rank_time）：
		// SQL 已按此序 LIMIT 截断，内存不得换用另一套时间键重排，否则截断与展示不一致。
		val sorted = rows.sortedWith(
			compareByDescending<NurseTaskJdbcRepository.TaskRow> {
				NurseTaskStatus.listOpenFlag(it.status)
			}.thenByDescending {
				PriorityCodes.isUrgent(payloadText(it.payload, HisTaskPayloadKeys.PRIORITY_CODE))
			}.thenByDescending {
				it.listRankTime ?: Instant.EPOCH
			},
		)
		return toVosSorted(sorted)
	}

	private fun toVosSorted(rows: List<NurseTaskJdbcRepository.TaskRow>): List<NurseTaskVo> {
		val scanCache = mutableMapOf<String, List<TaskExecSpec.Step>>()
		val sheetNameCache = mutableMapOf<String, String?>()
		val needPatient = linkedSetOf<String>()
		for (row in rows) {
			if (row.cureNo.isBlank()) continue
			val steps = CareBeforeComplete.loadStepsFromPayload(row.payload, mapper)
				?: scanCache.getOrPut(row.taskType) { TaskExecSpec.stepsOf(scanJson(row.taskType)) }
			if (steps.isNotEmpty()) needPatient += row.cureNo
		}
		val patients = if (needPatient.isEmpty()) {
			mutableMapOf()
		} else {
			tasks.findPatientValuesByCureNos(needPatient).toMutableMap()
		}
		return rows.map { toVo(it, patients, scanCache, sheetNameCache) }
	}

	private fun toVo(
		row: NurseTaskJdbcRepository.TaskRow,
		patients: MutableMap<String, Map<String, String>> = mutableMapOf(),
		scanCache: MutableMap<String, List<TaskExecSpec.Step>> = mutableMapOf(),
		sheetNameCache: MutableMap<String, String?> = mutableMapOf(),
	): NurseTaskVo {
		val steps = CareBeforeComplete.loadStepsFromPayload(row.payload, mapper)
			?: scanCache.getOrPut(row.taskType) {
				val fromConfig = TaskExecSpec.stepsOf(scanJson(row.taskType))
				if (fromConfig.isNotEmpty() || !NurseTaskTypes.requiresScanBeforeComplete(row.taskType)) {
					fromConfig
				} else {
					TaskExecSpec.stepsOf(TaskScanDefaults.jsonFor(row.taskType.trim()))
				}
			}
		val values = if (steps.isEmpty() || row.cureNo.isBlank()) {
			emptyMap()
		} else {
			patients.getOrPut(row.cureNo) { tasks.findPatientValues(row.cureNo) }
		}
		val planBarcode = if (steps.any { TaskExecSpec.planField(it.expect) != null }) {
			resolvePlanBarcode(row)
		} else {
			null
		}
		val payloadMap = parsePayloadMap(row.payload)
		return NurseTaskVo(
			id = row.id,
			careItemId = row.careItemId,
			taskType = row.taskType,
			title = row.title,
			content = displaySheetContent(row, sheetNameCache),
			usageText = row.usageText,
			freq = row.freq,
			longTempFlag = payloadTextValue(payloadMap, HisTaskPayloadKeys.LONG_TEMP_FLAG)
				?.let { LongTempFlags.canonicalOrNull(it) },
			priorityCode = PriorityCodes.normalize(
				payloadTextValue(payloadMap, HisTaskPayloadKeys.PRIORITY_CODE),
			),
			status = row.status,
			patientId = row.patientId,
			visitId = row.visitId,
			cureNo = row.cureNo,
			wardCode = row.wardCode,
			bedNo = row.bedNo,
			patientName = row.patientName,
			planTime = row.planTime,
			dueTime = row.dueTime,
			assigneeEmpNo = row.assigneeEmpNo,
			assigneeName = row.assigneeName,
			executorEmpNo = row.executorEmpNo,
			executorName = row.executorName,
			sourceType = row.sourceType,
			sourceRefId = row.sourceRefId,
			sourceEvent = row.sourceEvent,
			sourceRecordId = row.sourceRecordId,
			sheetCode = row.sheetCode,
			payload = payloadMap,
			beforeComplete = steps.map { step ->
				TaskScanStepVo(
					op = step.op,
					label = step.label,
					expect = step.expect,
					scope = step.scope,
					expectedValue = resolveExpected(step.expect, values, planBarcode)?.trim()?.ifBlank { null },
				)
			},
			completeTime = row.completeTime,
			completeName = row.completeName,
			createTime = row.createTime,
			createName = row.createName,
			updateTime = row.updateTime,
			listOpen = row.listOpen,
			listRankTime = row.listRankTime,
		)
	}

	private fun payloadTextValue(payload: Map<String, Any?>?, key: String): String? {
		val raw = payload?.get(key) ?: return null
		return raw.toString().trim().takeIf { it.isNotEmpty() }
	}

	/** 文书类任务列表展示：请填写文书《名称》，不把 sheetCode 当正文。 */
	private fun displaySheetContent(
		row: NurseTaskJdbcRepository.TaskRow,
		sheetNameCache: MutableMap<String, String?>,
	): String? {
		val opensSheet =
			NurseTaskTypes.opensSheet(row.taskType) ||
				row.sourceType.equals(NurseTaskSourceTypes.SHEET, ignoreCase = true)
		if (!opensSheet) return row.content
		val code = row.sheetCode?.trim()?.takeIf { it.isNotEmpty() } ?: return row.content
		val name = sheetNameCache.getOrPut(code) { resolveSheetName(code) }
		return if (name != null) "请填写文书《$name》" else "请填写文书"
	}

	private fun resolveSheetName(code: String): String? {
		return sheets.findSheet(code)?.name?.trim()?.ifBlank { null }
	}
}
