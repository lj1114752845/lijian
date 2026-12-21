package com.ljq.nursing.modules.medteam.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.modules.bed.application.WardScope
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.medteam.api.dto.CreateMedTeamRequest
import com.ljq.nursing.modules.medteam.api.dto.MedTeamMemberVo
import com.ljq.nursing.modules.medteam.api.dto.MedTeamVo
import com.ljq.nursing.modules.medteam.api.dto.ReplaceMedTeamMembersRequest
import com.ljq.nursing.modules.medteam.api.dto.UpdateMedTeamRequest
import com.ljq.nursing.modules.medteam.infra.MedTeamJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MedTeamService(
	private val teams: MedTeamJdbcRepository,
	private val wardScope: WardScope,
	private val users: UserJdbcRepository,
) {
	fun list(user: LoginUser, wardCode: String?): List<MedTeamVo> {
		val allowed = allowedWards(user)
		if (allowed.isEmpty() && !user.dataScope.all) return emptyList()
		val filter = wardCode?.trim()?.takeIf { it.isNotEmpty() }
		val wards = if (filter == null) {
			allowed
		} else {
			val hit = allowed.firstOrNull {
				it.code.equals(filter, ignoreCase = true) || it.hisCode.equals(filter, ignoreCase = true)
			} ?: throw BizException.forbidden("无权查看该病区医疗组")
			listOf(hit)
		}
		val codes = wards.flatMap { listOfNotNull(it.code, it.hisCode?.takeIf { c -> c.isNotBlank() }) }.distinct()
		val rows = teams.findByWardCodes(codes)
		val counts = teams.memberCounts(rows.map { it.id })
		val nameByCode = wards.associateBy(
			{ it.hisCode?.takeIf { c -> c.isNotBlank() } ?: it.code },
			{ it.name },
		) + wards.associate { it.code to it.name }
		return rows.map { r ->
			r.toVo(
				wardName = nameByCode[r.wardCode],
				memberCount = counts[r.id] ?: 0,
			)
		}
	}

	fun listMembers(user: LoginUser, teamId: Long): List<MedTeamMemberVo> {
		val team = requireTeam(teamId)
		requireWardAccess(user, team.wardCode)
		return teams.findMembers(teamId).map {
			MedTeamMemberVo(id = it.id, userId = it.userId, empNo = it.empNo, name = it.name)
		}
	}

	@Transactional
	fun create(user: LoginUser, req: CreateMedTeamRequest): Long {
		val ward = requireWardAccess(user, req.wardCode.trim())
		val code = req.code.trim()
		if (teams.existsByCode(code)) throw BizException.conflict("医疗组编码已存在")
		val enabled = if (req.enabled == 0) 0 else 1
		val wardKey = ward.hisCode?.takeIf { it.isNotBlank() } ?: ward.code
		return UniqueConflicts.runOrConflict("医疗组编码已存在") {
			teams.insert(
				code = code,
				name = req.name.trim(),
				wardCode = wardKey,
				remark = req.remark?.trim()?.ifBlank { null },
				enabled = enabled,
				actor = AuditActor.of(user),
			)
		}
	}

	@Transactional
	fun update(user: LoginUser, id: Long, req: UpdateMedTeamRequest) {
		val team = requireTeam(id)
		requireWardAccess(user, team.wardCode)
		teams.update(
			id = id,
			name = req.name.trim(),
			remark = req.remark?.trim()?.ifBlank { null },
			actor = AuditActor.of(user),
		)
	}

	@Transactional
	fun updateStatus(user: LoginUser, id: Long, enabled: Int) {
		if (enabled != 0 && enabled != 1) throw BizException.badRequest("状态不正确")
		val team = requireTeam(id)
		requireWardAccess(user, team.wardCode)
		teams.updateStatus(id, enabled, AuditActor.of(user))
	}

	@Transactional
	fun delete(user: LoginUser, id: Long) {
		val team = requireTeam(id)
		requireWardAccess(user, team.wardCode)
		teams.delete(id)
	}

	@Transactional
	fun replaceMembers(user: LoginUser, teamId: Long, req: ReplaceMedTeamMembersRequest) {
		val team = requireTeam(teamId)
		val ward = requireWardAccess(user, team.wardCode)
		val ids = req.userIds.distinct()
		if (ids.isEmpty()) {
			teams.replaceMembers(teamId, ids, AuditActor.of(user))
			return
		}
		val byId = users.findByIds(ids).associateBy { it.id }
		val scopesByUser = teams.userScopeCodesByUserIds(ids)
		val wardCode = ward.code.uppercase()
		val wardHis = ward.hisCode?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
		for (uid in ids) {
			val u = byId[uid] ?: throw BizException.badRequest("账号不存在：$uid")
			if (u.status != 1) throw BizException.badRequest("账号已停用：${u.empNo}")
			val scopes = scopesByUser[uid].orEmpty().map { it.uppercase() }.toSet()
			if (scopes.isEmpty()) {
				throw BizException.badRequest("账号未配置病区范围，不能加入医疗组")
			}
			val ok = wardCode in scopes || (wardHis != null && wardHis in scopes)
			if (!ok) {
				throw BizException.badRequest("只能拉入本病区范围内的医护人员")
			}
		}
		teams.replaceMembers(teamId, ids, AuditActor.of(user))
	}

	private fun requireTeam(id: Long): MedTeamJdbcRepository.TeamRow {
		return teams.findById(id) ?: throw BizException.badRequest("医疗组不存在")
	}

	private fun requireWardAccess(user: LoginUser, wardCodeRaw: String): BedJdbcRepository.WardRow =
		wardScope.requireWardAccess(user, wardCodeRaw, "医疗组")

	private fun allowedWards(user: LoginUser): List<BedJdbcRepository.WardRow> = wardScope.allowedWards(user)

	private fun MedTeamJdbcRepository.TeamRow.toVo(wardName: String?, memberCount: Int) = MedTeamVo(
		id = id,
		code = code,
		name = name,
		wardCode = wardCode,
		wardName = wardName,
		enabled = enabled,
		remark = remark,
		memberCount = memberCount,
		createTime = createTime,
		createName = createName,
		updateTime = updateTime,
		updateName = updateName,
	)
}
