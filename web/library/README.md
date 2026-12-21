# library · 可发包前端库（索引）

本目录包含被 Web / 移动端宿主引用的共享前端库源码：`@sheet/*`（文书引擎）与 `@lijian/*`（体温单、数据面板、桌面挂件）。宿主（`nursing` / `nurqctl` / `nur_dash` / `nursys-plat`）在 `package.json` 中以固定版本引用这些包；各库可独立构建并发布到自有 npm registry。

**接入、构建与发版说明写在各子库 README**（本目录仅索引，不写业务接入正文）。

| 目录 | 包 | README |
|------|-----|--------|
| [sheet/](sheet/) | `@sheet/core` · `ce-gui` · `dom-gui` · `mobile-embed` | [如何接入](sheet/README.md#如何接入) |
| [temp-chart/](temp-chart/) | `@lijian/temp-chart-core` · `temp-chart-gui` | [如何接入](temp-chart/README.md#如何接入) |
| [data-panel/](data-panel/) | `@lijian/data-panel` | [如何接入](data-panel/README.md#如何接入) |
| [lijian-pixie/](lijian-pixie/) | `@lijian/pixie` | [如何接入](lijian-pixie/README.md#如何接入) |

本地构建：进入各子目录 `pnpm install && pnpm run build`。发版：各目录 `publish:lib(s)` → 宿主 bump version → `pnpm i` → 回归（发布源在库内 `publishConfig.registry`，可按需改到自己的 registry）。
