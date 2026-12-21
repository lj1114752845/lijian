package com.ljq.nursing.modules.care.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.common.id.TimeOrderedUuid
import com.ljq.nursing.modules.care.api.dto.CareEvidenceReqItemVo
import com.ljq.nursing.modules.care.api.dto.CareScanStepVo
import com.ljq.nursing.modules.care.api.dto.CareTplItemPayload
import com.ljq.nursing.modules.care.api.dto.CareTplItemRowVo
import com.ljq.nursing.modules.care.api.dto.CareTplPayload
import com.ljq.nursing.modules.care.api.dto.CareTplRowVo
import com.ljq.nursing.modules.care.infra.CareTplJdbcRepository
import com.ljq.nursing.modules.qc.api.dto.AdverseEvidenceReqItem
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class CareTplService(
	private val repo: CareTplJdbcRepository,
	private val riskTags: CareRiskTagCatalog,
	private val objectMapper: ObjectMapper,
) {
	fun list(): List<CareTplRowVo> = repo.listTpls().map { it.toVo() }

	fun create(payload: CareTplPayload, operator: LoginUser): String {
		val row = payload.toRow(requireCode(payload.code))
		if (repo.findTpl(row.code) != null) throw BizException.badRequest("模板编码已存在")
		repo.insertTpl(row, AuditActor.of(operator))
		return row.code
	}

	fun update(code: String, payload: CareTplPayload, operator: LoginUser) {
		if (repo.findTpl(code) == null) throw BizException.badRequest("模板不存在")
		repo.updateTpl(payload.toRow(code), AuditActor.of(operator))
	}

	fun updateStatus(code: String, enabled: Int, operator: LoginUser) {
		if (enabled !in 0..1) throw BizException.badRequest("enabled 须为 0 或 1")
		if (repo.findTpl(code) == null) throw BizException.badRequest("模板不存在")
		repo.updateTplStatus(code, enabled, AuditActor.of(operator))
	}

	fun delete(code: String) {
		if (repo.findTpl(code) == null) throw BizException.badRequest("模板不存在")
		if (repo.countPlans(code) > 0) {
			throw BizException.badRequest("已有病人计划使用该模板，不能删除。可改为停用。")
		}
		repo.deleteItemsByTpl(code)
		repo.deleteTpl(code)
	}

	fun listItems(tplCode: String): List<CareTplItemRowVo> {
		if (repo.findTpl(tplCode) == null) throw BizException.badRequest("模板不存在")
		return repo.listItems(tplCode).map { it.toVo() }
	}

	fun createItem(tplCode: String, payload: CareTplItemPayload, operator: LoginUser): String {
		if (repo.findTpl(tplCode) == null) throw BizException.badRequest("模板不存在")
		val row = payload.toRow(TimeOrderedUuid.next(), tplCode)
		if (repo.findItemByCode(tplCode, row.itemCode) != null) {
			throw BizException.badRequest("措施编码已存在")
		}
		repo.insertItem(row, AuditActor.of(operator))
		return row.id
	}

	fun updateItem(tplCode: String, id: String, payload: CareTplItemPayload, operator: LoginUser) {
		val existing = repo.findItem(id) ?: throw BizException.badRequest("措施不存在")
		if (existing.tplCode != tplCode) throw BizException.badRequest("措施不属于该模板")
		val row = payload.toRow(id, tplCode)
		val clash = repo.findItemByCode(tplCode, row.itemCode)
		if (clash != null && clash.id != id) throw BizException.badRequest("措施编码已存在")
		repo.updateItem(row, AuditActor.of(operator))
	}

	fun deleteItem(tplCode: String, id: String) {
		val existing = repo.findItem(id) ?: throw BizException.badRequest("措施不存在")
		if (existing.tplCode != tplCode) throw BizException.badRequest("措施不属于该模板")
		repo.deleteItem(id, tplCode)
	}

	private fun requireCode(raw: String?): String =
		raw?.trim()?.ifBlank { null } ?: throw BizException.badRequest("模板编码不能为空")

	private fun CareTplPayload.toRow(code: String): CareTplJdbcRepository.TplRow {
		val name = name.trim()
		if (name.isEmpty()) throw BizException.badRequest("名称不能为空")
		return CareTplJdbcRepository.TplRow(
			code = code,
			name = name,
			memo = memo?.trim()?.ifBlank { null },
			wardScope = try {
				CareWardScope.normalize(wardScope)
			} catch (ex: Exception) {
				throw BizException.badRequest("wardScope 无效: ${ex.message}")
			},
			enabled = if (enabled == 0) 0 else 1,
			sortNo = sortNo,
		)
	}

	private fun CareTplItemPayload.toRow(id: String, tplCode: String): CareTplJdbcRepository.ItemRow {
		val itemCode = itemCode.trim()
		val itemName = itemName.trim()
		if (itemCode.isEmpty()) throw BizException.badRequest("措施编码不能为空")
		if (itemName.isEmpty()) throw BizException.badRequest("措施名称不能为空")
		val type = try {
			CareMeasureExecTypes.normalize(execType)
		} catch (ex: Exception) {
			throw BizException.badRequest(ex.message ?: "execType 无效")
		}
		val ref = execRef?.trim()?.ifBlank { null }
		val action = execAction?.trim()?.ifBlank { null }
		when (type) {
			CareMeasureExecTypes.SHEET ->
				if (ref.isNullOrBlank()) throw BizException.badRequest("文书措施须填写 execRef（文书码）")
			CareMeasureExecTypes.RISK_TAG -> {
				if (ref.isNullOrBlank()) throw BizException.badRequest("风险标措施须填写 execRef（标码）")
				val act = (action ?: "set").lowercase()
				if (act !in setOf("set", "clear")) throw BizException.badRequest("风险标 execAction 须为 set 或 clear")
			}
			CareMeasureExecTypes.PATROL ->
				try {
					CareFreq.normalize(freq)
				} catch (ex: Exception) {
					throw BizException.badRequest(ex.message ?: "频次无效")
				}
		}
		val normalizedRef = when (type) {
			CareMeasureExecTypes.RISK_TAG ->
				try {
					riskTags.requireEnabledCode(ref)
				} catch (ex: Exception) {
					throw BizException.badRequest(ex.message ?: "风险标无效")
				}
			else -> ref
		}
		val normalizedFreq = if (type == CareMeasureExecTypes.PATROL) CareFreq.normalize(freq) else null
		val limit = if (type == CareMeasureExecTypes.PATROL && CareFreq.kind(normalizedFreq) != CareFreq.Kind.ONCE) {
			CareExecLimit.effective(normalizedFreq, execLimit) ?: -1
		} else {
			null
		}
		val evidenceJson = try {
			CareEvidenceReqs.encodeJson(
				evidenceReqs.map {
					AdverseEvidenceReqItem(
						name = it.name,
						requireNote = it.requireNote,
						requirePhoto = it.requirePhoto,
						requireVideo = it.requireVideo,
						requireFile = it.requireFile,
					)
				},
				objectMapper,
			)
		} catch (ex: BizException) {
			throw ex
		} catch (ex: Exception) {
			throw BizException.badRequest("证据要求无效: ${ex.message}")
		}
		val beforeCompleteJson = try {
			CareBeforeComplete.encodeJson(beforeComplete, objectMapper)
		} catch (ex: BizException) {
			throw ex
		} catch (ex: Exception) {
			throw BizException.badRequest("前置扫码无效: ${ex.message}")
		}
		return CareTplJdbcRepository.ItemRow(
			id = id,
			tplCode = tplCode,
			itemCode = itemCode,
			itemName = itemName,
			freq = normalizedFreq,
			execType = type,
			execRef = normalizedRef,
			execAction = when (type) {
				CareMeasureExecTypes.RISK_TAG -> (action ?: "set").lowercase()
				CareMeasureExecTypes.SHEET -> action?.lowercase()
				else -> null
			},
			autoExec = if (autoExec == 0) 0 else 1,
			execLimit = limit,
			evidenceReqs = evidenceJson,
			beforeComplete = beforeCompleteJson,
			enabled = if (enabled == 0) 0 else 1,
			sortNo = sortNo,
		)
	}


	private fun CareTplJdbcRepository.TplRow.toVo() = CareTplRowVo(
		code = code,
		name = name,
		memo = memo,
		wardScope = wardScope,
		enabled = enabled,
		sortNo = sortNo,
	)

	private fun CareTplJdbcRepository.ItemRow.toVo() = CareTplItemRowVo(
		id = id,
		tplCode = tplCode,
		itemCode = itemCode,
		itemName = itemName,
		freq = freq,
		execType = execType,
		execRef = execRef,
		execAction = execAction,
		autoExec = autoExec,
		execLimit = execLimit,
		evidenceReqs = CareEvidenceReqs.parse(evidenceReqs, objectMapper).map {
			CareEvidenceReqItemVo(
				name = it.name,
				requireNote = it.requireNote,
				requirePhoto = it.requirePhoto,
				requireVideo = it.requireVideo,
				requireFile = it.requireFile,
			)
		},
		beforeComplete = CareBeforeComplete.parse(beforeComplete, objectMapper),
		enabled = enabled,
		sortNo = sortNo,
	)
}
