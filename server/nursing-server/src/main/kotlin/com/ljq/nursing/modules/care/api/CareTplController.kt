package com.ljq.nursing.modules.care.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.care.api.dto.CareRuleStatusPayload
import com.ljq.nursing.modules.care.api.dto.CareTplItemPayload
import com.ljq.nursing.modules.care.api.dto.CareTplItemRowVo
import com.ljq.nursing.modules.care.api.dto.CareTplPayload
import com.ljq.nursing.modules.care.api.dto.CareTplRowVo
import com.ljq.nursing.modules.care.application.CareTplService
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 护理计划模板与措施维护。规则页下拉读的就是这里的启用模板。 */
@RestController
@RequestMapping("/api/care-tpls")
@PreAuthorize("@authz.allow('${PermissionCodes.PLAT_ACCESS}')")
class CareTplController(
	private val service: CareTplService,
) {
	@GetMapping
	fun list(): ApiResult<List<CareTplRowVo>> = ApiResult.ok(service.list())

	@PostMapping
	fun create(@RequestBody body: CareTplPayload): ApiResult<String> =
		ApiResult.ok(service.create(body, SecurityUsers.require()))

	@PutMapping("/{code}")
	fun update(@PathVariable code: String, @RequestBody body: CareTplPayload): ApiResult<Unit> {
		service.update(code, body, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@PatchMapping("/{code}/status")
	fun status(@PathVariable code: String, @RequestBody body: CareRuleStatusPayload): ApiResult<Unit> {
		service.updateStatus(code, body.enabled, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/{code}")
	fun delete(@PathVariable code: String): ApiResult<Unit> {
		service.delete(code)
		return ApiResult.ok(message = "已删除")
	}

	@GetMapping("/{code}/items")
	fun items(@PathVariable code: String): ApiResult<List<CareTplItemRowVo>> =
		ApiResult.ok(service.listItems(code))

	@PostMapping("/{code}/items")
	fun createItem(@PathVariable code: String, @RequestBody body: CareTplItemPayload): ApiResult<String> =
		ApiResult.ok(service.createItem(code, body, SecurityUsers.require()))

	@PutMapping("/{code}/items/{id}")
	fun updateItem(
		@PathVariable code: String,
		@PathVariable id: String,
		@RequestBody body: CareTplItemPayload,
	): ApiResult<Unit> {
		service.updateItem(code, id, body, SecurityUsers.require())
		return ApiResult.ok(message = "已更新")
	}

	@DeleteMapping("/{code}/items/{id}")
	fun deleteItem(@PathVariable code: String, @PathVariable id: String): ApiResult<Unit> {
		service.deleteItem(code, id)
		return ApiResult.ok(message = "已删除")
	}
}
