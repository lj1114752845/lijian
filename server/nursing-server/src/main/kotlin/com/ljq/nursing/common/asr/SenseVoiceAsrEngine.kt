package com.ljq.nursing.common.asr

import com.ljq.asr.SenseVoiceEngine
import java.nio.file.Path

/** SenseVoice 引擎适配：把库的 Transcript 收敛为宿主自有结果类型。 */
class SenseVoiceAsrEngine(
	modelDir: Path,
	threads: Int?,
	language: String,
) : AsrEngine {
	private val engine = SenseVoiceEngine(
		modelDir = modelDir,
		threads = threads ?: SenseVoiceEngine.defaultThreads(),
		language = language,
	)

	override val enabled: Boolean = true

	override fun transcribePcm(samples: FloatArray, sampleRate: Int): AsrResult {
		val r = engine.transcribePcm(samples, sampleRate)
		return AsrResult(r.text, r.normalized, r.costMs, r.audioMs)
	}

	override fun close() = engine.close()
}
