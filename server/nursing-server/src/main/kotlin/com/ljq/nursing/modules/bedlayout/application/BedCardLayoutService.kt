package com.ljq.nursing.modules.bedlayout.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bedlayout.domain.UiLayoutCodes
import com.ljq.nursing.modules.bedlayout.domain.UiLayoutTypes
import com.ljq.nursing.modules.bedlayout.api.dto.BedCardLayoutVo
import com.ljq.nursing.modules.bedlayout.api.dto.SaveBedCardLayoutRequest
import com.ljq.nursing.modules.bedlayout.api.dto.SetDefaultLayoutRequest
import com.ljq.nursing.modules.bedlayout.infra.BedCardLayoutJdbcRepository
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BedCardLayoutService(
	private val layouts: BedCardLayoutJdbcRepository,
) {
	/**
	 * 展示用：有 wardCode 时优先该病区默认布局，否则全院默认；都没有返回 null（前端用程序内置）。
	 */
	fun getEffective(wardCode: String?, layoutType: String = UiLayoutTypes.BED_CARD): BedCardLayoutVo? {
		val type = normalizeLayoutType(layoutType)
		val ward = wardCode?.trim().orEmpty()
		if (ward.isNotEmpty()) {
			resolveDefault(type, "WARD", ward)?.let { return it.toVo() }
		}
		return resolveDefault(type, "GLOBAL", "")?.toVo()
	}

	/**
	 * 编辑页精确查询：不回退。
	 * - 有 code → 该 scope 下按 code
	 * - 无 code → 该 scope 下默认布局
	 */
	fun getExact(
		wardCode: String?,
		layoutType: String = UiLayoutTypes.BED_CARD,
		code: String? = null,
	): BedCardLayoutVo? {
		val type = normalizeLayoutType(layoutType)
		val ward = wardCode?.trim().orEmpty()
		val scope = if (ward.isEmpty()) "GLOBAL" else "WARD"
		val wardKey = if (scope == "GLOBAL") "" else ward
		val c = code?.trim().orEmpty()
		return if (c.isNotEmpty()) {
			layouts.find(type, scope, wardKey, c)?.toVo()
		} else {
			resolveDefault(type, scope, wardKey)?.toVo()
		}
	}

	fun getByCode(
		layoutType: String,
		scope: String,
		wardCode: String?,
		code: String,
	): BedCardLayoutVo? {
		val type = normalizeLayoutType(layoutType)
		val sc = normalizeScope(scope)
		val ward = wardForScope(sc, wardCode)
		val c = normalizeCode(code)
		return layouts.find(type, sc, ward, c)?.toVo()
	}

	/** 某 layoutType 下全部配置（含 GLOBAL + 各病区 + 多 code）。 */
	fun list(layoutType: String = UiLayoutTypes.BED_CARD): List<BedCardLayoutVo> {
		val type = normalizeLayoutType(layoutType)
		return layouts.listByType(type).map { it.toVo() }
	}

	@Transactional
	fun save(user: LoginUser, req: SaveBedCardLayoutRequest): BedCardLayoutVo {
		requireWrite(user, req.layoutType)
		val type = normalizeLayoutType(req.layoutType)
		val scope = normalizeScope(req.scope)
		val json = req.layoutJson.trim().ifBlank { throw BizException.badRequest("layoutJson 不能为空") }
		val ward = wardForScope(scope, req.wardCode)
		val code = normalizeCode(req.code)
		val existingDefault = layouts.findDefault(type, scope, ward)
		val wantDefault = when {
			req.isDefault == true -> true
			req.isDefault == false -> false
			existingDefault == null -> true
			existingDefault.code == code -> true
			else -> false
		}
		if (wantDefault) {
			layouts.clearDefault(type, scope, ward)
		}
		val row = layouts.upsert(
			layoutType = type,
			code = code,
			scope = scope,
			wardCode = ward,
			name = req.name?.trim()?.ifBlank { null },
			isDefault = wantDefault,
			layoutJson = json,
			actor = AuditActor.of(user),
		)
		return row.toVo()
	}

	@Transactional
	fun setDefault(user: LoginUser, req: SetDefaultLayoutRequest): BedCardLayoutVo {
		requireWrite(user, req.layoutType)
		val type = normalizeLayoutType(req.layoutType)
		val scope = normalizeScope(req.scope)
		val ward = wardForScope(scope, req.wardCode)
		val code = normalizeCode(req.code)
		layouts.find(type, scope, ward, code)
			?: throw BizException.badRequest("布局配置不存在")
		layouts.clearDefault(type, scope, ward)
		layouts.markDefault(type, scope, ward, code)
		return layouts.find(type, scope, ward, code)?.toVo()
			?: throw BizException.badRequest("布局配置不存在")
	}

	/**
	 * 删除精确配置（须 code）。
	 * 若删的是默认且同范围还有其它套，将 code 字典序第一套升为默认。
	 */
	@Transactional
	fun delete(user: LoginUser, layoutType: String, scope: String, wardCode: String?, code: String?): Boolean {
		requireWrite(user, layoutType)
		val type = normalizeLayoutType(layoutType)
		val sc = normalizeScope(scope)
		val ward = wardForScope(sc, wardCode)
		val c = normalizeCode(code)
		val existing = layouts.find(type, sc, ward, c)
			?: throw BizException.badRequest("布局配置不存在")
		val n = layouts.delete(type, sc, ward, c)
		if (n <= 0) throw BizException.badRequest("布局配置不存在")
		if (existing.isDefault) {
			val rest = layouts.listByType(type).filter { it.scope == sc && it.wardCode == ward }
			rest.minByOrNull { it.code }?.let {
				layouts.markDefault(type, sc, ward, it.code)
			}
		}
		return true
	}

	private fun resolveDefault(layoutType: String, scope: String, wardCode: String) =
		layouts.findDefault(layoutType, scope, wardCode)
			?: layouts.find(layoutType, scope, wardCode, UiLayoutCodes.DEFAULT)

	private fun requireWrite(user: LoginUser, layoutTypeRaw: String?) {
		if (user.reserved) return
		val type = normalizeLayoutType(layoutTypeRaw)
		val perms = user.permissions.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
		if (PermissionCodes.PLAT_ACCESS in perms) return
		if (type == UiLayoutTypes.QC_HOME && PermissionCodes.QC_HOME_EDIT in perms) return
		throw BizException.forbidden("无看板编辑权限")
	}

	private fun normalizeLayoutType(raw: String?): String {
		val type = raw?.trim()?.uppercase().orEmpty().ifBlank { UiLayoutTypes.BED_CARD }
		if (type !in UiLayoutTypes.ALL) {
			throw BizException.badRequest("layoutType 须为 ${UiLayoutTypes.ALL.joinToString(" / ")}")
		}
		return type
	}

	private fun normalizeScope(raw: String?): String {
		val scope = raw?.trim()?.uppercase().orEmpty().ifBlank { "GLOBAL" }
		if (scope != "GLOBAL" && scope != "WARD") throw BizException.badRequest("scope 须为 GLOBAL 或 WARD")
		return scope
	}

	private fun wardForScope(scope: String, wardCode: String?): String =
		if (scope == "GLOBAL") {
			""
		} else {
			wardCode?.trim().orEmpty().ifBlank { throw BizException.badRequest("WARD 布局须传 wardCode") }
		}

	private fun normalizeCode(raw: String?): String {
		val code = raw?.trim().orEmpty().ifBlank { UiLayoutCodes.DEFAULT }
		if (code.length > 64) throw BizException.badRequest("code 过长")
		return code
	}

	private fun BedCardLayoutJdbcRepository.LayoutRow.toVo() = BedCardLayoutVo(
		id = id,
		layoutType = layoutType,
		code = code,
		scope = scope,
		wardCode = wardCode.ifBlank { null },
		name = name,
		isDefault = isDefault,
		layoutJson = layoutJson,
		version = version,
	)
}
