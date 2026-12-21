# @sheet/mobile-embed · 移动文书嵌入页

供 Flutter App（`mobile/mobile_nursing`、`mobile/mob_nur_qc`）WebView **本地加载**的单页：流式 `MobileSheetForm`（一行一控件），引擎 `@sheet/core`，UI 用 Vant（不为 CE）。

一般**不**作为宿主 npm 依赖；构建产物同步进 App `assets/sheet_embed/`。

## 能力

- 现行控件（`FieldRenderer`，含 TableSheet 行内）：Text / Number / Memo / Date / DateTime / Time / Bool / Select / Combobox / MultiSelect / Radio / Checkbox / Image / Video / File（`host.uploadFile`）
- **Combobox**：可键入；有选项时右侧「选择」；`ext.ComboboxPickMode`=`replace`|`append`
- 不渲染：`DataSource` / `Hidden`（引擎仍跑脚本并落库）
- **TableSheet**：内嵌行；`TableSheetHostRuntime` 负责列投影 / 加删行 / `subSheets`
- `$Param` / SerSQL / api / `host.tableSheet` 与护理站同契约
- Flutter 桥：`window.sheetEmbed` + `SheetBridge.postMessage`
- 构建：`vite-plugin-legacy`，目标 **Chrome ≥ 51**

## 如何接入（App）

1. 在 sheet monorepo 构建本包（产物在 `web/library/sheet/mobile-embed/dist/`），再用同步脚本拷到 App assets（脚本会先构建 `@sheet/core` 与 `@sheet/mobile-embed`）：

```bash
# 仓库根（PowerShell 7）
pwsh -NoProfile -File .\mobile\mobile_nursing\tool\sync-sheet-embed.ps1
# 质控 App：
pwsh -NoProfile -File .\mobile\mob_nur_qc\tool\sync-sheet-embed.ps1
```

2. Flutter WebView 加载 `assets/sheet_embed/index.html`（或脚本约定路径），经 `SheetBridge` 注入患者 `$Param`、上传与保存回调。
3. 最低 WebView：Chrome 51（见 `DeviceSystemInfo.minChromeMajor`）。`$Param` 规则见仓库 `.rule/20-前端.md`（「文书：病人信息必须注入」）。

## 开发

```bash
cd web/library/sheet
pnpm install
pnpm --filter @sheet/mobile-embed dev
# http://localhost:5176  （/api 代理 nursing-server :8080）
```

父工程说明：[sheet/README.md](../README.md)。
