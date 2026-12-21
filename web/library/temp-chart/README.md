# temp-chart · 体温单引擎

Konva 体温单（对照 CE 绘制习惯）；支持浏览器与 Node（`konva/canvas-backend`）出图。

| 包 | 说明 |
|----|------|
| `@lijian/temp-chart-core` | 数据契约 + Konva 绘制 + 导出 |
| `@lijian/temp-chart-gui` | Vue：`TempChartView` + 布局编辑 |
| `@lijian/temp-chart-demo` | 浏览器演示（private，非宿主依赖） |

现行宿主：`web/nursing`（周视图录入）、`web/nursys-plat`（布局维护）。

## 如何接入

### 1. 仓库内构建与依赖

本库源码就在当前仓库；宿主 `web/nursing`、`web/nursys-plat` 在 `package.json` 中固定版本引用：

```json
{
  "dependencies": {
    "@lijian/temp-chart-core": "0.2.1",
    "@lijian/temp-chart-gui": "0.2.1"
  }
}
```

```bash
cd web/library/temp-chart
pnpm install
pnpm run build     # 构建 temp-chart-core 与 temp-chart-gui
pnpm dev           # 本地演示，默认 :5188
```

若宿主 `pnpm install` 无法解析 `@lijian/temp-chart-*`，可在本目录构建后发布到自己的 npm registry 并在宿主中指向对应版本（`publishConfig.registry` 按需替换）。

### 2. 展示（护理 PC）

```ts
import { TempChartView } from '@lijian/temp-chart-gui'
import '@lijian/temp-chart-gui/style.css'
// 周数据 / 布局由宿主从 nursing-server 体温单 API 拉取后传入 props
```

业务口径与 API：[08-生命体征与体温单](../../../docs/实施与AI/AI产品知识库/08-生命体征与体温单.md)。参考实现：`web/nursing/src/views/VitalsView.vue`、`web/nursing/src/sheet/tempChartHost.ts`。

### 3. 布局维护（平台）

使用 gui 侧布局编辑组件；参考 `web/nursys-plat/src/views/TempSheetLayoutManage.vue`。

## 发版

```bash
cd web/library/temp-chart
pnpm install
# bump core / gui version 后：
pnpm run publish:libs
```

宿主改 version → `pnpm i` → 回归。

## 本地 demo

```bash
cd web/library/temp-chart
pnpm install
pnpm dev   # 默认 :5188
```
