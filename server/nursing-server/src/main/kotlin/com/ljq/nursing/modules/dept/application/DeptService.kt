package com.ljq.nursing.modules.dept.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.exception.UniqueConflicts
import com.ljq.nursing.modules.dept.api.dto.CreateDeptRequest
import com.ljq.nursing.modules.dept.api.dto.DeptLookupVo
import com.ljq.nursing.modules.dept.api.dto.DeptVo
import com.ljq.nursing.modules.dept.api.dto.UpdateDeptRequest
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 科室树：DEPT 科室 / WARD 病区；删科室前要没有下级、没有人挂在这。 */
@Service
class DeptService(
	private val depts: DeptJdbcRepository,
) {
	fun list(): List<DeptVo> {
		val userCounts = depts.userCounts()
		return depts.findAll().map { d ->
			DeptVo(
				id = d.id,
				code = d.code,
				hisCode = d.hisCode,
				name = d.name,
				type = d.type,
				parentId = d.parentId,
				enabled = d.enabled,
				sortOrder = d.sortOrder,
				remark = d.remark,
				userCount = (userCounts[d.id] ?: 0).toInt(),
				source = d.source,
				createTime = d.createTime,
				createName = d.createName,
				updateTime = d.updateTime,
				updateName = d.updateName,
			)
		}
	}

	/** 登录即可调用的下拉数据：只返回启用项，不含人数等维护字段。 */
	fun listLookup(): List<DeptLookupVo> {
		return depts.findEnabled().map { d ->
			DeptLookupVo(
				id = d.id,
				code = d.code,
				name = d.name,
				type = d.type,
				parentId = d.parentId,
			)
		}
	}

	@Transactional
	fun create(request: CreateDeptRequest, operator: LoginUser): Long {
		val code = request.code.trim()
		if (depts.existsByCode(code)) {
			throw BizException.conflict("科室编码已存在")
		}
		val hisCode = request.hisCode?.trim()?.ifBlank { null }
		if (hisCode != null && depts.existsByHisCode(hisCode, excludeId = null)) {
			throw BizException.conflict("HIS 编码已存在")
		}
		val type = validateType(request.type)
		val parentId = validateParent(request.parentId, type)
		return UniqueConflicts.runOrConflict("科室编码或 HIS 编码已存在") {
			depts.insert(
				code = code,
				hisCode = hisCode,
				name = request.name.trim(),
				type = type,
				parentId = parentId,
				sortOrder = request.sortOrder,
				remark = request.remark?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun update(id: Long, request: UpdateDeptRequest, operator: LoginUser) {
		val row = requireDept(id)
		val hisCode = request.hisCode?.trim()?.ifBlank { null }
		if (hisCode != null && depts.existsByHisCode(hisCode, excludeId = id)) {
			throw BizException.conflict("HIS 编码已存在")
		}
		val parentId = validateParent(request.parentId, row.type)
		assertNoCycle(id, parentId)
		UniqueConflicts.runOrConflict("HIS 编码已存在") {
			depts.update(
				id = id,
				hisCode = hisCode,
				name = request.name.trim(),
				parentId = parentId,
				sortOrder = request.sortOrder,
				remark = request.remark?.trim()?.ifBlank { null },
				actor = AuditActor.of(operator),
			)
		}
	}

	@Transactional
	fun updateStatus(id: Long, enabled: Int, operator: LoginUser) {
		if (enabled != 0 && enabled != 1) {
			throw BizException.badRequest("状态不正确")
		}
		requireDept(id)
		depts.updateStatus(id, enabled, AuditActor.of(operator))
	}

	@Transactional
	fun delete(id: Long) {
		val row = requireDept(id)
		if (depts.countChildren(id) > 0) {
			throw BizException.conflict("存在下级科室/病区，不能删除")
		}
		if (depts.userCounts()[id] ?: 0 > 0) {
			throw BizException.conflict("已有账号默认科室设为此处，不能删除")
		}
		if (depts.countScopeRefs(row.code) > 0) {
			throw BizException.conflict("已被数据范围引用，不能删除")
		}
		val businessKeys = listOfNotNull(row.code, row.hisCode?.takeIf { it.isNotBlank() }).distinct()
		if (depts.countBusinessRefs(row.type, businessKeys) > 0) {
			throw BizException.conflict("仍有就诊/交班/医疗组等业务数据引用，请先停用，不能删除")
		}
		depts.delete(id)
	}

	/* ---------------- 校验 ---------------- */

	private fun requireDept(id: Long): DeptJdbcRepository.DeptRow {
		return depts.findById(id) ?: throw BizException.badRequest("科室不存在")
	}

	private fun validateType(type: String): String {
		if (type != "DEPT" && type != "WARD") {
			throw BizException.badRequest("科室类型不正确")
		}
		return type
	}

	/** 病区必须挂科室；科室不允许有上级 */
	private fun validateParent(parentId: Long?, type: String): Long? {
		if (type == "DEPT") {
			if (parentId != null) {
				throw BizException.badRequest("科室不允许选择上级科室")
			}
			return null
		}
		if (parentId == null) {
			throw BizException.badRequest("病区必须选择上级科室")
		}
		val parent = depts.findById(parentId) ?: throw BizException.badRequest("上级科室不存在")
		if (parent.type != "DEPT") {
			throw BizException.badRequest("上级只能是科室（DEPT）")
		}
		return parentId
	}

	/** 防止树成环：新父级向上追到根，途中不能碰到自己 */
	private fun assertNoCycle(id: Long, parentId: Long?) {
		var p = parentId
		while (p != null) {
			if (p == id) {
				throw BizException.badRequest("上级不能是自己或自己的下级")
			}
			p = depts.findParentId(p)
		}
	}
}
