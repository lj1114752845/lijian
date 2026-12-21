package com.ljq.nursing.modules.vital.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.allergy.infra.AllergyJdbcRepository
import com.ljq.nursing.modules.bed.application.WardDataScope
import com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.api.dto.VitalEntryModeVo
import com.ljq.nursing.modules.vital.api.dto.VitalGroupKind
import com.ljq.nursing.modules.vital.api.dto.VitalGroupVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoListVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoPullVo
import com.ljq.nursing.modules.vital.api.dto.VitalRecordVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.vital.application.query.TempSheetQuerySupport
import com.ljq.nursing.modules.vital.infra.VitalJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Service
class VitalService(
	private val allergyRepo: AllergyJdbcRepository,
	private val wardScope: WardDataScope,
	private val dayItemCatalog: VitalDayItemService,
	private val signItemCatalog: VitalSignItemService,
	private val ioPull: IoSheetPullService,
	private val query: TempSheetQuerySupport,
) {
	companion object {
		val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

		const val CODE_TEMP = "temp"
		const val CODE_PULSE = "pulse"
		const val CODE_HR = "hr"
		const val CODE_RESP = "resp"
		const val CODE_BP = "bp"
		const val CODE_PAIN = "pain"
		const val CODE_STATUS = "status"
		const val CODE_STOOL = "stool"
		const val CODE_URINE = "urine"
		const val CODE_WEIGHT = "weight"
		const val CODE_HEIGHT = "height"
		const val CODE_INTAKE = "intake"
		const val CODE_OUTPUT = "output"
		const val CODE_DRAINAGE = "drainage"
		const val CODE_ALLERGY = "allergy"
		const val CODE_REMARK = "remark"

		/** 元数据类别：体征录入模式（启用项按 sort_order 排序，首个为默认）。 */
		const val META_ENTRY_MODE = "VITAL_ENTRY_MODE"
		val DEFAULT_ENTRY_MODES: List<VitalEntryModeVo> = listOf(
			VitalEntryModeVo("ROUTINE", "常规"),
			VitalEntryModeVo("FREE", "自由时间"),
			VitalEntryModeVo("H24", "24小时"),
		)

		val SLOT_CODES: Set<String> = setOf(
			CODE_TEMP, CODE_PULSE, CODE_HR, CODE_RESP, CODE_PAIN, CODE_STATUS, CODE_BP, CODE_REMARK,
		)
		val DAY_CODES: Set<String> = setOf(
			CODE_STOOL, CODE_URINE, CODE_WEIGHT, CODE_HEIGHT, CODE_INTAKE, CODE_OUTPUT, CODE_DRAINAGE,
			CODE_ALLERGY,
		)

		/** 尿量 ml：只认 value（开发期不兼容旧 value1 次数/双列）。 */
		fun urineVolumeOf(row: VitalJdbcRepository.ItemRow?): java.math.BigDecimal? {
			if (row == null) return null
			return row.value?.toBigDecimalOrNull()
		}
	}

	/** 日项目目录（启用项：控件/数据源/布局）；录入侧栏按此渲染。 */
	fun listDayItems(): List<VitalDayItemVo> = dayItemCatalog.listEnabled()

	/** 时点体征目录（启用项：图内+扩充）；录入侧栏按此渲染。 */
	fun listSignItems(): List<VitalSignItemVo> = signItemCatalog.listEnabled()

	/** 过敏史建议文案（数据源 ALLERGY 时填入日项目，可改）。 */
	fun suggestAllergyDrugs(user: LoginUser, cureNo: String): String {
		val visit = requireVisit(user, cureNo)
		val mrn = visit.medicalRecordNo?.trim().orEmpty()
		val rows = when {
			mrn.isNotEmpty() -> allergyRepo.listByMedicalRecordNo(mrn)
			else -> allergyRepo.listByCureNo(visit.cureNo)
		}
		return rows.mapNotNull { it.allergenName.trim().ifBlank { null } }
			.distinct()
			.joinToString("、")
	}

	/**
	 * 历史组列表（按创建时间倒序）。
	 * SLOT/BP：传 hour 为单档半开区间；再传 minute 时精确到该分钟（自由时间回填）；
	 * hour 为空则取当日全部时点（体征历史回填用）。
	 * DAY：自然日。
	 */
	fun listGroups(
		user: LoginUser,
		cureNo: String,
		kind: VitalGroupKind,
		date: LocalDate,
		hour: Int?,
		minute: Int? = null,
	): List<VitalGroupVo> = query.listGroups(user, cureNo, kind, date, hour, minute)

	fun listRecords(user: LoginUser, cureNo: String, date: LocalDate): List<VitalRecordVo> =
		query.listRecords(user, cureNo, date)

	fun getRecord(user: LoginUser, cureNo: String, groupId: String): VitalRecordVo =
		query.getRecord(user, cureNo, groupId)

	fun getWeek(user: LoginUser, cureNo: String, startDate: LocalDate): TempSheetWeekVo =
		query.getWeek(user, cureNo, startDate)

	fun previewIoFromSheet(user: LoginUser, cureNo: String, date: LocalDate): VitalIoPullVo {
		requireVisit(user, cureNo)
		return ioPull.preview(cureNo.trim(), date)
	}

	fun listIoFromSheet(
		user: LoginUser,
		cureNo: String,
		fromInclusive: Instant,
		toExclusive: Instant,
	): VitalIoListVo {
		requireVisit(user, cureNo)
		return ioPull.listInRange(cureNo.trim(), fromInclusive, toExclusive)
	}

	/** 写入服务复用的就诊与病区范围校验入口。 */
	internal fun requireVisit(user: LoginUser, cureNo: String): AllergyJdbcRepository.VisitContext {
		val cure = cureNo.trim().ifBlank { throw BizException.badRequest("诊疗号不能为空") }
		val visit = allergyRepo.findVisitByCureNo(cure) ?: throw BizException.badRequest("就诊不存在")
		wardScope.assertVisitWardInScope(user, visit.wardCode)
		return visit
	}
}
