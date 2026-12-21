package com.ljq.asr

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WavUtilTest {

    @Test
    fun `解析 16k 单声道`() {
        val samples = ShortArray(16000) { (sin(it / 10.0) * 8000).toInt().toShort() }
        val audio = WavUtil.read(wav(samples, 16000, 1))
        assertEquals(16000, audio.sampleRate)
        assertEquals(16000, audio.samples.size)
        assertEquals(1000L, audio.durationMs)
        assertTrue(audio.samples.any { it != 0f })
    }

    @Test
    fun `双声道 44k 重采样到 16k`() {
        val frames = 44100
        val samples = ShortArray(frames * 2) { i -> (sin(i / 5.0) * 5000).toInt().toShort() }
        val audio = WavUtil.to16k(WavUtil.read(wav(samples, 44100, 2)))
        assertEquals(16000, audio.sampleRate)
        assertEquals(16000, audio.samples.size)
        assertEquals(1000L, audio.durationMs)
    }

    @Test
    fun `非 wav 报错`() {
        val err = runCatching { WavUtil.read("hello".toByteArray()) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
    }

    @Test
    fun `畸形负块长度立即拒绝而不是死循环`() {
        listOf(-8, -9).forEach { badSize ->
            val bytes = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray())
                .putInt(56)
                .put("WAVE".toByteArray())
                .put("junk".toByteArray())
                .putInt(badSize)
                .array()
            val err = runCatching { WavUtil.read(bytes) }.exceptionOrNull()
            assertTrue(err is IllegalArgumentException, "size=$badSize 应快速拒绝")
        }
    }

    @Test
    fun `块长度超出文件立即拒绝`() {
        val bytes = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray())
            .putInt(56)
            .put("WAVE".toByteArray())
            .put("junk".toByteArray())
            .putInt(1000)
            .array()
        val err = runCatching { WavUtil.read(bytes) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
    }

    private fun wav(samples: ShortArray, sampleRate: Int, channels: Int): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray())
        out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort())
        out.putInt(sampleRate).putInt(sampleRate * channels * 2)
        out.putShort((channels * 2).toShort()).putShort(16)
        out.put("data".toByteArray()).putInt(dataSize)
        for (s in samples) out.putShort(s)
        return out.array()
    }
}
