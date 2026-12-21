# @lijian/data-panel

**一个独立库**，内含图表面板 + 表格面板（不是「一个面板一个项目」）。

质控（`nurqctl`）与大屏（`nur_dash`）共用同一套配置与组件；业务 HTTP / 存过由宿主注入。

## 如何接入

### 仓库内构建与依赖

本库源码就在当前仓库；宿主 `web/nurqctl`、`web/nur_dash` 在 `package.json` 中固定版本引用：

```json
{
  "dependencies": {
    "@lijian/data-panel": "0.1.3"
  }
}
```

```bash
cd web/library/data-panel
pnpm install
pnpm run build      # 产物输出 dist/（index.js + data-panel.css + 类型）
pnpm run typecheck
```

若宿主 `pnpm install` 无法解析 `@lijian/data-panel`，可在本目录构建后发布到自己的 npm registry 并在宿主中指向对应版本（`publishConfig.registry` 按需替换）。

### 发版

```bash
cd web/library/data-panel
pnpm install
# bump version 后：
pnpm run publish:lib
```

宿主 bump → `pnpm install` → 回归。

### 宿主必须实现：`DataPanelHost`

```ts
import type { DataPanelHost } from '@lijian/data-panel'
import { DATA_PANEL_HOST_KEY } from '@lijian/data-panel'

const host: DataPanelHost = {
  /** 存过拉数；args 已是字面量（库内已解 @Xxx） */
  async callProcedure(procedure, args) {
    return request('/qc/home/proc', {
      method: 'POST',
      body: JSON.stringify({ procedure, args }),
    })
  },
  /** 可选：toolbar optionsFrom 同源 API（path 相对 /api） */
  async requestApi(path, init) {
    return request(path, init)
  },
}

provide(DATA_PANEL_HOST_KEY, host)
provide(DATA_PANEL_EDITING_KEY, editingRef) // 可选
```

| 方法 | 谁实现 | 用途 |
|------|--------|------|
| `callProcedure(procedure, args)` | **必选** | 执行存过；**只收字面量** |
| `requestApi(path, init?)` | 可选 | toolbar `optionsFrom` |

**本地完成**：`@Xxx` 解析、parse（jsonata）、toolbar 默认值 / optionsFrom。  
**服务端只做**：执行存储过程（及数据范围校验）。

## 外部参数与 `@Xxx`

宿主注入 `vars`；配置里写 `@Name`（大小写不敏感），库内解析后再调 Host。

```ts
:vars="{ WardCode: 'A01', Period: '7' }"
// dataArgs: '@Period,@WardCode'  →  callProcedure(..., ["7","A01"])
```

- `@Xxx`：从 `vars` + `toolbarParams` 取值（toolbar 覆盖同名键）
- 非 `@` 开头：字面量
- toolbar `dateRange`（key=`period`）会同时写入 `period` / `periodStart` / `periodEnd`  
  `defaultDays`：近 N 天（含今天，1–90）；改配置后天数与旧值不一致时会按新默认重套  
  推荐 dataArgs：`@periodStart,@periodEnd,@wardCode`
- 若仍写 `@period` 且值为 `YYYY-MM-DD,YYYY-MM-DD`，解析时也会展开为起、止两参
- 旧写法 `${key}` 不再支持

## 配置形状

```ts
interface DataPanelConfig {
  dataSource: string
  dataArgs: string
  parse: string
  toolbar?: DataPanelToolbarControl[]
  style?: DataPanelTableStyle  // 仅表格
}
```

## 表格滚动

`TablePanel` 使用 Naive UI `flex-height` + 容器实测高度：表头固定、库内滚动条。父级须给出明确高度（flex 子项常用 `height:0; flex:1`）。
