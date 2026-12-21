package com.ljq.nursing.modules.medteam.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.medteam.api.dto.CreateMedTeamRequest
import com.ljq.nursing.modules.medteam.api.dto.MedTeamMemberVo
import com.ljq.nursing.modules.medteam.api.dto.MedTeamVo
import com.ljq.nursing.modules.medteam.api.dto.ReplaceMedTeamMembersRequest
import com.ljq.nursing.modules.medteam.api.dto.UpdateMedTeamRequest
import com.ljq.nursing.modules.medteam.api.dto.UpdateMedTeamStatusRequest
import com.ljq.nursing.modules.medteam.application.MedTeamService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.MED_TEAM_MANAGE}')")
class MedTeamController(
	private val medTeamService: MedTeamService,
) {
	@GetMapping("/med-teams")
	fun list(@RequestParam(required = false) wardCode: String?): ApiResult<List<MedTeamVo>> {
		return ApiResult.ok(medTeamService.list(SecurityUsers.require(), wardCode))
	}

	@PostMapping("/med-teams")
	fun create(@Valid @RequestBody request: CreateMedTeamRequest): ApiResult<Long> {
		return ApiResult.ok(medTeamService.create(SecurityUsers.require(), request))
	}

	@PutMapping("/med-teams/{id}")
	fun update(@PathVariable id: Long, @Valid @RequestBody request: UpdateMedTeamRequest): ApiResult<Unit> {
		medTeamService.update(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/med-teams/{id}/status")
	fun updateStatus(@PathVariable id: Long, @Valid @RequestBody request: UpdateMedTeamStatusRequest): ApiResult<Unit> {
		medTeamService.updateStatus(SecurityUsers.require(), id, request.enabled)
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/med-teams/{id}")
	fun delete(@PathVariable id: Long): ApiResult<Unit> {
		medTeamService.delete(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已删除")
	}

	@GetMapping("/med-teams/{id}/members")
	fun members(@PathVariable id: Long): ApiResult<List<MedTeamMemberVo>> {
		return ApiResult.ok(medTeamService.listMembers(SecurityUsers.require(), id))
	}

	@PutMapping("/med-teams/{id}/members")
	fun replaceMembers(
		@PathVariable id: Long,
		@Valid @RequestBody request: ReplaceMedTeamMembersRequest,
	): ApiResult<Unit> {
		medTeamService.replaceMembers(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "已更新成员")
	}
}
