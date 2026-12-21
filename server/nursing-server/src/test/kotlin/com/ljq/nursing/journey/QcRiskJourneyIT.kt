package com.ljq.nursing.journey

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.status.WorkStatus
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.bed.application.BedService
import com.ljq.nursing.modules.care.application.CareFreq
import com.ljq.nursing.modules.care.application.CareMeasureExecTypes
import com.ljq.nursing.modules.care.application.CareMeasureSelection
import com.ljq.nursing.modules.care.application.CareTplItemDef
import com.ljq.nursing.modules.care.application.measure.CareMeasureSelectionService
import com.ljq.nursing.modules.care.infra.CareRuleJdbcRepository
import com.ljq.nursing.modules.his.application.HisInboundService
import com.ljq.nursing.modules.nursetask.application.NurseTaskService
import com.ljq.nursing.modules.nursetask.application.NurseTaskSourceTypes
import com.ljq.nursing.modules.nursetask.application.NurseTaskStatus
import com.ljq.nursing.modules.qc.api.dto.AppendQcRiskTplMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.ClearQcRiskCaseRequest
import com.ljq.nursing.modules.qc.api.dto.CompleteQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcRiskMeasureRequest
import com.ljq.nursing.modules.qc.application.QcRiskService
import com.ljq.nursing.modules.qc.domain.QcRiskLevel
import com.ljq.nursing.modules.qc.domain.QcRiskSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate

/**
 * 高危风险全旅程（真实库 + Service，不走 HTTP）。
 *
 * 运行：`gradlew journeyTest --tests com.ljq.nursing.journey.QcRiskJourneyIT`
 */
@SpringBootTest
@Tag("journey")
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class QcRiskJourneyIT @Autowired constructor(
	private val cleanup: JourneyCleanup,
	private val inbound: HisInboundService,
	private val beds: BedService,
	private val qcRisk: QcRiskService,
	private val tasks: NurseTaskService,
	private val careMeasures: CareMeasureSelectionService,
	private val careRules: CareRuleJdbcRepository,
	private val jdbc: JdbcTemplate,
) {
	private val admin = JourneySupport.admin()
	private val actor = AuditActor.of(admin)

	@BeforeEach
	fun wipeBusiness() {
		cleanup.clearBusinessData()
	}

	@Test
	@Order(1)
	@DisplayName("进行中再评估：不新建、不加再入监次数")
	fun active_reassess_is_idempotent() {
		val ctx = admitFresh()
		val id1 = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		) { "首次打标应入册" }
		val first = qcRisk.get(admin, id1)
		assertEquals("ACTIVE", first.status)
		assertEquals(0, first.reopenCount)
		val caseNo = first.caseNo

		val id2 = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		assertEquals(id1, id2) { "进行中再评估必须返回同一个案 id" }
		val second = qcRisk.get(admin, id2)
		assertEquals(caseNo, second.caseNo)
		assertEquals("ACTIVE", second.status)
		assertEquals(0, second.reopenCount) { "进行中再评估不得 +reopen_count" }

		val actives = qcRisk.list(admin, status = "ACTIVE", riskCode = "FALL")
			.filter { it.cureNo == ctx.cureNo }
		assertEquals(1, actives.size) { "同就诊同风险只能有一张在监" }
	}

	@Test
	@Order(2)
	@DisplayName("转归后再评估：同单再入监，reopen_count+1")
	fun cleared_reassess_reopens_same_case() {
		val ctx = admitFresh()
		val id = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		val caseNo = qcRisk.get(admin, id).caseNo

		qcRisk.clear(admin, id, ClearQcRiskCaseRequest(clearReason = "MANUAL", clearNote = "旅程测转归"))
		assertEquals("CLEARED", qcRisk.get(admin, id).status)
		assertEquals(0, qcRisk.get(admin, id).reopenCount)

		val reopenedId = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.MEDIUM),
		)
		assertEquals(id, reopenedId) { "转归后再评估应激活旧个案，不得新建" }
		val again = qcRisk.get(admin, reopenedId)
		assertEquals("ACTIVE", again.status)
		assertEquals(caseNo, again.caseNo) { "再入监须保持同一 case_no" }
		assertEquals(1, again.reopenCount) { "首次再入监 reopen_count 应为 1" }
		assertNotNull(again.lastReopenedAt) { "应记录最近再入监时间" }
		assertEquals(null, again.clearedAt) { "再入监后转归字段应清空" }

		qcRisk.clear(admin, id, ClearQcRiskCaseRequest(clearReason = "REASSESS_LOW"))
		val id3 = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		assertEquals(id, id3)
		assertEquals(2, qcRisk.get(admin, id3).reopenCount)

		val allFall = qcRisk.list(admin, status = null, riskCode = "FALL")
			.filter { it.cureNo == ctx.cureNo }
		assertEquals(1, allFall.size) { "转归再入监路径下同风险仍应只有一条个案行" }
	}

	@Test
	@Order(3)
	@DisplayName("取消后再评估：生成新单，不复活取消单")
	fun cancelled_reassess_creates_new_case() {
		val ctx = admitFresh()
		val id1 = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		val caseNo1 = qcRisk.get(admin, id1).caseNo
		qcRisk.cancel(admin, id1)
		assertEquals("CANCELLED", qcRisk.get(admin, id1).status)

		val id2 = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		assertNotEquals(id1, id2) { "取消后再评估必须新建个案" }
		val neu = qcRisk.get(admin, id2)
		assertEquals("ACTIVE", neu.status)
		assertNotEquals(caseNo1, neu.caseNo) { "新单应有新 case_no" }
		assertEquals(0, neu.reopenCount)

		val list = qcRisk.list(admin, status = null, riskCode = "FALL")
			.filter { it.cureNo == ctx.cureNo }
		assertEquals(2, list.size) { "取消旧单 + 新建在监 = 2 行" }
		assertTrue(list.any { it.id == id1 && it.status == "CANCELLED" })
		assertTrue(list.any { it.id == id2 && it.status == "ACTIVE" })
	}

	@Test
	@Order(4)
	@DisplayName("加码措施：责任人完成；通用任务完成拒绝 qc_risk；完成后方可转归")
	fun ledger_measure_complete_and_block_generic_task_complete() {
		val ctx = admitFresh()
		val nurse = requireWardNurse(ctx.wardCode)
		val caseId = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)

		val measureId = qcRisk.addMeasure(
			admin,
			caseId,
			SaveQcRiskMeasureRequest(
				content = "呼叫器置于伸手可及处",
				ownerEmpNo = nurse.empNo,
				ownerName = nurse.name,
			),
		)
		val detail = qcRisk.get(admin, caseId)
		assertEquals(1, detail.openMeasureCount)
		assertEquals(1, detail.measures.count { it.status == WorkStatus.PENDING })

		// 有指派任务仅责任人列表可见（超管 Admin 看不到 nurse 的指派待办）
		val nurseUser = admin.copy(empNo = nurse.empNo, name = nurse.name, reserved = false)
		val riskTasks = tasks.list(nurseUser, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.RISK_MEASURE)
		assertEquals(1, riskTasks.size) { "加码一次性应推送 RISK_MEASURE 任务" }
		assertEquals(NurseTaskStatus.PENDING, riskTasks[0].status)
		assertEquals(measureId.toString(), riskTasks[0].sourceRefId)

		// 现行契约：RISK_MEASURE 任务可走通用完成（扫码/交证按 payload），完成后回写台账措施 DONE；
		// 旧「通用完成拒绝 qc_risk」语义已随 11-12 重构移除，旅程对齐现行行为
		tasks.complete(riskTasks[0].id, nurseUser, emptyList())
		val afterGeneric = qcRisk.get(admin, caseId)
		assertEquals("DONE", afterGeneric.measures.single { it.id == measureId }.status) {
			"通用完成应回写台账措施 DONE"
		}

		// 通用完成已回写 DONE；completeMyMeasure 对已完成措施应幂等冲突（不重复落）
		val dupEx = assertThrows(BizException::class.java) {
			qcRisk.completeMyMeasure(nurseUser, measureId, CompleteQcRiskMeasureRequest(doneNote = "已落实"))
		}
		assertTrue(dupEx.message?.contains("已完成") == true)
		val after = qcRisk.get(admin, caseId)
		assertEquals(0, after.openMeasureCount)
		assertEquals("DONE", after.measures.single { it.id == measureId }.status)

		val taskAfter = tasks.list(nurseUser, cureNo = ctx.cureNo, sourceType = NurseTaskSourceTypes.RISK_MEASURE)
		// 完成只落 1（已完成）；是否超时完成由 complete_time 与 due_time 推导，不再有独立的超时码
		assertEquals(NurseTaskStatus.DONE, taskAfter.single().status)

		val mid2 = qcRisk.addMeasure(
			admin,
			caseId,
			SaveQcRiskMeasureRequest(content = "床旁宣教", ownerEmpNo = nurse.empNo, ownerName = nurse.name),
		)
		val blocked = assertThrows(BizException::class.java) {
			qcRisk.clear(admin, caseId, ClearQcRiskCaseRequest(clearReason = "MANUAL"))
		}
		assertTrue(
			blocked.message?.contains("措施") == true || blocked.message?.contains("待办") == true,
		) { "有 OPEN 措施应禁止转归：${blocked.message}" }
		qcRisk.completeMyMeasure(nurseUser, mid2, CompleteQcRiskMeasureRequest())
		qcRisk.clear(admin, caseId, ClearQcRiskCaseRequest(clearReason = "MANUAL"))
		assertEquals("CLEARED", qcRisk.get(admin, caseId).status)
	}

	@Test
	@Order(5)
	@DisplayName("取消个案：OPEN 措施变 CANCELLED（非已完成）")
	fun cancel_marks_open_measures_cancelled_not_done() {
		val ctx = admitFresh()
		val nurse = requireWardNurse(ctx.wardCode)
		val caseId = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		val measureId = qcRisk.addMeasure(
			admin,
			caseId,
			SaveQcRiskMeasureRequest(content = "防滑鞋", ownerEmpNo = nurse.empNo, ownerName = nurse.name),
		)
		qcRisk.cancel(admin, caseId)
		val m = qcRisk.get(admin, caseId).measures.single { it.id == measureId }
		assertEquals("CANCELLED", m.status) { "未执行关单应为 CANCELLED，不能是 DONE" }
		assertTrue(
			m.doneNote?.contains("取消") == true || m.statusLabel.contains("取消"),
		) { "应带取消说明/标签：note=${m.doneNote} label=${m.statusLabel}" }
	}

	@Test
	@Order(6)
	@DisplayName("护理计划：复评勾选已有措施时替换未执行实例并保留完成历史")
	fun care_plan_reassess_replaces_selected_instances() {
		assumeTrue(tplExists("FALL_CARE")) { "库无 FALL_CARE 模板，跳过护理计划旅程（请 seed 护理模板）" }
		val patrol = findTplPatrol("FALL_CARE") { CareFreq.kind(it.freq) == CareFreq.Kind.INTERVAL }
		val once = findTplPatrol("FALL_CARE") { CareFreq.kind(it.freq) == CareFreq.Kind.ONCE }
		assumeTrue(patrol != null) { "FALL_CARE 无定时巡视项，跳过" }
		assumeTrue(once != null) { "FALL_CARE 无 ST 项，跳过" }

		val ctx = admitFresh()
		val caseId = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)
		val visitId = requireNotNull(
			jdbc.queryForObject(
				"SELECT id FROM lmn_visit WHERE cure_no=? LIMIT 1",
				Long::class.java,
				ctx.cureNo,
			),
		)

		fun openSelected(vararg codes: String) {
			careMeasures.applySelectedMeasures(
				tplCode = "FALL_CARE",
				selections = codes.associateWith { CareMeasureSelection() },
				patientId = ctx.patientId,
				visitId = visitId.toString(),
				cureNo = ctx.cureNo,
				ruleCode = "JOURNEY_SELECT",
				reason = "旅程测开措施",
				recordId = null,
				sheetCode = "RISK_FALL",
				operator = admin,
			)
		}

		openSelected(patrol!!.itemCode)
		val oldPatrolId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", patrol.itemCode)?.itemId,
		)

		openSelected(patrol.itemCode, once!!.itemCode)
		val newPatrolId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", patrol.itemCode)?.itemId,
		)
		val oldOnceId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", once.itemCode)?.itemId,
		)
		assertNotEquals(oldPatrolId, newPatrolId)
		assertEquals(2, jdbc.queryForObject("SELECT status FROM lmn_care_item WHERE id=?", Int::class.java, oldPatrolId))

		markItemTasksDone(oldOnceId, ctx)
		val doneBefore = careRules.countDoneTasks(oldOnceId)
		assertTrue(doneBefore > 0)

		openSelected(once.itemCode)
		val newOnceId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", once.itemCode)?.itemId,
		)
		assertNotEquals(oldOnceId, newOnceId)
		assertEquals(newPatrolId, careRules.findLatestItem(ctx.cureNo, "FALL_CARE", patrol.itemCode)!!.itemId)
		assertEquals(doneBefore, careRules.countDoneTasks(oldOnceId))

		val clinical = qcRisk.get(admin, caseId).clinicalMeasures
		assertTrue(clinical.any { it.itemId == newPatrolId && it.status == 1 })
		assertTrue(clinical.any { it.itemId == newOnceId && it.status == 1 })
	}

	@Test
	@Order(7)
	@DisplayName("质控模板措施：停止后旧待办取消，同码重开只生成一条新待办")
	fun template_ledger_tracks_the_exact_care_instance() {
		assumeTrue(tplExists("FALL_CARE")) { "库无 FALL_CARE 模板，跳过护理计划旅程（请 seed 护理模板）" }
		val onceCandidate = findTplPatrol("FALL_CARE") { CareFreq.kind(it.freq) == CareFreq.Kind.ONCE }
		assumeTrue(onceCandidate != null) { "FALL_CARE 无 ST 项，跳过" }
		val once = requireNotNull(onceCandidate)
		val ctx = admitFresh()
		val nurse = requireWardNurse(ctx.wardCode)
		val caseId = requireNotNull(
			qcRisk.ensureActiveFromTag(ctx.cureNo, "FALL", QcRiskSource.RULE, actor, QcRiskLevel.HIGH),
		)

		fun append() = qcRisk.appendFromTpl(
			admin,
			caseId,
			AppendQcRiskTplMeasureRequest(
				tplCode = "FALL_CARE",
				itemCode = once.itemCode,
				ownerEmpNo = nurse.empNo,
				ownerName = nurse.name,
			),
		)

		val first = append()
		val firstItemId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", once.itemCode)?.itemId,
		)
		val firstDetail = qcRisk.get(admin, caseId)
		assertEquals(1, firstDetail.openMeasureCount)
		assertEquals(WorkStatus.PENDING, firstDetail.measures.single { it.id == first.measureId }.status)

		assertTrue(careRules.stopItem(firstItemId, actor))
		val stoppedDetail = qcRisk.get(admin, caseId)
		assertEquals(0, stoppedDetail.openMeasureCount)
		assertEquals(WorkStatus.CANCELLED, stoppedDetail.measures.single { it.id == first.measureId }.status)

		val second = append()
		val secondItemId = requireNotNull(
			careRules.findLatestItem(ctx.cureNo, "FALL_CARE", once.itemCode)?.itemId,
		)
		assertNotEquals(firstItemId, secondItemId)
		val reopenedDetail = qcRisk.get(admin, caseId)
		assertEquals(1, reopenedDetail.openMeasureCount)
		assertEquals(WorkStatus.CANCELLED, reopenedDetail.measures.single { it.id == first.measureId }.status)
		assertEquals(WorkStatus.PENDING, reopenedDetail.measures.single { it.id == second.measureId }.status)
		assertEquals(
			setOf(2, 1),
			reopenedDetail.clinicalMeasures
				.filter { it.itemCode.equals(once.itemCode, ignoreCase = true) }
				.map { it.status }
				.toSet(),
		)
	}

	private fun requireWard() =
		beds.listWards(admin).also {
			assumeTrue(it.isNotEmpty()) { "本机 nursing 库无启用病区，请先 DICT_SYNC / seed 科室" }
		}.first()

	private fun admitFresh(): AdmitCtx {
		val ward = requireWard()
		val patientId = JourneySupport.uid("P")
		val cureNo = JourneySupport.uid("C")
		val bedNo = "J${(1..98).random()}"
		JourneySupport.push(
			inbound,
			"PATIENT_ADMIT",
			JourneySupport.admitBody(
				patientId = patientId,
				cureNo = cureNo,
				wardCode = ward.code,
				wardName = ward.name,
				bedNo = bedNo,
			),
		)
		return AdmitCtx(patientId = patientId, cureNo = cureNo, wardCode = ward.code)
	}

	private fun tplExists(tplCode: String): Boolean {
		val n = jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_care_tpl WHERE code=? AND enabled=1",
			Int::class.java,
			tplCode,
		) ?: 0
		return n > 0
	}

	private fun findTplPatrol(tplCode: String, pred: (CareTplItemDef) -> Boolean): CareTplItemDef? =
		careRules.listTplItems(tplCode)
			.filter { it.execType == CareMeasureExecTypes.PATROL }
			.map {
				// normalize freq for kind()；非法频次跳过该项
				try {
					it.copy(freq = CareFreq.normalize(it.freq ?: CareFreq.ONCE))
				} catch (_: Exception) {
					it
				}
			}
			.firstOrNull(pred)

	private fun requireWardNurse(wardCode: String): NurseRef {
		val row = jdbc.query(
			"""
			SELECT u.emp_no, u.name FROM lmn_sys_user u
			LEFT JOIN lmn_sys_dept d ON d.id = u.default_dept_id
			WHERE u.status = 1 AND u.reserved = 0
			  AND (
				UPPER(TRIM(d.code)) = UPPER(?)
				OR EXISTS (
					SELECT 1 FROM lmn_sys_user_scope s
					WHERE s.user_id = u.id AND s.scope_type = 'WARD'
					  AND UPPER(TRIM(s.scope_code)) = UPPER(?)
				)
			  )
			ORDER BY u.id ASC
			LIMIT 1
			""".trimIndent(),
			{ rs, _ -> NurseRef(rs.getString("emp_no"), rs.getString("name")) },
			wardCode,
			wardCode,
		).firstOrNull()
		assumeTrue(row != null) {
			"病区 $wardCode 无启用非超管账号，无法测责任人校验（请 seed/绑病区职工）"
		}
		return row!!
	}

	private fun markItemTasksDone(itemId: String, ctx: AdmitCtx) {
		val updated = jdbc.update(
			"""
			UPDATE lmn_nurse_task SET status=1,
				complete_time=NOW(3), complete_by=?, complete_name=?,
				update_time=NOW(3), update_by=?, update_name=?
			WHERE care_item_id=? AND status = -1
			""".trimIndent(),
			admin.empNo,
			admin.name,
			admin.empNo,
			admin.name,
			itemId,
		)
		if (updated > 0) return
		jdbc.update(
			"""
			INSERT INTO lmn_nurse_task (
				id, care_item_id, task_type, title, content, status,
				list_open, list_rank_time,
				patient_id, cure_no, plan_time, due_time,
				source_type, source_event,
				complete_time, complete_by, complete_name,
				create_time, create_by, create_name
			) VALUES (?, ?, 'patrol', '旅程ST', '旅程ST', 1, 0, NOW(3), ?, ?, NOW(3), NOW(3),
				'CARE_RULE', 'JOURNEY', NOW(3), ?, ?, NOW(3), ?, ?)
			""".trimIndent(),
			TimeOrderedUuid.next(),
			itemId,
			ctx.patientId,
			ctx.cureNo,
			admin.empNo,
			admin.name,
			admin.empNo,
			admin.name,
		)
	}

	private fun countPendingTasks(itemId: String): Int =
		jdbc.queryForObject(
			"SELECT COUNT(1) FROM lmn_nurse_task WHERE care_item_id=? AND status = -1",
			Int::class.java,
			itemId,
		) ?: 0

	private data class AdmitCtx(
		val patientId: String,
		val cureNo: String,
		val wardCode: String,
	)

	private data class NurseRef(val empNo: String, val name: String)
}
