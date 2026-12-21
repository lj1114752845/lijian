package com.ljq.nursing.common.exception

import com.ljq.nursing.common.api.ApiCodes
import org.springframework.http.HttpStatus

/** 业务失败：Service 里 throw，由 [GlobalExceptionHandler] 收成 JSON，不必在 Controller 里 try/catch。 */
class BizException(
	val code: Int,
	message: String,
	val httpStatus: HttpStatus = HttpStatus.BAD_REQUEST,
) : RuntimeException(message) {
	companion object {
		fun unauthorized(message: String = "未登录或登录已过期"): BizException {
			return BizException(ApiCodes.UNAUTHORIZED, message, HttpStatus.UNAUTHORIZED)
		}

		fun forbidden(message: String = "没有权限"): BizException {
			return BizException(ApiCodes.FORBIDDEN, message, HttpStatus.FORBIDDEN)
		}

		fun badRequest(message: String): BizException {
			return BizException(ApiCodes.BAD_REQUEST, message, HttpStatus.BAD_REQUEST)
		}

		fun conflict(message: String): BizException {
			return BizException(ApiCodes.CONFLICT, message, HttpStatus.CONFLICT)
		}
	}
}
