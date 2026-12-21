package com.ljq.nursing.modules.qc.application.check

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.qc.api.dto.QcChecklistItemVo
import com.ljq.nursing.modules.qc.api.dto.QcChecklistVo
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistItemRequest
import com.ljq.nursing.modules.qc.api.dto.SaveQcChecklistRequest
import com.ljq.nursing.modules.qc.domain.QcChecklistItemRole
import com.ljq.nursing.modules.qc.domain.QcChecklistMode
import com.ljq.nursing.modules.qc.infra.QcChecklistJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class QcChecklistService(
	private val checklistRepo: QcChecklistJdbcRepository,
	private val objectMapper: ObjectMapper,
) {
	fun listChecklists(enabledOnly: Boolean?): List<QcChecklistVo> {
		val rows = checklistRepo.list(enabledOnly)
		if (rows.isEmpty()) return emptyList()
		val itemCounts = checklistRepo.countItemsByChecklistIds(rows.map { it.id })
		return rows.map { toChecklistVo(it, includeItems = false, itemCount = itemCounts[it.id] ?: 0) }
	}

	fun getChecklist(id: Long): QcChecklistVo {
		val row = checklistRepo.findById(id) ?: throw BizException.badRequest("检查表不存在")
		return toChecklistVo(row, includeItems = true)
	}

	@Transactional
	fun createChecklist(user: LoginUser, request: SaveQcChecklistRequest): Long {
		val mode = requireMode(request.mode)
		val code = request.code.trim().uppercase()
		val name = request.name.trim()
		if (code.isEmpty() || name.isEmpty()) throw BizException.badRequest("编码与名称不能为空")
		if (checklistRepo.findByCode(code) != null) throw BizException.conflict("检查表编码已存在")
		if (request.items.isEmpty()) throw BizException.badRequest("请至少添加一条检查条目")
		assertItemRoles(mode, request.items)
		val actor = AuditActor.of(user)
		val id = checklistRepo.insert(
			code = code,
			name = name,
			mode = mode.code,
			standardRef = request.standardRef?.trim()?.ifBlank { null },
			description = request.description?.trim()?.ifBlank { null },
			enabled = request.enabled,
			actor = actor,
		)
		replaceItems(id, mode, request, actor)
		return id
	}

	@Transactional
	fun updateChecklist(user: LoginUser, id: Long, request: SaveQcChecklistRequest) {
		val existing = checklistRepo.findById(id) ?: throw BizException.badRequest("检查表不存在")
		val mode = requireMode(request.mode)
		val code = request.code.trim().uppercase()
		val name = request.name.trim()
		if (code.isEmpty() || name.isEmpty()) throw BizException.badRequest("编码与名称不能为空")
		val other = checklistRepo.findByCode(code)
		if (other != null && other.id != id) throw BizException.conflict("检查表编码已存在")
		if (request.items.isEmpty()) throw BizException.badRequest("请至少保留一条检查条目")
		assertItemRoles(mode, request.items)
		val actor = AuditActor.of(user)
		checklistRepo.update(
			id = id,
			code = code,
			name = name,
			mode = mode.code,
			standardRef = request.standardRef?.trim()?.ifBlank { null },
			description = request.description?.trim()?.ifBlank { null },
			enabled = request.enabled,
			actor = actor,
		)
		val inUse = checklistRepo.countPlansUsing(existing.id) > 0
		if (inUse) {
			val current = checklistRepo.listItems(id)
			val reqIds = request.items.mapNotNull { it.id }.toSet()
			if (current.any { it.id !in reqIds } || request.items.any { it.id == null }) {
				throw BizException.conflict("检查表已被计划引用，不可增删条目；可停用后新建")
			}
			val currentIds = current.map { it.id }.toSet()
			for (item in request.items) {
				val itemId = item.id ?: continue
				// 归属校验：请求中的条目必须属于本检查表，防跨表改写
				if (itemId !in currentIds) {
					throw BizException.badRequest("检查条目不属于该检查表")
				}
				val content = item.content.trim()
				if (content.isEmpty()) throw BizException.badRequest("条目内容不能为空")
				val max = item.maxScore.coerceIn(0, 100)
				val role = resolveItemRole(mode, item)
				val evidenceJson = QcCheckEvidence.encodeEvidenceReqs(item.evidenceReqs, objectMapper)
				checklistRepo.updateItem(
					itemId, content, role.code, max, item.required, evidenceJson, item.sortOrder, actor,
				)
			}
		} else {
			replaceItems(id, mode, request, actor)
		}
	}

	@Transactional
	fun deleteChecklist(user: LoginUser, id: Long) {
		checklistRepo.findById(id) ?: throw BizException.badRequest("检查表不存在")
		if (checklistRepo.countPlansUsing(id) > 0) {
			throw BizException.conflict("检查表已被计划引用，请停用而非删除")
		}
		checklistRepo.deleteById(id)
	}

	private fun replaceItems(
		checklistId: Long,
		mode: QcChecklistMode,
		request: SaveQcChecklistRequest,
		actor: AuditActor,
	) {
		val keep = mutableListOf<Long>()
		request.items.forEachIndexed { idx, item ->
			val content = item.content.trim()
			if (content.isEmpty()) throw BizException.badRequest("条目内容不能为空")
			val max = item.maxScore.coerceIn(0, 100)
			val sort = if (item.sortOrder != 0) item.sortOrder else (idx + 1) * 10
			val role = resolveItemRole(mode, item)
			val evidenceJson = QcCheckEvidence.encodeEvidenceReqs(item.evidenceReqs, objectMapper)
			val id = item.id
			if (id != null) {
				val existing = checklistRepo.findItemById(id)
					?: throw BizException.badRequest("检查条目不存在")
				if (existing.checklistId != checklistId) {
					throw BizException.badRequest("检查条目不属于该检查表")
				}
				checklistRepo.updateItem(id, content, role.code, max, item.required, evidenceJson, sort, actor)
				keep += id
			} else {
				keep += checklistRepo.insertItem(
					checklistId, content, role.code, max, item.required, evidenceJson, sort, actor,
				)
			}
		}
		checklistRepo.deleteItemsNotIn(checklistId, keep)
	}

	private fun toChecklistVo(
		row: QcChecklistJdbcRepository.ChecklistRow,
		includeItems: Boolean,
		itemCount: Int = 0,
	): QcChecklistVo {
		val mode = QcChecklistMode.fromCode(row.mode)
		val items = if (includeItems) {
			checklistRepo.listItems(row.id).map { toItemVo(it) }
		} else {
			null
		}
		return QcChecklistVo(
			id = row.id,
			code = row.code,
			name = row.name,
			mode = row.mode,
			modeLabel = mode?.label ?: row.mode,
			standardRef = row.standardRef,
			description = row.description,
			enabled = row.enabled,
			itemCount = items?.size ?: itemCount,
			items = items,
			createTime = QcCheckDates.formatInstant(row.createTime),
			updateTime = QcCheckDates.formatInstant(row.updateTime),
		)
	}

	private fun toItemVo(it: QcChecklistJdbcRepository.ItemRow): QcChecklistItemVo {
		val role = QcChecklistItemRole.fromCode(it.itemRole)
		return QcChecklistItemVo(
			id = it.id,
			checklistId = it.checklistId,
			content = it.content,
			itemRole = it.itemRole,
			itemRoleLabel = role?.label ?: it.itemRole,
			maxScore = it.maxScore,
			required = it.required,
			evidenceReqs = QcCheckEvidence.parseEvidenceReqs(it.evidenceReqs, objectMapper),
			sortOrder = it.sortOrder,
		)
	}

	private fun requireMode(raw: String): QcChecklistMode {
		return QcChecklistMode.fromCode(raw) ?: throw BizException.badRequest("检查模式不正确")
	}

	private fun assertItemRoles(mode: QcChecklistMode, items: List<SaveQcChecklistItemRequest>) {
		when (mode) {
			QcChecklistMode.MIXED -> {
				val roles = items.map { resolveItemRole(mode, it) }.toSet()
				if (roles.size < 2) {
					throw BizException.badRequest("「检查与自查」须同时包含检查项与自查项")
				}
			}
			else -> Unit
		}
		for (item in items) {
			if (item.evidenceReqs.isEmpty()) continue
			val any = item.evidenceReqs.any {
				it.requireNote || it.requirePhoto || it.requireVideo || it.requireFile
			}
			if (!any) throw BizException.badRequest("证据至少勾选一项（说明/拍照/视频/附件）")
		}
	}

	private fun resolveItemRole(mode: QcChecklistMode, item: SaveQcChecklistItemRequest): QcChecklistItemRole {
		return when (mode) {
			QcChecklistMode.INSPECT -> QcChecklistItemRole.INSPECT
			QcChecklistMode.SELF -> QcChecklistItemRole.SELF
			QcChecklistMode.MIXED -> {
				val raw = item.itemRole?.trim()?.ifBlank { null }
					?: throw BizException.badRequest("混合模式下每条须标记检查项或自查项")
				QcChecklistItemRole.fromCode(raw)
					?: throw BizException.badRequest("条目角色不正确")
			}
		}
	}
}