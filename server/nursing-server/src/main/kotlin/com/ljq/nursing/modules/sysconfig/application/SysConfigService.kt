package com.ljq.nursing.modules.sysconfig.application

import com.ljq.nursing.common.api.PageQuery
import com.ljq.nursing.common.api.PageResult
import com.ljq.nursing.common.audit.AuditActor
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sysconfig.domain.SysConfigRowPolicy
import com.ljq.nursing.modules.sysconfig.api.dto.CreateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.api.dto.SysConfigVo
import com.ljq.nursing.modules.sysconfig.api.dto.UpdateSysConfigRequest
import com.ljq.nursing.modules.sysconfig.infra.SysConfigJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service
import java.util.concurrent.atomic.AtomicReference

@Service
class SysConfigService(
	private val repo: SysConfigJdbcRepository,
) {
	private val cache = AtomicReference<Map<String, String>?>(null)

	fun getString(group: String, key: String, default: String = ""): String {
		val hit = cachedValue(group, key)
		if (hit != null) return hit
		return default
	}

	fun getInt(group: String, key: String, default: Int): Int {
		val raw = cachedValue(group, key)?.trim().orEmpty()
		if (raw.isEmpty()) return default
		return raw.toIntOrNull() ?: default
	}

	/** BOOL：1/true/yes/on 为真；0/false/no/off 为假；空或缺行用 [default]。 */
	fun getBool(group: String, key: String, default: Boolean): Boolean {
		val raw = cachedValue(group, key)?.trim().orEmpty()
		if (raw.isEmpty()) return default
		return when (raw.lowercase()) {
			"1", "true", "yes", "on", "y" -> true
			"0", "false", "no", "off", "n" -> false
			else -> default
		}
	}

	fun list(group: String?, page: PageQuery): PageResult<SysConfigVo> {
		val total = repo.count(group)
		val rows = repo.list(group, page.pageSize, page.offset).map { it.toVo() }
		return PageResult.of(rows, total, page)
	}

	/** 分组下拉：仅库中已有行的 DISTINCT cfg_group。 */
	fun listGroups(): List<String> =
		repo.listGroups()
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.distinct()
			.sorted()

	/** 启用中的配置行（含 name/remark/sort），按分组拉取，不经 value 缓存。 */
	fun listEnabledRows(group: String): List<SysConfigJdbcRepository.ConfigRow> {
		val g = group.trim()
		if (g.isEmpty()) return emptyList()
		return repo.listEnabledByGroup(g)
	}

	fun create(req: CreateSysConfigRequest, user: LoginUser) {
		val group = req.cfgGroup.trim()
		val key = req.cfgKey.trim()
		SysConfigRowPolicy.requireGroup(group)
		SysConfigRowPolicy.requireKey(key)
		val name = req.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请输入名称")
		if (repo.exists(group, key)) throw BizException.badRequest("该分组下键已存在")
		val value = req.cfgValue?.trim()?.ifBlank { null }
		val actor = AuditActor.of(user)
		repo.insert(
			enabled = if (req.enabled != 0) 1 else 0,
			group = group,
			key = key,
			value = value,
			name = name,
			remark = req.remark?.trim()?.ifBlank { null },
			sortNo = req.sortNo,
			at = actor.at,
			by = actor.empNo,
			byName = actor.name,
		)
		invalidate()
	}

	fun delete(id: Long) {
		repo.findById(id) ?: throw BizException.badRequest("配置不存在")
		repo.deleteById(id)
		invalidate()
	}

	fun update(id: Long, req: UpdateSysConfigRequest, user: LoginUser) {
		repo.findById(id) ?: throw BizException.badRequest("配置不存在")
		val enabled = if (req.enabled != 0) 1 else 0
		val name = req.name.trim()
		if (name.isEmpty()) throw BizException.badRequest("请输入名称")
		val value = req.cfgValue?.trim()?.ifBlank { null }
		val actor = AuditActor.of(user)
		repo.updateValue(
			id = id,
			value = value,
			enabled = enabled,
			name = name,
			remark = req.remark?.trim()?.ifBlank { null },
			sortNo = req.sortNo,
			at = actor.at,
			by = actor.empNo,
			byName = actor.name,
		)
		invalidate()
	}

	/** 按 group+key 幂等写入（内部固定键）；已停用行一并启用。 */
	fun putValue(group: String, key: String, value: String?, name: String, remark: String?, user: LoginUser) {
		val g = group.trim()
		val k = key.trim()
		SysConfigRowPolicy.requireGroup(g)
		SysConfigRowPolicy.requireKey(k)
		val actor = AuditActor.of(user)
		val existingId = repo.findAnyId(g, k)
		if (existingId == null) {
			repo.insert(
				enabled = 1,
				group = g,
				key = k,
				value = value,
				name = name,
				remark = remark,
				sortNo = 100,
				at = actor.at,
				by = actor.empNo,
				byName = actor.name,
			)
		} else {
			repo.updateValue(
				id = existingId,
				value = value,
				enabled = 1,
				name = name,
				remark = remark,
				sortNo = 100,
				at = actor.at,
				by = actor.empNo,
				byName = actor.name,
			)
		}
		invalidate()
	}

	fun invalidate() {
		cache.set(null)
	}

	private fun cachedValue(group: String, key: String): String? {
		val map = cache.get() ?: loadCache()
		return map["${group.trim()}.${key.trim()}"]
	}

	private fun loadCache(): Map<String, String> {
		val built = repo.listAllEnabled().associate { row ->
			"${row.cfgGroup}.${row.cfgKey}" to (row.cfgValue ?: "")
		}
		cache.set(built)
		return built
	}

	private fun SysConfigJdbcRepository.ConfigRow.toVo() = SysConfigVo(
		id = id,
		enabled = enabled,
		cfgGroup = cfgGroup,
		cfgKey = cfgKey,
		cfgValue = cfgValue,
		name = name,
		remark = remark,
		sortNo = sortNo,
		createTime = createTime,
		createName = createName,
		updateTime = updateTime,
		updateName = updateName,
		deletable = true,
	)
}
