package com.ljq.nursing.modules.handover.application.query

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.handover.api.dto.HandFocusVo
import com.ljq.nursing.modules.handover.application.HandFocusAggregator
import com.ljq.nursing.modules.handover.application.template.HandShiftTemplateService
import com.ljq.nursing.modules.handover.infra.HandJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 交班系统关注项：只读聚合与拟稿重汇总。
 * 从 [com.ljq.nursing.modules.handover.application.HandService] 按查询域拆出。
 */
@Component
class HandFocusQuerySupport(
	private val hands: HandJdbcRepository,
	private val templateService: HandShiftTemplateService,
	private val wardScope: WardScope,
	private val focus: HandFocusAggregator,
) {
	fun getFocus(user: LoginUser, id: Long): HandFocusVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		val ward = requireWardAccess(user, shift.wardCode)
		val tpl = templateService.resolveTemplates(ward)
			.firstOrNull { it.code.equals(shift.shiftType, ignoreCase = true) }
		val fallback = focus.windowOfShift(shift, tpl?.startTime, tpl?.endTime)
		val readonly = shift.status == "SUBMITTED" || shift.status == "ACCEPTED"
		if (readonly) {
			val snap = focus.readSnapshot(shift, fallback)
			val window = snap?.window ?: fallback
			return HandFocusVo(
				shiftId = shift.id,
				windowStart = window.start.toString(),
				windowEnd = window.end.toString(),
				windowSource = window.source,
				generatedAt = snap?.generatedAt,
				generatedBy = snap?.generatedBy,
				snapshot = snap != null,
				readonly = true,
				skipped = snap?.skipped ?: 0,
				items = snap?.items ?: emptyList(),
			)
		}
		val agg = focus.aggregate(templateService.wardMatchCodes(ward), fallback)
		return HandFocusVo(
			shiftId = shift.id,
			windowStart = fallback.start.toString(),
			windowEnd = fallback.end.toString(),
			windowSource = fallback.source,
			generatedAt = null,
			generatedBy = null,
			snapshot = false,
			readonly = false,
			skipped = agg.skipped,
			items = agg.items,
		)
	}

	@Transactional
	fun refreshFocus(user: LoginUser, id: Long): HandFocusVo {
		val shift = hands.findShift(id) ?: throw BizException.badRequest("交班单不存在")
		val ward = requireWardAccess(user, shift.wardCode)
		if (shift.status != "DRAFT") {
			throw BizException.badRequest("已交班/已接班的系统关注项已定格，不可重新汇总")
		}
		val tpl = templateService.resolveTemplates(ward)
			.firstOrNull { it.code.equals(shift.shiftType, ignoreCase = true) }
		val window = focus.windowOfShift(shift, tpl?.startTime, tpl?.endTime)
		val agg = focus.aggregate(templateService.wardMatchCodes(ward), window)
		val now = LocalDateTime.now()
		focus.writeSnapshot(shift, user, window, agg, now)
		return HandFocusVo(
			shiftId = shift.id,
			windowStart = window.start.toString(),
			windowEnd = window.end.toString(),
			windowSource = window.source,
			generatedAt = now.toString(),
			generatedBy = user.name,
			snapshot = true,
			readonly = false,
			skipped = agg.skipped,
			items = agg.items,
		)
	}

	private fun requireWardAccess(user: LoginUser, wardCodeRaw: String): BedJdbcRepository.WardRow =
		wardScope.requireWardAccess(user, wardCodeRaw, "交班")
}
