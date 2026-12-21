# @lijian/pixie

可嵌入宿主的桌面挂件（角色 + 气泡）。气泡文案与点击由宿主控制；拖拽/吸附/按压音效内置。**通知音不由本库播放**（护理宿主自管）。资源不可换皮。现行宿主：`web/nursing`。

## 如何接入

### 仓库内构建与依赖

本库源码就在当前仓库；宿主 `web/nursing` 在 `package.json` 中固定版本引用 `@lijian/pixie`（当前 `0.1.9`）。

```bash
cd web/library/lijian-pixie
pnpm install
pnpm run build      # 产物输出 dist/
pnpm run dev        # 本地 demo，http://127.0.0.1:5174
```

若宿主 `pnpm install` 无法解析 `@lijian/pixie`，可在本目录构建后发布到自己的 npm registry 并在宿主中指向对应版本（`publishConfig.registry` 按需替换）。

### 最小用法

```ts
import { mountWhale } from '@lijian/pixie'
import '@lijian/pixie/style.css'

const pixie = mountWhale(document.getElementById('host')!, {
  pages: [{ label: '你好', body: '点气泡翻页' }],
  bubbleDurationMs: 3000,
  noticeOn: true,
  on: {
    characterClick: (e) => console.log(e),
    bubbleClick: (e) => console.log(e),
  },
})

pixie.openBubble({ durationMs: 5000 })
pixie.destroy()
```

### 发版

```bash
cd web/library/lijian-pixie
pnpm install
pnpm run build
pnpm run publish:lib
```

宿主 bump version → `pnpm install` → 回归。

## 本地 demo

```bash
pnpm install
pnpm run dev   # http://127.0.0.1:5174
```

