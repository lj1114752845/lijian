# nursing · 护理 PC 端

面向责任护士的护理工作台（Vue 3 + Vite + Naive UI），对接 `nursing-server` 的 `/api/**` 与 `/uploads/**`（JWT 鉴权）。

## 功能概览

- 床位卡：在床患者、风险标、床位卡 / 腕带标签打印入口
- 临床模块：评估与文书（`@sheet/*`）、护理记录、生命体征与体温单（`@lijian/temp-chart-*`）、医嘱、检查检验、过敏与皮试
- 护理任务与床旁执行：任务列表、床旁作业（用药 / 输液 / 皮试 / 抽血 / 护理治疗）、输血、扫码核对与双人核对
- 护理交班、通知管理、宣教资源管理
- 质控记录：质控任务、不良事件上报记录、质控检查、高危风险、指标关注
- 病区维护：交班班次、医护团队等（完整菜单以 `src/data/menus.ts` 为准）

## 开发

前置：Node.js / pnpm；本地先启动 `nursing-server`（`:8080`）。

```bash
cd web/nursing
pnpm install
pnpm dev      # http://localhost:5173，/api 与 /uploads 代理到 :8080
pnpm build    # 产物输出到 web/nursing/nursing/（生产挂载路径 /nursing/）
pnpm test     # vitest 单测
```

依赖库：`@sheet/*`、`@lijian/temp-chart-*`、`@lijian/pixie` 见 `package.json`，源码在 [web/library](../library/)，接入与构建见 [library/README.md](../library/README.md)。演示账号见根 [README](../../README.md)「默认账号与演示数据」。

## 目录

| 路径 | 内容 |
|------|------|
| `src/data/menus.ts` | 菜单与权限码定义 |
| `src/views/` | 页面（床位卡、任务、床旁、文书、体温单、交班、质控任务等） |
| `src/sheet/` | 文书引擎接入与宿主适配（`@sheet/*`） |
| `src/api/` | `/api/**` 请求封装 |
| `src/components/`、`src/composables/`、`src/bedCard/`、`src/label/` | 公共组件与业务逻辑 |
| `nursing-config/` | PC 配置手册（静态 HTML，浏览器打开 `nursing-config/index.html`） |

## 文档

| 路径 | 内容 |
|------|------|
| [AI 产品知识库](../../docs/实施与AI/AI产品知识库/00-导航.md) | 模块契约（含 [护理任务](../../docs/实施与AI/AI产品知识库/05-护理计划与任务.md) / [床旁执行](../../docs/实施与AI/AI产品知识库/13-床旁执行.md) / [评估与文书](../../docs/实施与AI/AI产品知识库/04-评估与文书.md)） |
| [08-生命体征与体温单](../../docs/实施与AI/AI产品知识库/08-生命体征与体温单.md) | 体温单业务口径与数据流（引擎见 [temp-chart](../library/temp-chart/README.md)） |
| [server/nursing-server/README.md](../../server/nursing-server/README.md) | 后端接口、建库与种子命令 |
| [library/sheet/README.md](../library/sheet/README.md) | 文书引擎与宿主接入 |
