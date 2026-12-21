# mobile/mobile_nursing · 移动护理

基于 Flutter 的移动护理 App（Riverpod + `tdesign_flutter`），面向责任护士床旁作业：扫码核对、任务与床旁执行、输血、质控任务、文书 WebView 嵌入。

## 功能概览

- 病人列表与病区切换、病人详情（风险标 / 临床入口）
- 护理任务、床旁执行（用药 / 输液 / 皮试 / 抽血 / 护理治疗）、输血独立页、质控任务
- 扫码核对（先腕带再药品 / 标本，失败拦截）、双人核对、图片压缩上传
- 文书通过 WebView 加载 `assets/sheet_embed`（`@sheet/mobile-embed`），注入病人 `$Param`
- 语音录入（`mobile/packages/nursing_voice`），后端 `/api/asr/transcribe` 抽字段后人工确认

> 语音录入需要后端配置 SenseVoice 模型（模型不随仓库分发），下载与配置方式见根 [README](../../README.md)「语音录入与模型下载」。

## 开发

前置：Flutter SDK（Dart `^3.12.0`）、Android 设备或模拟器；后端 `nursing-server` 已启动。

```bash
cd mobile/mobile_nursing
flutter pub get
flutter run
```

- 后端地址：**登录页长按「登录」进入服务器设置**，或在构建时用 `--dart-define=API_BASE=http://<服务器IP>:8080` 注入。
- debug 默认地址为 `http://10.0.2.2:8080`（Android 模拟器指向宿主机）；release 默认为空，需在登录页配置。
- 接口走 `/api/**`，上传文件 `/uploads/**`。

### 同步文书嵌入页

`@sheet/mobile-embed` 构建产物同步到 `assets/sheet_embed/`（需先在 `web/library/sheet` 安装依赖并构建）：

```powershell
# 仓库根（PowerShell 7）
pwsh -NoProfile -File .\mobile\mobile_nursing\tool\sync-sheet-embed.ps1
```

说明见 [web/library/sheet/mobile-embed/README.md](../../web/library/sheet/mobile-embed/README.md)。最低 WebView：Chrome 51（见 `DeviceSystemInfo.minChromeMajor`）。

## 构建与签名

- `flutter build apk --release` 产物为 `build/app/outputs/flutter-apk/app-release.apk`，release 仅含 `arm64-v8a`（x86 / 32 位不支持）。
- 首次发布配置签名：复制 `android/key.properties.example` 为 `android/key.properties` 并填写 keystore 信息；未配置时 release 回退 debug 签名。
- Windows 若工程在 E: 而 Pub 缓存在 C:，保留 `android/gradle.properties` 中 `kotlin.incremental=false`。

## 结构

| 路径 | 内容 |
|------|------|
| `lib/core/` | 网络（`api_config.dart` 服务器地址）、存储、主题与通用组件 |
| `lib/features/` | 业务模块：`patients` / `tasks` / `bedside` / `med` / `infusion` / `skin` / `lab` / `transfusion` / `careop` / `qc` / `assess` / `auth` / `me` / `shell` |
| `lib/features/assess/` | 文书 WebView 与评估流程 |
| `tool/sync-sheet-embed.ps1` | 同步移动端文书嵌入页 |

## 文档

- 产品模块：[15-移动护理](../../docs/实施与AI/AI产品知识库/15-移动护理.md) · [13-床旁执行](../../docs/实施与AI/AI产品知识库/13-床旁执行.md) · [10-不良事件与质控](../../docs/实施与AI/AI产品知识库/10-不良事件与质控.md)
- 后端公开 / 入站与鉴权：[server/nursing-server/README.md](../../server/nursing-server/README.md) · [AI 产品知识库](../../docs/实施与AI/AI产品知识库/00-导航.md)
- 语音录入包：[mobile/packages/nursing_voice](../packages/nursing_voice/README.md)
- 领域流程：[护理业务知识库](../../docs/实施与AI/AI产品知识库/00-导航.md)（给药、标本、输血等，见 06 / 13 / 15）
- 文书宿主规则：仓库 `.rule/20-前端.md`（「文书：病人信息必须注入」）
