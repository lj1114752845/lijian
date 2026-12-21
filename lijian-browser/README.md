# lijian-browser · 桌面聚合浏览器外壳

基于 Electron 的 Windows 桌面单页浏览器外壳：把护理 PC、质控 PC、大屏等 Web 端聚合到一个窗口，通过内置快捷方式与标签页切换访问；不承载业务后端，也不包含页面代码。

## 功能

- 可配置首页 `homeUrl` 与快捷方式 `shortcuts`（名称、URL、图标）
- 多标签页（`maxTabs` 上限）、前进 / 后退 / 刷新 / 地址栏
- 启动参数支持直接打开 URL：`lijian-browser.exe https://host/nursing/` 或 `--url https://host/nursing/`
- 内置快捷方式图标与创建 Windows 快捷方式脚本（`shortcuts/`）

## 开发

前置：Node.js 22+、pnpm；依赖 Electron（`.npmrc` 已配置 npmmirror 镜像）。

```bash
cd lijian-browser
pnpm install
pnpm start     # 开发模式启动
pnpm test      # 语法与 config.json 校验
pnpm build     # electron-builder 打包（Windows x64，目录形式）+ 生成分发目录
```

产物输出在 `release/`；打包后的可执行文件可直接运行，外置 `config.json` 优先读取。

## config.json

位于项目根目录（打包后放在可执行文件同目录可覆盖）：

```json
{
  "homeUrl": "http://localhost/",
  "maxTabs": 20,
  "shortcuts": [
    { "name": "护理PC", "url": "http://localhost/nursing/", "icon": "shortcuts/shortcut-icons/nursing.ico" },
    { "name": "质控PC", "url": "http://localhost/nurqctl/", "icon": "shortcuts/shortcut-icons/qc.ico" },
    { "name": "大屏PC", "url": "http://localhost/nurdash/", "icon": "shortcuts/shortcut-icons/dash.ico" }
  ]
}
```

默认指向本机 `localhost`（配合 [部署文档](../doc/实施与AI/部署/部署文档.md) 的 Caddy 静态目录 `/nursing/`、`/nurqctl/`、`/nurdash/`）；按实际服务器地址修改即可。

## 结构

| 路径 | 内容 |
|------|------|
| `src/main.js` | Electron 主进程：窗口、标签页模型、配置加载、IPC |
| `src/preload.js` | 渲染进程预加载桥 |
| `src/window-model.js` | 标签页状态模型 |
| `src/renderer/` | 外壳界面（HTML/CSS/JS、图标资源） |
| `shortcuts/` | 快捷方式图标与创建脚本（`create-shortcuts.ps1` / `.cmd`） |
| `scripts/package-unpacked.js` | 打包后处理脚本 |
| `config.json` | 首页与快捷方式配置 |

## 文档

- 各 Web 端说明：[web/nursing](../web/nursing/README.md) · [web/nurqctl](../web/nurqctl/README.md) · [web/nur_dash](../web/nur_dash/README.md)
- 部署与静态目录：[部署文档](../doc/实施与AI/部署/部署文档.md)
