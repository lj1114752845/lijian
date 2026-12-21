package com.ljq.asr

import java.nio.charset.StandardCharsets

object WavUtil {
    data class Audio(val samples: FloatArray, val sampleRate: Int) {
        val durationMs: Long get() = samples.size * 1000L / sampleRate
    }

    fun read(bytes: ByteArray): Audio {
        require(bytes.size >= 44) { "不是合法的 WAV 文件" }
        require(String(bytes, 0, 4, StandardCharsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, StandardCharsets.US_ASCII) == "WAVE") { "不是合法的 WAV 文件" }

        var pos = 12
        var format = 1
        var channels = 1
        var sampleRate = 16000
        var bits = 16
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, StandardCharsets.US_ASCII)
            val rawSize = leInt(bytes, pos + 4)
            if (rawSize < 0) throw IllegalArgumentException("WAV 块长度不合法")
            val size = rawSize.toLong()
            val body = pos + 8
            val payloadEnd = body.toLong() + size
            if (payloadEnd > bytes.size) throw IllegalArgumentException("WAV 块长度超出文件")
            when (id) {
                "fmt " -> {
                    if (size < 16L) throw IllegalArgumentException("WAV fmt 块过短")
                    format = leShort(bytes, body)
                    channels = leShort(bytes, body + 2)
                    sampleRate = leInt(bytes, body + 4)
                    bits = leShort(bytes, body + 14)
                }
                "data" -> {
                    dataOffset = body
                    dataSize = size.toInt()
                }
            }
            // 块必须前进，且按 RIFF 规则跳过奇数字节填充；EOF 时允许省略最后补位。
            pos = (payloadEnd + (size and 1L)).toInt().coerceAtMost(bytes.size)
        }
        require(dataOffset >= 0 && dataSize > 0) { "WAV 缺少 data 块" }
        require(channels in 1..2) { "仅支持单/双声道" }
        require(format == 1 && bits == 16 || format == 3 && bits == 32) { "仅支持 16bit PCM 或 32bit float WAV" }

        val frames = dataSize / (channels * bits / 8)
        val mono = FloatArray(frames)
        var p = dataOffset
        for (i in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) {
                val v = if (format == 3) {
                    val raw = leInt(bytes, p)
                    Float.fromBits(raw)
                } else {
                    leShort(bytes, p).toShort().toFloat() / 32768f
                }
                p += bits / 8
                sum += v
            }
            mono[i] = sum / channels
        }
        return Audio(mono, sampleRate)
    }

    fun to16k(audio: Audio): Audio {
        if (audio.sampleRate == 16000) return audio
        val input = audio.samples
        if (input.isEmpty()) return Audio(FloatArray(0), 16000)
        val outLen = (input.size.toLong() * 16000 / audio.sampleRate).toInt()
        val out = FloatArray(outLen)
        val step = audio.sampleRate.toDouble() / 16000.0
        for (i in 0 until outLen) {
            val p = i * step
            val i0 = p.toInt().coerceAtMost(input.size - 1)
            val i1 = (i0 + 1).coerceAtMost(input.size - 1)
            val frac = (p - i0).toFloat()
            out[i] = input[i0] + (input[i1] - input[i0]) * frac
        }
        return Audio(out, 16000)
    }

    private fun leShort(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)

    private fun leInt(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
            ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
}
