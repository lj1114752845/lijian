package com.ljq.nursing.modules.bedside.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedside.api.dto.BedsideMatchCandidateVo
import com.ljq.nursing.modules.bedside.api.dto.BedsideMatchVo
import com.ljq.nursing.modules.bedside.infra.BedsideWorkJdbcRepository
import com.ljq.nursing.modules.bedside.infra.BedsideWorkRow
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

/**
 * 病人锁定后按条码在待办中匹配。
 * 同一病人同一条码可能同时存在多条开放作业（同药多天计划、成组输液拆行等），
 * 先按确定性规则收敛，仍不能唯一时返回候选列表交前台选择，不直接报冲突。
 */
@Service
class BedsideMatchService(
	private val works: BedsideWorkJdbcRepository,
	private val scope: BedsideWorkScope,
	private val flow: BedsideFlowConfigService,
) {
	fun matchByBarcode(
		user: LoginUser,
		cureNo: String,
		barcode: String,
		kinds: Collection<String>? = null,
	): BedsideMatchVo {
		val cure = cureNo.trim()
		val code = barcode.trim()
		if (cure.isEmpty()) throw BizException.badRequest("诊疗号不能为空")
		if (code.isEmpty()) throw BizException.badRequest("条码不能为空")
		scope.assertCureInScope(user, cure)
		val kindFilter = kinds?.map { it.trim().uppercase() }?.filter { it.isNotEmpty() }?.toSet()
		val hits = works.listOpenByCureNoAndBarcode(cure, code)
			.filter { kindFilter == null || it.category.uppercase() in kindFilter }
		if (hits.isEmpty()) throw BizException.badRequest("未匹配到该病人待执行作业")
		val chosen = choose(hits)
		if (chosen != null) return toVo(chosen)
		return BedsideMatchVo(
			id = "",
			category = "",
			status = BedsideWorkStatuses.PENDING,
			currentAction = null,
			cureNo = cure,
			title = "",
			barcode = code,
			groupId = null,
			candidates = hits.map { candidate(it) },
		)
	}

	/**
	 * 确定性收敛：唯一命中 → 唯一仍可执行 → 唯一已开工（如输注中）；都不成立返回 null（交人工选择）。
	 * 「仍可执行」按流程活配置推导，已被停用步骤卡住的作业不会被优先选中；
	 * 是否已开工看 started_at（status 只有未完成/终态，不区分在途）。
	 */
	private fun choose(hits: List<BedsideWorkRow>): BedsideWorkRow? {
		if (hits.size == 1) return hits[0]
		val executable = hits.filter { flow.resolveCurrent(it) != null }
		if (executable.size == 1) return executable[0]
		val started = hits.filter { it.startedAt != null }
		if (started.size == 1) return started[0]
		return null
	}

	private fun toVo(w: BedsideWorkRow): BedsideMatchVo {
		val step = flow.resolveCurrent(w)
		return BedsideMatchVo(
			id = w.id,
			category = w.category,
			status = w.status,
			currentAction = w.currentAction ?: step?.action,
			cureNo = w.cureNo,
			title = w.title,
			barcode = w.barcode,
			groupId = w.groupId,
			currentActionName = step?.actionName,
			planTime = w.planTime,
		)
	}

	private fun candidate(w: BedsideWorkRow): BedsideMatchCandidateVo {
		val step = flow.resolveCurrent(w)
		return BedsideMatchCandidateVo(
			id = w.id,
			category = w.category,
			title = w.title,
			status = w.status,
			currentAction = w.currentAction ?: step?.action,
			currentActionName = step?.actionName,
			planTime = w.planTime,
		)
	}
}
