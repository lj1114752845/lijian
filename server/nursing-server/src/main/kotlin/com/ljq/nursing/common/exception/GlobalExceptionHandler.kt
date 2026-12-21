package com.ljq.nursing.common.exception

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.api.ApiResult
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageConversionException
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.resource.NoResourceFoundException

/**
 * 全局异常转 JSON。
 * `@RestControllerAdvice` 类似给所有接口套一层 try/catch，避免堆栈直接吐给前端。
 */
@RestControllerAdvice
class GlobalExceptionHandler {
	private val log = LoggerFactory.getLogger(javaClass)

	@ExceptionHandler(BizException::class)
	fun handleBiz(ex: BizException): ResponseEntity<ApiResult<Nothing>> {
		return ResponseEntity.status(ex.httpStatus).body(ApiResult.fail(ex.code, ex.message ?: "请求失败"))
	}

	/**
	 * adapter 入站鉴权/转换等用 [ResponseStatusException]；不可落入通用 [Exception] 变成 500。
	 */
	@ExceptionHandler(ResponseStatusException::class)
	fun handleResponseStatus(ex: ResponseStatusException): ResponseEntity<ApiResult<Nothing>> {
		val status = HttpStatus.resolve(ex.statusCode.value()) ?: HttpStatus.INTERNAL_SERVER_ERROR
		val code = when (status) {
			HttpStatus.UNAUTHORIZED -> ApiCodes.UNAUTHORIZED
			HttpStatus.FORBIDDEN -> ApiCodes.FORBIDDEN
			HttpStatus.CONFLICT -> ApiCodes.CONFLICT
			HttpStatus.BAD_REQUEST -> ApiCodes.BAD_REQUEST
			else -> if (status.is4xxClientError) ApiCodes.BAD_REQUEST else ApiCodes.ERROR
		}
		val message = ex.reason?.trim()?.ifBlank { null } ?: status.reasonPhrase
		if (status.is5xxServerError) {
			log.error("ResponseStatusException {}: {}", status.value(), message)
		} else {
			log.warn("ResponseStatusException {}: {}", status.value(), message)
		}
		return ResponseEntity.status(status).body(ApiResult.fail(code, message))
	}

	@ExceptionHandler(MethodArgumentNotValidException::class)
	fun handleValid(ex: MethodArgumentNotValidException): ResponseEntity<ApiResult<Nothing>> {
		val message = ex.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: "参数不正确"
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResult.fail(ApiCodes.BAD_REQUEST, message))
	}

	/** 缺必填请求参数 → 400（此前无处理器冒 500）。 */
	@ExceptionHandler(MissingServletRequestParameterException::class)
	fun handleMissingParam(ex: MissingServletRequestParameterException): ResponseEntity<ApiResult<Nothing>> =
		ResponseEntity.status(HttpStatus.BAD_REQUEST)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, "缺少必填参数：${ex.parameterName}"))

	/** 请求体媒体类型不符（如 multipart 端点收 JSON）→ 415（此前冒 500）。 */
	@ExceptionHandler(HttpMediaTypeNotSupportedException::class)
	fun handleMediaType(ex: HttpMediaTypeNotSupportedException): ResponseEntity<ApiResult<Nothing>> =
		ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, "请求内容类型不支持：${ex.contentType}"))

	/** 路径/查询参数类型不匹配（如 id 传非数字）→ 400（此前冒 500）。 */
	@ExceptionHandler(MethodArgumentTypeMismatchException::class)
	fun handleTypeMismatch(ex: MethodArgumentTypeMismatchException): ResponseEntity<ApiResult<Nothing>> =
		ResponseEntity.status(HttpStatus.BAD_REQUEST)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, "参数类型不正确：${ex.name}"))

	@ExceptionHandler(HttpMessageNotReadableException::class)
	fun handleUnreadable(ex: HttpMessageNotReadableException): ResponseEntity<ApiResult<Nothing>> {
		val cause = ex.mostSpecificCause.message ?: ex.message
		log.warn("请求体无法解析: {}", cause)
		val tip = when {
			cause?.contains("non-nullable type", ignoreCase = true) == true ||
				cause?.contains("because parameter", ignoreCase = true) == true ->
				"请求参数不正确（字段类型不匹配或必填结构缺失）"
			else -> "请求参数不正确"
		}
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, tip))
	}

	/** 如请求体误绑 JsonNode 等类型定义错误 → 400，避免笼统 500。 */
	@ExceptionHandler(HttpMessageConversionException::class)
	fun handleMessageConversion(ex: HttpMessageConversionException): ResponseEntity<ApiResult<Nothing>> {
		val cause = ex.mostSpecificCause.message ?: ex.message
		log.warn("请求体转换失败: {}", cause)
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, "请求体字段类型不正确"))
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException::class)
	fun handleMethodNotSupported(ex: HttpRequestMethodNotSupportedException): ResponseEntity<ApiResult<Nothing>> {
		log.warn("HTTP 方法不支持: {} {}", ex.method, ex.message)
		return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
			.body(ApiResult.fail(ApiCodes.BAD_REQUEST, "请求方法不正确"))
	}

	@ExceptionHandler(AuthenticationException::class)
	fun handleAuth(ex: AuthenticationException): ResponseEntity<ApiResult<Nothing>> {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
			.body(ApiResult.fail(ApiCodes.UNAUTHORIZED, "未登录或登录已过期"))
	}

	@ExceptionHandler(AccessDeniedException::class)
	fun handleDenied(ex: AccessDeniedException): ResponseEntity<ApiResult<Nothing>> {
		return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResult.fail(ApiCodes.FORBIDDEN, "没有权限"))
	}

	/**
	 * SSE/长连接：客户端刷新、关页、代理掐断后响应已不可写。
	 * 再写 JSON 会二次失败；只记 debug，不返回 body。
	 */
	@ExceptionHandler(AsyncRequestNotUsableException::class)
	fun handleAsyncGone(ex: AsyncRequestNotUsableException) {
		log.debug("异步响应已不可用（多为 SSE 客户端断开）: {}", ex.message)
	}

	/**
	 * 浏览器常自动请求 /favicon.ico 等静态路径；API 服务无资源属正常，勿打 ERROR 吓实施。
	 */
	@ExceptionHandler(NoResourceFoundException::class)
	fun handleNoResource(ex: NoResourceFoundException): ResponseEntity<Void> {
		log.debug("静态资源不存在: {}", ex.resourcePath)
		return ResponseEntity.notFound().build()
	}

	/**
	 * 唯一冲突常以 UncategorizedSQLException 出现，不能只拦 DuplicateKeyException。
	 */
	@ExceptionHandler(DataAccessException::class)
	fun handleDataAccess(ex: DataAccessException): ResponseEntity<ApiResult<Nothing>> {
		if (UniqueConflicts.looksLikeUnique(ex)) {
			return conflictResponse(ex)
		}
		val tip = dataAccessTip(ex)
		log.error("数据访问异常: {}", tip, ex)
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
			.body(ApiResult.fail(ApiCodes.ERROR, tip))
	}

	/** 大屏存过未安装等常见库错误给出可读提示，避免一律「服务异常」。 */
	private fun dataAccessTip(ex: DataAccessException): String {
		val raw = buildString {
			var current: Throwable? = ex
			while (current != null) {
				append(' ').append(current.message.orEmpty())
				current = current.cause
			}
		}
		val lower = raw.lowercase()
		return when {
			"does not exist" in lower || "doesn't exist" in lower || "不存在" in raw -> {
				val proc = Regex("""(?i)(usp_[A-Za-z0-9_]+)""").find(raw)
				val table = Regex("""(?i)(lmn_[A-Za-z0-9_]+)""").find(raw)
				when {
					proc != null -> "存储过程 ${proc.groupValues[1]} 不存在，请执行 gradlew installDashProcedures"
					table != null -> "表 ${table.groupValues[1]} 不存在，请执行 gradlew createSheetTables 重建（开发库）"
					else -> "存储过程或表不存在，请检查是否已安装（过程：gradlew installAllProcedures；表结构：gradlew createSheetTables）"
				}
			}
			"syntax error" in lower || "you have an error in your sql" in lower -> "SQL 语法错误，请检查存储过程"
			"unknown column" in lower || "doesn't have a corresponding column" in lower -> {
				val col = Regex("""(?i)unknown column '([^']+)'""").find(raw)
				if (col != null) "数据库缺列 ${col.groupValues[1]}，请执行 gradlew createSheetTables"
				else "数据库列与代码不一致，请按现行 SQL 重建或种子补齐"
			}
			"data truncation" in lower || "data too long" in lower -> "写入数据过长或类型不匹配"
			else -> "服务异常"
		}
	}

	@ExceptionHandler(Exception::class)
	fun handleOther(ex: Exception): ResponseEntity<ApiResult<Nothing>>? {
		// 兜底：个别驱动异常未包成 DataAccessException
		if (UniqueConflicts.looksLikeUnique(ex)) {
			return conflictResponse(ex)
		}
		if (isClientGone(ex)) {
			log.debug("客户端已断开: {}", ex.message)
			return null
		}
		log.error("未处理异常", ex)
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
			.body(ApiResult.fail(ApiCodes.ERROR, "服务异常"))
	}

	private fun conflictResponse(ex: Throwable): ResponseEntity<ApiResult<Nothing>> {
		val message = UniqueConflicts.resolveConflictMessage(ex)
		log.warn("数据完整性冲突: {} | {}", message, ex.message)
		return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResult.fail(ApiCodes.CONFLICT, message))
	}

	companion object {
		fun isClientGone(ex: Throwable): Boolean {
			var current: Throwable? = ex
			while (current != null) {
				when (current) {
					is AsyncRequestNotUsableException -> return true
				}
				val name = current.javaClass.name
				if (name.endsWith("ClientAbortException") || name.endsWith("EofException")) return true
				val msg = current.message.orEmpty().lowercase()
				if (
					"broken pipe" in msg ||
					"connection reset" in msg ||
					"response not usable" in msg
				) {
					return true
				}
				current = current.cause
			}
			return false
		}
	}
}
