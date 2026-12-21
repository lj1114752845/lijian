# nurqctl · 护理质控 PC 端

面向护士长 / 护理部管理层的质控管理端（Vue 3 + Vite + Naive UI）。与护理 PC 共用 `nursing-server` 与 JWT，权限域 `QC`（权限码 `qc:*`），质控数据只写 `lmn_qc_*` 表，不改护理病历主存。

## 功能概览

- 首页看板（`/home`，`qc:access`；编辑另需 `qc:home:edit`）
- 不良事件（`qc:adverse:view`）：承接护理端评估归档触发的事件台账；状态机 `SUBMITTED → REVIEWING → ANALYZING → IMPROVING → TRACKING → CLOSED`，可退回 `RETURNED`
- 质控检查（`qc:check:view`）：检查表、质控计划、检查执行与问题记录
- 高危风险（`qc:risk:view`）：高危名单、在监措施与转归
- 质量指标（`qc:kpi:view`，写另需 `qc:kpi:manage`）：周期指标值与目标核算
- 通知管理（`notice:send-ward`）、质控人员维护（`qc:user:manage`，仅质控域账号）

菜单与权限以 `src/data/menus.ts` 为准；账号、角色、元数据、系统配置等院级维护在 [nursys-plat](../nursys-plat/README.md)。

## 开发

前置：Node.js / pnpm；本地先启动 `nursing-server`（`:8080`）。

```bash
cd web/nurqctl
pnpm install
pnpm dev      # http://localhost:5175，/api 代理到 :8080
pnpm build    # 产物输出到 web/nurqctl/nurqctl/（生产挂载路径 /nurqctl/）
pnpm test
```

依赖 `@sheet/*`、`@lijian/data-panel` 见 `package.json`，源码在 [web/library](../library/)。演示环境可用 `Admin / Admin@0315` 或已授权的质控账号登录（见根 [README](../../README.md)）。

## 目录

| 路径 | 内容 |
|------|------|
| `src/data/menus.ts` | 菜单与权限码 |
| `src/views/` | 页面（首页、不良事件、质控检查、高危风险、质量指标、通知、人员） |
| `src/api/`、`src/sheet/`、`src/components/` | 接口封装、文书接入与公共组件 |

## 文档

| 路径 | 内容 |
|------|------|
| [10-不良事件与质控](../../docs/实施与AI/AI产品知识库/10-不良事件与质控.md) | 质控业务流程、状态机与配置 |
| [11-高危风险](../../docs/实施与AI/AI产品知识库/11-高危风险.md) | 高危名单与措施 |
| [12-质量指标](../../docs/实施与AI/AI产品知识库/12-质量指标.md) | KPI 口径与周期核算 |
| [web/library/data-panel/README.md](../library/data-panel/README.md) | 图表 / 表格面板库 |
| [server/nursing-server/README.md](../../server/nursing-server/README.md) | 后端接口与建库 |
