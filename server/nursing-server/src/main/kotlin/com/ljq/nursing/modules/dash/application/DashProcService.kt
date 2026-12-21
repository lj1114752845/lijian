package com.ljq.nursing.modules.dash.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.bed.infra.BedJdbcRepository
import com.ljq.nursing.modules.dash.infra.DashProcJdbcRepository
import com.ljq.nursing.security.web.LoginUser
import org.springframework.stereotype.Service

@Service
class DashProcService(
	private val procs: DashProcJdbcRepository,
	private val beds: BedJdbcRepository,
) {
	companion object {
		private val PROC_NAME = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")
		private const val MAX_ARGS = 16
	}

	/**
	 * 执行存储过程：过程名须为合法标识且以 `usp_` 开头；
	 * 入参为字面量（`@Xxx` 由前端本地解析）。
	 * 若字面量命中某病区 code/his_code：在范围内则展开为 CSV，越权则整次返回空。
	 */
	fun call(
		user: LoginUser,
		procedure: String,
		args: List<String>,
	): List<Map<String, String>> {
		val name = procedure.trim()
		if (name.isEmpty()) throw BizException.badRequest("存储过程名不能为空")
		if (!PROC_NAME.matches(name)) throw BizException.badRequest("存储过程名不合法")
		if (!name.startsWith("usp_", ignoreCase = true)) {
			throw BizException.badRequest("仅允许调用 usp_ 前缀的存储过程")
		}
		if (args.size > MAX_ARGS) throw BizException.badRequest("参数过多（最多 $MAX_ARGS 个）")

		val allWards = beds.findEnabledWards()
		val allowed = allowedWards(user, allWards)
		val bound = ArrayList<String>(args.size)
		for (raw in args) {
			val token = raw.trim()
			if (token.startsWith("@")) {
				throw BizException.badRequest("入参须为字面量，请在前端解析变量引用")
			}
			when (val norm = normalizeWardArg(token, allWards, allowed)) {
				WardNorm.NotWard -> bound.add(token)
				WardNorm.Denied -> return emptyList()
				is WardNorm.Ok -> bound.add(norm.csv)
			}
		}
		return try {
			procs.call(name, bound)
		} catch (ex: org.springframework.dao.DataAccessException) {
			// O-07：参数个数/类型不符等 SQL 错误属客户端入参问题，返回 400 而非冒 500
			val msg = ex.mostSpecificCause.message ?: ex.message ?: ""
			if (Regex("Incorrect number of arguments|Incorrect arguments|wrong number|parameter", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
				throw BizException.badRequest("存储过程参数不匹配：$msg")
			}
			throw ex
		}
	}

	private sealed class WardNorm {
		data object NotWard : WardNorm()
		data object Denied : WardNorm()
		data class Ok(val csv: String) : WardNorm()
	}

	private fun normalizeWardArg(
		raw: String,
		allWards: List<BedJdbcRepository.WardRow>,
		allowed: List<BedJdbcRepository.WardRow>,
	): WardNorm {
		if (raw.isEmpty()) return WardNorm.NotWard
		val keys = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
		if (keys.isEmpty()) return WardNorm.NotWard
		val allowedIds = allowed.map { it.id }.toSet()
		val parts = mutableListOf<String>()
		var sawWard = false
		// 逐 key 校验：任一病区 key 越权即整次拒绝，不得只校验首个命中病区（05-H1）
		for (k in keys) {
			val ward = allWards.find { w ->
				w.code.equals(k, ignoreCase = true) || w.hisCode.equals(k, ignoreCase = true)
			}
			if (ward == null) {
				parts.add(k) // 非病区字面量原样保留
				continue
			}
			sawWard = true
			if (ward.id !in allowedIds) return WardNorm.Denied
			parts.add(ward.code)
			ward.hisCode?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
		}
		if (!sawWard) return WardNorm.NotWard
		return WardNorm.Ok(parts.distinct().joinToString(","))
	}

	private fun allowedWards(
		user: LoginUser,
		all: List<BedJdbcRepository.WardRow>,
	): List<BedJdbcRepository.WardRow> {
		if (user.dataScope.all) return all
		val wardCodes = user.dataScope.wards.map { it.uppercase() }.toSet()
		val deptCodes = user.dataScope.depts.map { it.uppercase() }.toSet()
		if (wardCodes.isEmpty() && deptCodes.isEmpty()) return emptyList()
		return all.filter { ward ->
			ward.code.uppercase() in wardCodes ||
				(ward.parentCode != null && ward.parentCode.uppercase() in deptCodes)
		}
	}
}
