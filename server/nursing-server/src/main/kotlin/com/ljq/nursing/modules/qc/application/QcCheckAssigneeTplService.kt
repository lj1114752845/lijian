package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.QcCheckAssigneeTplItemVo
import com.ljq.nursing.modules.qc.api.dto.QcCheckAssigneeTplVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckAssigneeTplItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcCheckAssigneeTplRequest
import com.ljq.nursing.modules.qc.infra.QcCheckAssigneeTplJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Service
class QcCheckAssigneeTplService(
	private val repo: QcCheckAssigneeTplJdbcRepository,
	private val depts: DeptJdbcRepository,
) {
	private val dateTimeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
		.withZone(ZoneId.of("Asia/Shanghai"))

	fun list(): List<QcCheckAssigneeTplVo> {
		return repo.list().map { toVo(it, includeItems = false) }
	}

	fun get(id: Long): QcCheckAssigneeTplVo {
		val row = repo.findById(id) ?: throw BizException.badRequest("模板不存在")
		return toVo(row, includeItems = true)
	}

	@Transactional
	fun create(user: LoginUser, request: SaveQcCheckAssigneeTplRequest): Long {
		val name = request.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请填写模板名称")
		if (repo.findByName(name) != null) throw BizException.conflict("模板名称已存在")
		val items = resolveItems(request.items)
		val actor = AuditActor.of(user)
		val id = repo.insert(name, request.remark?.trim()?.ifBlank { null }, actor)
		replaceItems(id, items, actor)
		return id
	}

	@Transactional
	fun update(user: LoginUser, id: Long, request: SaveQcCheckAssigneeTplRequest) {
		val row = repo.findById(id) ?: throw BizException.badRequest("模板不存在")
		val name = request.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请填写模板名称")
		val other = repo.findByName(name)
		if (other != null && other.id != row.id) throw BizException.conflict("模板名称已存在")
		val items = resolveItems(request.items)
		val actor = AuditActor.of(user)
		repo.updateMeta(id, name, request.remark?.trim()?.ifBlank { null }, actor)
		replaceItems(id, items, actor)
	}

	@Transactional
	fun delete(user: LoginUser, id: Long) {
		repo.findById(id) ?: throw BizException.badRequest("模板不存在")
		repo.deleteById(id)
	}

	private data class ResolvedItem(
		val wardCode: String,
		val assigneeEmpNo: String,
		val assigneeName: String,
		val sortOrder: Int,
	)

	private fun resolveItems(raw: List<SaveQcCheckAssigneeTplItemRequest>): List<ResolvedItem> {
		val seen = linkedSetOf<String>()
		val out = mutableListOf<ResolvedItem>()
		raw.forEachIndexed { index, item ->
			val ward = item.wardCode.trim().uppercase()
			val emp = item.assigneeEmpNo.trim()
			val name = item.assigneeName.trim()
			if (ward.isEmpty()) throw BizException.badRequest("病区不能为空")
			if (emp.isEmpty() || name.isEmpty()) {
				throw BizException.badRequest("请为每个病区指定执行人")
			}
			val wardRow = depts.findByCode(ward)
				?: throw BizException.badRequest("病区不存在：$ward")
			if (!wardRow.type.equals("WARD", ignoreCase = true)) {
				throw BizException.badRequest("须选择病区：$ward")
			}
			if (wardRow.enabled != 1) throw BizException.badRequest("病区已停用：$ward")
			if (!seen.add(ward)) throw BizException.badRequest("病区重复：$ward")
			out += ResolvedItem(
				wardCode = ward,
				assigneeEmpNo = emp,
				assigneeName = name,
				sortOrder = if (item.sortOrder != 0) item.sortOrder else (index + 1) * 10,
			)
		}
		if (out.isEmpty()) throw BizException.badRequest("请至少添加一个病区执行人")
		return out
	}

	private fun replaceItems(tplId: Long, items: List<ResolvedItem>, actor: AuditActor) {
		repo.deleteItems(tplId)
		for (item in items) {
			repo.insertItem(
				tplId = tplId,
				wardCode = item.wardCode,
				assigneeEmpNo = item.assigneeEmpNo,
				assigneeName = item.assigneeName,
				sortOrder = item.sortOrder,
				actor = actor,
			)
		}
	}

	private fun toVo(row: QcCheckAssigneeTplJdbcRepository.TplRow, includeItems: Boolean): QcCheckAssigneeTplVo {
		val items = if (includeItems) {
			val cache = mutableMapOf<String, String?>()
			repo.listItems(row.id).map { i ->
				QcCheckAssigneeTplItemVo(
					wardCode = i.wardCode,
					wardName = resolveDeptName(i.wardCode, cache),
					assigneeEmpNo = i.assigneeEmpNo,
					assigneeName = i.assigneeName,
					sortOrder = i.sortOrder,
				)
			}
		} else {
			emptyList()
		}
		return QcCheckAssigneeTplVo(
			id = row.id,
			name = row.name,
			remark = row.remark,
			itemCount = if (includeItems) items.size else repo.countItems(row.id),
			items = items,
			createTime = formatInstant(row.createTime),
			updateTime = formatInstant(row.updateTime),
		)
	}

	private fun resolveDeptName(code: String?, cache: MutableMap<String, String?>): String? {
		val c = code?.trim()?.ifBlank { null } ?: return null
		return cache.getOrPut(c.uppercase()) { depts.findByCode(c)?.name }
	}

	private fun formatInstant(value: Instant?): String? {
		return value?.let { dateTimeFmt.format(it) }
	}
}
