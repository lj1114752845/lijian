import forge from 'node-forge'

/**
 * 登录口令：拉公钥 → RSA-OAEP(SHA-256) 加密 → Base64。不依赖 crypto.subtle（内网 HTTP 也能用）。
 * 同源副本（刻意不抽 npm 包，避免扩大 monorepo）：nursing / nurqctl / nursys-plat / nur_dash。
 */

export interface PasswordPublicKey {
  algorithm: string
  hash: string
  publicKey: string
}

export async function fetchPasswordPublicKey(): Promise<PasswordPublicKey> {
  const res = await fetch('/api/auth/password-key')
  const body = (await res.json()) as {
    code: number
    message: string
    data: PasswordPublicKey | null
  }
  if (!res.ok || body.code !== 1 || !body.data?.publicKey) {
    throw new Error(body.message || '获取加密公钥失败')
  }
  return body.data
}

export async function encryptLoginPassword(plain: string, publicKeySpkiB64: string): Promise<string> {
  const der = forge.util.decode64(publicKeySpkiB64.trim())
  const asn1 = forge.asn1.fromDer(der)
  const publicKey = forge.pki.publicKeyFromAsn1(asn1)
  const encrypted = publicKey.encrypt(forge.util.encodeUtf8(plain), 'RSA-OAEP', {
    md: forge.md.sha256.create(),
    mgf1: { md: forge.md.sha256.create() },
  })
  return forge.util.encode64(encrypted)
}
