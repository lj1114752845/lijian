package com.ljq.nursing.common.audit

import com.ljq.nursing.security.web.LoginUser
import java.time.Instant

/**
 * 数据操作审计人。
 * 新建只填 create_*；修改必须填 update_*（库列可空，业务层必填）。
 */
data class AuditActor(
	val empNo: String,
	val name: String,
	val at: Instant = Instant.now(),
) {
	companion object {
		/** 建表种子、离线导入等无登录态场景 */
		val SYSTEM = AuditActor(empNo = "SYSTEM", name = "系统初始化")

		fun of(user: LoginUser): AuditActor = AuditActor(empNo = user.empNo, name = user.name)
	}
}
