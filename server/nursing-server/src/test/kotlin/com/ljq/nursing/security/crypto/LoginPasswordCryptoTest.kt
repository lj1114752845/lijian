package com.ljq.nursing.security.crypto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import java.security.spec.MGF1ParameterSpec

class LoginPasswordCryptoTest {
	@Test
	fun `encrypt with published public key then decrypt`() {
		val crypto = LoginPasswordCrypto()
		val payload = crypto.publicKeyPayload()
		assertEquals("RSA-OAEP", payload.algorithm)
		assertEquals("SHA-256", payload.hash)
		assertTrue(payload.publicKey.isNotBlank())

		val spki = Base64.getDecoder().decode(payload.publicKey)
		val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(spki))
		val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
		val oaep = OAEPParameterSpec(
			"SHA-256",
			"MGF1",
			MGF1ParameterSpec.SHA256,
			PSource.PSpecified.DEFAULT,
		)
		cipher.init(Cipher.ENCRYPT_MODE, publicKey, oaep)
		val encrypted = Base64.getEncoder().encodeToString(
			cipher.doFinal("Plain@Test1".toByteArray(Charsets.UTF_8)),
		)

		assertEquals("Plain@Test1", crypto.decryptPassword(encrypted))
	}
}
