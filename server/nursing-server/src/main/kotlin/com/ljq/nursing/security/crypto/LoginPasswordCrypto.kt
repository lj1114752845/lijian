package com.ljq.nursing.security.crypto

import com.ljq.nursing.common.exception.BizException
import org.springframework.stereotype.Component
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import java.security.spec.MGF1ParameterSpec

/**
 * 登录口令传输用 RSA：前端用公钥加密，后端私钥解密后再走 BCrypt。
 * 密钥进程内生成；重启后旧密文失效（仅影响进行中的登录请求）。
 */
@Component
class LoginPasswordCrypto {
	private val publicKey: RSAPublicKey
	private val privateKey: RSAPrivateKey
	private val publicKeySpkiBase64: String

	init {
		val gen = KeyPairGenerator.getInstance("RSA")
		gen.initialize(2048)
		val pair = gen.generateKeyPair()
		publicKey = pair.public as RSAPublicKey
		privateKey = pair.private as RSAPrivateKey
		publicKeySpkiBase64 = Base64.getEncoder().encodeToString(publicKey.encoded)
	}

	fun publicKeyPayload(): PasswordPublicKeyVo =
		PasswordPublicKeyVo(
			algorithm = "RSA-OAEP",
			hash = "SHA-256",
			publicKey = publicKeySpkiBase64,
		)

	/** 将前端传来的 Base64(RSA-OAEP 密文) 解成口令明文。 */
	fun decryptPassword(cipherTextBase64: String): String {
		val raw = cipherTextBase64.trim()
		if (raw.isEmpty()) {
			throw BizException.badRequest("请输入密码")
		}
		return try {
			val encrypted = Base64.getDecoder().decode(raw)
			val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
			val oaep = OAEPParameterSpec(
				"SHA-256",
				"MGF1",
				MGF1ParameterSpec.SHA256,
				PSource.PSpecified.DEFAULT,
			)
			cipher.init(Cipher.DECRYPT_MODE, privateKey, oaep)
			String(cipher.doFinal(encrypted), Charsets.UTF_8)
		} catch (_: Exception) {
			throw BizException.badRequest("密码解密失败，请刷新页面后重试")
		}
	}
}

data class PasswordPublicKeyVo(
	val algorithm: String,
	val hash: String,
	val publicKey: String,
)
