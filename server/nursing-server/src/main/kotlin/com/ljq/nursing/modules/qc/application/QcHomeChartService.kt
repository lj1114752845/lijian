package com.ljq.nursing.modules.qc.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.dash.infra.DashProcJdbcRepository
import org.springframework.stereotype.Service

/**
 * 质控看板拉数：usp_ 过程 + 字面量入参 → 结果行。
 * 当前**不**从登录态注入任何程序变量；数据解析（parse）在前端。
 */
@Service
class QcHomeChartService(
	private val procs: DashProcJdbcRepository,
) {
	companion object {
		private val PROC_NAME = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")
		private const val MAX_ARGS = 16
	}

	fun call(procedure: String, args: List<String>): List<Map<String, String>> {
		val name = procedure.trim()
		if (name.isEmpty()) throw BizException.badRequest("存储过程名不能为空")
		if (!PROC_NAME.matches(name)) throw BizException.badRequest("存储过程名不合法")
		if (!name.startsWith("usp_", ignoreCase = true)) {
			throw BizException.badRequest("仅允许调用 usp_ 前缀的存储过程")
		}
		if (args.size > MAX_ARGS) throw BizException.badRequest("参数过多（最多 $MAX_ARGS 个）")
		return procs.call(name, args.map { it.trim() })
	}
}
