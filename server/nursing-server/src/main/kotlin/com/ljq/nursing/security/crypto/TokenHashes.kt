package com.ljq.nursing.security.crypto

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** refresh Token 入库只存 SHA-256，库被拖走也不能直接拿去刷新。 */
object TokenHashes {
	fun sha256Hex(value: String): String {
		val digest = MessageDigest.getInstance("SHA-256")
		val bytes = digest.digest(value.toByteArray(StandardCharsets.UTF_8))
		return bytes.joinToString("") { b -> "%02x".format(b) }
	}
}
