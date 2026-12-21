package com.ljq.nursing.modules.vital.application.write

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.vital.api.dto.VitalDayValueDto
import com.ljq.nursing.modules.vital.api.dto.VitalDayVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignVo
import com.ljq.nursing.modules.vital.application.VitalService
import com.ljq.nursing.modules.vital.infra.VitalJdbcRepository
import java.time.Instant
import java.time.LocalDate

/** 体征写入快照与回读映射；不访问数据库或 Spring。 */
object VitalSnapshotCodec {
	private val mapper = ObjectMapper()

	/** 固定根字段顺序，项按 code/id 排序，保证同一批数据哈希稳定。 */
	fun buildItemsJson(
		visit: AllergyJdbcRepository.VisitContext,
		kind: String,
		time: Instant,
		date: LocalDate?,
		groupId: String,
		items: List<VitalJdbcRepository.ItemRow>,
	): String {
		val root = mapper.createObjectNode()
		root.put("groupId", groupId)
		root.put("kind", kind)
		root.put("visitId", visit.visitId)
		root.put("cureNo", visit.cureNo)
		root.put("patientId", visit.patientId)
		root.put("wardCode", visit.wardCode)
		root.put("recordTime", time.toString())
		if (date == null) root.putNull("recordDate") else root.put("recordDate", date.toString())
		val arr = root.putArray("items")
		items.sortedWith(compareBy({ it.itemCode.lowercase() }, { it.id })).forEach { row ->
			val o = arr.addObject()
			o.put("code", row.itemCode.lowercase())
			o.put("value", row.value)
			o.put("value1", row.value1)
			o.put("value2", row.value2)
			o.put("value3", row.value3)
			o.put("value4", row.value4)
			o.put("remark", row.remark)
		}
		return mapper.writeValueAsString(root)
	}

	fun toSignVo(
		visit: AllergyJdbcRepository.VisitContext,
		time: Instant,
		groupId: String,
		items: List<VitalJdbcRepository.ItemRow>,
		extraCodes: Set<String> = emptySet(),
	): VitalSignVo {
		val by = items.associateBy { it.itemCode.lowercase() }
		val temp = by[VitalService.CODE_TEMP]
		val bp = by[VitalService.CODE_BP]
		val pain = by[VitalService.CODE_PAIN]
		val extras = extraCodes.mapNotNull { code ->
			val row = by[code] ?: return@mapNotNull null
			VitalDayValueDto(code = code, value = row.value, value1 = row.value1)
		}
		return VitalSignVo(
			id = items.maxByOrNull { it.id }?.id ?: groupId,
			visitId = visit.visitId,
			cureNo = visit.cureNo,
			patientId = visit.patientId,
			recordTime = time,
			groupId = groupId,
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
			painScoreAfter = pain?.value1?.toBigDecimalOrNull(),
			remark = items.mapNotNull { it.remark }.firstOrNull(),
			createName = items.mapNotNull { it.createName }.firstOrNull(),
			extras = extras,
		)
	}

	fun toDayVo(
		cureNo: String,
		date: LocalDate,
		groupId: String?,
		enabledCodes: Set<String>,
		rows: List<VitalJdbcRepository.ItemRow>,
	): VitalDayVo {
		val byCode = rows.associateBy { it.itemCode.lowercase() }
		val values = enabledCodes.sorted().mapNotNull { code ->
			val row = byCode[code] ?: return@mapNotNull null
			VitalDayValueDto(code = code, value = row.value, value1 = row.value1)
		}
		return VitalDayVo(
			id = rows.maxByOrNull { it.id }?.id ?: date.toString(),
			cureNo = cureNo,
			recordDate = date.toString(),
			groupId = groupId,
			values = values,
		)
	}
}
