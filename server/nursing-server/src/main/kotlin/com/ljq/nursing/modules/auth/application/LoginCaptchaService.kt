package com.ljq.nursing.modules.auth.application

import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.modules.auth.api.dto.CaptchaChallengeVo
import org.springframework.stereotype.Service
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom
import javax.imageio.ImageIO

/**
 * 自建图形验证码：内存短时票据，登录时一次性消费。
 * 字符集避开易混字形（0/O、1/I/l）；TTL 5 分钟。
 */
@Service
class LoginCaptchaService {
	private data class Ticket(val code: String, val expiresAtMs: Long)

	private val tickets = ConcurrentHashMap<String, Ticket>()

	fun issue(): CaptchaChallengeVo {
		purgeExpired()
		evictOldestIfOverCap()
		val id = UUID.randomUUID().toString().replace("-", "")
		val code = randomCode(CODE_LEN)
		tickets[id] = Ticket(code, System.currentTimeMillis() + TTL_MS)
		return CaptchaChallengeVo(
			captchaId = id,
			imageBase64 = renderPngBase64(code),
		)
	}

	/** 校验并作废；失败抛业务异常。 */
	fun consume(captchaId: String?, captchaCode: String?) {
		val id = captchaId?.trim().orEmpty()
		val answer = captchaCode?.trim().orEmpty()
		if (id.isEmpty() || answer.isEmpty()) {
			throw BizException.badRequest("请输入验证码")
		}
		val ticket = tickets.remove(id)
			?: throw BizException.badRequest("验证码已失效，请刷新")
		if (ticket.expiresAtMs < System.currentTimeMillis()) {
			throw BizException.badRequest("验证码已失效，请刷新")
		}
		if (!ticket.code.equals(answer, ignoreCase = true)) {
			throw BizException.badRequest("验证码错误")
		}
	}

	private fun purgeExpired() {
		val now = System.currentTimeMillis()
		tickets.entries.removeIf { it.value.expiresAtMs < now }
	}

	/** 超限淘汰 expires 最早的票据，避免短时刷爆内存。 */
	private fun evictOldestIfOverCap() {
		while (tickets.size >= MAX_SIZE) {
			val oldest = tickets.entries.minByOrNull { it.value.expiresAtMs } ?: break
			tickets.remove(oldest.key, oldest.value)
		}
	}

	private fun randomCode(len: Int): String {
		val rnd = ThreadLocalRandom.current()
		val chars = CharArray(len) { ALPHABET[rnd.nextInt(ALPHABET.size)] }
		return String(chars)
	}

	private fun renderPngBase64(code: String): String {
		val width = 120
		val height = 40
		val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
		val g = image.createGraphics()
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
			g.color = Color(244, 248, 251)
			g.fillRect(0, 0, width, height)
			val rnd = ThreadLocalRandom.current()
			for (i in 0 until 6) {
				g.color = Color(180 + rnd.nextInt(50), 190 + rnd.nextInt(40), 200 + rnd.nextInt(40))
				g.drawLine(rnd.nextInt(width), rnd.nextInt(height), rnd.nextInt(width), rnd.nextInt(height))
			}
			for (i in 0 until 40) {
				g.color = Color(160 + rnd.nextInt(70), 170 + rnd.nextInt(60), 180 + rnd.nextInt(50))
				g.fillRect(rnd.nextInt(width), rnd.nextInt(height), 1, 1)
			}
			val font = Font(Font.SANS_SERIF, Font.BOLD, 24)
			g.font = font
			val metrics = g.fontMetrics
			val charW = width / (code.length + 1)
			for (i in code.indices) {
				g.color = Color(30 + rnd.nextInt(80), 50 + rnd.nextInt(80), 90 + rnd.nextInt(80))
				val x = charW * (i + 1) - metrics.charWidth(code[i]) / 2
				val y = (height + metrics.ascent - metrics.descent) / 2 + rnd.nextInt(5) - 2
				val angle = (rnd.nextDouble() - 0.5) * 0.4
				val old = g.transform
				g.transform = AffineTransform.getRotateInstance(angle, x.toDouble(), y.toDouble())
				g.drawString(code[i].toString(), x, y)
				g.transform = old
			}
		} finally {
			g.dispose()
		}
		val out = ByteArrayOutputStream()
		ImageIO.write(image, "png", out)
		return Base64.getEncoder().encodeToString(out.toByteArray())
	}

	companion object {
		private const val TTL_MS = 5 * 60_000L
		private const val CODE_LEN = 4
		/** 内存票据上限；issue 前 purge 后仍超限则淘汰最旧 expires。 */
		internal const val MAX_SIZE = 2000
		/** 避开 0/O、1/I/l 等易混字符。 */
		private val ALPHABET = "ACDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray()
	}
}
