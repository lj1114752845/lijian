package com.ljq.nursing.modules.asr.application

import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.asr.AsrEngine
import com.ljq.nursing.common.asr.AsrResult
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.AsrProperties
import com.ljq.nursing.modules.asr.api.dto.AsrFieldRequest
import com.ljq.nursing.modules.asr.api.dto.AsrFieldType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.quality.Strictness
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockMultipartFile
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.ByteOrder

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AsrServiceTest {

	@Mock
	lateinit var engine: AsrEngine

	private lateinit var props: AsrProperties
	private lateinit var service: AsrService

	@BeforeEach
	fun setUp() {
		props = AsrProperties(
			maxAudioSeconds = 60,
			maxAudioBytes = 1_000_000,
			maxFields = 5,
			queueTimeoutMs = 1_000,
		)
		whenever(engine.enabled).thenReturn(true)
		service = AsrService(engine, props)
	}

	@Test
	fun `未配置模型返回 503`() {
		whenever(engine.enabled).thenReturn(false)
		val ex = assertThrows(BizException::class.java) {
			service.transcribe(file(wav()), listOf(AsrFieldRequest("体温")))
		}
		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.httpStatus)
	}

	@Test
	fun `空 fields 拒绝`() {
		assertBadRequest { service.transcribe(file(wav()), emptyList()) }
		verify(engine, never()).transcribePcm(any<FloatArray>(), any())
	}

	@Test
	fun `重复 key 拒绝`() {
		assertBadRequest {
			service.transcribe(file(wav()), listOf(AsrFieldRequest("体温"), AsrFieldRequest("体温")))
		}
	}

	@Test
	fun `min 大于 max 拒绝`() {
		assertBadRequest {
			service.transcribe(
				file(wav()),
				listOf(AsrFieldRequest("体温", min = BigDecimal("42"), max = BigDecimal("34"))),
			)
		}
	}

	@Test
	fun `字段数量超限拒绝`() {
		val fields = (1..6).map { AsrFieldRequest("k$it") }
		assertBadRequest { service.transcribe(file(wav()), fields) }
	}

	@Test
	fun `空音频拒绝`() {
		assertBadRequest { service.transcribe(file(ByteArray(0)), listOf(AsrFieldRequest("体温"))) }
	}

	@Test
	fun `非 wav 拒绝`() {
		assertBadRequest {
			service.transcribe(file("hello".toByteArray()), listOf(AsrFieldRequest("体温")))
		}
	}

	@Test
	fun `音频过大拒绝`() {
		props.maxAudioBytes = 10
		assertBadRequest { service.transcribe(file(wav()), listOf(AsrFieldRequest("体温"))) }
	}

	@Test
	fun `音频过长拒绝`() {
		props.maxAudioSeconds = 0
		assertBadRequest { service.transcribe(file(wav()), listOf(AsrFieldRequest("体温"))) }
	}

	@Test
	fun `成功返回 key 值与耗时`() {
		whenever(engine.transcribePcm(any<FloatArray>(), any())).thenReturn(
			AsrResult("体温三十七度二，身高一百七十", "体温37.2，身高170", 120, 900),
		)
		val vo = service.transcribe(
			file(wav()),
			listOf(
				AsrFieldRequest("体温", min = BigDecimal("34"), max = BigDecimal("42")),
				AsrFieldRequest("身高", min = BigDecimal("50"), max = BigDecimal("250")),
			),
		)
		assertEquals("体温37.2，身高170", vo.text)
		assertEquals(BigDecimal("37.2"), vo.values["体温"])
		assertEquals(BigDecimal("170"), vo.values["身高"])
		assertTrue(vo.outOfRange.isEmpty())
		assertTrue(vo.missing.isEmpty())
		assertEquals(120L, vo.costMs)
		assertEquals(900L, vo.audioMs)
		verify(engine).transcribePcm(any<FloatArray>(), any())
	}

	@Test
	fun `越界返回值并标记`() {
		whenever(engine.transcribePcm(any<FloatArray>(), any())).thenReturn(
			AsrResult("体温45", "体温45", 10, 500),
		)
		val vo = service.transcribe(
			file(wav()),
			listOf(AsrFieldRequest("体温", min = BigDecimal("34"), max = BigDecimal("42"))),
		)
		assertEquals(BigDecimal("45"), vo.values["体温"])
		assertEquals(listOf("体温"), vo.outOfRange)
	}

	@Test
	fun `文本字段返回字符串`() {
		whenever(engine.transcribePcm(any<FloatArray>(), any())).thenReturn(
			AsrResult("病情观察，病人病情稳定", "病情观察病人病情稳定", 10, 500),
		)
		val vo = service.transcribe(
			file(wav()),
			listOf(AsrFieldRequest("病情观察", type = AsrFieldType.TEXT)),
		)
		assertEquals("病人病情稳定", vo.values["病情观察"])
		assertTrue(vo.missing.isEmpty())
	}

	@Test
	fun `未识别 key 返回 null 并列入 missing`() {
		whenever(engine.transcribePcm(any<FloatArray>(), any())).thenReturn(
			AsrResult("身高170", "身高170", 10, 500),
		)
		val vo = service.transcribe(
			file(wav()),
			listOf(AsrFieldRequest("体温"), AsrFieldRequest("身高")),
		)
		assertNull(vo.values["体温"])
		assertEquals(listOf("体温"), vo.missing)
		assertEquals(BigDecimal("170"), vo.values["身高"])
	}

	private fun assertBadRequest(block: () -> Unit) {
		val ex = assertThrows(BizException::class.java) { block() }
		assertEquals(ApiCodes.BAD_REQUEST, ex.code)
	}

	private fun file(bytes: ByteArray): MockMultipartFile =
		MockMultipartFile("audio", "a.wav", "audio/wav", bytes)

	private fun wav(seconds: Double = 0.1): ByteArray {
		val frames = (16000 * seconds).toInt().coerceAtLeast(1)
		val dataSize = frames * 2
		val out = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
		out.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray())
		out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
		out.putInt(16000).putInt(16000 * 2)
		out.putShort(2).putShort(16)
		out.put("data".toByteArray()).putInt(dataSize)
		repeat(frames) { out.putShort(0) }
		return out.array()
	}
}
