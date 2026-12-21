package com.ljq.nursing.modules.lookup.api

import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.modules.dept.api.dto.DeptLookupVo
import com.ljq.nursing.modules.dept.application.DeptService
import com.ljq.nursing.modules.lookup.api.dto.PermissionLookupVo
import com.ljq.nursing.modules.lookup.api.dto.RoleLookupVo
import com.ljq.nursing.modules.lookup.api.dto.SheetCePageVo
import com.ljq.nursing.modules.lookup.api.dto.UserLookupVo
import com.ljq.nursing.modules.metadata.api.dto.MetadataLookupVo
import com.ljq.nursing.modules.metadata.application.MetadataService
import com.ljq.nursing.modules.sheet.api.dto.SheetConfigVo
import com.ljq.nursing.modules.sheet.api.dto.SheetFrequentVo
import com.ljq.nursing.modules.sheet.api.dto.SheetLookupVo
import com.ljq.nursing.modules.sheet.application.SheetCePageMeta
import com.ljq.nursing.modules.sheet.application.SheetService
import com.ljq.nursing.modules.qc.application.AdverseFishboneConfig
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import com.ljq.nursing.modules.user.application.RbacService
import com.ljq.nursing.modules.user.application.UserService
import com.ljq.nursing.modules.vital.api.dto.VitalDayItemVo
import com.ljq.nursing.modules.vital.api.dto.VitalSignItemVo
import com.ljq.nursing.modules.vital.application.VitalService
import com.ljq.nursing.modules.bedlayout.api.dto.BedCardLayoutVo
import com.ljq.nursing.modules.bedlayout.application.BedCardLayoutService
import com.ljq.nursing.security.web.SecurityUsers
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 登录后即可访问的只读字典（数据维护类查询统一放这里）。
 * 增删改仍走各自维护接口，需要对应 manage 权限。
 * 病人文书填写记录仍走 `/api/sheet-assessments`（按 clinical:assess / clinical:records 等鉴权）。
 */
@RestController
@RequestMapping("/api/lookups")
@PreAuthorize("isAuthenticated()")
class LookupController(
	private val deptService: DeptService,
	private val userService: UserService,
	private val rbacService: RbacService,
	private val sheetService: SheetService,
	private val metadataService: MetadataService,
	private val sysConfig: SysConfigService,
	private val vitalService: VitalService,
	private val bedCardLayoutService: BedCardLayoutService,
) {
	@GetMapping("/depts")
	fun depts(): ApiResult<List<DeptLookupVo>> {
		return ApiResult.ok(deptService.listLookup())
	}

	/** 可选 wardCode：仅返回该病区范围内启用账号（不含超管）。 */
	@GetMapping("/users")
	fun users(@RequestParam(required = false) wardCode: String?): ApiResult<List<UserLookupVo>> {
		return ApiResult.ok(userService.listLookup(wardCode))
	}

	@GetMapping("/roles")
	fun roles(@RequestParam(required = false) domain: String?): ApiResult<List<RoleLookupVo>> {
		return ApiResult.ok(rbacService.listRoleLookup(domain))
	}

	/** 可选 domain=CLINICAL|QC|PLAT；不传返回全部启用权限点。 */
	@GetMapping("/permissions")
	fun permissions(@RequestParam(required = false) domain: String?): ApiResult<List<PermissionLookupVo>> {
		return ApiResult.ok(rbacService.listPermissionLookup(domain))
	}

	/** 可选 scope=ASSESS|RECORD（按 record_visible/assess_hidden 过滤）；空=全部启用模板。 */
	@GetMapping("/sheets")
	fun sheets(@RequestParam(required = false) scope: String?): ApiResult<List<SheetLookupVo>> {
		return ApiResult.ok(sheetService.listLookup(scope))
	}

	/** 当前护士个人常用文书（评估目录顶部「常用」；默认 Top8）。 */
	@GetMapping("/sheets/frequent")
	fun sheetsFrequent(
		@RequestParam(required = false, defaultValue = "8") limit: Int,
	): ApiResult<List<SheetFrequentVo>> {
		return ApiResult.ok(sheetService.listFrequent(SecurityUsers.require(), limit))
	}

	/** 当前启用文书完整配置（填写端新建用；内部解析启用版，路径不带 version）。 */
	@GetMapping("/sheets/{code}/config")
	fun sheetConfig(@PathVariable code: String): ApiResult<SheetConfigVo> {
		return ApiResult.ok(sheetService.getEnabledConfig(code))
	}

	/** 可选 category 过滤；仅返回启用项。 */
	@GetMapping("/metadata")
	fun metadata(@RequestParam(required = false) category: String?): ApiResult<List<MetadataLookupVo>> {
		return ApiResult.ok(metadataService.listLookup(category))
	}

	/** 文书 CE 纸张参数（页边距等，来自系统配置 SHEET.*）。 */
	@GetMapping("/sheet-ce-page")
	fun sheetCePage(): ApiResult<SheetCePageVo> =
		ApiResult.ok(SheetCePageVo(margins = SheetCePageMeta.pageMargins(sysConfig)))

	/**
	 * 质控检查执行人可选角色（QC.CHECK_ASSIGNEE_ROLES）。
	 * 空列表=不按角色限制；有值则下拉仅保留命中角色，顺序即排序。
	 */
	@GetMapping("/qc-check-assignee-roles")
	fun qcCheckAssigneeRoles(): ApiResult<List<String>> {
		val raw = sysConfig.getString(SysConfigGroups.QC, SysConfigKeys.CHECK_ASSIGNEE_ROLES, "")
		return ApiResult.ok(AdverseFishboneConfig.parseRoleCodes(raw))
	}

	/**
	 * 高危加码措施责任人可选角色（QC.RISK_ASSIGNEE_ROLES）。
	 * 空列表=不按角色限制；有值则下拉仅保留命中角色，顺序即排序。
	 */
	@GetMapping("/qc-risk-assignee-roles")
	fun qcRiskAssigneeRoles(): ApiResult<List<String>> {
		val raw = sysConfig.getString(SysConfigGroups.QC, SysConfigKeys.RISK_ASSIGNEE_ROLES, "")
		return ApiResult.ok(AdverseFishboneConfig.parseRoleCodes(raw))
	}

	/** 体温单日项目录（启用项）；病人体征读写仍走 /api/vitals。 */
	@GetMapping("/vital-day-items")
	fun vitalDayItems(): ApiResult<List<VitalDayItemVo>> {
		return ApiResult.ok(vitalService.listDayItems())
	}

	/** 体温单时点体征目录（启用项：图内+扩充）；病人体征读写仍走 /api/vitals。 */
	@GetMapping("/vital-sign-items")
	fun vitalSignItems(): ApiResult<List<VitalSignItemVo>> {
		return ApiResult.ok(vitalService.listSignItems())
	}

	/** 有效 UI 布局（床位卡/体温单/标签等）；写操作仍走 bed-card-layouts 且需平台权。 */
	@GetMapping("/ui-layouts")
	fun uiLayouts(
		@RequestParam(required = false) wardCode: String?,
		@RequestParam(required = false, defaultValue = "false") exact: Boolean,
		@RequestParam(required = false, defaultValue = "BED_CARD") layoutType: String,
		@RequestParam(required = false) code: String?,
	): ApiResult<BedCardLayoutVo?> {
		val c = code?.trim().orEmpty()
		val vo = when {
			c.isNotEmpty() && exact -> {
				val scope = if (wardCode.isNullOrBlank()) "GLOBAL" else "WARD"
				bedCardLayoutService.getByCode(layoutType, scope, wardCode, c)
			}
			c.isNotEmpty() -> {
				val ward = wardCode?.trim().orEmpty()
				if (ward.isNotEmpty()) {
					bedCardLayoutService.getByCode(layoutType, "WARD", ward, c)
						?: bedCardLayoutService.getByCode(layoutType, "GLOBAL", null, c)
				} else {
					bedCardLayoutService.getByCode(layoutType, "GLOBAL", null, c)
				}
			}
			exact -> bedCardLayoutService.getExact(wardCode, layoutType)
			else -> bedCardLayoutService.getEffective(wardCode, layoutType)
		}
		return ApiResult.ok(vo)
	}
}
