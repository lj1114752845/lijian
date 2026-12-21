package com.ljq.nursing.common.id

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

/**
 * 时间有序 UUID（类 UUID v7）：48bit 毫秒时间 + 随机，输出 32 位小写 hex（无横线）。
 * 供 lmn_sheet_record 等应用侧发号。
 */
object TimeOrderedUuid {
	private val random = SecureRandom()
	private val lastMs = AtomicLong(-1L)
	private val seq = AtomicLong(0)

	fun next(): String {
		var ms = System.currentTimeMillis()
		val prev = lastMs.get()
		if (ms == prev) {
			seq.incrementAndGet()
		} else {
			lastMs.set(ms)
			seq.set(random.nextInt(0x1000).toLong())
		}
		// 若同一毫秒序号溢出，推进毫秒
		var counter = seq.get()
		if (counter > 0xFFF) {
			ms += 1
			lastMs.set(ms)
			seq.set(0)
			counter = 0
		}
		val bytes = ByteArray(16)
		// 48-bit unix ms
		bytes[0] = ((ms ushr 40).toInt() and 0xFF).toByte()
		bytes[1] = ((ms ushr 32).toInt() and 0xFF).toByte()
		bytes[2] = ((ms ushr 24).toInt() and 0xFF).toByte()
		bytes[3] = ((ms ushr 16).toInt() and 0xFF).toByte()
		bytes[4] = ((ms ushr 8).toInt() and 0xFF).toByte()
		bytes[5] = (ms.toInt() and 0xFF).toByte()
		// version 7 nibble
		val c = counter.toInt()
		bytes[6] = (0x70 or ((c ushr 8) and 0x0F)).toByte()
		bytes[7] = (c and 0xFF).toByte()
		val rand = ByteArray(8)
		random.nextBytes(rand)
		// variant 10xxxxxx
		rand[0] = ((rand[0].toInt() and 0x3F) or 0x80).toByte()
		System.arraycopy(rand, 0, bytes, 8, 8)
		return bytes.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
	}
}
