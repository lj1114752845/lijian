package com.ljq.nursing.modules.transfusion.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.transfusion.api.dto.BloodBagVo
import com.ljq.nursing.modules.transfusion.api.dto.BloodVerifierCandidateVo
import com.ljq.nursing.modules.transfusion.api.dto.TransfusionDetailVo
import com.ljq.nursing.modules.transfusion.application.BloodBagStatuses
import com.ljq.nursing.modules.transfusion.application.TransfusionCheckService
import com.ljq.nursing.modules.transfusion.application.TransfusionExecService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/blood/transfusions")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_BEDSIDE}')")
class TransfusionController(
	private val service: TransfusionExecService,
	private val checks: TransfusionCheckService,
) {
	/** 床旁双人核对的复核人候选（本病区在职护士，排除本人）。 */
	@GetMapping("/verifier-candidates")
	fun verifierCandidates(@RequestParam wardCode: String): ApiResult<List<BloodVerifierCandidateVo>> =
		ApiResult.ok(checks.listVerifierCandidates(SecurityUsers.require(), wardCode))

	/** [stage] 按环节筛（ISSUED/RECEIVED/STARTED/ENDED/RETURNED），不传返回全部。 */
	@GetMapping
	fun list(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false) cureNo: String?,
		@RequestParam(required = false) stage: String?,
		/** true=仅我的管辖（责护=本人；无责护兜底可见） */
		@RequestParam(required = false, defaultValue = "false") myPatients: Boolean,
	): ApiResult<List<BloodBagVo>> {
		val user = SecurityUsers.require()
		val cure = cureNo?.trim()?.takeIf { it.isNotEmpty() }
		val ward = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		val filter = stage?.trim()?.takeIf { it.isNotEmpty() }
			?.let { BloodBagStatuses.normalizeStage(it) ?: throw BizException.badRequest("血袋环节仅支持 ${BloodBagStatuses.STAGES}") }
		val list = when {
			cure != null -> service.listByCure(user, cure, filter)
			ward != null -> service.listByWard(user, ward, filter, myPatients)
			else -> throw BizException.badRequest("诊疗号或病区不能为空")
		}
		return ApiResult.ok(list)
	}

	@GetMapping("/{id}")
	fun detail(@PathVariable id: String): ApiResult<TransfusionDetailVo> =
		ApiResult.ok(service.detail(SecurityUsers.require(), id))
}
