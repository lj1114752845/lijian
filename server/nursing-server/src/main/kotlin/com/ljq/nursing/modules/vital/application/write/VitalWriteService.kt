package com.ljq.nursing.modules.vital.application.write

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.modules.realtime.application.RealtimePublisher
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.vital.api.dto.CreateVitalRequest
import com.ljq.nursing.modules.vital.api.dto.UpsertVitalDayRequest
import com.ljq.nursing.modules.vital.api.dto.VitalDayValueDto
import com.ljq.nursing.modules.vital.api.dto.VitalDayVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignVo
import com.ljq.nursing.modules.vital.application.VitalDayItemService
import com.ljq.nursing.modules.vital.application.VitalService
import com.ljq.nursing.modules.vital.application.VitalSignItemService
import com.ljq.nursing.modules.vital.infra.VitalJdbcRepository
import com.ljq.nursing.modules.vital.infra.VitalRecordJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 体征/日项目写入入口；事务边界保留在本 Spring Bean 的公开方法。 */
@Service
class VitalWriteService(
	private val vitals: VitalJdbcRepository,
	private val vitalRecords: VitalRecordJdbcRepository,
	private val vitalService: VitalService,
	private val dayItemCatalog: VitalDayItemService,
	private val signItemCatalog: VitalSignItemService,
	private val metadata: MetadataJdbcRepository,
	private val sysConfig: SysConfigService,
	private val realtime: RealtimePublisher,
) {
	/** 保存体征（含血压）：同一 group_id，血压与体温等同档写入。 */
	@Transactional
	fun createVital(user: LoginUser, req: CreateVitalRequest): VitalSignVo {
		val visit = vitalService.requireVisit(user, req.cureNo)
		val time = (req.recordTime ?: Instant.now()).truncatedTo(ChronoUnit.MINUTES)
		VitalWritePolicy.assertSlotEditable(time, sysConfig)
		val chartBy = signItemCatalog.enabledChartByCode()
		val extraBy = signItemCatalog.enabledExtraByCode()
		val chartOn: (String) -> Boolean = { code -> chartBy.containsKey(code) }
		val extras = normalizeEnabledValues(req.extras, extraBy.keys)
		val remark = req.remark?.trim()?.ifBlank { null }
		val hasData = hasSlotEntry(req.copy(remark = null), chartOn, extras)
		VitalWritePolicy.assertSlotEntryPresent(hasData, remark)
		VitalWritePolicy.assertChartBounds(req, chartBy)
		VitalWritePolicy.assertExtraBounds(extras, extraBy)
		val actor = AuditActor.of(user)
		val entryMode = VitalWritePolicy.resolveEntryMode(req.entryMode, metadata)
		val existingGroup = vitalRecords.findGroupId(visit.cureNo, "SLOT", time)
		val groupId = existingGroup ?: TimeOrderedUuid.next()
		if (existingGroup != null) {
			if (hasData) {
				// 与 DAY 路径对齐：只删本次覆盖的启用码（图内+扩充+固定可写的 status/remark），
				// 停用图内项/扩充项的历史值保留（知识库：停用图内项不删历史数据）
				vitals.deleteItemsByGroupId(
					existingGroup,
					chartBy.keys + extraBy.keys + listOf(VitalService.CODE_STATUS, VitalService.CODE_REMARK),
				)
			} else {
				// 仅备注保存：只覆盖备注项，保留该时点既有体征
				vitals.deleteItemsByGroupId(existingGroup, listOf(VitalService.CODE_REMARK))
			}
		} else {
			// 项表读取需 JOIN 总表：先落总表占位，末尾再覆盖为当前快照
			UniqueConflicts.runOrConflict("该时点正在保存，请刷新后重试") {
				ensureRecord(visit, "SLOT", time, null, groupId, actor, entryMode)
			}
		}
		writeSlotItems(groupId, req, chartOn, extras, remark, actor)
		val items = vitals.listItemsByGroupId(visit.cureNo, groupId)
		recordUpsert(visit, "SLOT", time, null, groupId, items, actor, entryMode)
		realtime.vitalChanged(visit.cureNo, op = "SAVE", wardCode = visit.wardCode)
		return VitalSnapshotCodec.toSignVo(visit, time, groupId, items, extraBy.keys)
	}

	/** 保存日项目：按自然日一日一版；只覆盖配置启用的码（先删再插），未启用码保留。 */
	@Transactional
	fun upsertDay(user: LoginUser, req: UpsertVitalDayRequest): VitalDayVo {
		val visit = vitalService.requireVisit(user, req.cureNo)
		val date = req.recordDate ?: throw BizException.badRequest("日期不能为空")
		VitalWritePolicy.assertDayEditable(date, sysConfig)
		val time = date.atStartOfDay(VitalService.ZONE).toInstant()
		val actor = AuditActor.of(user)
		val catalog = dayItemCatalog.enabledByCode()
		val enabled = catalog.keys
		if (enabled.isEmpty()) {
			throw BizException.badRequest("未配置可用日项目")
		}
		val byCode = normalizeEnabledValues(req.values, enabled)
		val hasAny = byCode.values.any { !it.value.isNullOrBlank() || !it.value1.isNullOrBlank() }
		VitalWritePolicy.assertDayEntryPresent(hasAny)
		VitalWritePolicy.assertDayBounds(byCode, catalog)
		val existingGroup = vitalRecords.findGroupId(visit.cureNo, "DAY", time)
		val groupId = existingGroup ?: TimeOrderedUuid.next()
		if (existingGroup != null) {
			vitals.deleteItemsByGroupId(existingGroup, enabled)
		} else {
			UniqueConflicts.runOrConflict("该日项目正在保存，请刷新后重试") {
				ensureRecord(visit, "DAY", time, date, groupId, actor, null)
			}
		}
		writeDayItems(groupId, enabled, byCode, actor)
		val items = vitals.listItemsByGroupId(visit.cureNo, groupId)
		recordUpsert(visit, "DAY", time, date, groupId, items, actor, null)
		realtime.vitalChanged(visit.cureNo, op = "DAY", wardCode = visit.wardCode)
		return loadDayVo(visit.cureNo, date, time, groupId, enabled)
	}

	/** 数值项任一有值，或状态非 none / 备注非空，即视为有录入；仅测温部位不算。停用图内项不计。 */
	private fun hasSlotEntry(
		req: CreateVitalRequest,
		chartOn: (String) -> Boolean,
		extras: Map<String, VitalDayValueDto>,
	): Boolean {
		if (chartOn(VitalService.CODE_TEMP) && (req.temperature != null || req.temperature2 != null)) return true
		val status = req.slotStatus?.trim()?.ifBlank { null }
		if (!status.isNullOrBlank() && status != "none") return true
		if (chartOn(VitalService.CODE_PULSE) && req.pulse != null) return true
		if (chartOn(VitalService.CODE_RESP) && req.respiration != null) return true
		if (chartOn(VitalService.CODE_HR) && req.heartRate != null) return true
		if (chartOn(VitalService.CODE_PAIN) && (req.painScore != null || req.painScoreAfter != null)) return true
		if (chartOn(VitalService.CODE_BP) && (req.sbp != null || req.dbp != null)) return true
		if (!req.remark.isNullOrBlank()) return true
		if (extras.values.any { !it.value.isNullOrBlank() || !it.value1.isNullOrBlank() }) return true
		return false
	}

	private fun writeSlotItems(
		groupId: String,
		req: CreateVitalRequest,
		chartOn: (String) -> Boolean,
		extras: Map<String, VitalDayValueDto>,
		remark: String?,
		actor: AuditActor,
	) {
		fun put(code: String, v: String?, v1: String? = null, v2: String? = null, remark: String? = null) {
			if (v.isNullOrBlank() && v1.isNullOrBlank() && v2.isNullOrBlank() && remark.isNullOrBlank()) return
			vitals.insertItem(groupId, code, v, v1, v2, null, null, remark, actor)
		}
		val hasTemp = chartOn(VitalService.CODE_TEMP) &&
			(req.temperature != null || req.temperature2 != null)
		if (hasTemp) {
			put(
				VitalService.CODE_TEMP,
				req.temperature?.toPlainString(),
				req.temperature2?.toPlainString(),
				req.tempRoute?.trim()?.ifBlank { null },
			)
		}
		val status = req.slotStatus?.trim()?.ifBlank { null }
		if (!status.isNullOrBlank() && status != "none") {
			put(VitalService.CODE_STATUS, status)
		}
		if (chartOn(VitalService.CODE_PULSE)) put(VitalService.CODE_PULSE, req.pulse?.toString())
		if (chartOn(VitalService.CODE_RESP)) put(VitalService.CODE_RESP, req.respiration?.toString())
		if (chartOn(VitalService.CODE_HR)) put(VitalService.CODE_HR, req.heartRate?.toString())
		if (chartOn(VitalService.CODE_PAIN) && (req.painScore != null || req.painScoreAfter != null)) {
			put(VitalService.CODE_PAIN, req.painScore?.toPlainString(), req.painScoreAfter?.toPlainString())
		}
		if (chartOn(VitalService.CODE_BP) && (req.sbp != null || req.dbp != null)) {
			put(VitalService.CODE_BP, req.sbp?.toString(), req.dbp?.toString())
		}
		for ((code, row) in extras) {
			if (row.value.isNullOrBlank() && row.value1.isNullOrBlank()) continue
			put(code, row.value, row.value1)
		}
		if (remark != null) put(VitalService.CODE_REMARK, null, remark = remark)
	}

	private fun writeDayItems(
		groupId: String,
		enabled: Collection<String>,
		byCode: Map<String, VitalDayValueDto>,
		actor: AuditActor,
	) {
		for (code in enabled) {
			val row = byCode[code] ?: continue
			if (row.value.isNullOrBlank() && row.value1.isNullOrBlank()) continue
			vitals.insertItem(groupId, code, row.value, row.value1, null, null, null, null, actor)
		}
	}

	private fun normalizeEnabledValues(
		rawValues: List<VitalDayValueDto>,
		enabledCodes: Collection<String>,
	): Map<String, VitalDayValueDto> {
		val values = linkedMapOf<String, VitalDayValueDto>()
		for (raw in rawValues) {
			val code = raw.code.trim().lowercase()
			if (code.isEmpty() || code !in enabledCodes) continue
			values[code] = VitalDayValueDto(
				code = code,
				value = raw.value?.trim()?.ifBlank { null },
				value1 = raw.value1?.trim()?.ifBlank { null },
			)
		}
		return values
	}

	/** 先落总表占位（items_json 为空快照），供项表读取 JOIN；末尾由 [recordUpsert] 覆盖为当前版。 */
	private fun ensureRecord(
		visit: AllergyJdbcRepository.VisitContext,
		kind: String,
		time: Instant,
		date: LocalDate?,
		groupId: String,
		actor: AuditActor,
		entryMode: String?,
	) {
		vitalRecords.upsert(
			groupId = groupId,
			visitId = visit.visitId,
			cureNo = visit.cureNo,
			patientId = visit.patientId,
			wardCode = visit.wardCode,
			recordKind = kind,
			recordTime = time,
			recordDate = date,
			entryMode = entryMode,
			itemsJson = "{}",
			actor = actor,
		)
	}

	/** 同一逻辑记录只保留一条总表：每次保存覆盖项表并更新 items_json 当前版快照。 */
	private fun recordUpsert(
		visit: AllergyJdbcRepository.VisitContext,
		kind: String,
		time: Instant,
		date: LocalDate?,
		groupId: String,
		items: List<VitalJdbcRepository.ItemRow>,
		actor: AuditActor,
		entryMode: String?,
	) {
		val content = VitalSnapshotCodec.buildItemsJson(visit, kind, time, date, groupId, items)
		vitalRecords.upsert(
			groupId = groupId,
			visitId = visit.visitId,
			cureNo = visit.cureNo,
			patientId = visit.patientId,
			wardCode = visit.wardCode,
			recordKind = kind,
			recordTime = time,
			recordDate = date,
			entryMode = entryMode,
			itemsJson = content,
			actor = actor,
		)
	}

	private fun loadDayVo(
		cureNo: String,
		date: LocalDate,
		time: Instant,
		groupId: String?,
		enabledCodes: Set<String>,
	): VitalDayVo {
		val rows = if (!groupId.isNullOrBlank()) {
			vitals.listItemsByGroupId(cureNo, groupId)
		} else {
			vitals.listItemsInRange(cureNo, time, time.plusSeconds(1))
				.filter { it.itemCode.lowercase() in enabledCodes && it.recordTime == time }
		}
		return VitalSnapshotCodec.toDayVo(cureNo, date, groupId, enabledCodes, rows)
	}
}
