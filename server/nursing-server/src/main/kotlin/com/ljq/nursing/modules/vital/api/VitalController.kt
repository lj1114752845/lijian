package com.ljq.nursing.modules.vital.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.vital.api.dto.CreateVitalRequest
import com.ljq.nursing.modules.vital.api.dto.TempSheetWeekVo
import com.ljq.nursing.modules.vital.api.dto.UpsertVitalDayRequest
import com.ljq.nursing.modules.vital.api.dto.VitalAllergySuggestVo
import com.ljq.nursing.modules.vital.api.dto.VitalDayVo
import com.ljq.nursing.modules.vital.api.dto.VitalGroupKind
import com.ljq.nursing.modules.vital.api.dto.VitalGroupVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoListVo
import com.ljq.nursing.modules.vital.api.dto.VitalIoPullVo
import com.ljq.nursing.modules.vital.api.dto.VitalRecordVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignVo
import com.ljq.nursing.modules.vital.application.VitalService
import com.ljq.nursing.modules.vital.application.write.VitalWriteService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_VITALS}')")
class VitalController(
	private val vitalService: VitalService,
	private val vitalWriteService: VitalWriteService,
) {
	private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

	/** 日项目录已迁 `/api/lookups/vital-day-items`（登录即可）。 */

	/** 过敏史拼成日项目建议文案（数据源 ALLERGY）。 */
	@GetMapping("/vitals/allergy-suggest")
	fun allergySuggest(@RequestParam cureNo: String): ApiResult<VitalAllergySuggestVo> {
		return ApiResult.ok(
			VitalAllergySuggestVo(allergyDrugs = vitalService.suggestAllergyDrugs(SecurityUsers.require(), cureNo)),
		)
	}

	@GetMapping("/vitals/week")
	fun getWeek(
		@RequestParam cureNo: String,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) startDate: LocalDate,
	): ApiResult<TempSheetWeekVo> {
		return ApiResult.ok(
			vitalService.getWeek(SecurityUsers.require(), cureNo, startDate),
		)
	}

	/** 历史组：kind=SLOT|BP|DAY。SLOT/BP 传 hour 为单档；传 minute 精确到该分钟；省略 hour 则取当日全部（体征回填）。 */
	@GetMapping("/vitals/groups")
	fun listGroups(
		@RequestParam cureNo: String,
		@RequestParam kind: VitalGroupKind,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
		@RequestParam(required = false) hour: Int?,
		@RequestParam(required = false) minute: Int?,
	): ApiResult<List<VitalGroupVo>> {
		return ApiResult.ok(
			vitalService.listGroups(SecurityUsers.require(), cureNo, kind, date, hour, minute),
		)
	}

	@PostMapping("/vitals")
	fun createVital(@RequestBody body: CreateVitalRequest): ApiResult<VitalSignVo> {
		return ApiResult.ok(vitalWriteService.createVital(SecurityUsers.require(), body), message = "已保存体征")
	}

	/** 某日体温单保存记录（总表）+ 验签结果。 */
	@GetMapping("/vitals/records")
	fun listRecords(
		@RequestParam cureNo: String,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
	): ApiResult<List<VitalRecordVo>> {
		return ApiResult.ok(vitalService.listRecords(SecurityUsers.require(), cureNo, date))
	}

	/** 单条保存记录详情（含 items_json 快照）。 */
	@GetMapping("/vitals/records/{groupId}")
	fun getRecord(
		@PathVariable groupId: String,
		@RequestParam cureNo: String,
	): ApiResult<VitalRecordVo> {
		return ApiResult.ok(vitalService.getRecord(SecurityUsers.require(), cureNo, groupId))
	}

	@PutMapping("/vitals/day")
	fun upsertDay(@RequestBody body: UpsertVitalDayRequest): ApiResult<VitalDayVo> {
		return ApiResult.ok(vitalWriteService.upsertDay(SecurityUsers.require(), body), message = "已保存日项目")
	}

	/**
	 * 出入量列表。传 from+to，或只传 date=yyyy-MM-dd 表示 [D, D+1)。
	 * 时间：项内日期[+时刻]；没有项时间则用归档时间。
	 */
	@GetMapping("/vitals/io-from-sheet")
	fun listIoFromSheet(
		@RequestParam cureNo: String,
		@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate?,
		@RequestParam(required = false) from: String?,
		@RequestParam(required = false) to: String?,
	): ApiResult<VitalIoListVo> {
		val (fromInst, toInst) = resolveIoWindow(date, from, to)
		return ApiResult.ok(vitalService.listIoFromSheet(SecurityUsers.require(), cureNo, fromInst, toInst))
	}

	@GetMapping("/vitals/io-from-sheet/summary")
	fun previewIoFromSheet(
		@RequestParam cureNo: String,
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
	): ApiResult<VitalIoPullVo> {
		return ApiResult.ok(vitalService.previewIoFromSheet(SecurityUsers.require(), cureNo, date))
	}

	private fun resolveIoWindow(
		date: LocalDate?,
		from: String?,
		to: String?,
	): Pair<Instant, Instant> {
		if (date != null && from.isNullOrBlank() && to.isNullOrBlank()) {
			val start = date.atStartOfDay(zone).toInstant()
			return start to date.plusDays(1).atStartOfDay(zone).toInstant()
		}
		val fromRaw = from?.trim().orEmpty()
		val toRaw = to?.trim().orEmpty()
		if (fromRaw.isEmpty() || toRaw.isEmpty()) {
			throw BizException.badRequest("请传 date，或同时传 from 与 to")
		}
		return parseInstant(fromRaw) to parseInstant(toRaw)
	}

	private fun parseInstant(raw: String): Instant {
		runCatching { return Instant.parse(raw) }
		runCatching { return LocalDateTime.parse(raw).atZone(zone).toInstant() }
		runCatching { return LocalDate.parse(raw).atStartOfDay(zone).toInstant() }
		throw BizException.badRequest("时间格式无效：$raw")
	}
}
