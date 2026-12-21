package com.ljq.nursing.modules.user.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.modules.lookup.api.dto.PermissionLookupVo
import com.ljq.nursing.modules.lookup.api.dto.RoleLookupVo
import com.ljq.nursing.modules.user.api.dto.CreatePermissionRequest
import com.ljq.nursing.modules.user.api.dto.CreateRoleRequest
import com.ljq.nursing.modules.user.api.dto.PermissionRowVo
import com.ljq.nursing.modules.user.api.dto.RoleVo
import com.ljq.nursing.modules.user.api.dto.UpdatePermissionRequest
import com.ljq.nursing.modules.user.api.dto.UpdateRoleRequest
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.auth.application.LoginUserCache
import com.ljq.nursing.security.PermissionCodes
import com.ljq.nursing.security.PermissionDomains
import com.ljq.nursing.security.ReservedAdmin
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 角色、权限点维护。
 * 权限码改了之后，已发出去的 JWT 不用改：过滤器经 [LoginUserCache] 重新装权限（写后失效缓存）。
 */
@Service
class RbacService(
	private val rbac: RbacJdbcRepository,
	private val loginUserCache: LoginUserCache,
) {
	/* ---------------- 角色 ---------------- */

	fun listRoles(domain: String? = null): List<RoleVo> {
		val filter = normalizeDomainFilter(domain)
		val userCounts = rbac.roleUserCounts()
		val permIds = rbac.rolePermissionIds()
		val permCodes = rbac.permissionCodesByRole()
		return rbac.findAllRoles(filter).map { r ->
			RoleVo(
				id = r.id,
				code = r.code,
				name = r.name,
				domain = r.domain,
				enabled = r.enabled,
				reserved = ReservedAdmin.isReservedRole(r.code, r.reserved),
				sortOrder = r.sortOrder,
				remark = r.remark,
				userCount = (userCounts[r.id] ?: 0).toInt(),
				permissionIds = permIds[r.id].orEmpty(),
				permissionCodes = permCodes[r.id].orEmpty(),
				createTime = r.createTime,
				createName = r.createName,
				updateTime = r.updateTime,
				updateName = r.updateName,
			)
		}
	}

	/** 登录即可：启用角色下拉；可按域过滤（人员挂角色用）。 */
	fun listRoleLookup(domain: String? = null): List<RoleLookupVo> {
		val filter = normalizeDomainFilter(domain)
		val permCodes = rbac.permissionCodesByRole()
		return rbac.findEnabledRoles(filter).map { r ->
			RoleLookupVo(
				id = r.id,
				code = r.code,
				name = r.name,
				domain = r.domain,
				permissionCodes = permCodes[r.id].orEmpty(),
			)
		}
	}

	@Transactional
	fun createRole(request: CreateRoleRequest, operator: LoginUser): Long {
		val code = request.code.trim()
		if (rbac.roleExistsByCode(code)) {
			throw BizException.conflict("角色编码已存在")
		}
		val domain = requireDomain(request.domain)
		return UniqueConflicts.runOrConflict("角色编码已存在") {
			rbac.insertRole(
				code = code,
				name = request.name.trim(),
				domain = domain,
				sortOrder = request.sortOrder,
				remark = request.remark?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun updateRole(id: Long, request: UpdateRoleRequest, operator: LoginUser) {
		requireNotReservedRole(requireRole(id))
		rbac.updateRole(
			id = id,
			name = request.name.trim(),
			sortOrder = request.sortOrder,
			remark = request.remark?.trim()?.ifBlank { null },
			actor = AuditActor.of(operator),
		)
	}

	@Transactional
	fun updateRoleStatus(id: Long, enabled: Int, operator: LoginUser) {
		validateFlag(enabled, "状态不正确")
		requireNotReservedRole(requireRole(id))
		rbac.updateRoleStatus(id, enabled, AuditActor.of(operator))
		loginUserCache.invalidateAll()
	}

	@Transactional
	fun updateRolePermissions(id: Long, permissionIds: List<Long>, operator: LoginUser) {
		val role = requireNotReservedRole(requireRole(id))
		ensurePermissionsExist(permissionIds)
		assertPermissionsMatchRoleDomain(permissionIds, role.domain)
		val finalIds = if (operator.reserved) {
			permissionIds.distinct()
		} else {
			val mine = operator.permissions.toSet()
			val requestedCodes = rbac.permissionCodesByIds(permissionIds).toSet()
			val missing = requestedCodes.filter { it !in mine }
			if (missing.isNotEmpty()) {
				throw BizException.forbidden("不能授予本人没有的权限：${missing.joinToString("、")}")
			}
			// 本人没有的权限点保留原绑定，避免误删
			val codeById = rbac.findAllPermissions().associate { it.id to it.code }
			val existingIds = rbac.rolePermissionIds()[id].orEmpty()
			val preserved = existingIds.filter { pid ->
				val code = codeById[pid]
				code != null && code !in mine
			}
			(preserved + permissionIds).distinct()
		}
		assertPermissionsMatchRoleDomain(finalIds, role.domain)
		rbac.replaceRolePermissions(id, finalIds, AuditActor.of(operator))
		loginUserCache.invalidateAll()
	}

	private fun assertPermissionsMatchRoleDomain(permissionIds: List<Long>, roleDomain: String) {
		if (permissionIds.isEmpty()) return
		val byId = rbac.findAllPermissions().associateBy { it.id }
		for (pid in permissionIds.distinct()) {
			val p = byId[pid] ?: continue
			if (!p.domain.equals(roleDomain, ignoreCase = true)) {
				throw BizException.badRequest("权限 ${p.code} 不属于角色业务域 $roleDomain")
			}
		}
	}

	@Transactional
	fun deleteRole(id: Long) {
		requireNotReservedRole(requireRole(id))
		if (rbac.roleUserCount(id) > 0) {
			throw BizException.conflict("角色已绑定账号，不能删除")
		}
		rbac.deleteRole(id)
	}

	/* ---------------- 权限点 ---------------- */

	fun listPermissions(domain: String? = null): List<PermissionRowVo> {
		val filter = normalizeDomainFilter(domain)
		return rbac.findAllPermissions(filter).map { p ->
			PermissionRowVo(
				id = p.id,
				code = p.code,
				name = p.name,
				domain = p.domain,
				type = p.type,
				parentId = p.parentId,
				path = p.path,
				icon = p.icon,
				sortOrder = p.sortOrder,
				enabled = p.enabled,
				createTime = p.createTime,
				createName = p.createName,
				updateTime = p.updateTime,
				updateName = p.updateName,
			)
		}
	}

	/** 登录即可：启用权限点，给勾选树用。 */
	fun listPermissionLookup(domain: String? = null): List<PermissionLookupVo> {
		val filter = normalizeDomainFilter(domain)
		return rbac.findEnabledPermissions(filter).map { p ->
			PermissionLookupVo(
				id = p.id,
				code = p.code,
				name = p.name,
				domain = p.domain,
				type = p.type,
				parentId = p.parentId,
				path = p.path,
				icon = p.icon,
				sortOrder = p.sortOrder,
			)
		}
	}

	@Transactional
	fun createPermission(request: CreatePermissionRequest, operator: LoginUser): Long {
		val code = request.code.trim()
		if (rbac.permissionExistsByCode(code)) {
			throw BizException.conflict("权限编码已存在")
		}
		val domain = requireDomain(request.domain)
		validateType(request.type)
		validateParent(request.parentId, domain)
		return UniqueConflicts.runOrConflict("权限编码已存在") {
			rbac.insertPermission(
				code = code,
				name = request.name.trim(),
				domain = domain,
				type = request.type,
				parentId = request.parentId,
				path = request.path?.trim()?.ifBlank { null },
				icon = request.icon?.trim()?.ifBlank { null },
				sortOrder = request.sortOrder,
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun updatePermission(id: Long, request: UpdatePermissionRequest, operator: LoginUser) {
		val row = requirePermission(id)
		val domain = requireDomain(request.domain)
		if (row.code in PermissionCodes.ALL && domain != row.domain) {
			throw BizException.forbidden("内置权限点不允许更改业务域")
		}
		validateType(request.type)
		validateParent(request.parentId, domain)
		assertNoCycle(id, request.parentId)
		rbac.updatePermission(
			id = id,
			name = request.name.trim(),
			domain = domain,
			type = request.type,
			parentId = request.parentId,
			path = request.path?.trim()?.ifBlank { null },
			icon = request.icon?.trim()?.ifBlank { null },
			sortOrder = request.sortOrder,
			actor = AuditActor.of(operator),
		)
	}

	/**
	 * 启停权限点（含内置码）。停用不删角色绑定，登录/鉴权只认 enabled=1。
	 */
	@Transactional
	fun updatePermissionStatus(id: Long, enabled: Int, operator: LoginUser) {
		validateFlag(enabled, "状态不正确")
		requirePermission(id)
		rbac.updatePermissionStatus(id, enabled, AuditActor.of(operator))
		loginUserCache.invalidateAll()
	}

	@Transactional
	fun deletePermission(id: Long) {
		val row = requirePermission(id)
		requireNotBuiltInPermission(row)
		if (rbac.countChildren(id) > 0) {
			throw BizException.conflict("存在子权限，不能删除")
		}
		if (rbac.countRoleBindings(id) > 0) {
			throw BizException.conflict("权限已被角色引用，不能删除")
		}
		rbac.deletePermission(id)
	}

	/* ---------------- 校验 ---------------- */

	private fun requireRole(id: Long): RbacJdbcRepository.RoleRow {
		return rbac.findRoleById(id) ?: throw BizException.badRequest("角色不存在")
	}

	/** 内置角色：不允许停用、改权限、删除 */
	private fun requireNotReservedRole(role: RbacJdbcRepository.RoleRow): RbacJdbcRepository.RoleRow {
		if (ReservedAdmin.isReservedRole(role.code, role.reserved)) {
			throw BizException.forbidden("内置角色不允许此操作")
		}
		return role
	}

	private fun requirePermission(id: Long): RbacJdbcRepository.PermRow {
		return rbac.findPermissionById(id) ?: throw BizException.badRequest("权限不存在")
	}

	/** 内置功能码：不允许删除（可停用；停用后绑定保留但不生效） */
	private fun requireNotBuiltInPermission(row: RbacJdbcRepository.PermRow) {
		if (row.code in PermissionCodes.ALL) {
			throw BizException.forbidden("内置权限点不允许删除")
		}
	}

	private fun ensurePermissionsExist(permissionIds: List<Long>) {
		if (permissionIds.isEmpty()) return
		if (rbac.countPermissions(permissionIds) != permissionIds.size.toLong()) {
			throw BizException.badRequest("存在无效权限")
		}
	}

	private fun validateType(type: Int) {
		if (type != 1 && type != 2) {
			throw BizException.badRequest("权限类型不正确")
		}
	}

	private fun requireDomain(raw: String): String {
		return PermissionDomains.normalizeOrNull(raw)
			?: throw BizException.badRequest("业务域不正确，应为 CLINICAL、QC 或 PLAT")
	}

	/** 列表过滤：空则不过滤；非法值直接报错。 */
	private fun normalizeDomainFilter(raw: String?): String? {
		if (raw.isNullOrBlank()) return null
		return requireDomain(raw)
	}

	private fun validateFlag(value: Int, message: String) {
		if (value != 0 && value != 1) {
			throw BizException.badRequest(message)
		}
	}

	private fun validateParent(parentId: Long?, domain: String) {
		if (parentId == null) return
		val parent = rbac.findPermissionById(parentId)
			?: throw BizException.badRequest("父权限不存在")
		if (parent.domain != domain) {
			throw BizException.badRequest("父权限业务域须一致")
		}
	}

	/** 防止树成环：新父级向上追到根，途中不能碰到自己 */
	private fun assertNoCycle(id: Long, parentId: Long?) {
		var p = parentId
		while (p != null) {
			if (p == id) {
				throw BizException.badRequest("父级不能是自己或自己的下级")
			}
			p = rbac.findParentId(p)
		}
	}
}
