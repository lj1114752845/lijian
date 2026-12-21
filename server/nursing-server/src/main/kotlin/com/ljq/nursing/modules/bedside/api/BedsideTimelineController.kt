package com.ljq.nursing.modules.bedside.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.TimelineVo
import com.ljq.nursing.modules.bedside.application.BedsideWorkQueryService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 病区床旁时间轴（只读）：行=病人、列=实际有作业的整点小时，不做未来作业推演。 */
@RestController
@RequestMapping("/api/bedside/works")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class BedsideTimelineController(
	private val queryService: BedsideWorkQueryService,
) {
	/**
	 * 病区作业时间轴：列=实际有作业的整点小时（空小时不展示），不限制未来时间；
	 * `cureNos` 不传即整个病区，传入则只看指定病人。
	 * `kinds` 逗号分隔作业种类
	 * （MED_ORAL/MED_INJECT/INFUSION/SKIN/SPECIMEN/CARE_OP/CARE_OP_SCAN），不传即全部。
	 * `planTime` 为空的未完成作业原样返回，前端标「未排期」。
	 */
	@GetMapping("/timeline")
	fun timeline(
		@RequestParam wardCode: String,
		@RequestParam(required = false) cureNos: List<String> = emptyList(),
		@RequestParam(required = false, defaultValue = "false") myPatients: Boolean,
		@RequestParam(required = false) kinds: String?,
	): ApiResult<TimelineVo> =
		ApiResult.ok(
			queryService.timeline(
				SecurityUsers.require(),
				wardCode,
				cureNos,
				myPatients,
				kinds?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() },
			),
		)
}
