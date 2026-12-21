package com.ljq.nursing.security.jwt

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.security.LoginUserLoader
import com.ljq.nursing.security.PublicPaths
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.security.web.context.SecurityContextRepository
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import com.ljq.nursing.security.web.AuthCookies

/**
 * 每个需要登录的请求都会走过这里（类似 OkHttp Interceptor）。
 *
 * 流程：读 `Authorization: Bearer` 或 PC 会话 Cookie → 验签解析出 userId
 * → 经 [LoginUserLoader]（实现见 auth 模块 LoginUserCache）组装 [LoginUser]（含权限码）→ 放进 SecurityContext。
 * 后面 `@PreAuthorize("@authz.allow('…')")` 读这里的 [LoginUser]：
 * reserved 超管直接放行，普通账号比对权限码（与角色挂载一致）。
 * 免登录路径（见 [PublicPaths]）跳过本过滤器（[shouldNotFilter]）。
 *
 * SSE / 异步派发：须把上下文存入 [RequestAttributeSecurityContextRepository]，
 * 否则 ASYNC 二次鉴权时变成匿名，响应已提交后会打
 * 「Unable to handle the Spring Security Exception because the response is already committed」。
 */
@Component
class JwtAuthFilter(
	private val jwtService: JwtService,
	private val loginUserCache: LoginUserLoader,
	private val objectMapper: ObjectMapper,
) : OncePerRequestFilter() {
	private val securityContextRepository: SecurityContextRepository =
		RequestAttributeSecurityContextRepository()

	override fun shouldNotFilter(request: HttpServletRequest): Boolean =
		PublicPaths.skipJwt(request.servletPath)

	/** ASYNC 派发也要能恢复/重放 JWT 上下文（SSE 结束时）。 */
	override fun shouldNotFilterAsyncDispatch(): Boolean = false

	override fun doFilterInternal(
		request: HttpServletRequest,
		response: HttpServletResponse,
		filterChain: FilterChain,
	) {
		val token = AuthCookies.accessToken(request)
		if (token.isNullOrBlank()) {
			filterChain.doFilter(request, response)
			return
		}
		try {
			val subject = jwtService.parseAccessToken(token)
			val loaded = loginUserCache.get(subject.userId, subject.empNo)
			val tokenId = subject.tokenId.trim().takeIf { it.isNotEmpty() }
			val user = if (tokenId == null) loaded else loaded.copy(accessTokenId = tokenId)
			val authorities = buildList {
				user.permissions.forEach { add(SimpleGrantedAuthority(it)) } // 权限码，给 hasAuthority 用
				user.roles.forEach { add(SimpleGrantedAuthority("ROLE_$it")) } // 角色，给 hasRole 用
			}
			val authentication = UsernamePasswordAuthenticationToken(user, null, authorities)
			val context = SecurityContextHolder.createEmptyContext()
			context.authentication = authentication
			SecurityContextHolder.setContext(context)
			securityContextRepository.saveContext(context, request, response)
			filterChain.doFilter(request, response)
		} catch (ex: Exception) {
			val message = if (ex is BizException) ex.message ?: "未登录或登录已过期" else "未登录或登录已过期"
			writeUnauthorized(response, message)
		}
	}

	private fun writeUnauthorized(response: HttpServletResponse, message: String) {
		if (response.isCommitted) return
		response.status = HttpServletResponse.SC_UNAUTHORIZED
		response.contentType = MediaType.APPLICATION_JSON_VALUE
		response.characterEncoding = Charsets.UTF_8.name()
		objectMapper.writeValue(response.outputStream, ApiResult.fail(ApiCodes.UNAUTHORIZED, message))
	}
}
