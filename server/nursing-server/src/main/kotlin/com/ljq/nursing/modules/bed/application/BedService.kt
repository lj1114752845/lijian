package com.ljq.nursing.modules.bed.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.visit.VisitStatuses
import com.ljq.nursing.modules.bed.api.dto.BedPatientVo
import com.ljq.nursing.modules.bed.api.dto.BedStaffVo
import com.ljq.nursing.modules.bed.api.dto.BedWardVo
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.metadata.domain.DangerLevelCodes
import com.ljq.nursing.modules.metadata.domain.NurseLevelCodes
import com.ljq.nursing.modules.metadata.infra.MetadataJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

@Service
class BedService(
	private val beds: BedJdbcRepository,
	private val metadata: MetadataJdbcRepository,
) {
	private val admitDateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
	private val dayFmt = DateTimeFormatter.ISO_LOCAL_DATE

	fun listWards(user: LoginUser): List<BedWardVo> {
		return allowedWards(user).map { ward ->
			BedWardVo(
				id = ward.code,
				code = ward.hisCode?.takeIf { it.isNotBlank() } ?: ward.code,
				name = ward.name,
				parentId = ward.parentId,
				parentName = ward.parentName,
			)
		}
	}

	/**
	 * @param cureNo 诊疗号，**精确收窄到这一条**（不是「定位病区后返回全病区」）；与 wardCode 并存时取交集
	 * @param mode `in`（默认，在床）或 `recent_out`（近期出院补录）
	 * @param outFrom / outTo `yyyy-MM-dd`；近期出院时缺省为近 14 天（含今天）
	 */
	fun listPatients(
		user: LoginUser,
		wardCode: String? = null,
		cureNo: String? = null,
		mode: String? = null,
		outFrom: String? = null,
		outTo: String? = null,
	): List<BedPatientVo> {
		val wards = allowedWards(user)
		if (wards.isEmpty() && !user.dataScope.all) return emptyList()

		val boardMode = normalizeMode(mode)
		var filterKey = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		val cureKey = cureNo?.trim()?.takeIf { it.isNotEmpty() }

		// 仅传诊疗号：在床模式下先定位在床就诊所在病区（数据范围校验用），最终仍按 cureKey 精确过滤
		if (boardMode == MODE_IN && filterKey == null && cureKey != null) {
			val hit = beds.findOnBedVisitByCureNo(cureKey) ?: return emptyList()
			val resolved = resolveWard(hit, wards) ?: return emptyList()
			filterKey = resolved.hisCode?.takeIf { it.isNotBlank() } ?: resolved.code
		}

		val focusWard = filterKey?.let { key ->
			wards.find { it.code.equals(key, ignoreCase = true) || it.hisCode.equals(key, ignoreCase = true) }
		}
		if (filterKey != null && focusWard == null) return emptyList()

		val scopeWards = if (focusWard != null) listOf(focusWard) else wards
		val wardByCode = scopeWards.associateBy { it.code.uppercase() }
		val wardByHis = scopeWards.mapNotNull { w ->
			w.hisCode?.takeIf { it.isNotBlank() }?.uppercase()?.let { it to w }
		}.toMap()

		val wardKeys = scopeWards.flatMap { w ->
			listOfNotNull(w.code, w.hisCode?.takeIf { it.isNotBlank() })
		}.distinct()

		val visits = when (boardMode) {
			MODE_RECENT_OUT -> {
				val (from, to) = resolveOutRange(outFrom, outTo)
				beds.findRecentOutVisits(wardKeys, from, to)
			}
			else -> beds.findBoardVisits(wardKeys)
		}
		val nurseLevelNameByCode = metadata.findEnabled("NURSE_LEVEL").associate { it.code to it.name }

		val patients = visits.map { row -> toVo(row, scopeWards, wardByCode, wardByHis, nurseLevelNameByCode) }
		// cureNo 是「这一条」而不是「这个病区」：缺省不过滤，传了就只留匹配项（未命中返回空，调用方不得回落首行）
		if (cureKey == null) return patients
		return patients.filter { it.cureNo == cureKey }
	}

	private fun toVo(
		row: BedJdbcRepository.VisitRow,
		scopeWards: List<BedJdbcRepository.WardRow>,
		wardByCode: Map<String, BedJdbcRepository.WardRow>,
		wardByHis: Map<String, BedJdbcRepository.WardRow>,
		nurseLevelNameByCode: Map<String, String>,
	): BedPatientVo {
		val resolvedWard = resolveWard(row, scopeWards, wardByCode, wardByHis)
		val wardId = resolvedWard?.let { w ->
			w.hisCode?.takeIf { it.isNotBlank() } ?: w.code
		} ?: (row.wardCode ?: row.wardDeptCode ?: "")
		val doctors = staffList(row.dutyDoctorEmpNo, row.dutyDoctorName)
		val nurses = staffList(row.dutyNurseEmpNo, row.dutyNurseName)
		val rawLevel = row.nurseLevel.orEmpty()
		val levelCode = NurseLevelCodes.canonicalOrNull(rawLevel) ?: rawLevel.trim()
		val diagnosis = row.mainDiag?.takeIf { it.isNotBlank() } ?: row.inDiag.orEmpty()
		return BedPatientVo(
			id = row.visitId.toString(),
			patientId = row.patientId.orEmpty(),
			bedNo = row.bedNo.orEmpty(),
			name = row.patientName.orEmpty(),
			age = row.ageText.orEmpty(),
			gender = if (row.sex == "女") "female" else "male",
			cureNo = row.cureNo.orEmpty(),
			diagnosis = diagnosis,
			admitDate = row.inTime?.toLocalDate()?.format(admitDateFmt).orEmpty(),
			doctors = doctors,
			nurses = nurses,
			wardId = wardId,
			stayStatus = VisitStatuses.stayStatus(row.status),
			archiveStatus = "open",
			careLevel = nurseLevelNameByCode[levelCode] ?: nurseLevelNameByCode[rawLevel] ?: levelCode,
			careLevelCode = levelCode,
			insuranceType = row.insuranceType.orEmpty(),
			skinTest = row.skinTest.orEmpty(),
			riskTags = row.riskTags.orEmpty(),
			deptCode = row.deptCode.orEmpty(),
			deptName = row.deptName.orEmpty(),
			admitSource = row.admitSource.orEmpty(),
			dangerLevel = DangerLevelCodes.label(row.dangerLevel).orEmpty(),
		)
	}

	private fun normalizeMode(mode: String?): String {
		val m = mode?.trim()?.lowercase().orEmpty()
		return when (m) {
			"", MODE_IN -> MODE_IN
			MODE_RECENT_OUT, "out", "discharged" -> MODE_RECENT_OUT
			else -> throw BizException.badRequest("床位卡模式不正确")
		}
	}

	/** 闭区间：默认近 14 天（含今天）；最长 90 天。 */
	private fun resolveOutRange(outFrom: String?, outTo: String?): Pair<LocalDateTime, LocalDateTime> {
		val today = LocalDate.now()
		val toDate = parseDay(outTo) ?: today
		val fromDate = parseDay(outFrom) ?: toDate.minusDays(RECENT_OUT_DEFAULT_DAYS - 1)
		if (fromDate.isAfter(toDate)) {
			throw BizException.badRequest("出院开始日期不能晚于结束日期")
		}
		val days = ChronoUnit.DAYS.between(fromDate, toDate) + 1
		if (days > MAX_OUT_RANGE_DAYS) {
			throw BizException.badRequest("出院查询区间最长 ${MAX_OUT_RANGE_DAYS} 天")
		}
		return fromDate.atStartOfDay() to LocalDateTime.of(toDate, LocalTime.MAX)
	}

	private fun parseDay(raw: String?): LocalDate? {
		val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
		return try {
			LocalDate.parse(s, dayFmt)
		} catch (_: DateTimeParseException) {
			throw BizException.badRequest("日期格式须为 yyyy-MM-dd")
		}
	}

	private fun resolveWard(
		row: BedJdbcRepository.VisitRow,
		wards: List<BedJdbcRepository.WardRow>,
		wardByCode: Map<String, BedJdbcRepository.WardRow> = wards.associateBy { it.code.uppercase() },
		wardByHis: Map<String, BedJdbcRepository.WardRow> = wards.mapNotNull { w ->
			w.hisCode?.takeIf { it.isNotBlank() }?.uppercase()?.let { it to w }
		}.toMap(),
	): BedJdbcRepository.WardRow? {
		return row.wardDeptCode?.uppercase()?.let { wardByCode[it] }
			?: row.wardCode?.uppercase()?.let { wardByHis[it] ?: wardByCode[it] }
	}

	private fun staffList(empNo: String?, name: String?): List<BedStaffVo> {
		val display = name?.takeIf { it.isNotBlank() } ?: return emptyList()
		return listOf(BedStaffVo(empNo = empNo.orEmpty(), name = display))
	}

	private fun allowedWards(user: LoginUser): List<BedJdbcRepository.WardRow> {
		val all = beds.findEnabledWards()
		if (user.dataScope.all) return all
		val wardCodes = user.dataScope.wards.map { it.uppercase() }.toSet()
		val deptCodes = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wardCodes.isEmpty() && deptCodes.isEmpty()) return emptyList()
		return all.filter { ward ->
			ward.code.uppercase() in wardCodes ||
				(ward.parentCode != null && ward.parentCode.uppercase() in deptCodes)
		}
	}

	companion object {
		const val MODE_IN = "in"
		const val MODE_RECENT_OUT = "recent_out"

		/** 近期出院缺省回看天数（含今天） */
		const val RECENT_OUT_DEFAULT_DAYS = 14L
		const val MAX_OUT_RANGE_DAYS = 90L
	}
}
