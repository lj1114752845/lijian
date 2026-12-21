package com.ljq.nursing.modules.user.infra

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.modules.user.infra.account.UserAccountJdbcRepository
import com.ljq.nursing.modules.user.infra.his.UserHisSyncJdbcRepository
import com.ljq.nursing.modules.user.infra.rbac.UserRbacJdbcRepository
import org.springframework.stereotype.Repository
import java.time.Instant

/** 账号、HIS 同步、角色与数据范围仓储门面。 */
@Repository
class UserJdbcRepository(
	private val accounts: UserAccountJdbcRepository,
	private val hisSync: UserHisSyncJdbcRepository,
	private val rbac: UserRbacJdbcRepository,
) {
	data class UserRow(
		val id: Long,
		val empNo: String,
		val name: String,
		val status: Int,
		val reserved: Int,
		val accountRealm: String,
		val defaultDeptId: Long?,
		val defaultDeptName: String?,
		val lastLoginTime: Instant?,
		val createTime: Instant?,
		val createName: String?,
		val updateTime: Instant?,
		val updateName: String?,
		/** LOCAL 手工 / HIS 同步 */
		val source: String = "LOCAL",
	)

	data class HisInsert(
		val empNo: String,
		val name: String,
		val passwordHash: String,
		val defaultDeptId: Long?,
		val phone: String?,
		val jobTitle: String?,
		val status: Int,
	)

	data class HisProfileUpdate(
		val id: Long,
		val empNo: String,
		val name: String,
		val defaultDeptId: Long?,
		val phone: String?,
		val jobTitle: String?,
		val status: Int,
	)

	fun findAll(
		deptId: Long? = null,
		wardId: Long? = null,
		name: String? = null,
		accountRealm: String? = null,
		/** 操作人可管科室/病区 id；null=不限制；empty=无人可见 */
		manageableDeptIds: Set<Long>? = null,
		/** true=仅无 WARD 范围关联的账号 */
		noWardScope: Boolean = false,
		roleId: Long? = null,
		offset: Int? = null,
		limit: Int? = null,
	): List<UserRow> = accounts.findAll(
		deptId,
		wardId,
		name,
		accountRealm,
		manageableDeptIds,
		noWardScope,
		roleId,
		offset,
		limit,
	)

	fun countAll(
		deptId: Long? = null,
		wardId: Long? = null,
		name: String? = null,
		accountRealm: String? = null,
		manageableDeptIds: Set<Long>? = null,
		noWardScope: Boolean = false,
		roleId: Long? = null,
	): Long = accounts.countAll(deptId, wardId, name, accountRealm, manageableDeptIds, noWardScope, roleId)

	/** 目标账号是否落在可管科室/病区集合内 */
	fun userIntersectsDeptIds(userId: Long, deptIds: Set<Long>): Boolean =
		accounts.userIntersectsDeptIds(userId, deptIds)

	/** 下拉用：只查启用账号；默认仅护理归属（临床指派）。 */
	fun findEnabled(accountRealm: String? = "CLINICAL"): List<UserRow> = accounts.findEnabled(accountRealm)

	/**
	 * 下拉：启用且属于指定病区的账号（护理归属）。
	 * 口径：默认科室=该病区，或明确挂了该病区的 WARD 范围。
	 * 不含「仅挂上级科室 DEPT」的账号（否则同科室其它病区同名职工会混进本病区）。
	 * 不含 reserved 超管。
	 */
	fun findEnabledByWardCode(wardCode: String): List<UserRow> = accounts.findEnabledByWardCode(wardCode)

	/** 启用账号是否属于指定病区（与 [findEnabledByWardCode] 同口径）。 */
	fun empIntersectsWardCode(empNo: String, wardCode: String): Boolean =
		accounts.empIntersectsWardCode(empNo, wardCode)

	fun findById(id: Long): UserRow? = accounts.findById(id)

	/** 批量按 id 查用户；空入参直接空表，避免非法 IN ()。 */
	fun findByIds(ids: Collection<Long>): List<UserRow> = accounts.findByIds(ids)

	fun findByEmpNo(empNo: String): UserRow? = accounts.findByEmpNo(empNo)

	/** HIS 职工批量预查；空入参不执行 SQL。 */
	fun findByEmpNos(empNos: Collection<String>): List<UserRow> = accounts.findByEmpNos(empNos)

	fun existsByEmpNo(empNo: String): Boolean = accounts.existsByEmpNo(empNo)

	fun insert(
		empNo: String,
		name: String,
		passwordHash: String,
		accountRealm: String,
		defaultDeptId: Long?,
		createdAt: Instant,
		createdBy: String,
		createdByName: String,
	): Long = accounts.insert(empNo, name, passwordHash, accountRealm, defaultDeptId, createdAt, createdBy, createdByName)

	fun insertHis(
		empNo: String,
		name: String,
		passwordHash: String,
		defaultDeptId: Long?,
		phone: String?,
		jobTitle: String?,
		status: Int,
		actor: AuditActor,
	): Long = hisSync.insertHis(empNo, name, passwordHash, defaultDeptId, phone, jobTitle, status, actor)

	fun updateHisProfile(
		id: Long,
		name: String,
		defaultDeptId: Long?,
		phone: String?,
		jobTitle: String?,
		status: Int,
		actor: AuditActor,
	) = hisSync.updateHisProfile(id, name, defaultDeptId, phone, jobTitle, status, actor)

	/**
	 * HIS 职工批量 upsert，返回工号（大写）→用户 id。
	 * 更新与插入分开批处理：更新分支绝不读写 password_hash，避免覆盖已改密码。
	 */
	fun upsertHis(
		inserts: Collection<HisInsert>,
		updates: Collection<HisProfileUpdate>,
		actor: AuditActor,
	): Map<String, Long> = hisSync.upsertHis(inserts, updates, actor)

	fun disableHisMissing(keepEmpNos: Collection<String>, actor: AuditActor): Int =
		hisSync.disableHisMissing(keepEmpNos, actor)

	fun updateStatus(id: Long, status: Int, at: Instant, by: String, byName: String) =
		accounts.updateStatus(id, status, at, by, byName)

	fun updateProfile(id: Long, name: String, defaultDeptId: Long?, actor: AuditActor) =
		accounts.updateProfile(id, name, defaultDeptId, actor)

	/** 覆盖数据范围；空列表表示清空 */
	fun replaceScopes(userId: Long, scopes: List<Pair<String, String>>, actor: AuditActor) =
		rbac.replaceScopes(userId, scopes, actor)

	/** HIS 同步批量替换目标账号的病区范围；未传入的账号保持原范围。 */
	fun replaceWardScopesBatch(wardCodeByUser: Map<Long, String>, actor: AuditActor) =
		rbac.replaceWardScopesBatch(wardCodeByUser, actor)

	/** 全部用户 → 数据范围 code 列表 */
	fun scopeCodesByUser(): Map<Long, List<String>> = rbac.scopeCodesByUser()

	fun scopeCodesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> = rbac.scopeCodesByUserIds(userIds)

	fun replaceRoles(userId: Long, roleIds: List<Long>, actor: AuditActor) = rbac.replaceRoles(userId, roleIds, actor)

	/** HIS 同步批量替换目标账号的单一角色；未传入的账号保持原角色。 */
	fun replaceRolesBatch(roleByUser: Map<Long, Long>, actor: AuditActor) =
		rbac.replaceRolesBatch(roleByUser, actor)

	fun findRoleIdsByUser(userId: Long): List<Long> = rbac.findRoleIdsByUser(userId)

	fun touchUpdated(id: Long, actor: AuditActor) = accounts.touchUpdated(id, actor)

	fun updatePasswordHash(userId: Long, passwordHash: String, actor: AuditActor) =
		accounts.updatePasswordHash(userId, passwordHash, actor)

	fun countRoles(roleIds: List<Long>): Long = rbac.countRoles(roleIds)

	/** 全部用户 → 角色编码（仅启用角色） */
	fun roleCodesByUser(): Map<Long, List<String>> = rbac.roleCodesByUser()

	fun roleCodesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> = rbac.roleCodesByUserIds(userIds)

	/** 用户 → 启用角色名称（下拉展示）。 */
	fun roleNamesByUserIds(userIds: Collection<Long>?): Map<Long, List<String>> = rbac.roleNamesByUserIds(userIds)

	/** 用户 → (角色编码, 角色名称)，顺序与角色 sort_order 一致；编码与名称一一对应。 */
	fun roleCodeNamePairsByUserIds(userIds: Collection<Long>?): Map<Long, List<Pair<String, String>>> =
		rbac.roleCodeNamePairsByUserIds(userIds)
}
