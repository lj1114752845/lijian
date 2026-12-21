# lijian-asr

离线语音转写库（Kotlin JVM）：sherpa-onnx + SenseVoice-Small + ITN。只做「音频 → 文本 → 数字归一化」，不含 HTTP 接口、页面和字段抽取，供其他工程以库方式引用。

## 坐标与环境

| 项 | 值 |
|---|---|
| group / artifact / version | `com.ljq:lijian-asr:0.0.1-SNAPSHOT` |
| JDK | 25（编译 release 25） |
| Kotlin | 2.3.21 |
| 引擎依赖 | `sherpa-onnx-jvm:v2.0.1`（JitPack） |
| 原生库 | `sherpa-onnx-native-lib-win-x64` / `-linux-x64`（runtimeOnly，按平台自带） |

## 宿主接入

复合构建（和 `his-api` 相同方式）：

```kotlin
// 宿主 settings.gradle.kts
includeBuild("../lijian-asr")
```

```kotlin
// 宿主 build.gradle.kts
dependencies {
    implementation("com.ljq:lijian-asr:0.0.1-SNAPSHOT")
}
```

如使用自建 Maven 仓库（Nexus / Artifactory 等），发布同样的坐标即可，宿主用法不变。

复合构建下，宿主仍需能解析本库的外部依赖（sherpa-onnx）：宿主 `repositories` 加 `maven("https://jitpack.io")`，或把依赖镜像到内网 Maven 仓库。否则会出现 `Could not find com.github.k2-fsa.sherpa-onnx:...`。

Spring 宿主建议注册为单例，关闭时释放原生资源：

```kotlin
@Configuration
class AsrConfig {
    @Bean(destroyMethod = "close")
    fun asrEngine(@Value("\${lijian.asr.model-dir}") dir: String): SenseVoiceEngine =
        SenseVoiceEngine(Path.of(dir))
}
```

### 接入检查清单（宿主开发/AI 必读）

1. **坐标与复合构建**：`includeBuild("../lijian-asr")` + `com.ljq:lijian-asr:0.0.1-SNAPSHOT`，并确保能解析 sherpa-onnx（JitPack 或自建 Maven 仓库）
2. **JVM 参数**：JDK 25 启动必须加 `--enable-native-access=ALL-UNNAMED`（IDE、gradle run、生产启动脚本都要加）
3. **模型随部署分发**：模型不进 jar，路径由宿主配置（建议 `LIJIAN_ASR_MODEL_DIR`）；启动时构造引擎，模型缺失抛 `IllegalStateException`，应 fail-fast
4. **引擎单例**：注册为一个 bean，禁止按请求 new；每实例常驻约几百 MB 内存、加载 1–2s；内部串行，高并发多实例
5. **音频不落盘**：上传 wav 以字节数组直接 `transcribeWav(bytes)`，不写 `/uploads`，不打日志
6. **字段抽取在宿主**：`Schema/FieldExtractor` 不进库，由宿主按业务字段自行实现

## 模型准备

库**不下载**模型。模型目录需包含两个文件：

```text
<modelDir>/
  model.int8.onnx   # SenseVoice-Small int8，约 230MB
  tokens.txt
```

从 hf-mirror 下载（国内可用；模型不随仓库分发）：

```powershell
$base = "https://hf-mirror.com/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main"
curl.exe -L -o model.int8.onnx "$base/model.int8.onnx"
curl.exe -L -o tokens.txt      "$base/tokens.txt"
```

护理后端（`server/nursing-server`）默认读取 `model/sense-voice/`，可直接下载到该目录；完整说明见根 [README](../../README.md)「语音录入与模型下载」。

部署时把模型目录随应用放，路径由宿主配置（建议环境变量如 `LIJIAN_ASR_MODEL_DIR`；护理后端使用 `NURSING_ASR_MODEL_DIR` / `nursing.asr.model-dir`）。

## 快速使用

```kotlin
import com.ljq.asr.SenseVoiceEngine
import java.nio.file.Path

val engine = SenseVoiceEngine(Path.of(modelDir))   // threads 默认 CPU 一半（最少 2）
try {
    val r = engine.transcribeWav(wavBytes)
    println(r.text)        // SenseVoice 原文，自带标点
    println(r.normalized)  // ITN 归一：三十七 → 37，37度2 → 37.2
    println("${r.costMs}ms / 音频 ${r.audioMs}ms")
} finally {
    engine.close()
}
```

已有浮点 PCM 时直接转写：

```kotlin
val r = engine.transcribePcm(samples, 16000)       // samples 为 [-1, 1] FloatArray
```

单独用 ITN：

```kotlin
Itn.normalize("体温三十七度二")   // "体温37.2"
```

构造参数：`SenseVoiceEngine(modelDir, threads = ..., language = "auto")`，`language` 可选 `zh/en/ja/ko/yue/auto`。

## JVM 参数（必须）

JDK 24+ 加载 JNI 原生库必须放行：

```text
--enable-native-access=ALL-UNNAMED
```

Spring Boot 宿主加到启动参数/`JAVA_OPTS`；本库测试任务已配置。

## 行为约定

- 音频：WAV 支持 PCM16 / 32bit float、单/双声道、任意采样率（线性重采样 16k）；PCM 输入要求 [-1, 1] float
- 线程：引擎实例可被多线程调用，内部串行解码（排队）；要高并发就多实例，每个实例占一份模型内存
- 异常：模型文件缺失抛 `IllegalStateException`；非法 WAV / 空音频抛 `IllegalArgumentException`
- 隐私：音频和文本不落盘、不打日志，日志由宿主负责
- 释放：`close()` 释放原生识别器；引擎不可复用已释放实例

## 测试

```powershell
.\gradlew test
```

| 测试 | 需要模型 | 说明 |
|---|---|---|
| `ItnTest` | 否 | 中文数字、口语小数、单字不误转 |
| `WavUtilTest` | 否 | WAV 解析、双声道 44k → 16k 重采样、非法输入 |
| `SenseVoiceEngineIT` | 是 | 转写 `src/test/resources/vitals.wav`（9.5s TTS 样例），断言文本含「体温」、ITN 含 `37` |

集成测试找模型的顺序：`LIJIAN_ASR_MODEL_DIR` → `-Dlijian.asr.modelDir` → `../nursing-server/model/sense-voice`（相对本工程）。都找不到时测试标记 skipped，CI 无模型也能通过。

## 边界

- 整段离线解码，无流式 partial，不适用于实时字幕
- 不支持热词；医学专名的识别错误由宿主做别名/文本纠错
- 首次调用有模型常驻内存（约 230MB 模型 + 运行时），按服务内存规划实例数
