package com.ljq.nursing.modules.user.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.modules.auth.infra.RefreshTokenJdbcRepository
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.lookup.api.dto.UserLookupVo
import com.ljq.nursing.modules.user.api.dto.CreateUserRequest
import com.ljq.nursing.modules.user.api.dto.UpdateUserProfileRequest
import com.ljq.nursing.modules.user.api.dto.UserRowVo
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.AccountRealms
import com.ljq.nursing.security.DefaultAccountPassword
import com.ljq.nursing.modules.auth.application.LoginUserCache
import com.ljq.nursing.security.ReservedAdmin
import com.ljq.nursing.security.web.LoginUser
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 分端人员维护：按 account_realm 隔离列表与写操作。
 * 非超管：只能维护本人关联科室/病区下的账号；只能授予本人已有的权限（通过角色）；
 * 角色须与账号归属同域。
 */
@Service
class UserService(
	private val users: UserJdbcRepository,
	private val depts: DeptJdbcRepository,
	private val rbac: RbacJdbcRepository,
	private val passwordEncoder: PasswordEncoder,
	private val refreshTokens: RefreshTokenJdbcRepository,
	private val loginUserCache: LoginUserCache,
) {
	fun list(
		accountRealm: String,
		deptId: Long? = null,
		wardId: Long? = null,
		name: String? = null,
		pageQuery: PageQuery,
		operator: LoginUser,
		noWardScope: Boolean = false,
		roleId: Long? = null,
	): PageResult<UserRowVo> {
		val realm = requireManageableRealm(accountRealm, operator)
		val manageable = expandManageableDeptIds(operator, realm)
		// 质控/平台：不按病区筛；护理才认科室/病区（且无「无病区」筛选项由前端去掉）
		val filterByWard = realm == AccountRealms.CLINICAL
		val effDeptId = if (filterByWard && !noWardScope) deptId else null
		val effWardId = if (filterByWard && !noWardScope) wardId else null
		val effNoWard = if (filterByWard) noWardScope else false
		val total = users.countAll(
			deptId = if (effNoWard) null else effDeptId,
			wardId = if (effNoWard) null else effWardId,
			name = name,
			accountRealm = realm,
			manageableDeptIds = manageable,
			noWardScope = effNoWard,
			roleId = roleId,
		)
		if (total == 0L) return PageResult.empty(pageQuery)
		val rows = users.findAll(
			deptId = if (effNoWard) null else effDeptId,
			wardId = if (effNoWard) null else effWardId,
			name = name,
			accountRealm = realm,
			manageableDeptIds = manageable,
			noWardScope = effNoWard,
			roleId = roleId,
			offset = pageQuery.offset,
			limit = pageQuery.pageSize,
		)
		val ids = rows.map { it.id }
		val roleMap = users.roleCodesByUserIds(ids)
		val scopeMap = users.scopeCodesByUserIds(ids)
		val deptByCode = depts.findEnabled().associateBy { it.code }
		val list = rows.map { row ->
			row.toVo(
				roles = roleMap[row.id].orEmpty(),
				scopeCodes = scopeMap[row.id].orEmpty(),
				deptByCode = deptByCode,
			)
		}
		return PageResult.of(list, total, pageQuery)
	}

	/**
	 * 登录即可：启用账号下拉，不含密码。
	 * @param wardCode 非空时仅返回该病区护理账号。
	 */
	fun listLookup(wardCode: String? = null): List<UserLookupVo> {
		val code = wardCode?.trim()?.ifBlank { null }
		val rows = (if (code == null) users.findEnabled() else users.findEnabledByWardCode(code))
			.distinctBy { it.id }
		val rolePairs = users.roleCodeNamePairsByUserIds(rows.map { it.id })
		return rows.map { row ->
			val pairs = rolePairs[row.id].orEmpty()
			UserLookupVo(
				id = row.id,
				empNo = row.empNo,
				name = row.name,
				defaultDeptId = row.defaultDeptId,
				roles = pairs.map { it.second },
				roleCodes = pairs.map { it.first },
			)
		}
	}

	/** 工号是否启用且属于指定病区（措施责任人校验）。 */
	fun empBelongsToWard(empNo: String, wardCode: String): Boolean {
		return users.empIntersectsWardCode(empNo, wardCode)
	}

	@Transactional
	fun create(request: CreateUserRequest, operator: LoginUser): Long {
		val realm = requireManageableRealm(request.accountRealm, operator)
		val empNo = request.empNo.trim()
		if (users.existsByEmpNo(empNo)) {
			throw BizException.conflict("工号已存在")
		}
		ensureRolesExist(request.roleIds)
		assertNotReservedRoles(request.roleIds)
		assertRolesMatchRealm(request.roleIds, realm)
		assertCanGrantRoles(request.roleIds, operator)
		val defaultId: Long?
		if (realm == AccountRealms.CLINICAL) {
			val wardId = request.defaultDeptId
				?: throw BizException.badRequest("护理人员必须关联病区")
			ensureWardExists(wardId)
			assertDeptIdsAssignable(listOf(wardId), operator, realm)
			defaultId = wardId
		} else {
			// 质控/平台：不关联科室、病区
			defaultId = null
		}
		val actor = AuditActor.of(operator)
		return UniqueConflicts.runOrConflict("工号已存在") {
			val id = users.insert(
				empNo = empNo,
				name = request.name.trim(),
				passwordHash = passwordEncoder.encode(DefaultAccountPassword.of(empNo))!!,
				accountRealm = realm,
				defaultDeptId = defaultId,
				createdAt = actor.at,
				createdBy = actor.empNo,
				createdByName = actor.name,
			)
			users.replaceRoles(id, request.roleIds, actor)
			if (realm == AccountRealms.CLINICAL) {
				replaceScopesByDeptIds(id, listOf(defaultId!!), actor)
			} else {
				users.replaceScopes(id, emptyList(), actor)
			}
			id
		}
	}

	@Transactional
	fun updateStatus(id: Long, status: Int, operator: LoginUser) {
		if (status != 0 && status != 1) {
			throw BizException.badRequest("状态不正确")
		}
		val row = requireRow(id)
		assertCanManageUser(row, operator)
		if (ReservedAdmin.isReserved(row.empNo, row.reserved)) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		users.updateStatus(id, status, Instant.now(), operator.empNo, operator.name)
		loginUserCache.invalidate(id)
	}

	@Transactional
	fun updateRoles(id: Long, roleIds: List<Long>, operator: LoginUser) {
		if (id == operator.id) {
			throw BizException.forbidden("不能修改本人权限，请由他人代为调整")
		}
		val row = requireRow(id)
		assertCanManageUser(row, operator)
		if (ReservedAdmin.isReserved(row.empNo, row.reserved)) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		ensureRolesExist(roleIds)
		assertNotReservedRoles(roleIds)
		assertRolesMatchRealm(roleIds, row.accountRealm)
		val finalRoleIds = if (operator.reserved) {
			roleIds.distinct()
		} else {
			val mine = operator.permissions.toSet()
			val codesByRole = rbac.permissionCodesByRole()
			val canGrantIds = roleIds.toSet() + users.findRoleIdsByUser(id).toSet()
			val grantable = canGrantIds.filter { rid ->
				codesByRole[rid].orEmpty().all { code -> code in mine }
			}.toSet()
			val existing = users.findRoleIdsByUser(id)
			val illegal = roleIds.filter { it !in grantable && it !in existing }
			if (illegal.isNotEmpty()) {
				throw BizException.forbidden("不能授予本人没有的权限对应的角色")
			}
			val preserved = existing.filter { it !in grantable }
			val granted = roleIds.filter { it in grantable }
			(preserved + granted).distinct()
		}
		val actor = AuditActor.of(operator)
		users.replaceRoles(id, finalRoleIds, actor)
		users.touchUpdated(id, actor)
		loginUserCache.invalidate(id)
	}

	/**
	 * 管理员将指定账号密码重置为「工号@0315」（不校验旧密）。
	 * 内置超管不可重置；成功后作废该用户全部 refresh。
	 */
	@Transactional
	fun resetPassword(id: Long, operator: LoginUser) {
		val row = requireRow(id)
		assertCanManageUser(row, operator)
		if (ReservedAdmin.isReserved(row.empNo, row.reserved)) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		val actor = AuditActor.of(operator)
		users.updatePasswordHash(id, passwordEncoder.encode(DefaultAccountPassword.of(row.empNo))!!, actor)
		refreshTokens.revokeAllForUser(id, actor)
	}

	/**
	 * 维护账户基础信息。
	 * 护理：scopeDeptIds 必含至少一个病区（WARD），defaultDeptId 须在其中。
	 * 质控/平台：不关联科室、病区（default 与 scope 一律清空）。
	 */
	@Transactional
	fun updateProfile(id: Long, request: UpdateUserProfileRequest, operator: LoginUser): UserRowVo {
		val row = requireRow(id)
		assertCanManageUser(row, operator)
		if (ReservedAdmin.isReserved(row.empNo, row.reserved)) {
			throw BizException.forbidden("内置超管账户信息不允许修改")
		}
		val name = request.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请输入姓名")

		val requestedScopeIds = request.scopeDeptIds.distinct()
		val defaultId: Long?
		// 07a-H3：非超管仅能改本人可管病区，目标账号在他人病区的关联须保留（preserved），
		// 不得用过滤后的提交集整体覆盖（与 updateRoles 的 preserved 同模式）。
		val finalScopeIds: List<Long>
		if (row.accountRealm == AccountRealms.CLINICAL) {
			if (requestedScopeIds.isEmpty()) {
				throw BizException.badRequest("护理人员必须关联至少一个病区")
			}
			requestedScopeIds.forEach { ensureWardExists(it) }
			assertDeptIdsAssignable(requestedScopeIds, operator, row.accountRealm)
			val manageable = expandManageableDeptIds(operator, row.accountRealm)
			finalScopeIds = if (manageable == null) {
				requestedScopeIds
			} else {
				val deptByCode = depts.findEnabled().associateBy { it.code }
				val existingIds = users.scopeCodesByUserIds(listOf(id))[id].orEmpty()
					.mapNotNull { deptByCode[it]?.id }
				val preserved = existingIds.filter { it !in manageable }
				(preserved + requestedScopeIds).distinct()
			}
			var def = request.defaultDeptId
			if (def != null) {
				ensureWardExists(def)
				if (def !in finalScopeIds) {
					throw BizException.badRequest("默认病区须在已关联的病区中")
				}
				assertDeptIdsAssignable(listOf(def), operator, row.accountRealm)
			} else {
				def = finalScopeIds.first()
			}
			defaultId = def
		} else {
			finalScopeIds = emptyList()
			defaultId = null
		}

		val actor = AuditActor.of(operator)
		users.updateProfile(id, name, defaultId, actor)
		if (row.accountRealm == AccountRealms.CLINICAL) {
			replaceScopesByDeptIds(id, finalScopeIds, actor)
		} else {
			users.replaceScopes(id, emptyList(), actor)
		}
		loginUserCache.invalidate(id)

		val roleMap = users.roleCodesByUser()
		val scopeMap = users.scopeCodesByUser()
		val deptByCode = depts.findEnabled().associateBy { it.code }
		return requireRow(id).toVo(
			roles = roleMap[id].orEmpty(),
			scopeCodes = scopeMap[id].orEmpty(),
			deptByCode = deptByCode,
		)
	}

	private fun replaceScopesByDeptIds(userId: Long, deptIds: List<Long>, actor: AuditActor) {
		if (deptIds.isEmpty()) {
			users.replaceScopes(userId, emptyList(), actor)
			return
		}
		val scopes = deptIds.map { id ->
			val dept = depts.findById(id) ?: throw BizException.badRequest("病区不存在")
			if (!dept.type.equals("WARD", ignoreCase = true)) {
				throw BizException.badRequest("数据范围只能选择病区，不能选择科室：${dept.name}")
			}
			"WARD" to dept.code
		}
		users.replaceScopes(userId, scopes, actor)
	}

	private fun requireRow(id: Long): UserJdbcRepository.UserRow {
		return users.findById(id) ?: throw BizException.badRequest("账号不存在")
	}

	private fun requireManageableRealm(raw: String?, operator: LoginUser): String {
		val realm = AccountRealms.normalizeOrNull(raw)
			?: throw BizException.badRequest("账号归属无效")
		if (operator.reserved) return realm
		val need = AccountRealms.managePermission(realm)
		if (!operator.hasPermission(need)) {
			throw BizException.forbidden("无权维护该归属的账号")
		}
		return realm
	}

	private fun ensureRolesExist(roleIds: List<Long>) {
		if (roleIds.isEmpty()) return
		if (users.countRoles(roleIds) != roleIds.size.toLong()) {
			throw BizException.badRequest("存在无效角色")
		}
	}

	private fun assertRolesMatchRealm(roleIds: List<Long>, accountRealm: String) {
		if (roleIds.isEmpty()) return
		for (roleId in roleIds.distinct()) {
			val role = rbac.findRoleById(roleId) ?: continue
			if (!role.domain.equals(accountRealm, ignoreCase = true)) {
				throw BizException.badRequest("角色 ${role.code} 不属于账号归属 $accountRealm")
			}
		}
	}

	/** 账号维护不允许绑定内置 ADMIN 角色（超管能力走 reserved 账号，不靠角色挂载） */
	private fun assertNotReservedRoles(roleIds: List<Long>) {
		if (roleIds.isEmpty()) return
		for (roleId in roleIds.distinct()) {
			val role = rbac.findRoleById(roleId) ?: continue
			if (ReservedAdmin.isReservedRole(role.code, role.reserved)) {
				throw BizException.forbidden("不允许绑定系统管理员角色")
			}
		}
	}

	private fun ensureDeptExists(deptId: Long?) {
		if (deptId == null) return
		if (depts.findById(deptId) == null) {
			throw BizException.badRequest("科室不存在")
		}
	}

	private fun ensureWardExists(deptId: Long) {
		val row = depts.findById(deptId) ?: throw BizException.badRequest("病区不存在")
		if (!row.type.equals("WARD", ignoreCase = true)) {
			throw BizException.badRequest("数据范围只能选择病区")
		}
	}

	/**
	 * 护理归属：仅本人关联的病区（WARD）可看可改；质控/平台与 reserved/all 不限制。
	 * null = 不限制；empty = 无病区可管。
	 */
	private fun expandManageableDeptIds(operator: LoginUser, realm: String): Set<Long>? {
		if (realm != AccountRealms.CLINICAL) return null
		if (operator.reserved || operator.dataScope.all) return null
		val wardCodes = operator.dataScope.wards.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
		if (wardCodes.isEmpty()) return emptySet()
		val all = depts.findEnabled()
		val byCode = all.associateBy { it.code }
		val ids = LinkedHashSet<Long>()
		for (code in wardCodes) {
			val d = byCode[code] ?: continue
			if (!d.type.equals("WARD", ignoreCase = true)) continue
			ids.add(d.id)
		}
		return ids
	}

	private fun assertCanManageUser(row: UserJdbcRepository.UserRow, operator: LoginUser) {
		requireManageableRealm(row.accountRealm, operator)
		val allowed = expandManageableDeptIds(operator, row.accountRealm) ?: return
		if (allowed.isEmpty() || !users.userIntersectsDeptIds(row.id, allowed)) {
			throw BizException.forbidden("只能维护本人关联病区下的账号")
		}
	}

	private fun assertDeptIdsAssignable(deptIds: List<Long>, operator: LoginUser, realm: String) {
		if (deptIds.isEmpty()) return
		val allowed = expandManageableDeptIds(operator, realm) ?: return
		if (allowed.isEmpty() || deptIds.any { it !in allowed }) {
			throw BizException.forbidden("只能关联本人所属病区")
		}
	}

	private fun assertCanGrantRoles(roleIds: List<Long>, operator: LoginUser) {
		if (operator.reserved || roleIds.isEmpty()) return
		val mine = operator.permissions.toSet()
		val codesByRole = rbac.permissionCodesByRole()
		for (roleId in roleIds) {
			val codes = codesByRole[roleId].orEmpty()
			val missing = codes.filter { it !in mine }
			if (missing.isNotEmpty()) {
				throw BizException.forbidden("不能授予本人没有的权限：${missing.joinToString("、")}")
			}
		}
	}

	private fun UserJdbcRepository.UserRow.toVo(
		roles: List<String>,
		scopeCodes: List<String>,
		deptByCode: Map<String, DeptJdbcRepository.DeptRow>,
	): UserRowVo {
		val scopeDepts = scopeCodes.mapNotNull { deptByCode[it] }
		return UserRowVo(
			id = id,
			empNo = empNo,
			name = name,
			status = status,
			reserved = ReservedAdmin.isReserved(empNo, reserved),
			accountRealm = accountRealm,
			defaultDeptId = defaultDeptId,
			defaultDeptName = defaultDeptName,
			scopeDeptIds = scopeDepts.map { it.id },
			scopeDeptNames = scopeDepts.map { it.name },
			lastLoginTime = lastLoginTime,
			roles = roles,
			source = source,
			createTime = createTime,
			createName = createName,
			updateTime = updateTime,
			updateName = updateName,
		)
	}
}
