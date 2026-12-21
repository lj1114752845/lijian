package com.ljq.asr

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 引擎集成测试需要 230MB 模型（不入库），默认查找 ../nursing-server/model/sense-voice：
 * 也可用 LIJIAN_ASR_MODEL_DIR（或 -Dlijian.asr.modelDir）指向含 model.int8.onnx + tokens.txt 的目录；
 * 找不到模型时测试标记为 skipped，CI 无模型也能通过。
 */
class SenseVoiceEngineIT {

    @Test
    fun `转写 TTS 样例得到体征文本`() {
        val modelDir = locateModelDir()
        assumeTrue(modelDir != null, "未找到 SenseVoice 模型，跳过集成测试")

        val wav = javaClass.getResourceAsStream("/vitals.wav")?.readBytes()
        assertTrue(wav != null && wav.isNotEmpty(), "测试音频缺失")

        SenseVoiceEngine(modelDir!!).use { engine ->
            val r = engine.transcribeWav(wav)
            assertTrue(r.text.isNotBlank(), "转写为空")
            assertTrue(r.text.contains("体温"), "未识别出「体温」: ${r.text}")
            assertTrue(r.normalized.contains("37"), "ITN 未归一: ${r.normalized}")
            assertTrue(r.audioMs in 9000..10500, "音频时长异常: ${r.audioMs}")
            assertTrue(r.costMs >= 0)
        }
    }

    @Test
    fun `浮点 PCM 输入可转写`() {
        val modelDir = locateModelDir()
        assumeTrue(modelDir != null, "未找到 SenseVoice 模型，跳过集成测试")

        val audio = WavUtil.read(javaClass.getResourceAsStream("/vitals.wav")!!.readBytes())
        SenseVoiceEngine(modelDir!!).use { engine ->
            val r = engine.transcribePcm(audio.samples, audio.sampleRate)
            assertTrue(r.text.contains("体温"), "未识别出「体温」: ${r.text}")
            assertTrue(r.audioMs in 9000..10500)
        }
    }

    private fun locateModelDir(): Path? {
        val candidates = buildList {
            System.getenv("LIJIAN_ASR_MODEL_DIR")?.let { add(Paths.get(it)) }
            System.getProperty("lijian.asr.modelDir")?.let { add(Paths.get(it)) }
            add(Paths.get("../nursing-server/model/sense-voice"))
        }
        return candidates.firstOrNull {
            Files.exists(it.resolve("model.int8.onnx")) && Files.exists(it.resolve("tokens.txt"))
        }
    }
}
