package com.ljq.nursing.modules.allergy.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.allergy.api.dto.AllergyVo
import com.ljq.nursing.modules.allergy.application.AllergyService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 过敏史：临床只读（写入留给 HIS 入站）。皮试录入已下线。 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_ALLERGY}')")
class AllergyController(
	private val allergyService: AllergyService,
) {
	@GetMapping("/allergies")
	fun listAllergies(@RequestParam cureNo: String): ApiResult<List<AllergyVo>> {
		return ApiResult.ok(allergyService.listAllergies(SecurityUsers.require(), cureNo))
	}
}
