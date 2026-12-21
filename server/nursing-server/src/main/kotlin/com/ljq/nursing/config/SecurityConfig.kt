package com.ljq.nursing.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.api.ApiResult
import com.ljq.nursing.security.PublicPaths
import com.ljq.nursing.security.jwt.JwtAuthFilter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

/**
 * Spring Security 总开关（类似给所有 Retrofit 请求套一层 OkHttp 拦截器）。
 *
 * - EnableMethodSecurity：让 Controller 上的 PreAuthorize 生效
 * - 无 Session：每次请求靠 JWT，服务端不记登录态（STATELESS）
 * - 登录和刷新匿名可进；其它 API 必须已认证（过滤器里解析出登录人）
 * - RequestAttributeSecurityContextRepository：SSE 等 ASYNC 二次派发仍能读到登录态
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig(
	private val jwtAuthFilter: JwtAuthFilter,
	private val corsProperties: CorsProperties,
	private val objectMapper: ObjectMapper,
) {
	@Bean
	fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
		val corsEnabled = corsProperties.originPatterns.any { it.isNotBlank() }
		http
			.csrf { it.disable() } // 前后端分离 + JWT，不做表单 CSRF
			.cors { if (!corsEnabled) it.disable() }
			.httpBasic { it.disable() }
			.formLogin { it.disable() } // 不用浏览器跳转登录页
			.sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
			.securityContext {
				// 无 Session 时把上下文挂在 request attribute，供 ASYNC（SSE）派发复用
				it.securityContextRepository(RequestAttributeSecurityContextRepository())
			}
			.authorizeHttpRequests {
				if (corsEnabled) {
					it.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
				}
				// 免登录路径统一取自 PublicPaths（与 JwtAuthFilter 跳过解析同源），勿在此手写路径
				it.requestMatchers(HttpMethod.POST, PublicPaths.AUTH_LOGIN, PublicPaths.AUTH_REFRESH).permitAll()
				it.requestMatchers(HttpMethod.GET, PublicPaths.AUTH_PASSWORD_KEY, PublicPaths.AUTH_CAPTCHA).permitAll()
				it.requestMatchers(HttpMethod.GET, "${PublicPaths.PUBLIC_PREFIX}**").permitAll()
				// adapter 自暴露的入站 HTTP（无护理 JWT；厂家包内鉴权）
				it.requestMatchers(HttpMethod.POST, "${PublicPaths.HIS_INBOUND_PREFIX}**").permitAll()
				it.requestMatchers(HttpMethod.GET, PublicPaths.HEALTH).permitAll()
				it.requestMatchers("/v3/api-docs", "/v3/api-docs/**").authenticated()
				it.requestMatchers("/api/**").authenticated()
				it.anyRequest().permitAll()
			}
			.exceptionHandling {
				it.authenticationEntryPoint(jsonEntryPoint())
				it.accessDeniedHandler(jsonDeniedHandler())
			}
			.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter::class.java)
		return http.build()
	}

	/**
	 * 仅当 nursing.cors.origin-patterns 非空时生效。
	 * 开发默认关 CORS，前端走 Vite `/api`、`/uploads` 代理同源访问。
	 */
	@Bean
	fun corsConfigurationSource(): CorsConfigurationSource {
		val source = UrlBasedCorsConfigurationSource()
		val patterns = corsProperties.originPatterns.map { it.trim() }.filter { it.isNotEmpty() }
		if (patterns.isEmpty()) return source
		val config = CorsConfiguration()
		config.allowedOriginPatterns = patterns
		config.allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
		config.allowedHeaders = listOf("*")
		config.allowCredentials = true
		config.maxAge = 3600
		source.registerCorsConfiguration("/api/**", config)
		return source
	}

	/** 没带 Token 或 Token 无效时返回 HTTP 401 */
	private fun jsonEntryPoint(): AuthenticationEntryPoint {
		return AuthenticationEntryPoint { _, response, _ ->
			if (response.isCommitted) return@AuthenticationEntryPoint
			response.status = 401
			response.contentType = MediaType.APPLICATION_JSON_VALUE
			response.characterEncoding = Charsets.UTF_8.name()
			objectMapper.writeValue(response.outputStream, ApiResult.fail(ApiCodes.UNAUTHORIZED, "未登录或登录已过期"))
		}
	}

	/** 已登录但缺权限码时返回 HTTP 403 */
	private fun jsonDeniedHandler(): AccessDeniedHandler {
		return AccessDeniedHandler { _, response, _ ->
			if (response.isCommitted) return@AccessDeniedHandler
			response.status = 403
			response.contentType = MediaType.APPLICATION_JSON_VALUE
			response.characterEncoding = Charsets.UTF_8.name()
			objectMapper.writeValue(response.outputStream, ApiResult.fail(ApiCodes.FORBIDDEN, "没有权限"))
		}
	}
}
