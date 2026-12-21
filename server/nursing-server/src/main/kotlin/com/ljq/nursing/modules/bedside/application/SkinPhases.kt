package com.ljq.nursing.modules.bedside.application

/**
 * 皮试默认步骤码（种子流程常用）。
 * 权威进度以 lmn_bedside_work.current_action + 流程配置为准；客户端勿假定只有这两步。
 */
object SkinPhases {
	const val VERIFY = "VERIFY"
	const val RESULT = "RESULT"
}
