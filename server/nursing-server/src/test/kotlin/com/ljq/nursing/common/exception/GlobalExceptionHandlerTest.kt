package com.ljq.nursing.common.exception

import com.ljq.nursing.common.api.ApiCodes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.web.server.ResponseStatusException
import java.sql.SQLException

class GlobalExceptionHandlerTest {
	private val handler = GlobalExceptionHandler()

	@Test
	fun `BizException keeps status and message`() {
		val res = handler.handleBiz(BizException.conflict("科室编码已存在"))
		assertEquals(HttpStatus.CONFLICT, res.statusCode)
		assertEquals(ApiCodes.CONFLICT, res.body!!.code)
		assertEquals("科室编码已存在", res.body!!.message)
	}

	@Test
	fun `ResponseStatusException maps unauthorized`() {
		val res = handler.handleResponseStatus(
			ResponseStatusException(HttpStatus.UNAUTHORIZED, "token invalid"),
		)
		assertEquals(HttpStatus.UNAUTHORIZED, res.statusCode)
		assertEquals(ApiCodes.UNAUTHORIZED, res.body!!.code)
		assertEquals("token invalid", res.body!!.message)
	}

	@Test
	fun `AuthenticationException is 401`() {
		val res = handler.handleAuth(BadCredentialsException("bad"))
		assertEquals(HttpStatus.UNAUTHORIZED, res.statusCode)
		assertEquals(ApiCodes.UNAUTHORIZED, res.body!!.code)
	}

	@Test
	fun `AccessDeniedException is 403`() {
		val res = handler.handleDenied(AccessDeniedException("no"))
		assertEquals(HttpStatus.FORBIDDEN, res.statusCode)
		assertEquals(ApiCodes.FORBIDDEN, res.body!!.code)
	}

	@Test
	fun `unique DataAccessException becomes conflict with mapped message`() {
		val ex = DuplicateKeyException("Duplicate entry 'NK' for key 'uk_lmn_sys_dept_code'")
		val res = handler.handleDataAccess(ex)
		assertEquals(HttpStatus.CONFLICT, res.statusCode)
		assertEquals(ApiCodes.CONFLICT, res.body!!.code)
		assertEquals("科室编码已存在", res.body!!.message)
	}

	@Test
	fun `non-unique DataAccessException is 500 with tip`() {
		val root = SQLException("Table 'db.lmn_foo' doesn't exist")
		val ex = DataAccessResourceFailureException("query failed", root)
		val res = handler.handleDataAccess(ex)
		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, res.statusCode)
		assertEquals(ApiCodes.ERROR, res.body!!.code)
		assertTrue(res.body!!.message!!.contains("不存在") || res.body!!.message!!.contains("服务异常"))
	}

	@Test
	fun `generic Exception unique path becomes conflict`() {
		val ex = Exception("Duplicate entry 'x' for key 'uk_lmn_sys_dept_code'")
		val res = handler.handleOther(ex)!!
		assertEquals(HttpStatus.CONFLICT, res.statusCode)
		assertEquals("科室编码已存在", res.body!!.message)
	}

	@Test
	fun `client gone Exception returns null body`() {
		val ex = Exception("Broken pipe")
		assertNull(handler.handleOther(ex))
	}

	@Test
	fun `isClientGone detects nested eof`() {
		val nested = Exception("EofException", Exception("connection reset by peer"))
		assertTrue(GlobalExceptionHandler.isClientGone(nested))
	}

	@Test
	fun `FK integrity alone is not conflict`() {
		val ex = DataIntegrityViolationException("Cannot add or update a child row: a foreign key constraint fails")
		val res = handler.handleDataAccess(ex)
		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, res.statusCode)
		assertEquals(ApiCodes.ERROR, res.body!!.code)
	}
}
