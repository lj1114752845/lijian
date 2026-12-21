package com.ljq.nursing.modules.asr.application

import com.ljq.asr.WavUtil
import com.ljq.nursing.common.api.ApiCodes
import com.ljq.nursing.common.asr.AsrEngine
import com.ljq.nursing.common.exception.BizException
import com.ljq.nursing.config.AsrProperties
import com.ljq.nursing.modules.asr.api.dto.AsrFieldRequest
import com.ljq.nursing.modules.asr.api.dto.AsrFieldType
import com.ljq.nursing.modules.asr.api.dto.AsrVo
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

@Service
class AsrService(
	private val engine: AsrEngine,
	private val props: AsrProperties,
) {
	/** 引擎内部本身串行；这里只负责给排队设上限，超时让请求快速失败。 */
	private val permits = Semaphore(1, true)

	fun transcribe(file: MultipartFile, fields: List<AsrFieldRequest>): AsrVo {
		if (!engine.enabled) {
			throw BizException(
				ApiCodes.ERROR,
				"语音识别未配置（nursing.asr.model-dir）",
				HttpStatus.SERVICE_UNAVAILABLE,
			)
		}
		val specs = validateFields(fields)
		if (file.isEmpty) throw BizException.badRequest("音频文件不能为空")
		if (file.size > props.maxAudioBytes) {
			throw BizException.badRequest("音频文件过大（上限 ${props.maxAudioBytes / 1024 / 1024}MB）")
		}
		val audio = try {
			WavUtil.read(file.bytes)
		} catch (ex: IllegalArgumentException) {
			throw BizException.badRequest(ex.message ?: "不是合法的 WAV 文件")
		} catch (ex: RuntimeException) {
			// 畸形块长度可能越界，仍属上传内容不合法
			throw BizException.badRequest("不是合法的 WAV 文件")
		}
		if (audio.sampleRate <= 0) throw BizException.badRequest("WAV 采样率不合法")
		if (audio.samples.isEmpty()) throw BizException.badRequest("音频为空")
		if (audio.durationMs > props.maxAudioSeconds * 1000L) {
			throw BizException.badRequest("音频过长（上限 ${props.maxAudioSeconds} 秒）")
		}
		if (!permits.tryAcquire(props.queueTimeoutMs, TimeUnit.MILLISECONDS)) {
			throw BizException(ApiCodes.TOO_MANY_REQUESTS, "语音识别繁忙，请稍后重试", HttpStatus.TOO_MANY_REQUESTS)
		}
		val result = try {
			engine.transcribePcm(audio.samples, audio.sampleRate)
		} finally {
			permits.release()
		}
		val extracted = FieldExtractor.extract(result.normalized, specs)
		return AsrVo(
			text = result.normalized,
			values = extracted.values,
			outOfRange = extracted.outOfRange,
			missing = extracted.missing,
			costMs = result.costMs,
			audioMs = result.audioMs,
		)
	}

	private fun validateFields(fields: List<AsrFieldRequest>): List<AsrFieldRequest> {
		if (fields.isEmpty()) throw BizException.badRequest("fields 不能为空")
		if (fields.size > props.maxFields) {
			throw BizException.badRequest("字段数量超过上限 ${props.maxFields}")
		}
		val seen = HashSet<String>(fields.size)
		return fields.map { field ->
			val key = field.key.trim()
			if (key.isEmpty()) throw BizException.badRequest("字段 key 不能为空")
			if (key.length > 64) throw BizException.badRequest("字段 key 过长：$key")
			if (!seen.add(key)) throw BizException.badRequest("字段 key 重复：$key")
			if (field.type == AsrFieldType.NUMBER && field.min != null && field.max != null && field.min > field.max) {
				throw BizException.badRequest("字段 $key 的 min 大于 max")
			}
			field.copy(key = key)
		}
	}
}
