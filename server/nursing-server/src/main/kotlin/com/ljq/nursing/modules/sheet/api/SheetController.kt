package com.ljq.nursing.modules.sheet.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.modules.sheet.api.dto.CreateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetConfigVo
import com.ljq.nursing.modules.sheet.api.dto.SheetCodesExistsRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetCodesExistsResult
import com.ljq.nursing.modules.sheet.api.dto.SheetExportRequest
import com.ljq.nursing.modules.sheet.api.dto.SheetImportResult
import com.ljq.nursing.modules.sheet.api.dto.SheetItemOptionVo
import com.ljq.nursing.modules.sheet.api.dto.SheetItemVo
import com.ljq.nursing.modules.sheet.api.dto.SheetSummaryVo
import com.ljq.nursing.modules.sheet.api.dto.SheetTransferPackage
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetRecordCeDocumentRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetRequest
import com.ljq.nursing.modules.sheet.api.dto.UpdateSheetStatusRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemOptionRequest
import com.ljq.nursing.modules.sheet.api.dto.UpsertSheetItemRequest
import com.ljq.nursing.modules.sheet.application.SheetService
import com.ljq.nursing.modules.sheet.application.SheetTransferService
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

/**
 * 文书模板维护（文书 / 字段 / 静态选项；一码一行，无版本）。
 * 只读下拉见 /api/lookups/sheets。
 */
@RestController
@RequestMapping("/api")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class SheetController(
	private val sheetService: SheetService,
	private val sheetTransfer: SheetTransferService,
) {
	@GetMapping("/sheets")
	fun listSummaries(
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
		/** 普通类别码；缺省不限 */
		@RequestParam(required = false) category: String?,
		/** code / name 模糊搜索 */
		@RequestParam(required = false) q: String?,
	): ApiResult<PageResult<SheetSummaryVo>> {
		return ApiResult.ok(sheetService.listSummaries(category, q, PageQuery.of(page, pageSize)))
	}

	/** 填写/预览完整模板（含静态选项）。 */
	@GetMapping("/sheets/{code}/config")
	fun getConfig(@PathVariable code: String): ApiResult<SheetConfigVo> {
		return ApiResult.ok(sheetService.getConfig(code))
	}

	@PostMapping("/sheets")
	fun create(@Valid @RequestBody request: CreateSheetRequest): ApiResult<Unit> {
		sheetService.create(request, SecurityUsers.require())
		return ApiResult.ok(message = "已创建")
	}

	/** 批量探测文书编码是否已存在（导入前改码用）。 */
	@PostMapping("/sheets/codes/exists")
	fun codesExists(@RequestBody request: SheetCodesExistsRequest): ApiResult<SheetCodesExistsResult> {
		return ApiResult.ok(SheetCodesExistsResult(existing = sheetService.findExistingCodes(request.codes)))
	}

	/** 导出文书模板 JSON（不含 option.id / 审计）。 */
	@PostMapping("/sheets/export")
	fun exportTemplates(@RequestBody request: SheetExportRequest): ApiResult<SheetTransferPackage> {
		return ApiResult.ok(sheetTransfer.exportTemplates(request))
	}

	/** 导入文书模板 JSON；code 已存在则跳过，不重复插入（前端应先改码再提交）。 */
	@PostMapping("/sheets/import")
	fun importTemplates(@RequestBody pkg: SheetTransferPackage): ApiResult<SheetImportResult> {
		return ApiResult.ok(sheetTransfer.importTemplates(pkg, SecurityUsers.require()))
	}

	@PutMapping("/sheets/{code}")
	fun update(
		@PathVariable code: String,
		@Valid @RequestBody request: UpdateSheetRequest,
	): ApiResult<Unit> {
		sheetService.update(code, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PutMapping("/sheets/{code}/ce-document")
	fun updateCeDocument(
		@PathVariable code: String,
		@RequestBody request: UpdateSheetCeDocumentRequest,
	): ApiResult<Unit> {
		sheetService.updateCeDocument(code, request, SecurityUsers.require())
		return ApiResult.ok(message = "版式已保存")
	}

	@PutMapping("/sheets/{code}/record-ce-document")
	fun updateRecordCeDocument(
		@PathVariable code: String,
		@RequestBody request: UpdateSheetRecordCeDocumentRequest,
	): ApiResult<Unit> {
		sheetService.updateRecordCeDocument(code, request, SecurityUsers.require())
		return ApiResult.ok(message = "记录预览版式已保存")
	}

	@PatchMapping("/sheets/{code}/status")
	fun updateStatus(
		@PathVariable code: String,
		@RequestBody request: UpdateSheetStatusRequest,
	): ApiResult<Unit> {
		sheetService.updateStatus(code, request.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/sheets/{code}")
	fun delete(@PathVariable code: String): ApiResult<Unit> {
		sheetService.delete(code)
		return ApiResult.ok(message = "已删除")
	}

	@GetMapping("/sheets/{code}/items")
	fun listItems(
		@PathVariable code: String,
		@RequestParam(required = false) page: Int?,
		@RequestParam(required = false) pageSize: Int?,
	): ApiResult<PageResult<SheetItemVo>> {
		return ApiResult.ok(sheetService.listItems(code, PageQuery.of(page, pageSize)))
	}

	@PostMapping("/sheets/{code}/items")
	fun createItem(
		@PathVariable code: String,
		@Valid @RequestBody request: UpsertSheetItemRequest,
	): ApiResult<Unit> {
		sheetService.createItem(code, request, SecurityUsers.require())
		return ApiResult.ok(message = "已创建")
	}

	@PutMapping("/sheets/{code}/items/{itemCode}")
	fun updateItem(
		@PathVariable code: String,
		@PathVariable itemCode: String,
		@Valid @RequestBody request: UpsertSheetItemRequest,
	): ApiResult<Unit> {
		sheetService.updateItem(code, itemCode, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/sheets/{code}/items/{itemCode}")
	fun deleteItem(
		@PathVariable code: String,
		@PathVariable itemCode: String,
	): ApiResult<Unit> {
		sheetService.deleteItem(code, itemCode)
		return ApiResult.ok(message = "已删除")
	}

	@GetMapping("/sheets/{code}/items/{itemCode}/options")
	fun listOptions(
		@PathVariable code: String,
		@PathVariable itemCode: String,
	): ApiResult<List<SheetItemOptionVo>> {
		return ApiResult.ok(sheetService.listOptions(code, itemCode))
	}

	@PostMapping("/sheets/{code}/items/{itemCode}/options")
	fun createOption(
		@PathVariable code: String,
		@PathVariable itemCode: String,
		@Valid @RequestBody request: UpsertSheetItemOptionRequest,
	): ApiResult<Long> {
		return ApiResult.ok(sheetService.createOption(code, itemCode, request, SecurityUsers.require()))
	}

	@PutMapping("/sheet-options/{id}")
	fun updateOption(
		@PathVariable id: Long,
		@Valid @RequestBody request: UpsertSheetItemOptionRequest,
	): ApiResult<Unit> {
		sheetService.updateOption(id, request, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/sheet-options/{id}")
	fun deleteOption(@PathVariable id: Long): ApiResult<Unit> {
		sheetService.deleteOption(id)
		return ApiResult.ok(message = "已删除")
	}
}
