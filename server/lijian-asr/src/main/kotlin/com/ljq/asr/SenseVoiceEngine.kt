package com.ljq.asr

import com.k2fsa.sherpa.onnx.LibraryUtils
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

/** 识别结果：原文与 ITN 归一后文本 */
data class Transcript(
    val text: String,
    val normalized: String,
    val costMs: Long,
    val audioMs: Long,
)

/**
 * SenseVoice-Small 离线识别（sherpa-onnx JNI）。
 *
 * - 内部只有一个 OfflineRecognizer，transcribe 之间串行；可被多线程调用，但会排队
 * - 模型目录需含 model.int8.onnx 与 tokens.txt，由宿主提供，库不下载
 * - 用完调用 [close] 释放原生资源
 */
class SenseVoiceEngine(
    modelDir: Path,
    threads: Int = defaultThreads(),
    language: String = "auto",
) : AutoCloseable {
    private val lock = Any()
    private val recognizer: OfflineRecognizer = createRecognizer(modelDir, threads, language)

    /** WAV 字节（PCM16/float32，单/双声道，任意采样率，自动重采样 16k） */
    fun transcribeWav(wav: ByteArray): Transcript =
        transcribe(WavUtil.to16k(WavUtil.read(wav)))

    /** 已是浮点 PCM；16k 时零开销，其它采样率线性重采样 */
    fun transcribePcm(samples: FloatArray, sampleRate: Int = 16000): Transcript {
        require(sampleRate > 0) { "采样率必须大于 0" }
        require(samples.isNotEmpty()) { "音频为空" }
        return transcribe(WavUtil.to16k(WavUtil.Audio(samples, sampleRate)))
    }

    override fun close() {
        synchronized(lock) { recognizer.release() }
    }

    private fun transcribe(audio: WavUtil.Audio): Transcript {
        val start = System.nanoTime()
        val text: String
        synchronized(lock) {
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(audio.samples, audio.sampleRate)
                recognizer.decode(stream)
                text = stripTags(recognizer.getResult(stream).text)
            } finally {
                stream.release()
            }
        }
        return Transcript(text, Itn.normalize(text), (System.nanoTime() - start) / 1_000_000, audio.durationMs)
    }

    private fun createRecognizer(modelDir: Path, threads: Int, language: String): OfflineRecognizer {
        loadNativeLibrary()
        fun file(name: String): String {
            val p = modelDir.resolve(name)
            check(Files.exists(p)) { "模型文件缺失: $p（需要 model.int8.onnx 与 tokens.txt，见 README）" }
            return p.toString()
        }

        val senseVoice = OfflineSenseVoiceModelConfig.builder()
            .setModel(file("model.int8.onnx"))
            .setLanguage(language)
            .setInverseTextNormalization(true)
            .build()

        val modelConfig = OfflineModelConfig.builder()
            .setSenseVoice(senseVoice)
            .setTokens(file("tokens.txt"))
            .setNumThreads(threads)
            .setDebug(false)
            .build()

        val config = OfflineRecognizerConfig.builder()
            .setOfflineModelConfig(modelConfig)
            .setDecodingMethod("greedy_search")
            .build()

        return OfflineRecognizer(config)
    }

    /** SenseVoice 输出带 <|zh|><|NEUTRAL|> 之类的标签，去掉后只留文本 */
    private fun stripTags(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val start = s.indexOf("<|", i)
            if (start < 0) {
                sb.append(s, i, s.length)
                break
            }
            sb.append(s, i, start)
            val end = s.indexOf("|>", start + 2)
            if (end < 0) break
            i = end + 2
        }
        return sb.toString().trim()
    }

    companion object {
        fun defaultThreads(): Int = maxOf(2, Runtime.getRuntime().availableProcessors() / 2)

        private val nativeLoaded = AtomicBoolean(false)

        private fun loadNativeLibrary() {
            if (nativeLoaded.compareAndSet(false, true)) LibraryUtils.load()
        }
    }
}
