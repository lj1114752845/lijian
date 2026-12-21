package com.ljq.nursing.modules.handover.application.template

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.handover.api.dto.HandShiftTplVo
import com.ljq.nursing.modules.handover.api.dto.ResolvedHandShiftTplVo
import com.ljq.nursing.modules.handover.api.dto.UpsertHandShiftTplRequest
import com.ljq.nursing.modules.handover.application.validation.HandShiftValidator
import com.ljq.nursing.modules.handover.infra.HandShiftTplJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 交班班次模板维护、病区生效解析与当前班次建议。 */
@Service
class HandShiftTemplateService(
	private val tpls: HandShiftTplJdbcRepository,
	private val wardScope: WardScope,
) {
	/** 护理侧交班单可能使用护理病区码或 HIS 病区码，两者都参与匹配。 */
	fun wardMatchCodes(ward: BedJdbcRepository.WardRow): List<String> =
		listOfNotNull(ward.code, ward.hisCode?.takeIf { it.isNotBlank() }).distinct()

	/** 解析后的班次：病区有启用覆盖则整套用病区，否则全院默认，并给出当前班建议。 */
	fun resolveShiftTemplates(user: LoginUser, wardCode: String): ResolvedHandShiftTplVo {
		val ward = requireWardAccess(user, wardCode)
		val resolved = resolveTemplatesWithSource(ward)
		val suggest = suggestCurrent(resolved.rows, LocalDateTime.now())
		return ResolvedHandShiftTplVo(
			source = resolved.source,
			templates = resolved.rows.map { it.toVo() },
			suggestedCode = suggest?.code,
			suggestedShiftDate = suggest?.shiftDate?.toString(),
		)
	}

	fun listTemplatesRaw(user: LoginUser, scope: String, wardCode: String?): List<HandShiftTplVo> {
		return when (scope.trim().uppercase()) {
			"GLOBAL" -> tpls.findGlobal(enabledOnly = false).map { it.toVo() }
			"WARD" -> {
				val ward = requireWardAccess(user, wardCode ?: "")
				tpls.findByWard(wardMatchCodes(ward), enabledOnly = false).map { it.toVo() }
			}
			else -> throw BizException.badRequest("scope 仅支持 GLOBAL / WARD")
		}
	}

	@Transactional
	fun createTemplate(user: LoginUser, req: UpsertHandShiftTplRequest): HandShiftTplVo {
		val scope = req.scope.trim().uppercase()
		val code = HandShiftValidator.normalizeTemplateCode(req.code)
		val name = req.name.trim().ifBlank { throw BizException.badRequest("班次名称不能为空") }
		val start = HandShiftValidator.normalizeClock(req.startTime)
		val end = HandShiftValidator.normalizeClock(req.endTime)
		val enabled = if (req.enabled == 0) 0 else 1
		val wardKey = when (scope) {
			"GLOBAL" -> ""
			"WARD" -> wardKey(requireWardAccess(user, req.wardCode ?: ""))
			else -> throw BizException.badRequest("scope 仅支持 GLOBAL / WARD")
		}
		val now = LocalDateTime.now()
		val id = try {
			tpls.insert(
				scope = scope,
				wardCode = wardKey,
				code = code,
				name = name,
				sortOrder = req.sortOrder,
				startTime = start,
				endTime = end,
				enabled = enabled,
				now = now,
				operatorEmp = user.empNo,
				operatorName = user.name,
			)
		} catch (_: Exception) {
			throw BizException.conflict("该范围下班次编码已存在，请换一个编码")
		}
		return tpls.findById(id)?.toVo() ?: throw BizException.badRequest("创建失败")
	}

	@Transactional
	fun updateTemplate(user: LoginUser, id: Long, req: UpsertHandShiftTplRequest): HandShiftTplVo {
		val row = tpls.findById(id) ?: throw BizException.badRequest("班次模板不存在")
		if (row.scope == "WARD") {
			requireWardAccess(user, row.wardCode)
		}
		val code = HandShiftValidator.normalizeTemplateCode(req.code)
		val name = req.name.trim().ifBlank { throw BizException.badRequest("班次名称不能为空") }
		val start = HandShiftValidator.normalizeClock(req.startTime)
		val end = HandShiftValidator.normalizeClock(req.endTime)
		val enabled = if (req.enabled == 0) 0 else 1
		tpls.update(
			id = id,
			code = code,
			name = name,
			sortOrder = req.sortOrder,
			startTime = start,
			endTime = end,
			enabled = enabled,
			now = LocalDateTime.now(),
			operatorEmp = user.empNo,
			operatorName = user.name,
		)
		return tpls.findById(id)?.toVo() ?: throw BizException.badRequest("更新失败")
	}

	@Transactional
	fun deleteTemplate(user: LoginUser, id: Long) {
		val row = tpls.findById(id) ?: return
		if (row.scope == "WARD") {
			requireWardAccess(user, row.wardCode)
		}
		tpls.deleteById(id)
	}

	@Transactional
	fun clearWardTemplates(user: LoginUser, wardCode: String) {
		val ward = requireWardAccess(user, wardCode)
		tpls.deleteWardTemplates(wardMatchCodes(ward))
	}

	/** 调用方已完成病区权限校验；病区存在启用覆盖时整组替换全院默认。 */
	fun resolveTemplates(ward: BedJdbcRepository.WardRow): List<HandShiftTplJdbcRepository.TplRow> =
		resolveTemplatesWithSource(ward).rows

	private fun resolveTemplatesWithSource(
		ward: BedJdbcRepository.WardRow,
	): ResolvedTemplates {
		val wardRows = tpls.findByWard(wardMatchCodes(ward), enabledOnly = true)
		if (wardRows.isNotEmpty()) return ResolvedTemplates("WARD", wardRows)
		return ResolvedTemplates("GLOBAL", tpls.findGlobal(enabledOnly = true))
	}

	private data class ResolvedTemplates(
		val source: String,
		val rows: List<HandShiftTplJdbcRepository.TplRow>,
	)

	private data class Suggest(
		val code: String,
		val shiftDate: LocalDate,
	)

	/** 半开区间；跨日班业务日取开班时刻所在日历日。 */
	private fun suggestCurrent(
		templates: List<HandShiftTplJdbcRepository.TplRow>,
		now: LocalDateTime,
	): Suggest? {
		if (templates.isEmpty()) return null
		val time = now.toLocalTime()
		val today = now.toLocalDate()
		for (tpl in templates.sortedBy { it.sortOrder }) {
			val start = HandShiftValidator.parseClock(tpl.startTime) ?: continue
			val end = HandShiftValidator.parseClock(tpl.endTime) ?: continue
			if (!inWindow(time, start, end)) continue
			val shiftDate = if (start.isAfter(end) || start == end) {
				// 跨日：凌晨段业务日为昨天
				if (time.isBefore(end)) today.minusDays(1) else today
			} else {
				today
			}
			return Suggest(tpl.code, shiftDate)
		}
		// 未命中时回退第一班 + 今天
		val first = templates.minByOrNull { it.sortOrder } ?: return null
		return Suggest(first.code, today)
	}

	private fun inWindow(time: LocalTime, start: LocalTime, end: LocalTime): Boolean {
		return if (start.isBefore(end)) {
			!time.isBefore(start) && time.isBefore(end)
		} else {
			// 跨日 [22:00, 08:00)
			!time.isBefore(start) || time.isBefore(end)
		}
	}

	private fun wardKey(ward: BedJdbcRepository.WardRow): String =
		ward.hisCode?.takeIf { it.isNotBlank() } ?: ward.code

	private fun requireWardAccess(user: LoginUser, wardCodeRaw: String): BedJdbcRepository.WardRow =
		wardScope.requireWardAccess(user, wardCodeRaw, "交班")

	private fun HandShiftTplJdbcRepository.TplRow.toVo() = HandShiftTplVo(
		id = id,
		scope = scope,
		wardCode = wardCode,
		code = code,
		name = name,
		sortOrder = sortOrder,
		startTime = startTime,
		endTime = endTime,
		enabled = enabled,
	)
}
