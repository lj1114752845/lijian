package com.ljq.nursing.common.api

/**
 * 统一 JSON 外壳，前端只认 `code / message / data`。
 * `code == 1` 成功；业务失败也会尽量带 HTTP 状态码（401/403 等）。
 */
data class ApiResult<T>(
	val code: Int,
	val message: String,
	val data: T? = null,
) {
	companion object {
		fun <T> ok(data: T? = null, message: String = "ok"): ApiResult<T> {
			return ApiResult(ApiCodes.OK, message, data)
		}

		fun fail(code: Int, message: String): ApiResult<Nothing> {
			return ApiResult(code, message, null)
		}
	}
}

object ApiCodes {
	const val OK = 1
	const val BAD_REQUEST = 400
	const val UNAUTHORIZED = 401
	const val FORBIDDEN = 403
	const val CONFLICT = 409
	/** 限流（通知发送等写操作防轰炸） */
	const val TOO_MANY_REQUESTS = 429
	const val ERROR = 500
}
