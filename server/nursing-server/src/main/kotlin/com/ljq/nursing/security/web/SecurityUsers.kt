package com.ljq.nursing.security.web

import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder

/**
 * 从当前线程取出登录人。
 * Spring 每个请求一个线程，类似 Android 不要在后台线程读 Activity；这里也不要在异步线程里用。
 */
object SecurityUsers {
	fun current(): LoginUser? {
		val authentication: Authentication? = SecurityContextHolder.getContext().authentication
		val principal = authentication?.principal
		return principal as? LoginUser
	}

	fun require(): LoginUser {
		return current() ?: throw org.springframework.security.authentication.AuthenticationCredentialsNotFoundException("未登录")
	}
}
