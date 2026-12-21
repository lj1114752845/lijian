package com.ljq.nursing.modules.bedside.application

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.sysconfig.domain.SysConfigGroups
import com.ljq.nursing.modules.sysconfig.domain.SysConfigKeys
import com.ljq.nursing.modules.sysconfig.application.SysConfigService
import org.springframework.stereotype.Component

/**
 * 院级「途径码 → medExecMode」：读系统配置 [SysConfigGroups.MED_EXEC] / [SysConfigKeys.ROUTE_MODE_MAP]。
 * 缺途径码、映射表空、或码未登记 → [BizException.badRequest]，便于发现对接/配置问题。
 */
@Component
class MedExecModeResolver(
	private val sysConfig: SysConfigService,
	private val mapper: ObjectMapper,
) {
	fun requireMode(routeCode: String?): String {
		val code = routeCode?.trim()?.takeIf { it.isNotEmpty() }
			?: throw BizException.badRequest("用药执行计划缺少 routeCode，无法确定 medExecMode")
		val map = loadRouteMap()
		if (map.isEmpty()) {
			throw BizException.badRequest(
				"系统配置 ${SysConfigGroups.MED_EXEC}.${SysConfigKeys.ROUTE_MODE_MAP} 为空，无法映射途径码",
			)
		}
		val mode = map[code.uppercase()]
			?: throw BizException.badRequest(
				"途径码未配置 medExecMode 映射：$code（请在 ${SysConfigGroups.MED_EXEC}.${SysConfigKeys.ROUTE_MODE_MAP} 补齐）",
			)
		return mode
	}

	/** 解析配置 JSON：键为途径码（大小写不敏感），值为 ORAL|INJECT|INFUSION。 */
	fun loadRouteMap(): Map<String, String> {
		val raw = sysConfig.getString(SysConfigGroups.MED_EXEC, SysConfigKeys.ROUTE_MODE_MAP, "").trim()
		if (raw.isEmpty()) return emptyMap()
		val root = try {
			mapper.readTree(raw)
		} catch (_: Exception) {
			throw BizException.badRequest(
				"系统配置 ${SysConfigGroups.MED_EXEC}.${SysConfigKeys.ROUTE_MODE_MAP} 不是合法 JSON 对象",
			)
		}
		if (!root.isObject) {
			throw BizException.badRequest(
				"系统配置 ${SysConfigGroups.MED_EXEC}.${SysConfigKeys.ROUTE_MODE_MAP} 须为 JSON 对象",
			)
		}
		val out = linkedMapOf<String, String>()
		for ((k, v) in root.properties()) {
			val route = k.trim()
			if (route.isEmpty()) continue
			val mode = MedExecModes.normalize(v?.asText())
				?: throw BizException.badRequest(
					"途径码 $route 的 medExecMode 非法（仅 ORAL/INJECT/INFUSION）",
				)
			out[route.uppercase()] = mode
		}
		return out
	}
}
