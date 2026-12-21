package com.ljq.nursing.modules.his.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.his.api.integration.IntegrationCategories
import com.ljq.his.api.integration.OrgActions
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dept.infra.DeptJdbcRepository
import com.ljq.nursing.modules.user.infra.RbacJdbcRepository
import com.ljq.nursing.modules.user.infra.UserJdbcRepository
import com.ljq.nursing.security.DefaultAccountPassword
import com.ljq.nursing.security.ReservedAdmin
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * HIS 主数据落库：科室/病区（DICT_SYNC）与职工（EMPLOYEE_SYNC）。
 * 新建职工默认密码：工号@0315（仅插入时；已存在账号不改密）。
 */
@Service
class HisMasterDataSyncService(
	private val depts: DeptJdbcRepository,
	private val users: UserJdbcRepository,
	private val rbac: RbacJdbcRepository,
	private val passwordEncoder: PasswordEncoder,
	private val mapper: ObjectMapper,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** 每次访问取当前时间：单例服务不得把审计时间冻结在启动时刻。 */
	private val actor: AuditActor
		get() = AuditActor(empNo = "HIS", name = "HIS同步")

	data class SyncSummary(
		val created: Int = 0,
		val updated: Int = 0,
		val disabled: Int = 0,
		val skipped: Int = 0,
	) {
		fun toHis(): HisApplySummary = HisApplySummary(created, updated, disabled, skipped)
	}

	private data class DictSyncItem(
		val code: String,
		val name: String,
		val type: String,
		val parentCode: String?,
		val enabled: Int,
		val sortOrder: Int,
	)

	private data class EmployeeSyncItem(
		val empNo: String,
		val name: String,
		val roleId: Long?,
		val phone: String?,
		val title: String?,
		val wardHis: String?,
		val deptHis: String?,
		val status: Int,
	)

	private data class EmployeeCandidate(val item: EmployeeSyncItem, val existing: UserJdbcRepository.UserRow?)

	private data class DeptLookup(
		val byHisCode: Map<String, DeptJdbcRepository.DeptRow>,
		val byCode: Map<String, DeptJdbcRepository.DeptRow>,
	) {
		fun findHis(code: String?): DeptJdbcRepository.DeptRow? {
			val key = code?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: return null
			return byHisCode[key]
		}

		fun findCode(code: String?): DeptJdbcRepository.DeptRow? {
			val key = code?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: return null
			return byCode[key]
		}

		fun find(code: String?): DeptJdbcRepository.DeptRow? = findHis(code) ?: findCode(code)
	}

	/** 标准 category + action 入口；未知域返回 null，由其它域处理。 */
	@Transactional
	fun apply(category: String, action: String, businessBody: Any?): HisApplySummary? {
		val node = toObjectNode(businessBody) ?: return null
		if (category.trim().uppercase() != IntegrationCategories.ORG) return null
		return when (action.trim().uppercase()) {
			OrgActions.UNIT_REGISTERED, OrgActions.UNIT_UPDATED, OrgActions.DICT_SNAPSHOT_SYNCED -> applyDictSync(node).toHis()
			OrgActions.STAFF_REGISTERED, OrgActions.STAFF_UPDATED -> applyEmployeeSync(node).toHis()
			else -> null
		}
	}

	@Transactional
	fun applyDictSync(body: JsonNode): SyncSummary {
		val dictType = (body.path("dictType").asText("").ifBlank { body.path("orgUnitType").asText("") }).uppercase()
		if (dictType != "DEPT" && dictType != "WARD") {
			log.info("ORG dictType={} 非科室/病区，跳过落库", dictType)
			return SyncSummary(skipped = 1)
		}
		val syncMode = (body.path("syncMode").asText("").ifBlank { body.path("items").firstOrNull()?.path("syncMode")?.asText("").orEmpty() }.ifBlank { "INCREMENTAL" }).uppercase()
		val items = if (body.path("items").isArray) body.path("items") else if (body.has("code")) mapper.createArrayNode().add(body) else body.path("items")
		if (!items.isArray) return SyncSummary(skipped = 1)

		val parsed = items.toList().sortedBy { if (dictType == "DEPT") 0 else 1 }.mapNotNull { item ->
			val code = item.path("code").asText("").trim()
			if (code.isEmpty()) return@mapNotNull null
			val name = item.path("name").asText(code).trim().ifBlank { code }
			val enabled = if (item.path("enabled").isBoolean) item.path("enabled").asBoolean() else true
			DictSyncItem(
				code = code,
				name = name,
				type = dictType,
				parentCode = item.path("parentCode").asText("").trim().ifBlank { null },
				enabled = if (enabled) 1 else 0,
				sortOrder = item.path("sortNo").asInt(0),
			)
		}
		val seenHisCodes = parsed.mapTo(LinkedHashSet()) { it.code }
		val lookup = deptLookup(
			depts.findBySyncCodes(parsed.flatMap { listOfNotNull(it.code, it.parentCode) }),
		)

		var created = 0
		var updated = 0
		val seenNewCodes = HashSet<String>()
		val classified = parsed.map { item ->
			val existing = lookup.find(item.code)
			if (existing == null) {
				if (seenNewCodes.add(item.code.uppercase())) created++ else updated++
			} else {
				updated++
			}
			item to existing
		}
		// 同一工号/编码在一批内重复出现时保留最后一次输入，避免批量插入撞唯一键。
		val upserts = classified.associateBy { it.first.code.uppercase() }.values.map { (item, _) ->
			DeptJdbcRepository.HisUpsert(
				code = item.code,
				hisCode = item.code,
				name = item.name,
				type = item.type,
				parentId = if (item.type == "WARD") lookup.find(item.parentCode)?.id else null,
				enabled = item.enabled,
				sortOrder = item.sortOrder,
			)
		}
		val operationActor = actor
		depts.upsertHis(upserts, operationActor)

		var disabled = 0
		if (syncMode == "FULL" && seenHisCodes.isNotEmpty()) {
			disabled = depts.disableHisMissing(dictType, seenHisCodes, operationActor)
		}
		log.info(
			"HIS DICT_SYNC type={} created={} updated={} disabled={}",
			dictType, created, updated, disabled,
		)
		return SyncSummary(created = created, updated = updated, disabled = disabled)
	}

	@Transactional
	fun applyEmployeeSync(body: JsonNode): SyncSummary {
		val syncMode = (body.path("syncMode").asText("").ifBlank { body.path("items").firstOrNull()?.path("syncMode")?.asText("").orEmpty() }.ifBlank { "INCREMENTAL" }).uppercase()
		val items = if (body.path("items").isArray) body.path("items") else if (body.has("staffId")) mapper.createArrayNode().add(body) else body.path("items")
		if (!items.isArray) return SyncSummary(skipped = 1)

		val roleByCode = rbac.findAllRoles().associateBy { it.code.uppercase() }
		var skipped = 0
		val seenEmpNos = LinkedHashSet<String>()
		val parsed = items.toList().mapNotNull { item ->
			val empNo = item.path("staffId").asText("").trim()
			if (empNo.isEmpty()) {
				skipped++
				return@mapNotNull null
			}
			seenEmpNos.add(empNo)
			val staffType = item.path("staffType").asText("").trim().uppercase()
			// 01-H5：未知/缺失 staffType 拒收，不得静默按 NURSE 建号赋权
			val roleCode = when (staffType) {
				"DOCTOR" -> "DOCTOR"
				"HEAD_NURSE" -> "HEAD_NURSE"
				"NURSE" -> "NURSE"
				else -> throw BizException.badRequest("EMPLOYEE_SYNC 职工 $empNo 的 staffType 缺失或未知：${staffType.ifBlank { "(空)" }}")
			}
			EmployeeSyncItem(
				empNo = empNo,
				name = item.path("staffName").asText(empNo).trim().ifBlank { empNo },
				roleId = roleByCode[roleCode]?.id,
				phone = item.path("phone").asText("").trim().ifBlank { null },
				title = item.path("titleName").asText("").trim().ifBlank { null },
				wardHis = item.path("wardCode").asText("").trim().ifBlank { null },
				deptHis = item.path("deptCode").asText("").trim().ifBlank { null },
				status = if (item.path("enabled").isBoolean && !item.path("enabled").asBoolean()) 0 else 1,
			)
		}
		if (parsed.isEmpty()) return SyncSummary(skipped = skipped)

		val deptLookup = deptLookup(
			depts.findBySyncCodes(parsed.flatMap { listOfNotNull(it.wardHis, it.deptHis) }),
		)
		val existingByEmpNo = users.findByEmpNos(parsed.map { it.empNo })
			.associateBy { it.empNo.uppercase() }
		val candidates = parsed.mapNotNull { item ->
			val existing = existingByEmpNo[item.empNo.uppercase()]
			if (existing != null && ReservedAdmin.isReserved(existing.empNo, existing.reserved)) {
				skipped++
				return@mapNotNull null
			}
			if (existing != null && (
				!existing.source.equals("HIS", ignoreCase = true) ||
					!existing.accountRealm.equals("CLINICAL", ignoreCase = true)
				)
			) {
				// 非 HIS 护理账号：工号碰撞不覆盖（含质控/平台归属）
				skipped++
				return@mapNotNull null
			}
			EmployeeCandidate(item, existing)
		}

		var created = 0
		var updated = 0
		val seenNewEmpNos = HashSet<String>()
		for (candidate in candidates) {
			if (candidate.existing == null) {
				if (seenNewEmpNos.add(candidate.item.empNo.uppercase())) created++ else updated++
			} else {
				updated++
			}
		}
		// 同批重复工号只写最后一次，角色/范围也随之使用最终输入。
		val finalCandidates = candidates.associateBy { it.item.empNo.uppercase() }.values
		val operationActor = actor
		val inserts = finalCandidates.filter { it.existing == null }.map { candidate ->
			val item = candidate.item
			UserJdbcRepository.HisInsert(
				empNo = item.empNo,
				name = item.name,
				passwordHash = passwordEncoder.encode(defaultPassword(item.empNo))!!,
				defaultDeptId = resolveScopeDept(item, deptLookup)?.id,
				phone = item.phone,
				jobTitle = item.title,
				status = item.status,
			)
		}
		val updates = finalCandidates.mapNotNull { candidate ->
			val existing = candidate.existing ?: return@mapNotNull null
			val item = candidate.item
			UserJdbcRepository.HisProfileUpdate(
				id = existing.id,
				empNo = item.empNo,
				name = item.name,
				defaultDeptId = resolveScopeDept(item, deptLookup)?.id ?: existing.defaultDeptId,
				phone = item.phone,
				jobTitle = item.title,
				status = item.status,
			)
		}
		val userIds = users.upsertHis(inserts, updates, operationActor)
		val roleByUser = linkedMapOf<Long, Long>()
		val wardCodeByUser = linkedMapOf<Long, String>()
		for (candidate in finalCandidates) {
			val item = candidate.item
			val userId = userIds[item.empNo.uppercase()]
				?: error("HIS 职工 ${item.empNo} 批量写入后未取得用户 id")
			item.roleId?.let { roleByUser[userId] = it }
			// 与手工维护一致：数据范围只挂病区；DEPT/缺失范围不清空原范围。
			val scopeDept = resolveScopeDept(item, deptLookup)
			if (scopeDept != null && scopeDept.type.equals("WARD", ignoreCase = true)) {
				wardCodeByUser[userId] = scopeDept.code
			}
		}
		users.replaceRolesBatch(roleByUser, operationActor)
		users.replaceWardScopesBatch(wardCodeByUser, operationActor)

		var disabled = 0
		if (syncMode == "FULL" && seenEmpNos.isNotEmpty()) {
			disabled = users.disableHisMissing(seenEmpNos, operationActor)
		}
		log.info("HIS EMPLOYEE_SYNC created={} updated={} disabled={} skipped={}", created, updated, disabled, skipped)
		return SyncSummary(created = created, updated = updated, disabled = disabled, skipped = skipped)
	}

	fun defaultPassword(empNo: String): String = DefaultAccountPassword.of(empNo)

	private fun deptLookup(rows: List<DeptJdbcRepository.DeptRow>): DeptLookup = DeptLookup(
		byHisCode = rows.mapNotNull { row -> row.hisCode?.trim()?.takeIf { it.isNotEmpty() }?.let { it.uppercase() to row } }
			.toMap(),
		byCode = rows.associateBy { it.code.uppercase() },
	)

	private fun resolveScopeDept(item: EmployeeSyncItem, lookup: DeptLookup): DeptJdbcRepository.DeptRow? =
		lookup.findHis(item.wardHis) ?: lookup.findHis(item.deptHis)
			?: lookup.findCode(item.wardHis) ?: lookup.findCode(item.deptHis)

	private fun toObjectNode(body: Any?): JsonNode? {
		if (body == null) return null
		return when (body) {
			is JsonNode -> body
			is Map<*, *> -> mapper.valueToTree(body)
			is String -> try {
				mapper.readTree(body)
			} catch (_: Exception) {
				null
			}
			else -> try {
				mapper.valueToTree(body)
			} catch (_: Exception) {
				null
			}
		}
	}
}
