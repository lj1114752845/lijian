# nursys-plat · 系统平台

院级配置与基础数据维护端（Vue 3 + Vite + Naive UI），与护理 PC / 质控端共用 `nursing-server` 与 JWT，权限域 `PLAT`（统一权限码 `plat:access`）。

## 功能概览

- 布局维护：床位卡布局、体温单布局 / 日项目 / 体征项、腕带与床位卡标签布局
- 护理计划：计划规则（JSONata）、计划模板
- 交班配置：交班班次模板、病人填写模型与匹配规则
- 数据维护：床旁流程步骤、输血流程步骤、系统配置、元数据、文书定义、质量指标定义与目标、移动端版本
- 组织与权限：科室 / 病区、平台账号、角色、权限点、登录日志
- 其余菜单以 `src/data/menus.ts` 为准

## 开发

前置：Node.js / pnpm；本地先启动 `nursing-server`（`:8080`）。

```bash
cd web/nursys-plat
pnpm install
pnpm dev      # http://localhost:5176，/api 代理到 :8080
pnpm build    # 产物输出到 web/nursys-plat/dist/
pnpm test
```

账号：使用保留超管 `Admin / Admin@0315`（见根 [README](../../README.md)）。

## 依赖库

| 包 | 用途 |
|----|------|
| `@sheet/core` · `@sheet/ce-gui` · `@sheet/dom-gui` | 文书定义与版式预览 |
| `@lijian/temp-chart-core` · `@lijian/temp-chart-gui` | 体温单布局维护 |

源码在 [web/library](../library/)，构建与接入见各库 README。

## 床旁 / 输血流程配置

- 「数据维护 → 床旁流程」维护 `lmn_bedside_flow_step`：步骤类型（执行 / 巡视 / 文书 / 独立入口）、排序、扫码项、双人核对、核药闸门、文书码与出站 intent；API `/api/bedside/flow-steps`（`plat:access`）。
- 「数据维护 → 输血流程」维护 `lmn_blood_flow_step`；与床旁流程同属活配置，改动对在途作业 / 血袋立即生效。
- 一条作业类型 = 一条流程（`flow_code = work_kind`），作业上只存 `current_step` 单指针；步骤码即出站码，HIS 编码由 adapter 转换。

## 文档

| 路径 | 内容 |
|------|------|
| [14-维护管理](../../docs/实施与AI/AI产品知识库/14-维护管理.md) | 平台维护流程与配置对象索引 |
| [13-床旁执行](../../docs/实施与AI/AI产品知识库/13-床旁执行.md) | 床旁作业与流程步骤 |
| [01-配置规范](../../docs/实施与AI/AI产品知识库/01-配置规范.md) | 系统配置键、权限与规则 |
| [server/nursing-server/README.md](../../server/nursing-server/README.md) | 后端接口、数据库与 restore 基线 |
