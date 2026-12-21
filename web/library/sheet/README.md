# sheet · 文书引擎

pnpm monorepo：`@sheet/core` / `@sheet/ce-gui` / `@sheet/dom-gui` / `@sheet/mobile-embed`。

> **改本目录代码/配置前必读 [AGENTS.md](AGENTS.md)**：字段存储模型（value/text/additionalText/score）、脚本 SQL 语义、计分/显隐/导出边界、种子与基线流程、测试与发版规矩。语义以其中标注的权威源码为准，禁止凭印象猜。

## 包职责（现行）

| 包 | 职责 |
|----|------|
| `@sheet/core` | 引擎，无 UI |
| `@sheet/ce-gui` | 单表填写 / 预览 / 设计器 |
| `@sheet/dom-gui` | `SheetTable`（多行）+ `SheetForm`（轻量单表，含 Image/Video/File） |
| `@sheet/mobile-embed` | 移动 WebView 嵌入页（`MobileSheetForm`；产物拷进 App，一般不 npm 依赖） |

**已废弃、勿再接入**：`@sheet/gui`、`@sheet/gui-mobile`（旧包已从仓库移除）。

病人 `$Param` 注入规则见仓库 `.rule/20-前端.md`（「文书：病人信息必须注入」）。

## 如何接入

### 仓库内构建与依赖

本库源码就在当前仓库；宿主 `web/nursing`、`web/nurqctl`、`web/nursys-plat` 在 `package.json` 中以固定版本引用 `@sheet/*` 包。

```bash
cd web/library/sheet
pnpm install
pnpm run build        # 构建 @sheet/core / ce-gui / dom-gui（依赖顺序由 pnpm 处理）
pnpm run demo         # 本地演示（ce-demo，非生产依赖）
pnpm run test         # core / gui 单测
```

若宿主 `pnpm install` 无法解析 `@sheet/*`（离线环境或原发布源不可达），可在本目录构建后发布到自己的 npm registry，并将宿主 `package.json` 指向该版本；`package.json` 中的 `publishConfig.registry` 可按需替换为自己的源。

### 按场景

| 场景 | 包 | 宿主参考实现 |
|------|-----|--------------|
| 护理 PC 单表填写 / 设计 | `@sheet/ce-gui` | `web/nursing/src/sheet/`、`web/nursys-plat/src/` |
| 多行表 / 轻量单表 | `@sheet/dom-gui` | 同上 |
| Flutter WebView | `@sheet/mobile-embed` | [mobile-embed/README.md](mobile-embed/README.md) |

字段存储模型、计分、显隐、脚本语义等开发规则见 [AGENTS.md](AGENTS.md) 与 [04-评估与文书](../../../docs/实施与AI/AI产品知识库/04-评估与文书.md)。

### 发版

```bash
cd web/library/sheet
pnpm install
pnpm run publish:libs
```

宿主 bump version → `pnpm i` → 回归。

**对外发布的库之间统一写 `workspace:^`**（发布时改写为 `^x.y.z`；`mobile-embed` 私有且整包打进 WebView，可保留 `workspace:*`）。禁止对已发布包用 `workspace:*`：它会被固化成当时的精确版本（如 `dom-gui@0.1.0` 固化了 `@sheet/core: 0.1.37`），宿主升级 core 后仍会再装一份旧 core，出现**两份引擎实例**（`instanceof` 跨包判断失效）。pnpm 12 起 `package.json` 的 `pnpm.overrides` 不再生效，指望 overrides 兜底去重是不可靠的。

## TableSheet

- 控件类型 `TableSheet`，`ext.childSheetCode`；父 `value` = 子记录 id 列表；导出 `RecordData.subSheets`。
- **列投影**：`$Data.<表项>.<列码>.value|text|score`（四层）；三层 `$Data.表.列` = `.value`。含 **Hidden** 派生列（不进 CE 表头）。
- **按需加载**：宿主 `TableSheetDataSource`（`loadConfig` / `loadRecords`）；父单 open 不预带子数据。
- **CE 填写**：`CeSheetForm` + `CeFormTableSheetRuntime`（重画表、加删行、列投影 `$Data`、合并 `validateChildren`）。
- **移动 / 无 CE**：`TableSheetHostRuntime`（同投影 / 校验 / 导出契约；UI 自挂）。
- 落库前必须走宿主的 **Form.`validateAll` / `exportJSON`**（会 `awaitProjections` + 合并子行必填）；禁止只调 `engine.validateAll`。

## 文档

| 文档 | 读者 | 内容 |
|------|------|------|
| [mobile-embed/README.md](mobile-embed/README.md) | 移动 | **WebView 嵌入** `@sheet/mobile-embed`：`MobileSheetForm`、Flutter 桥与构建 |
| [web/nursing/README.md](../../nursing/README.md) | 前端 | 护理 PC 宿主接入与页面结构 |
| [web/nursys-plat/README.md](../../nursys-plat/README.md) | 前端 | 平台端文书设计 / 版式维护 |
| [04-评估与文书](../../../docs/实施与AI/AI产品知识库/04-评估与文书.md) | 实施 / 开发 | 文书流程、模板项、脚本方言、`$Param`、EXTRACT |
| [AI产品知识库](../../../docs/实施与AI/AI产品知识库/00-导航.md) | 实施 / AI | 模块流程与配置总览（01§5 / 04 / 19§P） |

宿主组件用法可直接参考 `web/nursing/src/sheet/`、`web/nursys-plat/src/` 中的 `CeSheetForm` / `CeSheetDesigner` / `SheetTable` 接线。
