# nursing_voice · 移动端语音录入包

独立的 Flutter 功能包：负责录音、调用后端转写接口、人工核对与回填；只依赖通用能力（`record`、`tdesign_flutter`、`path_provider`），不依赖业务模块，由护理 App 引用。

## 能力

- 统一入口 `showVoiceInputSheet(context, fields: ..., transcriber: ...)`：弹出底部语音录入层，支持「就绪 → 录音 → 上传转写 → 核对」四阶段
- `VoiceField` 定义要抽取的字段（`key` / 类型 / 范围等），`VoiceReviewRow` 返回核对后的结果行；取消返回 `null`
- `VoiceRecorder`：录音与时长控制；`VoiceTranscriber`：把 WAV 音频与字段描述提交给宿主提供的转写实现（护理 App 对接后端 `POST /api/asr/transcribe`）
- 识别结果只作草稿，需人工确认后回填，不直接落库

> 后端语音接口需要 SenseVoice 模型；模型不随仓库分发，下载与配置方式见根 [README](../../../README.md)「语音录入与模型下载」。

## 目录

| 路径 | 内容 |
|------|------|
| `lib/nursing_voice.dart` | 对外导出（models / voice_input_sheet / voice_transcriber） |
| `lib/src/models.dart` | 字段、核对结果等数据模型 |
| `lib/src/voice_recorder.dart` | 录音封装 |
| `lib/src/voice_transcriber.dart` | 转写接口抽象 |
| `lib/src/voice_input_sheet.dart` | 通用语音录入弹层 UI（TDesign） |

## 在护理 App 中使用

在 `mobile/mobile_nursing/pubspec.yaml` 中以路径依赖或本地包方式引入后：

```dart
final transcriber = MyVoiceTranscriber(); // 实现 VoiceTranscriber，调用 POST /api/asr/transcribe
final rows = await showVoiceInputSheet(
  context,
  fields: const [
    VoiceField(code: 'temperature', caption: '体温', key: '体温', type: VoiceFieldType.number, min: 34, max: 42),
  ],
  transcriber: transcriber,
);
// rows 非空：按 row.code 把数值 / 文本回填到表单，由护士确认保存
```

后端语音接口与配置见 [server/nursing-server/README.md](../../../server/nursing-server/README.md)「语音转写（ASR）」，引擎库见 [server/lijian-asr/README.md](../../../server/lijian-asr/README.md)。

## 开发

```bash
cd mobile/packages/nursing_voice
flutter pub get
flutter test
```

要求：Dart `^3.12.0`、Flutter `>=3.44.0`；录音仅产生临时文件并交由宿主转写，不写业务表、不打日志（落盘与清理由宿主实现）。
