package com.ljq.nursing.common.exec

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.security.web.AuthCookies
import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * 护理 PC（WEB）执行门禁。
 * - 床旁作业：WEB 一律拒（[assertWebMayComplete]）。
 * - 护理任务通用完成：WEB 仅放行带护理交证的完成；文书走归档不经本 Guard。
 * APP/PDA 不拦；无请求上下文（单测）视为非 WEB。
 */
@Component
class PcTaskCompleteGuard {
	/** WEB 一律拒绝床旁执行；其它通道直接返回。 */
	fun assertWebMayComplete() {
		if (!isWebClient()) return
		throw BizException.badRequest("PC 端不可完成此项（含床旁执行/药品核对/输血），请至 PDA")
	}

	/**
	 * 护理任务 complete（nurse-tasks）：WEB 仅允许带 evidenceForms 的交证；
	 * 其余（巡视/手术/护理治疗等）仍须 PDA。危急值签收走 /api/critical-values/{id}/sign，不经本 Guard。
	 */
	fun assertWebMayCompleteNurseTask(hasCareEvidenceForms: Boolean = false) {
		if (!isWebClient()) return
		if (hasCareEvidenceForms) return
		throw BizException.badRequest("PC 端仅允许填写文书，请至床旁 PDA 执行其它任务")
	}

	fun isWebClient(): Boolean {
		val req = currentRequest() ?: return false
		val raw = req.getHeader(AuthCookies.CHANNEL_HEADER)?.trim()?.uppercase().orEmpty()
		// 护理 PC 固定带 WEB；缺头不拦（单测 / 内部调用）
		return raw == "WEB" || raw == "PC"
	}

	private fun currentRequest(): HttpServletRequest? {
		val attrs = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes
		return attrs?.request
	}
}
