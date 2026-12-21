package com.ljq.nursing.modules.vital.application.query

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.vital.api.dto.TempSheetDayVo
import com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo
import com.ljq.nursing.modules.vital.api.dto.VitalBpReadingVo
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.api.dto.VitalDayValueDto
import com.ljq.nursing.modules.vital.api.dto.VitalEntryModeVo
import com.ljq.nursing.modules.vital.api.dto.VitalGroupKind
import com.ljq.nursing.modules.vital.api.dto.VitalGroupVo
import com.ljq.nursing.modules.vital.api.dto.VitalRecordVo
import com.ljq.nursing.modules.vital.application.IoSheetPullService
import com.ljq.nursing.modules.vital.application.VitalDayItemService
import com.ljq.nursing.modules.vital.application.VitalPolicyMeta
import com.ljq.nursing.modules.vital.application.VitalService
import com.ljq.nursing.modules.vital.application.VitalSignItemService
import com.ljq.nursing.modules.vital.infra.VitalJdbcRepository
import com.ljq.nursing.modules.vital.infra.VitalRecordJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 体温单周视图 / 分组列表查询。从 [VitalService] 按查询域拆出。
 */
@Component
class TempSheetQuerySupport(
	private val vitals: VitalJdbcRepository,
	private val vitalRecords: VitalRecordJdbcRepository,
	private val allergyRepo: AllergyJdbcRepository,
	private val wardScope: WardDataScope,
	private val dayItemCatalog: VitalDayItemService,
	private val signItemCatalog: VitalSignItemService,
	private val metadata: MetadataJdbcRepository,
	private val sysConfig: SysConfigService,
) {
	private val zone: ZoneId = VitalService.ZONE
	fun listGroups(
		user: LoginUser,
		cureNo: String,
		kind: VitalGroupKind,
		date: LocalDate,
		hour: Int?,
		minute: Int? = null,
	): List<VitalGroupVo> {
		val visit = requireVisit(user, cureNo)
		if (hour != null && hour !in 0..23) throw BizException.badRequest("hour 须在 0-23 之间")
		if (minute != null && minute !in 0..59) throw BizException.badRequest("minute 须在 0-59 之间")
		val (from, to) = if (minute != null && hour != null &&
			(kind == VitalGroupKind.SLOT || kind == VitalGroupKind.BP)
		) {
			val start = date.atTime(hour, minute).atZone(zone).toInstant()
			start to start.plusSeconds(60)
		} else {
			bucketRange(kind, date, hour)
		}
		val dayCodes = dayItemCatalog.enabledCodes()
		val extraCodes = signItemCatalog.enabledExtraCodes()
		val slotCodes = VitalService.SLOT_CODES + extraCodes
		val codes = when (kind) {
			VitalGroupKind.SLOT -> slotCodes
			VitalGroupKind.BP -> setOf(VitalService.CODE_BP)
			VitalGroupKind.DAY -> dayCodes.ifEmpty { VitalService.DAY_CODES }
		}
		val items = vitals.listItemsInRange(visit.cureNo, from, to)
			.filter { it.itemCode.lowercase() in codes }
			.filter { inBucket(it.recordTime, kind, date, hour) }
		val byGroup = items.groupBy { it.groupId?.takeIf { g -> g.isNotBlank() } ?: it.id }
		val ordered = byGroup.entries.sortedByDescending { (_, rows) ->
			rows.maxOf { it.createTime ?: it.recordTime }
		}
		val latestId = ordered.firstOrNull()?.key
		return ordered.map { (gid, rows) ->
			val anchor = rows.minByOrNull { it.recordTime } ?: rows.first()
			val snapHour = when (kind) {
				VitalGroupKind.SLOT, VitalGroupKind.BP -> curveHourOf(anchor.recordTime)
				VitalGroupKind.DAY -> null
			}
			val base = VitalGroupVo(
				groupId = gid,
				kind = kind,
				recordTime = anchor.recordTime,
				createTime = rows.maxOfOrNull { it.createTime ?: it.recordTime },
				createName = rows.mapNotNull { it.createName }.firstOrNull(),
				summary = summarizeGroup(kind, rows),
				latest = gid == latestId,
				hour = snapHour,
				entryMode = rows.firstNotNullOfOrNull { it.entryMode?.trim()?.ifBlank { null } },
			)
			when (kind) {
				VitalGroupKind.DAY -> base.withDaySnapshot(rows)
				VitalGroupKind.SLOT -> base.withSlotSnapshot(rows, extraCodes)
				VitalGroupKind.BP -> base.withSlotSnapshot(rows, emptySet())
			}
		}
	}

	/** 某日体温单保存记录（总表）+ 验签结果。 */
	fun listRecords(user: LoginUser, cureNo: String, date: LocalDate): List<VitalRecordVo> {
		val visit = requireVisit(user, cureNo)
		val from = date.atStartOfDay(zone).toInstant()
		val to = date.plusDays(1).atStartOfDay(zone).toInstant()
		return vitalRecords.listInRange(visit.cureNo, from, to).map { row ->
			VitalRecordVo(
				id = row.id,
				groupId = row.groupId,
				recordKind = row.recordKind,
				recordTime = row.recordTime.toString(),
				recordDate = row.recordDate?.toString(),
				createName = row.createName,
				createTime = row.createTime?.toString(),
				itemsJson = null,
				caSignJson = null,
				entryMode = row.entryMode,
			)
		}
	}

	/** 单条保存记录详情（含原始快照）。 */
	fun getRecord(user: LoginUser, cureNo: String, groupId: String): VitalRecordVo {
		val visit = requireVisit(user, cureNo)
		val row = vitalRecords.findByGroupId(visit.cureNo, groupId)
			?: throw BizException.badRequest("保存记录不存在")
		return VitalRecordVo(
			id = row.id,
			groupId = row.groupId,
			recordKind = row.recordKind,
			recordTime = row.recordTime.toString(),
			recordDate = row.recordDate?.toString(),
			createName = row.createName,
			createTime = row.createTime?.toString(),
			itemsJson = row.itemsJson,
			caSignJson = row.caSignJson,
			entryMode = row.entryMode,
		)
	}

	fun getWeek(
		user: LoginUser,
		cureNo: String,
		startDate: LocalDate,
	): TempSheetWeekVo {
		val visit = requireVisit(user, cureNo)
		val hours = VitalPolicyMeta.editWindowHours(sysConfig)
		val notBefore = Instant.now().minus(hours.toLong(), ChronoUnit.HOURS)
		val bpHours = VitalPolicyMeta.bpHours()
		val week = try {
			vitals.loadTempSheetWeek(visit.cureNo, startDate)
		} catch (ex: IllegalStateException) {
			throw BizException.badRequest(ex.message ?: "体温单周数据加载失败")
		}
		val weekFrom = startDate.atStartOfDay(zone).toInstant()
		val weekTo = startDate.plusDays(7).atStartOfDay(zone).toInstant()
		val raw = vitals.listItemsInRange(visit.cureNo, weekFrom, weekTo)
		val catalog = dayItemCatalog.listEnabled()
		val extraCodes = signItemCatalog.enabledExtraCodes()
		val days = week.days.map { day -> enrichDayGroupCounts(day, raw, catalog, extraCodes) }
		return week.copy(
			days = days,
			editWindowHours = hours,
			editNotBefore = notBefore.toString(),
			bpTimesPerDay = VitalPolicyMeta.bpTimesPerDay(),
			bpHours = bpHours,
			entryModes = enabledEntryModes(),
		)
	}

	private fun enrichDayGroupCounts(
		day: TempSheetDayVo,
		raw: List<VitalJdbcRepository.ItemRow>,
		catalog: List<VitalDayItemVo>,
		extraCodes: Set<String>,
	): TempSheetDayVo {
		val date = LocalDate.parse(day.date)
		val dayCodes = catalog.map { it.code }.toSet().ifEmpty { VitalService.DAY_CODES }
		val dayRows = raw.filter {
			it.itemCode.lowercase() in dayCodes && inBucket(it.recordTime, VitalGroupKind.DAY, date, null)
		}
		val dayCount = distinctGroups(dayRows)
		fun latestDayItem(code: String): VitalJdbcRepository.ItemRow? {
			val rows = dayRows.filter { it.itemCode.equals(code, ignoreCase = true) }
			if (rows.isEmpty()) return null
			return latestGroupRows(rows)
				.firstOrNull { it.itemCode.equals(code, ignoreCase = true) }
		}
		val values = catalog.mapNotNull { cfg ->
			val row = latestDayItem(cfg.code) ?: return@mapNotNull null
			VitalDayValueDto(code = cfg.code, value = row.value, value1 = row.value1)
		}
		fun byChartKey(key: String): VitalJdbcRepository.ItemRow? {
			val cfg = catalog.firstOrNull { VitalDayItemService.chartKeyOf(it) == key }
				?: catalog.firstOrNull { it.code == key }
				?: return latestDayItem(key)
			return latestDayItem(cfg.code)
		}
		val stool = byChartKey(VitalService.CODE_STOOL)
		val urine = byChartKey(VitalService.CODE_URINE)
		val weight = byChartKey(VitalService.CODE_WEIGHT)
		val height = byChartKey(VitalService.CODE_HEIGHT)
		val drainage = byChartKey(VitalService.CODE_DRAINAGE)
		val allergy = byChartKey(VitalService.CODE_ALLERGY)
		val intake = byChartKey(VitalService.CODE_INTAKE)
		val output = byChartKey(VitalService.CODE_OUTPUT)

		// 同格多组每组一行，过程已聚合各指标；这里只补扩充项（过程不查 EXTRA）
		val rawByGroup = raw.groupBy { it.groupId?.trim().orEmpty() }
		val slots = day.slots.map { slot ->
			val groupId = slot.groupId?.trim().orEmpty()
			val groupRows = rawByGroup[groupId].orEmpty()
			val extraValues = extraCodes.mapNotNull { code ->
				val row = groupRows.firstOrNull { it.itemCode.equals(code, ignoreCase = true) }
					?: return@mapNotNull null
				if (row.value.isNullOrBlank() && row.value1.isNullOrBlank()) {
					null
				} else {
					VitalDayValueDto(code = code, value = row.value, value1 = row.value1)
				}
			}
			slot.copy(
				extras = extraValues,
			)
		}

		// 血压底栏：按区间取 record_time 最新，固定条数（空区间 null 占位）
		val bpRows = raw.filter {
			it.itemCode.equals(VitalService.CODE_BP, ignoreCase = true) &&
				LocalDate.ofInstant(it.recordTime, zone) == date
		}.sortedBy { it.recordTime }
		val bpStarts = VitalPolicyMeta.bpHours()
		val bpReadings = bpStarts.mapIndexed { idx, start ->
			val end = bpStarts.getOrNull(idx + 1) ?: 24
			bpRows.lastOrNull {
				val h = LocalDateTime.ofInstant(it.recordTime, zone).hour
				h >= start && h < end
			}?.let {
				VitalBpReadingVo(
					sbp = it.value?.toIntOrNull(),
					dbp = it.value1?.toIntOrNull(),
					recordedAt = LocalDateTime.ofInstant(it.recordTime, zone).toString(),
				)
			} ?: VitalBpReadingVo()
		}

		return day.copy(
			slots = slots,
			dayGroupCount = dayCount,
			bpReadings = bpReadings,
			values = values,
			stool = stool?.value ?: day.stool,
			urineVolumeMl = VitalService.urineVolumeOf(urine)
				?: if (urine != null) null else day.urineVolumeMl,
			weightKg = weight?.value?.toBigDecimalOrNull()
				?: if (weight != null) null else day.weightKg,
			weightNote = weight?.value1 ?: if (weight != null) null else day.weightNote,
			heightCm = height?.value?.toBigDecimalOrNull()
				?: if (height != null) null else day.heightCm,
			intakeMl = intake?.value?.toBigDecimalOrNull()
				?: if (intake != null) null else day.intakeMl,
			outputMl = output?.value?.toBigDecimalOrNull()
				?: if (output != null) null else day.outputMl,
			drainageMl = drainage?.value?.toBigDecimalOrNull()
				?: if (drainage != null) null else day.drainageMl,
			// postOpDay 由过程按手术计划时间推算，不取日项目写入
			postOpDay = day.postOpDay,
			allergyDrugs = allergy?.value ?: day.allergyDrugs,
		)
	}

	/** 同档多组取 create_time/id 最新一组的全部行。 */
	private fun latestGroupRows(rows: List<VitalJdbcRepository.ItemRow>): List<VitalJdbcRepository.ItemRow> {
		if (rows.isEmpty()) return emptyList()
		val byGroup = rows.groupBy { it.groupId?.takeIf { g -> g.isNotBlank() } ?: it.id }
		val latestKey = byGroup.maxByOrNull { (_, rs) ->
			rs.maxOf { it.createTime ?: it.recordTime }
		}?.key ?: return emptyList()
		return byGroup[latestKey].orEmpty()
	}

	private fun distinctGroups(rows: List<VitalJdbcRepository.ItemRow>): Int =
		rows.map { it.groupId?.takeIf { g -> g.isNotBlank() } ?: it.id }.distinct().size

	private fun bucketRange(kind: VitalGroupKind, date: LocalDate, hour: Int?): Pair<Instant, Instant> {
		return when (kind) {
			VitalGroupKind.DAY -> {
				val from = date.atStartOfDay(zone).toInstant()
				from to date.plusDays(1).atStartOfDay(zone).toInstant()
			}
			VitalGroupKind.SLOT, VitalGroupKind.BP -> {
				if (hour == null) {
					val from = date.atStartOfDay(zone).toInstant()
					return from to date.plusDays(1).atStartOfDay(zone).toInstant()
				}
				// 标签是 4 小时格中心：[标签-2, 标签+2)，全部落当天
				val from = date.atStartOfDay(zone).plusHours((hour - 2).toLong()).toInstant()
				from to from.plusSeconds(4 * 3600)
			}
		}
	}

	private fun inBucket(
		recordTime: Instant,
		kind: VitalGroupKind,
		date: LocalDate,
		hour: Int?,
	): Boolean {
		val local = LocalDateTime.ofInstant(recordTime, zone)
		return when (kind) {
			VitalGroupKind.DAY -> local.toLocalDate() == date
			VitalGroupKind.SLOT, VitalGroupKind.BP -> {
				if (hour == null) return local.toLocalDate() == date
				// 格子标签是中心：[标签-2, 标签+2)，全部落当天
				val minutes = local.hour * 60 + local.minute
				val start = (hour - 2) * 60
				local.toLocalDate() == date && minutes >= start && minutes < start + 4 * 60
			}
		}
	}

	/** 将记录时刻归到格子标签（4 小时格中心；2/6/10/14/18/22）。 */
	private fun curveHourOf(recordTime: Instant): Int {
		val local = LocalDateTime.ofInstant(recordTime, zone)
		return (local.hour / 4) * 4 + 2
	}

	private fun VitalGroupVo.withSlotSnapshot(
		rows: List<VitalJdbcRepository.ItemRow>,
		extraCodes: Set<String>,
	): VitalGroupVo {
		val by = rows.associateBy { it.itemCode.lowercase() }
		val temp = by[VitalService.CODE_TEMP]
		val bp = by[VitalService.CODE_BP]
		val pain = by[VitalService.CODE_PAIN]
		val values = extraCodes.mapNotNull { code ->
			val row = by[code] ?: return@mapNotNull null
			VitalDayValueDto(code = code, value = row.value, value1 = row.value1)
		}
		return copy(
			temperature = temp?.value?.toBigDecimalOrNull(),
			temperature2 = temp?.value1?.toBigDecimalOrNull(),
			tempRoute = temp?.value2,
			slotStatus = by[VitalService.CODE_STATUS]?.value ?: "none",
			pulse = by[VitalService.CODE_PULSE]?.value?.toIntOrNull(),
			respiration = by[VitalService.CODE_RESP]?.value?.toIntOrNull(),
			heartRate = by[VitalService.CODE_HR]?.value?.toIntOrNull(),
			sbp = bp?.value?.toIntOrNull(),
			dbp = bp?.value1?.toIntOrNull(),
			painScore = pain?.value?.toBigDecimalOrNull(),
			values = values,
		)
	}

	private fun VitalGroupVo.withDaySnapshot(rows: List<VitalJdbcRepository.ItemRow>): VitalGroupVo {
		val values = rows
			.groupBy { it.itemCode.lowercase() }
			.map { (code, list) ->
				val row = list.maxWithOrNull(compareBy({ it.createTime ?: it.recordTime }, { it.id }))!!
				VitalDayValueDto(code = code, value = row.value, value1 = row.value1)
			}
			.sortedBy { it.code }
		return copy(values = values)
	}

	private fun summarizeGroup(kind: VitalGroupKind, rows: List<VitalJdbcRepository.ItemRow>): String {
		val by = rows.associateBy { it.itemCode.lowercase() }
		return when (kind) {
			VitalGroupKind.BP -> {
				val bp = by[VitalService.CODE_BP]
				listOfNotNull(bp?.value, bp?.value1).joinToString("/").ifBlank { "血压" }
			}
			VitalGroupKind.DAY -> rows
				.mapNotNull { r ->
					val v = r.value?.trim().orEmpty()
					val v1 = r.value1?.trim().orEmpty()
					when {
						v.isNotEmpty() && v1.isNotEmpty() -> "${r.itemCode} $v($v1)"
						v.isNotEmpty() -> "${r.itemCode} $v"
						v1.isNotEmpty() -> "${r.itemCode} $v1"
						else -> null
					}
				}
				.take(6)
				.joinToString(" · ")
				.ifBlank { "日项目" }
			VitalGroupKind.SLOT -> buildList {
				by[VitalService.CODE_TEMP]?.value?.let { add("T $it") }
				by[VitalService.CODE_PULSE]?.value?.let { add("P $it") }
				by[VitalService.CODE_HR]?.value?.let { add("HR $it") }
				by[VitalService.CODE_RESP]?.value?.let { add("R $it") }
				by[VitalService.CODE_BP]?.let { bp ->
					val text = listOfNotNull(bp.value, bp.value1).joinToString("/")
					if (text.isNotBlank()) add("BP $text")
				}
			}.joinToString(" · ").ifBlank { "体征" }
		}
	}

	private fun enabledEntryModes(): List<VitalEntryModeVo> =
		metadata.findEnabled(VitalService.META_ENTRY_MODE)
			.map { VitalEntryModeVo(code = it.code.trim().uppercase(), name = it.name.trim()) }
			.filter { it.code.isNotEmpty() }
			.ifEmpty { VitalService.DEFAULT_ENTRY_MODES }

	private fun requireVisit(user: LoginUser, cureNo: String): AllergyJdbcRepository.VisitContext {
		val cure = cureNo.trim().ifBlank { throw BizException.badRequest("诊疗号不能为空") }
		val visit = allergyRepo.findVisitByCureNo(cure) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, visit.wardCode)
		return visit
	}
}
