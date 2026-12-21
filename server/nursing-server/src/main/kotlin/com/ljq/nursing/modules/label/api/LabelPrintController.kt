package com.ljq.nursing.modules.label.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.label.application.LabelPrintService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/labels")
@PreAuthorize(
	"@authz.any('${PermissionCodes.BEDS_VIEW}', '${PermissionCodes.CLINICAL_LABEL_WRIST}', '${PermissionCodes.CLINICAL_LABEL_BED_CARD}')",
)
class LabelPrintController(
	private val labelPrintService: LabelPrintService,
) {
	/** 标签打印病人列表：行字段 = usp_label_print_list 列别名（可现场改过程） */
	@GetMapping("/print-patients")
	fun listPrintPatients(
		@RequestParam(required = false) wardCode: String?,
	): ApiResult<List<Map<String, String>>> =
		ApiResult.ok(labelPrintService.listPrintPatients(SecurityUsers.require(), wardCode))
}
