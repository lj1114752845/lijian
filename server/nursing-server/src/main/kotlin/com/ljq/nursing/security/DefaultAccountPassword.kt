package com.ljq.nursing.security

/** 新建账号与管理员重置后的初始口令：工号 + `@0315`。 */
object DefaultAccountPassword {
	fun of(empNo: String): String = "${empNo.trim()}@0315"
}
