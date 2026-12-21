package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.bedside.application.BedsideFlowConfigService
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.care.api.dto.CareRuleRunFailVo
import com.ljq.nursing.modules.care.application.action.AdverseCreateAction
import com.ljq.nursing.modules.care.application.action.CareTaskAction
import com.ljq.nursing.modules.care.application.action.CareTplAction
import com.ljq.nursing.modules.care.application.action.RiskTagAction
import com.ljq.nursing.modules.care.application.trigger.OutboundResponse
import com.ljq.nursing.modules.care.application.trigger.TriggerContextBuilder
import com.ljq.nursing.modules.care.application.trigger.TriggerSource
import com.ljq.nursing.modules.care.infra.CareOpenEventJdbcRepository
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.care.infra.item.CarePlanItemJdbcRepository
import com.ljq.nursing.modules.care.infra.plan.CarePlanJdbcRepository
import com.ljq.nursing.modules.care.infra.template.CareRuleTemplateJdbcRepository
import com.ljq.nursing.modules.his.application.HisRuleTrigger
import com.ljq.nursing.modules.nursetask.infra.NurseTaskJdbcRepository
import com.ljq.nursing.modules.patient.infra.PatVisitRiskJdbcRepository
import com.ljq.nursing.modules.qc.application.AdverseEventService
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sheet.infra.SheetJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.security.web.LoginUser
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.math.BigDecimal
import java.time.Instant

/**
 * 规则引擎：按触发源加载规则 → **branches 短路**（首个 when 命中执行 then；皆不命中空操作）。
 * 触发源：文书归档、任务完成、HIS 入站（落库后）、HIS 出站成功。
 * HIS 入站事实/任务仍由同步服务直写；本引擎只做护理衍生（打标 / 开停模板 / 发生报告→质控）。
 * 风险标 code/短名以元数据 `RISK_TAG` 为准；stopTpl 会清模板内默认打标措施对应的标。
 * 失败写独立日志（logger `care.rule.fail` → nursing-care-rule-fail.log），不落库；
 * 同线程 afterCommit 后可通过 [consumeRuleFailures] 取本次失败供归档 toast。
 * 失败不回滚触发源事务。
 *
 * 结构拆分后本类保留 publish 系列 / dispatch / applyRule 编排；具体 then 动作委托
 * [com.ljq.nursing.modules.care.application.action] 子包协作者，仍运行于 dispatch 的 REQUIRES_NEW 事务内。
 */
@Service
class CareRuleEngine internal constructor(
	private val rules: CareRuleJdbcRepository,
	private val whenEval: CareWhenEvaluator,
	private val riskRepo: PatVisitRiskJdbcRepository,
	private val riskTags: CareRiskTagCatalog,
	private val realtime: RealtimePublisher,
	private val objectMapper: ObjectMapper,
	/** 脚本上下文单点构建；每事件构建一次（见 [dispatch]），不逐分支重复序列化。 */
	private val triggerContext: TriggerContextBuilder,
	private val patientVisitSnap: CarePatientVisitSnapshot,
	transactionManager: PlatformTransactionManager,
	private val actions: Actions,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	/** 独立失败日志，勿与业务 log 混用 appender。 */
	private val failLog = LoggerFactory.getLogger("care.rule.fail")
	private val pendingFailures = ThreadLocal.withInitial { mutableListOf<CareRuleRunFailVo>() }
	/** afterCommit 后衍生写入须独立事务，避免「有计划无任务」半成品。 */
	private val txNew = TransactionTemplate(transactionManager).apply {
		propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
		isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
	}

	/** Spring 注入动作协作者 bean。 */
	@Autowired
	constructor(
		rules: CareRuleJdbcRepository,
		whenEval: CareWhenEvaluator,
		riskRepo: PatVisitRiskJdbcRepository,
		riskTags: CareRiskTagCatalog,
		realtime: RealtimePublisher,
		objectMapper: ObjectMapper,
		triggerContext: TriggerContextBuilder,
		patientVisitSnap: CarePatientVisitSnapshot,
		transactionManager: PlatformTransactionManager,
		adverseCreateAction: AdverseCreateAction,
		tplAction: CareTplAction,
		riskTagAction: RiskTagAction,
		taskAction: CareTaskAction,
	) : this(
		rules, whenEval, riskRepo, riskTags, realtime, objectMapper, triggerContext, patientVisitSnap, transactionManager,
		Actions(adverseCreateAction, tplAction, riskTagAction, taskAction),
	)

	/**
	 * 取出并清空本线程在规则 afterCommit 中累积的失败（供归档响应 toast）。
	 * 非归档触发或无失败时返回 empty。
	 */
	fun consumeRuleFailures(): List<CareRuleRunFailVo> {
		val list = pendingFailures.get().toList()
		pendingFailures.remove()
		return list
	}

	fun publishSheetArchived(
		recordId: String,
		sheetCode: String,
		patientId: String,
		visitId: String?,
		cureNo: String,
		score: BigDecimal,
		details: Map<String, Map<String, Any?>>,
		operator: LoginUser,
		sheetName: String? = null,
		sheetCategory: String? = null,
		recordTime: Instant? = null,
		submitTime: Instant? = null,
		signTime: Instant? = null,
		status: Int? = null,
		signerId: String? = null,
		signerName: String? = null,
	) {
		val source = TriggerSource.Sheet(
			sheetCode = sheetCode.trim(),
			sheetName = sheetName?.trim()?.ifBlank { null },
			sheetCategory = sheetCategory?.trim()?.ifBlank { null },
			recordId = recordId.trim(),
			score = score,
			recordTime = recordTime,
			submitTime = submitTime,
			signTime = signTime,
			status = status,
			signerId = signerId?.trim()?.ifBlank { null },
			signerName = signerName?.trim()?.ifBlank { null },
			details = details,
			qc = qcContextForSheet(sheetCode, recordId),
			// 事件原始时间 = 归档时刻；recordTime 可能被用户回填，二者分开给
			at = submitTime ?: Instant.now(),
		)
		val ctx = withPatientVisit(
			CareEventContext(
				source = source,
				patientId = patientId,
				visitId = visitId,
				cureNo = cureNo,
				operatorEmpNo = operator.empNo,
				operatorName = operator.name,
			),
		)
		publishAfterCommit(ctx)
	}

	/**
	 * HIS 入站落库成功后触发（afterCommit）。
	 * sourceType=HIS，sourceCode=事件码；脚本数据全部在 `Data.*`：
	 * adapter 归一报文全量 **合并** SyncService 落库派生字段（派生覆盖同名）。
	 */
	fun publishHisInbound(
		trigger: HisRuleTrigger,
		eventId: String? = null,
		category: String = "",
		adapterFields: Map<String, Any?> = emptyMap(),
		at: Instant? = null,
	) {
		val code = trigger.eventCode.trim().uppercase()
		if (code.isEmpty() || trigger.cureNo.isBlank() || trigger.patientId.isBlank()) return
		val fields = LinkedHashMap<String, Any?>()
		fields.putAll(adapterFields)
		// 派生字段（hasOpenSurgery / dangerKind / isolationFlag …）是落库后的真相，覆盖报文同名键
		fields.putAll(trigger.payload)
		fields["eventCode"] = code
		val eid = eventId?.trim()?.ifBlank { null } ?: TimeOrderedUuid.next()
		val payloadJson = try {
			objectMapper.writeValueAsString(fields)
		} catch (_: Exception) {
			null
		}
		val ctx = withPatientVisit(
			CareEventContext(
				source = TriggerSource.HisInbound(
					eventCode = code,
					eventId = eid,
					category = category.trim().uppercase(),
					fields = fields,
					payloadJson = payloadJson,
					at = at ?: Instant.now(),
				),
				patientId = trigger.patientId.trim(),
				visitId = trigger.visitId?.trim()?.ifBlank { null },
				cureNo = trigger.cureNo.trim(),
				operatorEmpNo = "HIS",
				operatorName = "HIS同步",
			),
		)
		publishAfterCommit(ctx)
	}

	/**
	 * HIS 出站成功后触发（afterCommit）。
	 * sourceType=HIS_OUT，sourceCode=action；无 cureNo 则跳过。
	 * 脚本：`Data.*` = 出站 body 全量；`Data.response.*` = HIS 应答。
	 */
	fun publishHisOutbound(
		action: String,
		requestId: String,
		patientId: String?,
		visitId: String?,
		cureNo: String?,
		body: Map<String, Any?> = emptyMap(),
		category: String = "",
		response: OutboundResponse? = null,
		at: Instant? = null,
	) {
		val normalizedAction = action.trim()
		val cure = cureNo?.trim()?.ifBlank { null } ?: return
		val pid = patientId?.trim()?.ifBlank { null } ?: return
		if (normalizedAction.isEmpty()) return
		val eid = requestId.trim().ifBlank { TimeOrderedUuid.next() }
		val ctx = withPatientVisit(
			CareEventContext(
				source = TriggerSource.HisOutbound(
					action = normalizedAction,
					requestId = eid,
					category = category.trim().uppercase(),
					body = body,
					response = response ?: OutboundResponse(
						status = "SUCCESS",
						httpStatus = null,
						body = null,
						raw = null,
						vendorPath = null,
						errorMsg = null,
					),
					at = at ?: Instant.now(),
				),
				patientId = pid,
				visitId = visitId?.trim()?.ifBlank { null },
				cureNo = cure,
				operatorEmpNo = "HIS",
				operatorName = "HIS出站",
			),
		)
		publishAfterCommit(ctx)
	}

	/**
	 * 任务完成后触发流程（afterCommit，不回滚完成）。
	 * [row] 必须是**完成之后**的任务行（status 已变 1、complete_time 已写）；
	 * [completion] 带上本次完成上下文（凭证 / 证据），缺失时回落到行上的完成信息。
	 */
	fun publishTaskCompleted(
		row: NurseTaskJdbcRepository.TaskRow,
		operator: LoginUser,
		completion: TaskCompletion = TaskCompletion(),
	) {
		val at = completion.at ?: row.completeTime ?: Instant.now()
		val overdue = row.status == 7 || (row.dueTime != null && at.isAfter(row.dueTime))
		val ctx = withPatientVisit(
			CareEventContext(
				source = TriggerSource.Task(
					row = row,
					completeAt = at,
					completeBy = completion.by ?: row.completeBy,
					completeName = completion.name ?: row.completeName,
					overdue = overdue,
					proofs = completion.proofs,
					evidenceKey = completion.evidenceKey,
					evidence = completion.evidence,
				),
				patientId = row.patientId,
				visitId = row.visitId,
				cureNo = row.cureNo,
				operatorEmpNo = operator.empNo,
				operatorName = operator.name,
			),
		)
		publishAfterCommit(ctx)
	}

	private fun publishAfterCommit(ctx: CareEventContext) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(
				object : TransactionSynchronization {
					override fun afterCommit() {
						// 01-H2：事务已提交，afterCommit 阶段异常无法回滚；若逃逸会使
						// 数据已落库/审计 APPLIED 但接口 500，HIS 重推命中 DUPLICATE 致规则永久丢失。
						// 失败已由 dispatch 内 recordFailure 留痕，这里就地兜底记录，不上抛。
						try {
							dispatch(ctx)
						} catch (ex: Exception) {
							log.error(
								"规则 afterCommit 执行异常（已提交，不回滚）eventType={} eventId={} cureNo={}",
								ctx.eventType, ctx.eventId, ctx.cureNo, ex,
							)
						}
					}
				},
			)
		} else {
			dispatch(ctx)
		}
	}

	fun dispatch(ctx: CareEventContext) {
		// 先清空，避免同线程池上次未 consume 的失败污染归档 toast
		pendingFailures.get().clear()
		// 快照加载失败（DB 异常）必须可见：记失败并上抛，不得吞成「就诊不存在」静默漏规则
		val enriched = try {
			// publish* 已经注入过快照，这里不再重复查 lmn_visit
			ensurePatientVisit(ctx)
		} catch (ex: Exception) {
			log.warn("加载就诊快照失败 cureNo={}: {}", ctx.cureNo, ex.message)
			recordFailure(ctx, null, message = "加载就诊快照失败：${ex.message ?: "unknown"}")
			throw ex
		}
		// 脚本上下文每事件只构建一次：所有规则、所有分支共用同一个 now 与同一棵 Data
		val evalInput = triggerContext.build(enriched)
		val selection = selectMatched(enriched, evalInput)
		if (selection.loaded == 0) {
			// 只有文书归档缺配置才提醒；任务完成/HIS 事件没配规则是常态，打了只会刷日志
			if (enriched.eventType == CareEventTypes.SHEET_ARCHIVED) {
				log.warn("No enabled care rule for archived sheet={}; no care plan/task generated", enriched.sheetCode)
			}
			return
		}

		for (m in selection.rules) {
			try {
				txNew.executeWithoutResult {
					applyRule(m.rule, m.actions, enriched)
				}
			} catch (ex: Exception) {
				log.error("流程应用失败 rule={} branch={}: {}", m.rule.code, m.branch, ex.message, ex)
				recordFailure(
					enriched,
					m.rule.code,
					message = "流程应用失败(branch=${m.branch})：${ex.message ?: "unknown"}",
				)
			}
		}
	}

	/** 失败写独立 log；成功不写。同线程累积供 [consumeRuleFailures]。 */
	private fun recordFailure(ctx: CareEventContext, ruleCode: String?, message: String?) {
		val msg = message?.trim()?.ifBlank { null } ?: "规则执行失败"
		val recordId = ctx.recordId.trim().ifBlank { null }
			?: ctx.eventId.takeIf { ctx.eventType == CareEventTypes.SHEET_ARCHIVED }
		failLog.warn(
			"eventType={} eventId={} recordId={} sheet={} cureNo={} rule={} msg={}",
			ctx.eventType,
			ctx.eventId,
			recordId,
			ctx.sheetCode.takeIf { it.isNotBlank() },
			ctx.cureNo.takeIf { it.isNotBlank() },
			ruleCode,
			msg,
		)
		pendingFailures.get().add(CareRuleRunFailVo(ruleCode = ruleCode, message = msg))
	}

	private fun resolveSource(ctx: CareEventContext): Pair<String, String> =
		ctx.sourceType to ctx.sourceCode

	/** 分支命中的一条规则（[branch] 为分支序号/标签，仅用于失败留痕）。 */
	internal class MatchedRule(val rule: CareRuleDef, val branch: Int, val actions: List<CareFlowAction>)

	/** [loaded] 是加载到的规则数，用来区分「没配规则」与「配了但都没命中」。 */
	internal class Selection(val loaded: Int, val rules: List<MatchedRule>)

	/**
	 * 本事件的规则选择：加载 → 匹配病区 → 分支短路。
	 * 规则执行与措施勾选提示共用同一匹配结果，避免两份遍历逻辑走偏。
	 */
	internal fun selectMatched(ctx: CareEventContext, evalInput: JsonNode): Selection {
		val (sourceType, sourceCode) = resolveSource(ctx)
		val list = try {
			rules.findEnabledBySource(sourceType, sourceCode)
		} catch (ex: Exception) {
			log.warn("加载流程配置失败 source={}/{}: {}", sourceType, sourceCode, ex.message)
			recordFailure(ctx, null, message = "加载流程配置失败：$sourceType/$sourceCode：${ex.message ?: "unknown"}")
			return Selection(0, emptyList())
		}
		val out = ArrayList<MatchedRule>(list.size)
		for (rule in list) {
			if (!CareWardScope.matches(rule.wardScope, ctx.wardCode)) continue
			val selected = try {
				whenEval.selectBranch(rule.branchesJson, evalInput)
			} catch (ex: Exception) {
				log.warn("分支求值失败 rule={}: {}", rule.code, ex.message)
				recordFailure(ctx, rule.code, message = "分支求值失败：${ex.message ?: "unknown"}")
				continue
			}
			if (selected == null) continue
			out += MatchedRule(rule, selected.first, selected.second)
		}
		return Selection(list.size, out)
	}

	private fun applyRule(rule: CareRuleDef, flowActions: List<CareFlowAction>, ctx: CareEventContext): Map<String, Any?> {
		val actor = AuditActor(empNo = ctx.operatorEmpNo, name = ctx.operatorName)
		val actions = LinkedHashMap<String, Any?>()
		val created = ArrayList<String>()
		var taskNotifyCreate = false
		var taskNotifyCancel = false
		for (action in flowActions) {
			when (action.type) {
				CareFlowActionTypes.APPLY_TPL -> {
					val tpl = action.raw["tpl"]?.toString()?.trim()?.ifBlank { null }
					if (tpl.isNullOrBlank()) {
						log.warn("applyTpl 缺少 tpl rule={}", rule.code)
					} else {
						val result = this.actions.tpl.applyTplAuto(tpl, action, rule, ctx, actor)
						actions["applyTpl"] = tpl
						result.planId?.let { actions["planId"] = it }
						created += result.taskIds
						if (result.taskNotify) taskNotifyCreate = true
						if (result.riskSet) realtime.patientChanged(ctx.cureNo, op = "RISK_SET")
					}
				}
				CareFlowActionTypes.STOP_TPL -> {
					val tpl = action.raw["tpl"]?.toString()?.trim()?.ifBlank { null }
					if (tpl.isNullOrBlank()) {
						log.warn("stopTpl 缺少 tpl rule={}", rule.code)
					} else {
						val cleared = this.actions.tpl.stopTpl(tpl, ctx, actor)
						actions["stopTpl"] = tpl
						taskNotifyCancel = true
						if (cleared) realtime.patientChanged(ctx.cureNo, op = "RISK_CLEAR")
					}
				}
				CareFlowActionTypes.RISK_TAG -> {
					val code = action.raw["code"]?.toString()?.trim().orEmpty()
					if (code.isBlank()) {
						log.warn("riskTag 缺少 code rule={}", rule.code)
					} else if (riskTags.findEnabled(code) == null) {
						log.warn("riskTag 未在元数据启用 code={} rule={}", code, rule.code)
					} else {
						val tag = CareRiskTagAction(
							code = riskTags.requireEnabledCode(code),
							name = action.raw["name"]?.toString()?.trim()?.ifBlank { null },
							action = action.raw["action"]?.toString()?.trim()?.ifBlank { null } ?: "set",
							level = action.raw["level"]?.toString()?.trim()?.ifBlank { null },
						)
						this.actions.risk.applyRisk(tag, ctx, actor)
						actions["riskTag"] = tag
						val riskOp = when (tag.action.lowercase()) {
							"clear" -> "RISK_CLEAR"
							else -> "RISK_SET"
						}
						realtime.patientChanged(ctx.cureNo, op = riskOp)
					}
				}
				CareFlowActionTypes.CREATE_ADVERSE -> {
					val id = this.actions.adverse.executeCreateAdverse(action, rule, ctx, actor)
					if (id != null) actions["createAdverse"] = id
				}
				else -> log.warn("忽略未知 then 动作 type={} rule={}", action.type, rule.code)
			}
		}
		if (created.isNotEmpty()) {
			actions["taskIds"] = created
		}
		if (taskNotifyCreate) realtime.taskChanged(ctx.cureNo, op = "CREATE")
		if (taskNotifyCancel) realtime.taskChanged(ctx.cureNo, op = "CANCEL")
		return actions
	}

	/** 已注入过快照（publish* 路径）就直接用，避免同一事件查两次 lmn_visit。 */
	private fun ensurePatientVisit(ctx: CareEventContext): CareEventContext =
		if (ctx.patient.isNotEmpty() || ctx.visit.isNotEmpty()) ctx else withPatientVisit(ctx)

	/** 注入 Patient / Visit 快照，并回填 wardCode / visitId（缺省时）。 */
	private fun withPatientVisit(ctx: CareEventContext): CareEventContext {
		val snap = patientVisitSnap.load(ctx.cureNo) ?: return ctx.copy(
			wardCode = ctx.wardCode ?: try {
				riskRepo.findWardCodeByCureNo(ctx.cureNo)
			} catch (_: Exception) {
				null
			},
		)
		return ctx.copy(
			patientId = ctx.patientId.ifBlank { snap.patientId },
			visitId = ctx.visitId ?: snap.visitId,
			wardCode = ctx.wardCode ?: snap.wardCode,
			patient = snap.patient,
			visit = snap.visit,
		)
	}

	/**
	 * 质控类文书归档附加 Qc.*（证据/整改）；普通评估为空 map。
	 * 识别：文书码以 QC_ 开头，或含 ADVERSE / EVIDENCE。
	 */
	private fun qcContextForSheet(sheetCode: String, recordId: String): Map<String, Any?> {
		val code = sheetCode.trim().uppercase()
		if (code.isEmpty()) return emptyMap()
		val qcLike = code.startsWith("QC_") ||
			code.contains("ADVERSE") ||
			code.contains("EVIDENCE")
		if (!qcLike) return emptyMap()
		val kind = when {
			code.contains("EVIDENCE") -> "evidence"
			code.contains("ADVERSE") -> "adverse"
			else -> "qc_sheet"
		}
		return linkedMapOf(
			"kind" to kind,
			"sheetCode" to sheetCode.trim(),
			"recordId" to recordId.trim(),
		)
	}

	/** 动作协作者集合：Spring 注入或直构装配，二者共用同一编排逻辑。 */
	internal class Actions(
		val adverse: AdverseCreateAction,
		val tpl: CareTplAction,
		val risk: RiskTagAction,
		val task: CareTaskAction,
	) {
		companion object {
			fun build(
				rules: CareRuleJdbcRepository,
				whenEval: CareWhenEvaluator,
				riskRepo: PatVisitRiskJdbcRepository,
				riskTags: CareRiskTagCatalog,
				sysConfig: SysConfigService,
				realtime: RealtimePublisher,
				objectMapper: ObjectMapper,
				tasks: NurseTaskJdbcRepository,
				templates: CareRuleTemplateJdbcRepository,
				plans: CarePlanJdbcRepository,
				items: CarePlanItemJdbcRepository,
				bedsideWorks: BedsideWorkJdbcRepository,
				bedsideFlow: BedsideFlowConfigService,
				sheets: SheetJdbcRepository,
				adverseEventTypeCatalog: com.ljq.nursing.modules.qc.application.AdverseEventTypeCatalog,
				adverseEvents: AdverseEventService,
				qcRisk: QcRiskService,
				sheetExtract: com.ljq.nursing.modules.sheet.application.extract.SheetExtractService,
				openEvents: CareOpenEventJdbcRepository,
			): Actions {
				val risk = RiskTagAction(riskRepo, riskTags, whenEval, qcRisk)
				val task = CareTaskAction(tasks, bedsideWorks, bedsideFlow, sheets, sysConfig, realtime, objectMapper, risk)
				val tpl = CareTplAction(templates, plans, items, openEvents, tasks, riskTags, sysConfig, objectMapper, risk, task)
				val adverse = AdverseCreateAction(adverseEventTypeCatalog, adverseEvents, sheetExtract)
				return Actions(adverse, tpl, risk, task)
			}
		}
	}
}