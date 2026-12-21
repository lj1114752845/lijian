package com.ljq.nursing.modules.qc.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.api.dto.AdjustQcKpiValueRequest
import com.ljq.nursing.modules.qc.api.dto.EnsureQcKpiPeriodRequest
import com.ljq.nursing.modules.qc.api.dto.QcKpiAlertVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiIndicatorVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiPeriodVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiTargetVo
import com.ljq.nursing.modules.qc.api.dto.QcKpiValueVo
import com.ljq.nursing.modules.qc.api.dto.UpsertQcKpiIndicatorRequest
import com.ljq.nursing.modules.qc.api.dto.UpsertQcKpiTargetRequest
import com.ljq.nursing.modules.qc.domain.QcKpiCalcStatus
import com.ljq.nursing.modules.qc.domain.QcKpiDirection
import com.ljq.nursing.modules.qc.domain.QcKpiPeriodRange
import com.ljq.nursing.modules.qc.domain.QcKpiPeriodStatus
import com.ljq.nursing.modules.qc.domain.QcKpiPeriodType
import com.ljq.nursing.modules.qc.domain.QcKpiUnit
import com.ljq.nursing.modules.qc.domain.QcKpiValueSource
import com.ljq.nursing.modules.qc.infra.QcKpiJdbcRepository
import com.ljq.nursing.modules.qc.infra.QcKpiStatsJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Service
class QcKpiService(
	private val repo: QcKpiJdbcRepository,
	private val stats: QcKpiStatsJdbcRepository,
	private val mapper: ObjectMapper,
	private val realtime: RealtimePublisher,
) {
	private val zone = ZoneId.of("Asia/Shanghai")
	private val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

	fun listIndicators(user: LoginUser, includeDisabled: Boolean = false): List<QcKpiIndicatorVo> {
		val plat = user.reserved || user.hasPermission(PermissionCodes.PLAT_ACCESS)
		val qc = user.reserved || user.hasPermission(PermissionCodes.QC_KPI_VIEW) ||
			user.hasPermission(PermissionCodes.QC_KPI_MANAGE)
		if (!plat && !qc) throw BizException.forbidden("无质量指标权限")
		// 平台维护 + 质控只读目录均可带停用项；写入仍仅 plat:access（前面已守卫 plat||qc）
		val withDisabled = includeDisabled
		val rows = if (withDisabled) repo.listAllIndicators() else repo.listEnabledIndicators()
		return rows.map { toIndicatorVo(it) }
	}

	@Transactional
	fun upsertIndicator(user: LoginUser, request: UpsertQcKpiIndicatorRequest) {
		requirePlatKpiIndicator(user)
		val code = request.code.trim().uppercase()
		if (code.isEmpty() || !code.matches(Regex("^[A-Z][A-Z0-9_]{0,31}$"))) {
			throw BizException.badRequest("指标码须为字母开头的大写字母数字下划线（≤32）")
		}
		val name = request.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请填写指标名称")
		val unit = QcKpiUnit.fromCode(request.unitCode)
			?: throw BizException.badRequest("单位无效（PER_MILL/PERCENT/COUNT）")
		val direction = request.direction.trim().uppercase().ifBlank { "DOWN" }
		if (direction != "DOWN" && direction != "UP") {
			throw BizException.badRequest("方向须为 DOWN 或 UP")
		}
		val calcProc = request.calcProc.trim().ifBlank { "usp_qc_kpi_calc" }
		// 与大屏/看板一致：仅合法标识且 usp_ 前缀，防 CALL 标识符注入扩权
		if (!calcProc.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$")) ||
			!calcProc.startsWith("usp_", ignoreCase = true)
		) {
			throw BizException.badRequest("核算过程须为 usp_ 前缀的合法标识")
		}
		val multiplier = request.multiplier
			?: when (unit) {
				QcKpiUnit.PER_MILL -> BigDecimal.valueOf(1000)
				QcKpiUnit.PERCENT -> BigDecimal.valueOf(100)
				QcKpiUnit.COUNT -> BigDecimal.ONE
			}
		if (multiplier <= BigDecimal.ZERO) throw BizException.badRequest("倍率须为正数")
		val unitLabel = request.unitLabel?.trim()?.ifBlank { null } ?: unit.label
		val existing = repo.findIndicator(code)
		val bump = existing != null && (
			existing.calcProc != calcProc ||
				existing.multiplier.compareTo(multiplier) != 0 ||
				existing.unitCode != unit.code
			)
		repo.upsertIndicator(
			code = code,
			name = name,
			unitCode = unit.code,
			unitLabel = unitLabel,
			multiplier = multiplier,
			rateScale = request.rateScale.coerceIn(0, 12),
			direction = direction,
			enabled = request.enabled,
			sortOrder = request.sortOrder,
			description = request.description?.trim()?.ifBlank { null },
			calcProc = calcProc,
			bumpFormulaRev = bump,
			actor = AuditActor.of(user),
		)
	}

	@Transactional
	fun deleteIndicator(user: LoginUser, code: String) {
		requirePlatKpiIndicator(user)
		val c = code.trim().uppercase()
		if (c.isEmpty()) throw BizException.badRequest("指标码无效")
		val row = repo.findIndicator(c) ?: throw BizException.badRequest("指标不存在")
		val used = repo.countValuesByIndicator(c)
		if (used > 0) {
			throw BizException.badRequest(
				"指标 ${row.code} 已有 $used 条核算记录，不能删除；可改为停用，或先删除相关核算周期后再删",
			)
		}
		val n = repo.deleteIndicator(c)
		if (n <= 0) throw BizException.badRequest("删除失败")
	}

	fun listPeriods(
		user: LoginUser,
		periodType: String?,
		periodKey: String?,
	): List<QcKpiPeriodVo> {
		requireView(user)
		val type = periodType?.trim()?.ifBlank { null }
		val key = periodKey?.trim()?.ifBlank { null }
		if (type != null) {
			QcKpiPeriodType.fromCode(type) ?: throw BizException.badRequest("周期粒度须为 WEEK/MONTH/QUARTER/YEAR")
		}
		if (type != null && key != null) {
			QcKpiPeriodRange.parse(type, key)
		}
		val rows = repo.listPeriods(
			periodType = type,
			periodKey = key,
			wardCodes = user.dataScope.wards,
			scopeAll = user.dataScope.all || user.reserved,
		)
		return rows.map {
			toPeriodVo(
				it.period,
				includeValues = false,
				alertCountOverride = it.alertCount,
				valueCountOverride = it.valueCount,
			)
		}
	}

	fun getPeriod(user: LoginUser, id: Long): QcKpiPeriodVo {
		requireView(user)
		val row = requirePeriod(id)
		assertReadable(user, row.wardCode)
		return toPeriodVo(row, includeValues = true)
	}

	@Transactional
	fun ensurePeriod(user: LoginUser, request: EnsureQcKpiPeriodRequest): Long {
		requireManage(user)
		val range = QcKpiPeriodRange.parse(request.periodType, request.periodKey)
		val ward = request.wardCode.trim()
		if (ward.isEmpty()) throw BizException.badRequest("请填写病区")
		assertReadable(user, ward)
		val actor = AuditActor.of(user)
		val codesJson = mapper.writeValueAsString(resolveIndicatorCodes(request.indicatorCodes))
		val existing = repo.findPeriod(range.type.code, range.key, ward)
		if (existing != null) {
			if (existing.status != QcKpiPeriodStatus.DRAFT.code) {
				return existing.id
			}
			repo.updatePeriodIndicators(existing.id, codesJson, actor)
			val refreshed = requirePeriod(existing.id)
			recalcInternal(refreshed, actor)
			return refreshed.id
		}
		val id = try {
			repo.insertPeriod(
				periodType = range.type.code,
				periodKey = range.key,
				rangeFrom = range.from,
				rangeTo = range.to,
				wardCode = ward,
				wardName = repo.findWardName(ward),
				indicatorCodesJson = codesJson,
				actor = actor,
			)
		} catch (_: DuplicateKeyException) {
			val raced = repo.findPeriod(range.type.code, range.key, ward)
				?: throw BizException.conflict("统计周期并发冲突，请刷新后重试")
			if (raced.status == QcKpiPeriodStatus.DRAFT.code) {
				repo.updatePeriodIndicators(raced.id, codesJson, actor)
				recalcInternal(requirePeriod(raced.id), actor)
			}
			return raced.id
		}
		recalcInternal(requirePeriod(id), actor)
		return id
	}

	@Transactional
	fun recalc(user: LoginUser, id: Long) {
		requireManage(user)
		val row = requirePeriod(id)
		assertReadable(user, row.wardCode)
		if (row.status != QcKpiPeriodStatus.DRAFT.code) {
			throw BizException.badRequest("已确认周期不可重新核算，请先重开")
		}
		recalcInternal(row, AuditActor.of(user))
	}

	@Transactional
	fun adjustValue(user: LoginUser, periodId: Long, indicatorCode: String, request: AdjustQcKpiValueRequest) {
		requireManage(user)
		val row = requirePeriod(periodId)
		assertReadable(user, row.wardCode)
		if (row.status != QcKpiPeriodStatus.DRAFT.code) {
			throw BizException.badRequest("已确认周期不可调整")
		}
		val ind = repo.findIndicator(indicatorCode)
			?: throw BizException.badRequest("指标码无效")
		val values = repo.listValues(periodId)
		val cur = values.find { it.indicatorCode.equals(ind.code, ignoreCase = true) }
			?: throw BizException.badRequest("请先核算再调整")
		val numerator = request.numerator ?: cur.numerator
		val denominator = request.denominator ?: cur.denominator
		if (numerator < BigDecimal.ZERO || denominator < BigDecimal.ZERO) {
			throw BizException.badRequest("分子分母不能为负")
		}
		val unit = QcKpiUnit.fromCode(ind.unitCode)
		val (rate, calcStatus) = computeRateFromDef(ind, numerator, denominator)
		val target = repo.findTarget(ind.code, row.wardCode)?.targetValue
		val alert = isAlert(ind.direction, unit, rate, numerator, target)
		val autoNum = cur.autoNumerator
		val autoDen = cur.autoDenominator
		val source = when {
			autoNum == null || autoDen == null -> QcKpiValueSource.MANUAL.code
			numerator.compareTo(autoNum) == 0 && denominator.compareTo(autoDen) == 0 ->
				QcKpiValueSource.AUTO.code
			else -> QcKpiValueSource.MIXED.code
		}
		repo.upsertValue(
			periodId = periodId,
			indicatorCode = ind.code,
			indicatorName = ind.name,
			numerator = numerator,
			denominator = denominator,
			rate = rate,
			unit = ind.unitCode,
			source = source,
			autoNumerator = cur.autoNumerator,
			autoDenominator = cur.autoDenominator,
			targetValue = target,
			alert = if (alert) 1 else 0,
			calcStatus = calcStatus.code,
			errorMessage = if (calcStatus == QcKpiCalcStatus.OK) null else cur.errorMessage,
			formulaRev = cur.formulaRev ?: ind.formulaRev,
			note = request.note?.trim()?.ifBlank { null } ?: cur.note,
			actor = AuditActor.of(user),
		)
	}

	@Transactional
	fun confirm(user: LoginUser, id: Long) {
		requireManage(user)
		val row = requirePeriod(id)
		assertReadable(user, row.wardCode)
		if (row.status != QcKpiPeriodStatus.DRAFT.code) {
			throw BizException.badRequest("周期已确认")
		}
		val values = repo.listValues(id)
		if (values.isEmpty()) throw BizException.badRequest("请先核算指标")
		val failed = values.filter { it.calcStatus == QcKpiCalcStatus.FAILED.code }
		if (failed.isNotEmpty()) {
			throw BizException.badRequest(
				"存在核算失败指标，请修正公式或重算后再确认：${failed.joinToString { it.indicatorCode }}",
			)
		}
		val actor = AuditActor.of(user)
		val n = repo.confirmPeriod(id, actor)
		if (n <= 0) throw BizException.conflict("确认失败，请刷新后重试")
		val alerts = values.count { it.alert == 1 }
		if (alerts > 0) {
			realtime.kpiChanged(row.wardCode, "CONFIRM_ALERT", id, row.periodType, row.periodKey, alerts)
		} else {
			realtime.kpiChanged(row.wardCode, "CONFIRM", id, row.periodType, row.periodKey, 0)
		}
	}

	@Transactional
	fun reopen(user: LoginUser, id: Long) {
		requireManage(user)
		val row = requirePeriod(id)
		assertReadable(user, row.wardCode)
		if (row.status != QcKpiPeriodStatus.CONFIRMED.code) {
			throw BizException.badRequest("仅已确认周期可重开")
		}
		val n = repo.reopenPeriod(id, AuditActor.of(user))
		if (n <= 0) throw BizException.conflict("重开失败，请刷新后重试")
		realtime.kpiChanged(row.wardCode, "REOPEN", id, row.periodType, row.periodKey, 0)
	}

	fun listTargets(user: LoginUser): List<QcKpiTargetVo> {
		requireView(user)
		val names = repo.listEnabledIndicators().associate { it.code to it.name }
		return repo.listTargets().map { t ->
			QcKpiTargetVo(
				id = t.id,
				indicatorCode = t.indicatorCode,
				indicatorName = names[t.indicatorCode],
				wardCode = t.wardCode,
				targetValue = t.targetValue,
				enabled = t.enabled == 1,
				remark = t.remark,
			)
		}
	}

	@Transactional
	fun upsertTarget(user: LoginUser, request: UpsertQcKpiTargetRequest) {
		requireManage(user)
		val ind = repo.findIndicator(request.indicatorCode)
			?: throw BizException.badRequest("指标码无效")
		val ward = request.wardCode?.trim()?.ifBlank { null }
		if (ward == null) {
			val isAdminRole = user.roles.any { it.equals("ADMIN", ignoreCase = true) }
			if (!user.reserved && !isAdminRole) {
				throw BizException.forbidden("全院目标仅管理员可改")
			}
		} else {
			assertReadable(user, ward)
		}
		if (request.targetValue < BigDecimal.ZERO) {
			throw BizException.badRequest("目标值不能为负")
		}
		repo.upsertTarget(
			indicatorCode = ind.code,
			wardCode = ward,
			targetValue = request.targetValue,
			remark = request.remark?.trim()?.ifBlank { null },
			actor = AuditActor.of(user),
		)
	}

	fun listAlertsForWard(user: LoginUser): List<QcKpiAlertVo> {
		val minFrom = LocalDate.now(zone).withDayOfMonth(1).minusMonths(5)
		val rows = repo.listConfirmedAlerts(
			wardCodes = user.dataScope.wards,
			scopeAll = user.dataScope.all || user.reserved,
			minRangeFrom = minFrom,
		)
		return rows.map { toAlertVo(it) }
	}

	private fun resolveIndicatorCodes(requested: List<String>): List<String> {
		val enabled = repo.listEnabledIndicators()
		if (enabled.isEmpty()) throw BizException.badRequest("未配置启用指标")
		val wanted = requested.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
		if (wanted.isEmpty()) return enabled.map { it.code }
		val enabledByCode = enabled.associateBy { it.code }
		val missing = wanted.filter { it !in enabledByCode }
		if (missing.isNotEmpty()) {
			throw BizException.badRequest("指标未启用或不存在：${missing.joinToString()}")
		}
		return wanted
	}

	private fun parseStoredIndicatorCodes(json: String): List<String> {
		val tree = try {
			mapper.readTree(json)
		} catch (_: Exception) {
			throw BizException.badRequest("周期指标清单损坏")
		}
		if (!tree.isArray) throw BizException.badRequest("周期指标清单无效")
		return tree.mapNotNull { it.asText()?.trim()?.uppercase()?.ifBlank { null } }.distinct()
	}

	private fun recalcInternal(period: QcKpiJdbcRepository.PeriodRow, actor: AuditActor) {
		val timeFrom = period.rangeFrom.atStartOfDay(zone).toInstant()
		val timeTo = period.rangeTo.atStartOfDay(zone).toInstant()
		val selectedCodes = parseStoredIndicatorCodes(period.indicatorCodesJson)
		if (selectedCodes.isEmpty()) throw BizException.badRequest("周期未指定核算指标")
		val enabledByCode = repo.listEnabledIndicators().associateBy { it.code }
		val indicators = selectedCodes.mapNotNull { enabledByCode[it] }
		if (indicators.isEmpty()) throw BizException.badRequest("所选指标均未启用")
		repo.deleteValuesNotIn(period.id, indicators.map { it.code })
		val prevByCode = repo.listValues(period.id).associateBy { it.indicatorCode }
		val byProc = indicators.groupBy { it.calcProc.ifBlank { "usp_qc_kpi_calc" } }
		val calcByCode = LinkedHashMap<String, QcKpiJdbcRepository.CalcResultRow>()
		val snapshot = ArrayList<Map<String, Any?>>()
		for ((proc, _) in byProc) {
			val rows = try {
				stats.callKpiCalc(proc, period.wardCode, timeFrom, timeTo)
			} catch (ex: Exception) {
				throw BizException.badRequest("核算过程 $proc 失败: ${ex.message}")
			}
			for (r in rows) {
				calcByCode[r.indicatorCode] = r
				snapshot += mapOf(
					"proc" to proc,
					"indicatorCode" to r.indicatorCode,
					"numerator" to r.numerator,
					"denominator" to r.denominator,
				)
			}
		}
		repo.updatePeriodFacts(period.id, mapper.writeValueAsString(snapshot), actor)

		for (row in indicators) {
			val hit = calcByCode[row.code]
			val target = repo.findTarget(row.code, period.wardCode)?.targetValue
			val prev = prevByCode[row.code]
			val note = preserveManualNote(prev, row.description.orEmpty())
			if (hit == null) {
				repo.upsertValue(
					periodId = period.id,
					indicatorCode = row.code,
					indicatorName = row.name,
					numerator = BigDecimal.ZERO,
					denominator = BigDecimal.ZERO,
					rate = null,
					unit = row.unitCode,
					source = QcKpiValueSource.AUTO.code,
					autoNumerator = BigDecimal.ZERO,
					autoDenominator = BigDecimal.ZERO,
					targetValue = target,
					alert = 0,
					calcStatus = QcKpiCalcStatus.FAILED.code,
					errorMessage = "过程未返回该指标",
					formulaRev = row.formulaRev,
					note = note,
					actor = actor,
				)
				continue
			}
			val num = hit.numerator
			val den = hit.denominator
			val (rate, calcStatus) = computeRateFromDef(row, num, den)
			val unit = QcKpiUnit.fromCode(row.unitCode)
			val alert = isAlert(row.direction, unit, rate, num, target)
			repo.upsertValue(
				periodId = period.id,
				indicatorCode = row.code,
				indicatorName = row.name,
				numerator = num,
				denominator = den,
				rate = rate,
				unit = row.unitCode,
				source = QcKpiValueSource.AUTO.code,
				autoNumerator = num,
				autoDenominator = den,
				targetValue = target,
				alert = if (alert) 1 else 0,
				calcStatus = calcStatus.code,
				errorMessage = if (calcStatus == QcKpiCalcStatus.OK) null else
					if (calcStatus == QcKpiCalcStatus.NO_DENOM) "分母为 0" else null,
				formulaRev = row.formulaRev,
				note = note,
				actor = actor,
			)
		}
	}

	private fun toIndicatorVo(it: QcKpiJdbcRepository.IndicatorRow) = QcKpiIndicatorVo(
		code = it.code,
		label = it.name,
		unit = it.unitCode,
		unitLabel = it.unitLabel,
		formulaNote = it.description.orEmpty(),
		multiplier = it.multiplier,
		rateScale = it.rateScale,
		direction = it.direction,
		enabled = it.enabled == 1,
		sortOrder = it.sortOrder,
		calcProc = it.calcProc,
		formulaRev = it.formulaRev,
	)

	/** 重算覆盖数值，但保留手工/混合备注（非公式原文）。 */
	private fun preserveManualNote(prev: QcKpiJdbcRepository.ValueRow?, formulaNote: String): String {
		val note = prev?.note?.trim()?.ifBlank { null } ?: return formulaNote
		val src = prev.source
		if (src == QcKpiValueSource.MIXED.code || src == QcKpiValueSource.MANUAL.code) {
			if (note != formulaNote) return note
		}
		return formulaNote
	}

	private fun computeRateFromDef(
		ind: QcKpiJdbcRepository.IndicatorRow,
		numerator: BigDecimal,
		denominator: BigDecimal,
	): Pair<BigDecimal?, QcKpiCalcStatus> {
		val unit = QcKpiUnit.fromCode(ind.unitCode)
		if (unit == QcKpiUnit.COUNT) {
			return numerator.setScale(0, RoundingMode.HALF_UP) to QcKpiCalcStatus.OK
		}
		if (denominator.compareTo(BigDecimal.ZERO) == 0) {
			return null to QcKpiCalcStatus.NO_DENOM
		}
		val scale = ind.rateScale.coerceIn(0, 12)
		val rate = numerator.multiply(ind.multiplier).divide(denominator, scale, RoundingMode.HALF_UP)
		return rate to QcKpiCalcStatus.OK
	}

	private fun isAlert(
		directionRaw: String,
		unit: QcKpiUnit?,
		rate: BigDecimal?,
		numerator: BigDecimal,
		target: BigDecimal?,
	): Boolean {
		if (target == null) return false
		val compare = when (unit) {
			QcKpiUnit.COUNT -> numerator
			else -> rate ?: return false
		}
		return when (QcKpiDirection.fromCode(directionRaw)) {
			QcKpiDirection.DOWN -> compare > target
			QcKpiDirection.UP -> compare < target
		}
	}

	private fun requirePeriod(id: Long): QcKpiJdbcRepository.PeriodRow =
		repo.findPeriod(id) ?: throw BizException.badRequest("统计周期不存在")

	private fun requireView(user: LoginUser) {
		if (user.reserved || user.hasPermission(PermissionCodes.QC_KPI_VIEW) ||
			user.hasPermission(PermissionCodes.QC_KPI_MANAGE)
		) {
			return
		}
		throw BizException.forbidden("无质量指标权限")
	}

	private fun requireManage(user: LoginUser) {
		if (user.reserved || user.hasPermission(PermissionCodes.QC_KPI_MANAGE)) return
		throw BizException.forbidden("无质量指标管理权限")
	}

	private fun requirePlatKpiIndicator(user: LoginUser) {
		if (user.reserved || user.hasPermission(PermissionCodes.PLAT_ACCESS)) return
		throw BizException.forbidden("无质量指标公式维护权限（系统平台）")
	}

	private fun assertReadable(user: LoginUser, wardCode: String?) {
		if (user.reserved || user.dataScope.all) return
		val ward = wardCode?.trim()?.uppercase().orEmpty()
		if (ward.isEmpty()) throw BizException.forbidden("无数据权限")
		val wards = user.dataScope.wards.map { it.uppercase() }.toSet()
		if (ward !in wards) throw BizException.forbidden("超出病区数据范围")
	}

	private fun toPeriodVo(
		row: QcKpiJdbcRepository.PeriodRow,
		includeValues: Boolean,
		alertCountOverride: Int? = null,
		valueCountOverride: Int? = null,
	): QcKpiPeriodVo {
		val values = if (includeValues) repo.listValues(row.id).map { toValueVo(it) } else emptyList()
		val alertCount = alertCountOverride
			?: if (includeValues) values.count { it.alert } else repo.listValues(row.id).count { it.alert == 1 }
		val valueCount = valueCountOverride
			?: if (includeValues) values.size else repo.listValues(row.id).size
		val st = QcKpiPeriodStatus.fromCode(row.status)
		val type = QcKpiPeriodType.fromCode(row.periodType)
		return QcKpiPeriodVo(
			id = row.id,
			periodType = row.periodType,
			periodTypeLabel = type?.label ?: row.periodType,
			periodKey = row.periodKey,
			rangeFrom = row.rangeFrom.toString(),
			rangeTo = row.rangeTo.toString(),
			wardCode = row.wardCode,
			wardName = row.wardName,
			status = row.status,
			statusLabel = st?.label ?: row.status,
			indicatorCodes = parseStoredIndicatorCodes(row.indicatorCodesJson),
			remark = row.remark,
			confirmedAt = row.confirmedAt?.atZone(zone)?.format(dtFmt),
			confirmedBy = row.confirmedBy,
			confirmedName = row.confirmedName,
			createTime = row.createTime.atZone(zone).format(dtFmt),
			alertCount = alertCount,
			valueCount = valueCount,
			values = values,
		)
	}

	private fun toValueVo(row: QcKpiJdbcRepository.ValueRow): QcKpiValueVo {
		val unit = QcKpiUnit.fromCode(row.unit)
		val source = QcKpiValueSource.fromCode(row.source)
		return QcKpiValueVo(
			id = row.id,
			periodId = row.periodId,
			indicatorCode = row.indicatorCode,
			indicatorName = row.indicatorName,
			numerator = row.numerator,
			denominator = row.denominator,
			rate = row.rate,
			unit = row.unit,
			unitLabel = unit?.label ?: row.unit,
			source = row.source,
			sourceLabel = source?.label ?: row.source,
			autoNumerator = row.autoNumerator,
			autoDenominator = row.autoDenominator,
			targetValue = row.targetValue,
			alert = row.alert == 1,
			calcStatus = row.calcStatus,
			errorMessage = row.errorMessage,
			note = row.note,
		)
	}

	private fun toAlertVo(row: QcKpiJdbcRepository.AlertRow): QcKpiAlertVo {
		val unit = QcKpiUnit.fromCode(row.unit)
		val type = QcKpiPeriodType.fromCode(row.periodType)
		return QcKpiAlertVo(
			valueId = row.valueId,
			periodId = row.periodId,
			periodType = row.periodType,
			periodTypeLabel = type?.label ?: row.periodType,
			periodKey = row.periodKey,
			wardCode = row.wardCode,
			wardName = row.wardName,
			indicatorCode = row.indicatorCode,
			indicatorName = row.indicatorName,
			rate = row.rate,
			unit = row.unit,
			unitLabel = unit?.label ?: row.unit,
			targetValue = row.targetValue,
			numerator = row.numerator,
			denominator = row.denominator,
		)
	}
}
