# nur_dash · 护理大屏

可配置多页白板大屏（Vue 3 + Vite + Naive UI）：`App → Page[] → Panel[]`（Header 可隐藏 + Body），用于病区展示在床患者、护理动态与宣教内容。

## 功能概览

- 多页布局与配置模式（`?mode=edit`）：拖拽 / 缩放面板、网格对齐、允许重叠
- 面板类型：空面板、床位卡（床位卡存储过程 `usp_bed_board_list`）、数据列表（`usp_dash_*`）、宣教 / 富文本
- 展示模式默认只读；配置草稿存 `localStorage`（`nur_dash.app.v1`），通过齿轮「保存布局」发布到后端（全院 / 指定病区）
- 登录复用 `nursing-server` JWT；大屏权限 `dash:view`（与护理端同账号，需挂病区）
- 自动滚动 / 自动刷新间隔可按全局或面板配置（面板值优先，仅展示模式生效）

## 约定

- 网格 **120×68**，位置 / 尺寸只存格子坐标；拖拽 / 缩放使用 **InteractJS**
- 展示时按病区覆盖 → 全院默认加载
- 面板样式与皮肤对齐护理端（海蓝 / 薄荷 / 紫藤 / 珊瑚 / 落日 / 夜航）
- 存过调用接口：`POST /api/dash/procedures/call`（仅允许 `usp_` 前缀；`@WardCode` 由服务端校验数据范围）
- 默认布局由平台基线 `DASH_APP/DEFAULT` 种子提供（见 [restore/README.md](../../server/nursing-server/restore/README.md)）
- 大屏存储过程定义与返回列见 seed SQL `server/nursing-server/src/seed/resources/db/*-procedures-mysql.sql`
- 大屏展示流程与宣教配置说明见 [16-大屏与宣教](../../docs/实施与AI/AI产品知识库/16-大屏与宣教.md)

## 登录

- 路由：`/login`；未登录访问大屏会跳转登录
- 账号与护理端相同，走 `nursing-server`（`/api` → `localhost:8080`）
- 本机需先启动后端；演示账号见根 [README](../../README.md)

## 开发

```bash
cd web/nur_dash
pnpm install
pnpm dev      # http://localhost:5174（避免与护理端 5173 冲突）
pnpm build    # 产物输出到 web/nur_dash/nurdash/（生产挂载路径 /nurdash/）
```

仓库根目录一键启动后端 + 模拟器 + 各 Web 端：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\startapp.ps1
```
