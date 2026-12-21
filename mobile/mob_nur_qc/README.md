# mobile/mob_nur_qc · 移动质控

基于 Flutter 的移动质控 App（Riverpod + `tdesign_flutter`）：面向护士长 / 护理部，覆盖不良事件、质控检查、高危风险、质量指标；文书经 `sheet_embed`（`@sheet/mobile-embed`）打开。不含 PC 质控首页看板与质控人员管理。

## 功能概览

- 不良事件：列表、详情与处理流程
- 质控检查：计划 / 检查表 / 执行记录
- 高危风险：名单、措施与转归
- 质量指标：指标周期与值查看
- 文书评估 WebView、登录与服务地址配置

## 开发

前置：Flutter SDK（Dart `^3.11.5`）、Android 设备或模拟器；后端 `nursing-server` 已启动。

```bash
cd mobile/mob_nur_qc
flutter pub get
flutter run
```

- 后端地址：**登录页长按「登录」进入服务器设置**，或构建时用 `--dart-define=API_BASE=http://<服务器IP>:8080` 注入。
- debug 默认 `http://10.0.2.2:8080`（Android 模拟器指向宿主机）；release 默认为空，需在登录页配置。
- 接口走 `/api/**`，上传文件 `/uploads/**`。

### 同步文书嵌入页

```powershell
# 仓库根（PowerShell 7）；需先在 web/library/sheet 安装依赖并构建
pwsh -NoProfile -File .\mobile\mob_nur_qc\tool\sync-sheet-embed.ps1
```

说明见 [web/library/sheet/mobile-embed/README.md](../../web/library/sheet/mobile-embed/README.md)。

## 构建与签名

- `flutter build apk --release` release 仅含 `arm64-v8a`。
- 首次发布配置签名：复制 `android/key.properties.example` 为 `android/key.properties` 并填写；未配置时 release 回退 debug 签名。
- Windows 若工程在 E:、Pub 缓存在 C:，需保持 `android/gradle.properties` 中 `kotlin.incremental=false`（与 `mobile_nursing` 相同），否则 Kotlin 增量编译会因跨盘符失败。

## 权限

与 PC 质控共用 JWT 与权限码：`qc:adverse:view`、`qc:check:view`、`qc:risk:view`、`qc:kpi:view` 等。底栏按权限显隐。

## 文档

| 端 | 路径 |
|----|------|
| PC 质控 | [nurqctl/](../../web/nurqctl/) |
| 移动护理 | [mobile_nursing/](../mobile_nursing/) |
| 后端 | [server/nursing-server/](../../server/nursing-server/) |
| 业务知识库 | [10-不良事件与质控](../../docs/实施与AI/AI产品知识库/10-不良事件与质控.md) |
