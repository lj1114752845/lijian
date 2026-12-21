package com.ljq.nursing.security

import com.ljq.nursing.security.web.LoginUser

/**
 * 过滤器装配登录态的唯一入口。
 * 实现放在 auth 模块（登录态装配属登录业务，需查用户 / 角色 / 权限），
 * security 只依赖本接口，不反向 import modules。
 */
fun interface LoginUserLoader {
	fun get(userId: Long, empNo: String): LoginUser
}
