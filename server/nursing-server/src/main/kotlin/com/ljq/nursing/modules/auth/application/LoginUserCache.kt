package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.security.LoginUserLoader
import com.ljq.nursing.security.web.LoginUser
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Service
import java.util.concurrent.ConcurrentHashMap

/**
 * 登录用户本地缓存：过滤器每请求组装 [LoginUser] 时复用，避免 4 次鉴权查库。
 * TTL 60s；角色/权限/停用变更须 [invalidate] / [invalidateAll]。
 */
@Service
class LoginUserCache(
	@Lazy private val authService: AuthService,
) : LoginUserLoader {
	private data class Entry(
		val user: LoginUser,
		val empNo: String,
		val expireAtMs: Long,
	)

	private val cache = ConcurrentHashMap<Long, Entry>()

	override fun get(userId: Long, empNo: String): LoginUser {
		val now = System.currentTimeMillis()
		val hit = cache[userId]
		if (hit != null && hit.empNo == empNo && hit.expireAtMs > now) {
			return hit.user
		}
		val loaded = authService.loadLoginUser(userId, empNo)
		evictIfNeeded(now)
		cache[userId] = Entry(loaded, empNo, now + TTL_MS)
		return loaded
	}

	fun invalidate(userId: Long) {
		cache.remove(userId)
	}

	fun invalidateAll() {
		cache.clear()
	}

	/** 单测用：当前条目数。 */
	internal fun size(): Int = cache.size

	private fun evictIfNeeded(now: Long) {
		if (cache.size < MAX_SIZE) return
		cache.entries.removeIf { it.value.expireAtMs <= now }
		if (cache.size >= MAX_SIZE) {
			cache.clear()
		}
	}

	companion object {
		private const val TTL_MS = 60_000L
		private const val MAX_SIZE = 5_000
	}
}
