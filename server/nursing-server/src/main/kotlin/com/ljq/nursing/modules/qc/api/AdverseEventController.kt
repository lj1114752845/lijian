package com.ljq.nursing.modules.qc.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.qc.api.dto.AdverseEventReviewRequest
import com.ljq.nursing.modules.qc.api.dto.AdverseEventVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetPreviewVo
import com.ljq.nursing.modules.qc.api.dto.AdverseSourceSheetVo
import com.ljq.nursing.modules.qc.api.dto.FollowupAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseActionRequest
import com.ljq.nursing.modules.qc.api.dto.SaveAdverseRcaRequest
import com.ljq.nursing.modules.qc.api.dto.UpdateAdverseEventRequest
import com.ljq.nursing.modules.qc.api.dto.AdverseFishboneConfigVo
import com.ljq.nursing.modules.qc.application.AdverseEventService
import com.ljq.nursing.modules.qc.application.AdverseFishboneConfig
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 护理不良事件（质控台账）。立案由护理端 AE 归档；本 API 覆盖审核→分析→整改→追踪→结案。
 * 质控写操作：统一 [PermissionCodes.QC_ADVERSE_VIEW]。
 * 护理端「上报记录」：我的认 [PermissionCodes.CLINICAL_QC_ADVERSE]；
 * 本病区只读认 [PermissionCodes.CLINICAL_QC_ADVERSE_WARD]（与 qc:access 无关）。
 */
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/qc/adverse-events")
class AdverseEventController(
	private val service: AdverseEventService,
	private val sysConfig: SysConfigService,
) {
	@GetMapping
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_ADVERSE_WARD}', '${PermissionCodes.QC_ADVERSE_VIEW}')",
	)
	fun list(
		@RequestParam(required = false) status: String?,
		@RequestParam(required = false) eventType: String?,
		@RequestParam(required = false) occurrenceKind: String?,
		/** 病区精确筛选（须在数据范围内）；与 deptCode 互斥优先 wardCode。 */
		@RequestParam(required = false) wardCode: String?,
		/** 科室精确筛选（须在数据范围内）。 */
		@RequestParam(required = false) deptCode: String?,
	): ApiResult<List<AdverseEventVo>> {
		return ApiResult.ok(
			service.list(
				SecurityUsers.require(),
				status,
				eventType,
				occurrenceKind,
				wardCode,
				deptCode,
			),
		)
	}

	/** 鱼骨分类 + 常见因素（须放在 /{id} 之前）。未配置则空；程序无内置分类。 */
	@GetMapping("/fishbone-config")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun fishboneConfig(): ApiResult<AdverseFishboneConfigVo> {
		val rows = sysConfig.listEnabledRows(SysConfigGroups.QC_CATEGORY).map {
			AdverseFishboneConfig.CategoryRow(
				cfgKey = it.cfgKey,
				name = it.name,
				cfgValue = it.cfgValue,
				remark = it.remark,
				sortNo = it.sortNo,
			)
		}
		val bone = AdverseFishboneConfig.fromCategoryRows(rows)
		val actions = AdverseFishboneConfig.parsePresetsText(
			sysConfig.getString(SysConfigGroups.QC, SysConfigKeys.ADVERSE_ACTION_PRESETS, ""),
		)
		val assigneeRoles = AdverseFishboneConfig.parseRoleCodes(
			sysConfig.getString(SysConfigGroups.QC, SysConfigKeys.ADVERSE_ASSIGNEE_ROLES, ""),
		)
		return ApiResult.ok(bone.copy(actionPresets = actions, assigneeRoles = assigneeRoles))
	}

	/** 上报人：本人上报列表（须放在 /{id} 之前）。 */
	@GetMapping("/mine")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_ADVERSE}')")
	fun listMine(@RequestParam(required = false) status: String?): ApiResult<List<AdverseEventVo>> {
		return ApiResult.ok(service.listMine(SecurityUsers.require(), status))
	}

	@GetMapping("/mine/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_ADVERSE}')")
	fun getMine(@PathVariable id: Long): ApiResult<AdverseEventVo> {
		return ApiResult.ok(service.getMine(SecurityUsers.require(), id))
	}

	@PutMapping("/mine/{id}")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_ADVERSE}')")
	fun updateMine(
		@PathVariable id: Long,
		@Valid @RequestBody request: UpdateAdverseEventRequest,
	): ApiResult<Unit> {
		service.updateMine(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "已保存")
	}

	@PostMapping("/mine/{id}/submit")
	@PreAuthorize("@authz.allow('${PermissionCodes.CLINICAL_QC_ADVERSE}')")
	fun submitMine(@PathVariable id: Long): ApiResult<Unit> {
		service.submitMine(SecurityUsers.require(), id)
		return ApiResult.ok(message = "已重新提交")
	}

	@GetMapping("/{id}")
	@PreAuthorize(
		"@authz.any('${PermissionCodes.CLINICAL_QC_ADVERSE_WARD}', '${PermissionCodes.QC_ADVERSE_VIEW}')",
	)
	fun get(@PathVariable id: Long): ApiResult<AdverseEventVo> {
		return ApiResult.ok(service.get(SecurityUsers.require(), id))
	}

	/** 只读拉取关联发生报告文书全量项（院内专项扩展可见）。 */
	@GetMapping("/{id}/source-sheet")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun sourceSheet(@PathVariable id: Long): ApiResult<AdverseSourceSheetVo> {
		return ApiResult.ok(service.getSourceSheet(SecurityUsers.require(), id))
	}

	/** 原版 CE 文书预览（记录 + 模板 ceDocument）。 */
	@GetMapping("/{id}/source-sheet/preview")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun sourceSheetPreview(@PathVariable id: Long): ApiResult<AdverseSourceSheetPreviewVo> {
		return ApiResult.ok(service.getSourceSheetPreview(SecurityUsers.require(), id))
	}

	@PostMapping("/{id}/start-analysis")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun startAnalysis(
		@PathVariable id: Long,
		@Valid @RequestBody(required = false) request: AdverseEventReviewRequest?,
	): ApiResult<Unit> {
		service.startAnalysis(SecurityUsers.require(), id, request ?: AdverseEventReviewRequest())
		return ApiResult.ok(message = "已进入分析")
	}

	@PostMapping("/{id}/return")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun returnBack(
		@PathVariable id: Long,
		@Valid @RequestBody request: AdverseEventReviewRequest,
	): ApiResult<Unit> {
		service.returnBack(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = "已退回")
	}

	@PutMapping("/{id}/rca")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun saveRca(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveAdverseRcaRequest,
	): ApiResult<Unit> {
		service.saveRca(SecurityUsers.require(), id, request)
		return ApiResult.ok(message = if (request.finalize) "RCA 已定稿，进入整改" else "RCA 已保存")
	}

	@PostMapping("/{id}/actions")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun addAction(
		@PathVariable id: Long,
		@Valid @RequestBody request: SaveAdverseActionRequest,
	): ApiResult<Long> {
		return ApiResult.ok(service.addAction(SecurityUsers.require(), id, request), message = "措施已添加")
	}

	@PutMapping("/{id}/actions/{actionId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun updateAction(
		@PathVariable id: Long,
		@PathVariable actionId: Long,
		@Valid @RequestBody request: SaveAdverseActionRequest,
	): ApiResult<Unit> {
		service.updateAction(SecurityUsers.require(), id, actionId, request)
		return ApiResult.ok(message = "措施已更新")
	}

	@DeleteMapping("/{id}/actions/{actionId}")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun deleteAction(
		@PathVariable id: Long,
		@PathVariable actionId: Long,
	): ApiResult<Unit> {
		service.deleteAction(SecurityUsers.require(), id, actionId)
		return ApiResult.ok(message = "措施已删除")
	}

	@PostMapping("/{id}/actions/{actionId}/followup")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun followupAction(
		@PathVariable id: Long,
		@PathVariable actionId: Long,
		@Valid @RequestBody request: FollowupAdverseActionRequest,
	): ApiResult<Unit> {
		service.followupAction(SecurityUsers.require(), id, actionId, request)
		return ApiResult.ok(message = "追踪已保存")
	}

	@PostMapping("/{id}/close")
	@PreAuthorize("@authz.allow('${PermissionCodes.QC_ADVERSE_VIEW}')")
	fun close(
		@PathVariable id: Long,
		@Valid @RequestBody(required = false) request: AdverseEventReviewRequest?,
	): ApiResult<Unit> {
		service.close(SecurityUsers.require(), id, request ?: AdverseEventReviewRequest())
		return ApiResult.ok(message = "已结案")
	}
}
