package com.ljq.nursing.common.asr

/** 语音转写抽象：业务模块只依赖本接口，原生引擎由 config 装配。 */
interface AsrEngine : AutoCloseable {
	val enabled: Boolean

	/** samples 为 [-1, 1] 浮点 PCM；返回识别原文与 ITN 归一文本。 */
	fun transcribePcm(samples: FloatArray, sampleRate: Int): AsrResult

	override fun close() {}
}

data class AsrResult(
	val text: String,
	val normalized: String,
	val costMs: Long,
	val audioMs: Long,
)

/** 未配置模型时的占位实现：保证服务可启动，调用方按 [enabled] 判断。 */
class DisabledAsrEngine : AsrEngine {
	override val enabled: Boolean = false

	override fun transcribePcm(samples: FloatArray, sampleRate: Int): AsrResult =
		throw IllegalStateException("语音识别未配置")
}
