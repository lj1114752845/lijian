package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.exception.BizException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class LoginCaptchaServiceTest {

	private val service = LoginCaptchaService()

	@Test
	fun `issue returns id and png base64`() {
		val vo = service.issue()
		assertTrue(vo.captchaId.isNotBlank())
		assertTrue(vo.imageBase64.isNotBlank())
		val bytes = Base64.getDecoder().decode(vo.imageBase64)
		assertTrue(bytes.size > 32)
		// PNG magic
		assertEquals(0x89.toByte(), bytes[0])
		assertEquals('P'.code.toByte(), bytes[1])
		assertEquals('N'.code.toByte(), bytes[2])
		assertEquals('G'.code.toByte(), bytes[3])
	}

	@Test
	fun `correct answer succeeds once case-insensitive`() {
		val vo = service.issue()
		val code = peekCode(vo.captchaId)
		service.consume(vo.captchaId, code.lowercase())
		val again = assertThrows(BizException::class.java) {
			service.consume(vo.captchaId, code)
		}
		assertEquals("验证码已失效，请刷新", again.message)
	}

	@Test
	fun `wrong answer fails and ticket is consumed`() {
		val vo = service.issue()
		val ex = assertThrows(BizException::class.java) {
			service.consume(vo.captchaId, "ZZZZ")
		}
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
		assertEquals("验证码错误", ex.message)
		val again = assertThrows(BizException::class.java) {
			service.consume(vo.captchaId, "ZZZZ")
		}
		assertEquals("验证码已失效，请刷新", again.message)
	}

	@Suppress("UNCHECKED_CAST")
	private fun peekCode(captchaId: String): String {
		val field = LoginCaptchaService::class.java.getDeclaredField("tickets")
		field.isAccessible = true
		val map = field.get(service) as java.util.concurrent.ConcurrentHashMap<String, Any>
		val ticket = map[captchaId] ?: error("missing ticket")
		val codeField = ticket.javaClass.getDeclaredField("code")
		codeField.isAccessible = true
		return codeField.get(ticket) as String
	}

	@Test
	fun `blank captcha is rejected`() {
		val ex = assertThrows(BizException::class.java) {
			service.consume("", "")
		}
		assertEquals("请输入验证码", ex.message)
	}

	@Test
	fun `unknown id is rejected`() {
		val ex = assertThrows(BizException::class.java) {
			service.consume("no-such-id", "ABCD")
		}
		assertEquals("验证码已失效，请刷新", ex.message)
	}

	@Test
	fun `issue produces distinct tickets`() {
		val a = service.issue()
		val b = service.issue()
		assertFalse(a.captchaId == b.captchaId)
	}

	@Test
	fun `issue evicts oldest ticket when at max size`() {
		val tickets = ticketMap()
		val ticketClass = Class.forName("com.ljq.nursing.modules.auth.application.LoginCaptchaService\$Ticket")
		val ctor = ticketClass.declaredConstructors.first()
		ctor.isAccessible = true
		val base = System.currentTimeMillis() + 60_000L
		for (i in 0 until LoginCaptchaService.MAX_SIZE) {
			tickets[i.toString()] = ctor.newInstance("AAAA", base + i)
		}
		assertEquals(LoginCaptchaService.MAX_SIZE, tickets.size)

		val vo = service.issue()
		assertTrue(tickets.size <= LoginCaptchaService.MAX_SIZE)
		assertTrue(tickets.containsKey(vo.captchaId))
		assertFalse(tickets.containsKey("0"), "expires 最早的票据应被淘汰")
	}

	@Suppress("UNCHECKED_CAST")
	private fun ticketMap(): java.util.concurrent.ConcurrentHashMap<String, Any> {
		val field = LoginCaptchaService::class.java.getDeclaredField("tickets")
		field.isAccessible = true
		return field.get(service) as java.util.concurrent.ConcurrentHashMap<String, Any>
	}
}
