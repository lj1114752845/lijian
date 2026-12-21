# 立健护理系统（LiJian）

## [点击进入在线测试环境：http://121.40.130.35/](http://121.40.130.35/)

> **提示：测试链接可能失效，仅供测试体验。**

> **自行本地运行前必读**：前端宿主（`web/nursing`、`web/nurqctl`、`web/nursys-plat`、`web/nur_dash`）的 `package.json` 以固定版本引用 `@sheet/*`、`@lijian/*` 库，仓库内源码在 `web/library/*`。**自行运行时需要先解决 npm 引用问题**（直接 `pnpm install` 可能无法解析这些包）：可在对应库目录构建后发布到自己的 npm registry 并调整宿主 `package.json` 版本，或自行配置本地依赖/可访问的源；详见下方「快速开始」与 [web/library/README.md](web/library/README.md)。

面向医院病区的护理信息化平台：覆盖责任护士日常工作台（床位卡、任务闭环、床旁执行、文书评估、体温单、交班、不良事件与质控任务）、质控管理、院级系统配置、病区大屏、移动护理与移动质控，并通过标准 HIS 契约 + 外置 adapter 对接医院 HIS / HIS 模拟器。

## 30 秒读懂

- **这是什么**：一个可本地完整运行的护理业务演示系统，包含后端、4 个 Web 端、2 个 Flutter App、桌面聚合外壳与 HIS 模拟器。
- **数据来源**：全部为**模拟假数据**——组织、职工、病人、医嘱等由 `server/neusoft_mock` 模拟 HIS 推送，仅用于学习、演示与联调，不涉及真实患者数据。
- **核心主链**：HIS 入站 → 床位卡 / 医嘱 → 评估文书 → 护理规则生成任务 → 床旁扫码执行 → HIS 出站；质控端覆盖不良事件、质控检查、高危风险、质量指标；系统平台负责院级配置与权限。
- **技术栈**：Kotlin + Spring Boot + JDBC + MySQL/OceanBase；Vue 3 + Vite + Naive UI；Flutter + Riverpod + TDesign。
- **从哪里开始**：先读下方「项目总览」→ 按「数据库与数据初始化」「快速开始」跑起来 → 用默认账号登录体验（见「默认账号与演示数据」）。

## 界面截图

护理 PC 端（`web/nursing`）界面预览（演示数据）：

### 床位卡

![床位卡](docs/images/screenshots/nursing-bed-board.png)

### 文书评估

![文书评估](docs/images/screenshots/nursing-assessment.png)

### 体温单

![体温单](docs/images/screenshots/nursing-vital-chart.png)

## 项目总览

### 定位分类

- **可运行服务 / 应用**：`server/nursing-server`、`server/neusoft_mock`、`web/nursing`、`web/nurqctl`、`web/nursys-plat`、`web/nur_dash`、`mobile/mobile_nursing`、`mobile/mob_nur_qc`、`lijian-browser`
- **插件库 / 共享库**：`web/library/*`（`@sheet/*`、`@lijian/*`）、`server/his-api`、`server/his-mock-adapter`、`server/lijian-asr`、`mobile/packages/nursing_voice`、`mobile/third_party/flutter_image_compress_common`
- **联调 / 测试辅助**：`server/neusoft_mock`（HIS 模拟器）、`startapp.ps1`（本地一键启动）

### 服务端（server）

| 路径 | 定位 | 作用 | 文档 |
|------|------|------|------|
| [server/nursing-server](server/nursing-server/) | 可运行主服务（Kotlin / Spring Boot，默认 `:8080`） | 护理业务单体后端：JWT 鉴权、床位卡/病人/任务/床旁执行/输血/文书评估/体温单/交班/质控/大屏存储过程等 `/api/**` 接口；外置 `his-lib/` 加载 HIS adapter，可选加载 ASR 模型 | [README](server/nursing-server/README.md) · [restore](server/nursing-server/restore/) |
| [server/his-api](server/his-api/) | HIS 对接契约库（Kotlin JVM 库，无 Spring） | 定义 `IntegrationMessage`、类别 `category + action`、`HisIntegrationAdapter`、`DeliveryAck` 等护理与厂家 adapter 共用的标准出入站契约；不独立启动 | [README](server/his-api/README.md) |
| [server/his-mock-adapter](server/his-mock-adapter/) | 厂家 adapter 插件工程（独立 Gradle，产物为 `his-lib/*.jar`） | 实现 `his-api` 契约，把 HIS 模拟器的厂家报文归一为标准消息，并把护理出站映射给厂家；最终作为瘦 jar 放进 `his-lib/`，不单独运行 | [README](server/his-mock-adapter/README.md) |
| [server/lijian-asr](server/lijian-asr/) | 离线语音转写插件库（Kotlin JVM 库） | 基于 sherpa-onnx + SenseVoice-Small 的「音频 → 文本 → 数字归一化」能力；不含 HTTP/页面/字段抽取，供宿主（`nursing-server`）以库方式引用，模型外置（约 230MB） | [README](server/lijian-asr/README.md) |
| [server/neusoft_mock](server/neusoft_mock/) | 可运行辅助服务（Spring Boot，默认 `:8081`） | HIS 模拟器（HTTP 模拟医院信息平台，不模拟 IBM MQ）：提供模拟推送/拉取与操作台，本地 SQLite 账本 `./data/neusoft-mock.db`，用于联调与测试；不是生产 HIS | [README](server/neusoft_mock/README.md) · [HIS 对接](docs/实施与AI/AI产品知识库/17-HIS-对接.md) |

### Web 前端（web）

| 路径 | 定位 | 作用 | 文档 |
|------|------|------|------|
| [web/nursing](web/nursing/) | 可运行 Web 应用（Vue 3 + Vite + Naive UI） | 护理 PC 端（责任护士工作台）：床位卡、临床模块、任务闭环、床旁执行、输血、文书、体温单、交班、质控任务；对接 `nursing-server` `/api/**` | [README](web/nursing/README.md) |
| [web/nurqctl](web/nurqctl/) | 可运行 Web 应用（Vue 3 + Naive UI） | 质控 PC 管理端（护士长 / 护理部）：质控首页看板、不良事件、质控检查、高危风险、质量指标等；与 `nursing` 共用后端与 JWT | [README](web/nurqctl/README.md) |
| [web/nursys-plat](web/nursys-plat/) | 可运行 Web 应用（Vue 3 + Naive UI） | 院级系统平台：菜单/权限/角色/字典、床位卡与标签布局、体温单布局、护理计划规则与模板、文书页眉、流程配置、移动端版本等维护 | [README](web/nursys-plat/README.md) |
| [web/nur_dash](web/nur_dash/) | 可运行 Web 应用（Vue 3 + Naive UI） | 可配置多页白板大屏：床位卡、数据列表面板、宣教/富文本等；网格布局与草稿保存在本地，发布布局到后端；调用大屏存储过程（`usp_*`） | [README](web/nur_dash/README.md) · [大屏与宣教](docs/实施与AI/AI产品知识库/16-大屏与宣教.md) |

### Web 插件库（web/library）

> 这些是**被宿主引用的前端插件库**，不独立部署；源码全部在本仓库，宿主通过 `package.json` 固定版本引用，库的构建与接入方式见各库 README。

| 路径 | 定位 | 作用 | 主要子包 / 文档 |
|------|------|------|----------------|
| [web/library/sheet](web/library/sheet/) | 前端插件库 monorepo（`@sheet/*`，文书引擎） | 医疗文书引擎与各端接入组件：文书字段/显隐/计分/校验/导入导出，供护理 PC、平台、移动 WebView 使用 | `core`（`@sheet/core`，无 UI 引擎）· `ce-gui`（`@sheet/ce-gui`，单表填写/预览/设计器）· `dom-gui`（`@sheet/dom-gui`，多行 `SheetTable` + 轻量 `SheetForm`）· `mobile-embed`（`@sheet/mobile-embed`，移动 WebView 嵌入页）· `ce-demo`（私有演示）· `ce-patch`（`@hufe921/canvas-editor` 定制补丁）· [README](web/library/sheet/README.md) |
| [web/library/temp-chart](web/library/temp-chart/) | 前端插件库（`@lijian/temp-chart-*`） | Konva 体温单引擎：体温单数据契约、绘制、导出，以及 Vue 展示/布局编辑组件；宿主为 `web/nursing`、`web/nursys-plat` | `temp-chart-core`（`@lijian/temp-chart-core`）· `temp-chart-gui`（`@lijian/temp-chart-gui`）· `temp-chart-demo`（私有演示）· [README](web/library/temp-chart/README.md) |
| [web/library/data-panel](web/library/data-panel/) | 前端插件库（`@lijian/data-panel`） | 图表面板 + 表格面板组件，供质控（`nurqctl`）和大屏（`nur_dash`）共用；HTTP / 存储过程调用由宿主注入（`DataPanelHost`） | [README](web/library/data-panel/README.md) |
| [web/library/lijian-pixie](web/library/lijian-pixie/) | 前端插件库（`@lijian/pixie`） | 可嵌入宿主的桌面挂件（角色 + 气泡，拖拽/吸附/按压音效内置）；文案与点击由宿主控制，现行宿主 `web/nursing` | [README](web/library/lijian-pixie/README.md) |

### 移动端（mobile）

| 路径 | 定位 | 作用 | 文档 |
|------|------|------|------|
| [mobile/mobile_nursing](mobile/mobile_nursing/) | 可运行 App（Flutter + Riverpod + TDesign） | 移动护理：病人列表、临床模块、床旁执行、质控任务、扫码核对、文书 WebView 嵌入（`sheet_embed`），对接 `nursing-server` `/api/**` | [README](mobile/mobile_nursing/README.md) |
| [mobile/mob_nur_qc](mobile/mob_nur_qc/) | 可运行 App（Flutter + TDesign） | 移动质控：不良事件、质控检查、高危风险、质量指标、文书 WebView；与 PC 质控共用 JWT 与权限码 | [README](mobile/mob_nur_qc/README.md) |
| [mobile/packages/nursing_voice](mobile/packages/nursing_voice/) | 移动端功能插件包（Flutter 包，非独立 App） | 语音录入独立包：录音、转写、核对、回传；只依赖通用能力，不依赖业务模块，供护理 App 引用 | [README](mobile/packages/nursing_voice/README.md) |
| [mobile/third_party/flutter_image_compress_common](mobile/third_party/flutter_image_compress_common/) | 第三方 Flutter 插件源码副本/定制 | 使用原生代码（Android/iOS）压缩图片，供移动端处理上传图片；属于第三方依赖，不是本仓库自研业务项目 | [README](mobile/third_party/flutter_image_compress_common/README.md) |

### 桌面与辅助

| 路径 | 定位 | 作用 |
|------|------|------|
| [lijian-browser](lijian-browser/) | 桌面辅助项目（Electron 单页浏览器外壳） | Windows 桌面快捷入口：内置护理 PC、质控 PC、大屏等快捷方式（`config.json` / `shortcuts`），用于把多个 Web 端聚合到统一窗口；不承载业务后端 · [README](lijian-browser/README.md) |
| [startapp.ps1](startapp.ps1) | 本地联调脚本 | 查找 JDK 25+，并行启动 `nursing-server :8080`、`neusoft_mock :8081`、`web/nursing :5173`、`web/nur_dash :5174`、`web/nurqctl :5175`、`web/nursys-plat :5176` |

### 其他目录

| 路径 | 说明 |
|------|------|
| `.rule/` | 项目硬约束与开发规范（API 前缀、禁兼容、前端构建基线、设计规范等），权威入口见 [AGENTS.md](AGENTS.md) |
| `docs/` | 产品知识库、测试剧本、数据库字典等，见下方「文档地图」 |
| `打包规则.md` | 打包 8 项产物（后端、mock、两 App、四个 Web 目录）到 `out_file/` 的规则 |
| `output/` | 本地测试/调试产物目录（git 忽略） |

## 技术栈与运行关系

```text
web/*（Vue 3 + Vite + Naive UI，引用 @sheet/* @lijian/* 插件库）
mobile/*（Flutter + TDesign，内嵌 @sheet/mobile-embed 文书页）
                    │ /api/**、/uploads/**
                    ▼
          server/nursing-server（:8080）
            ├─ his-lib/his-mock-adapter（外置 adapter 插件）
            ├─ lijian-asr（库，SenseVoice 模型外置）
            └─ MySQL / OceanBase（MySQL 模式）
                    ▲
server/neusoft_mock（:8081，联调用 HIS 模拟器 + SQLite 账本）
```

- 后端：Kotlin 2.3 + Spring Boot 4.x + WebMVC + JdbcTemplate（无 JPA/MyBatis）；返回体 `ApiResult<T>`，成功码 `1`。
- 前端：Vue 3.5 + TypeScript + Vite + Naive UI；路由手写 `createRouter`；插件库源码在 `web/library`，宿主按 `package.json` 版本引用。
- 移动端：Flutter + Riverpod + `tdesign_flutter`；文书通过 WebView 嵌入页承载。
- 本地联调端口：`8080` 后端、`8081` HIS 模拟器、`5173` 护理 PC、`5174` 大屏、`5175` 质控 PC、`5176` 系统平台。

## 代码阅读指引

| 想了解 | 从哪里看 |
|--------|----------|
| 后端模块骨架 | `server/nursing-server/src/main/kotlin/com/ljq/nursing/modules/<域>/`（`api` / `application` / `infra`） |
| 数据库表结构与种子 | `server/nursing-server/src/seed/resources/db/*-schema-mysql.sql`、`*-procedures-mysql.sql`；平台基线在 `server/nursing-server/restore/` |
| HIS 标准契约与适配 | `server/his-api`（统一消息与类别/动作）→ `server/his-mock-adapter`（HIS 模拟器适配）→ `server/neusoft_mock`（模拟 HIS 与操作台） |
| 医疗文书引擎 | `web/library/sheet/core`（无 UI 引擎）；`ce-gui` / `dom-gui` / `mobile-embed` 分别为 PC 单表、DOM 多行与移动 WebView 接入；宿主接线在 `web/nursing/src/sheet/`、`web/nursys-plat/src/` |
| 护理 PC 页面 | `web/nursing/src/views/`、`src/api/`、`src/sheet/`；菜单与权限见 `src/data/menus.ts` |
| 质控 / 平台 / 大屏 | 各自 README + `src/data/menus.ts` + `src/views/`；大屏存过 SQL 在 `bed-layout-schema` 等 seed 文件 |
| 业务口径与测试方法 | [AI 产品知识库](docs/实施与AI/AI产品知识库/00-导航.md)（模块流程/配置）、[docs/测试](docs/测试/README.md)（冒烟/主链/覆盖矩阵） |
| 开发约束 | [AGENTS.md](AGENTS.md) 与 `.rule/`（接口前缀、数据库变更、设计规范、代码质量等） |

## 数据库与数据初始化

### 支持哪些数据库

| 组件 | 数据库 / 存储 | 说明 |
|------|---------------|------|
| `server/nursing-server` | **MySQL 8.x** 或 **OceanBase（MySQL 模式）**（经 OBProxy 连接，协议为 `jdbc:mysql://`） | 只支持 MySQL 语法，驱动 `com.mysql.cj.jdbc.Driver`；不支持 PostgreSQL / Oracle / SQL Server 等非 MySQL 协议数据库 |
| `server/neusoft_mock` | **SQLite**（`./data/neusoft-mock.db`） | HIS 模拟器账本，启动自动使用/创建，无需手工建表；仅用于联调测试 |
| `web/*` / `mobile/*` | 无直接数据库连接 | 统一经 `nursing-server` 的 `/api/**`、`/uploads/**` 访问；少量设置/草稿保存在浏览器/设备本地（如 `localStorage`） |

业务库名约定（同一实例表结构同源，只改 JDBC URL 中的库名）：

| 场景 | 库名 |
|------|------|
| 本地开发 | `nursing_dev` |
| 服务器 / 测试发布 | `nursing` |

### 搭建数据库步骤

#### 1. 创建空数据库

仓库**没有**单独的 `CREATE DATABASE` 建库脚本，先手工在 MySQL / OceanBase 中创建空库（字符集 `utf8mb4`）：

```sql
-- 本地开发
CREATE DATABASE nursing_dev DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- 服务器 / 测试
CREATE DATABASE nursing DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

#### 2. 配置数据库连接

- 本地开发：改 `server/nursing-server/src/main/resources/application-mysql.properties`（`application.properties` 已设置 `spring.profiles.active=mysql`）
- 部署：把外置 `application-mysql.properties` 放到 jar 同目录/工作目录（覆盖 jar 内默认配置，**不要把生产密码提交 Git**）

示例：

```properties
spring.datasource.url=jdbc:mysql://<host>:<port>/nursing_dev?useUnicode=true&characterEncoding=utf8&connectionCollation=utf8mb4_unicode_ci&allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=Asia/Shanghai
spring.datasource.username=<user>
spring.datasource.password=<password>
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.datasource.hikari.connection-init-sql=SET time_zone = '+08:00'
```

仓库内为本地开发占位配置（`127.0.0.1:3306` / `root` / 空密码），请按本机环境修改；生产部署请使用外置 `application-mysql.properties` 覆盖 JDBC 地址、库名和账号密码（勿提交到仓库）。

#### 3. 执行建表 / 重建数据库

```powershell
# 在仓库根执行
cd server\nursing-server
.\gradlew.bat createSheetTables
```

`createSheetTables` 是**当前唯一标准建库 / 重建入口**（Gradle 任务定义在 `build.gradle.kts`，执行类是 [CreateSheetTables.kt](server/nursing-server/src/seed/kotlin/com/ljq/nursing/seed/CreateSheetTables.kt)）：

1. 连接 `application-mysql.properties` 配置的库
2. 按当前种子 DDL **DROP + 重建全部表**
3. 安装存储过程
4. 强制从 `server/nursing-server/restore/*.sql` 执行 `restorePlatBaseline`
5. 补齐体温单默认项，并确保超管 `Admin` 存在

**注意**：

- 这是破坏性重建：**业务数据不保留**，账号只剩 `Admin`；科室/病区/人员/病人需由 HIS 重新推送
- 需要把重建前业务数据导出并写回时，显式设置环境变量 `NURSING_RESTORE_BUSINESS=1`
- 不要拿它当轻量补表工具；表结构变更直接修改当前 `*-mysql.sql` 基线后重建，仓库禁止启动时 Ensure/Patch 补库

其他常用任务：

```powershell
.\gradlew.bat restorePlatBaseline          # 只从 restore/ 全量恢复平台基线配置
.\gradlew.bat exportPlatBaseline           # 将当前库平台配置导出到 restore/
.\gradlew.bat restoreBedsideFlowStep       # 只重灌床旁流程步骤
.\gradlew.bat clearBusinessData            # 清业务运行时（默认含病人主数据、科室人员）
.\gradlew.bat clearBusinessDataKeepPatientOrg
.\gradlew.bat clearHisClinicalRepush       # 清可再推临床数据，便于 HIS/mock 全量重推
.\gradlew.bat seedPatientClinicalDemo      # 演示体温单 + 一般护理记录（默认呼吸一病区张敏近 14 天）
.\gradlew.bat tasks --group=database       # 查看全部数据库/种子任务
```

### 建库脚本和种子数据在哪里

| 内容 | 路径 |
|------|------|
| 表结构 DDL（当前权威，MySQL / OceanBase MySQL 模式） | [server/nursing-server/src/seed/resources/db/*-schema-mysql.sql](server/nursing-server/src/seed/resources/db/) |
| 存储过程 SQL | `server/nursing-server/src/seed/resources/db/*-procedures-mysql.sql` |
| 平台配置基线（落库 SQL） | [server/nursing-server/restore/](server/nursing-server/restore/)（说明见 [restore/README.md](server/nursing-server/restore/README.md)） |
| 种子 / 迁移 Kotlin 代码 | [server/nursing-server/src/seed/kotlin/com/ljq/nursing/seed/](server/nursing-server/src/seed/kotlin/com/ljq/nursing/seed/) |
| 数据库配置样例 | [server/nursing-server/src/main/resources/application-mysql.properties](server/nursing-server/src/main/resources/application-mysql.properties) |
| HIS 模拟器 SQLite 账本 | `server/neusoft_mock/data/neusoft-mock.db`（运行后生成，缺省由模拟器管理） |

`createSheetTables` 依次执行的 DDL 文件（位于 `src/seed/resources/db/`）：

```text
sheet-schema-mysql.sql          sys-schema-mysql.sql
patient-schema-mysql.sql        hand-schema-mysql.sql
med-team-schema-mysql.sql       care-schema-mysql.sql
critical-schema-mysql.sql       his-schema-mysql.sql
vital-schema-mysql.sql          bed-layout-schema-mysql.sql
upload-schema-mysql.sql         qc-schema-mysql.sql
bedside-work-schema-mysql.sql   transfusion-schema-mysql.sql
surgery-schema-mysql.sql
```

> 修改表结构时只改上述当前 `*-mysql.sql` 基线，不写旧字段兼容分支（见 `.rule/00-通用.md`、`.rule/10-服务器.md`）。图片/文件上传目录默认 `data/uploads`（相对工作目录，可配 `nursing.upload.dir`）。

### 初始业务数据

重建完成后库内只有平台基线和 `Admin`：

- 科室、病区、职工、病人、医嘱、检验检查等由 **HIS 入站**同步；生产接入真实 HIS，联调使用 `server/neusoft_mock`
- 本地联调启动顺序：
  1. `cd server/nursing-server && .\gradlew.bat bootRun`（`:8080`）
  2. `cd server/neusoft_mock && .\gradlew.bat bootRun`（`:8081`，操作台打开模拟推送）
  3. 模拟器把 JSON 推到 `http://127.0.0.1:8080/api/integration/his/events`（需适配器 `his-mock-adapter`；本地 `bootRun` 会自动带上，服务器部署时把 adapter jar 放到 `nursing-server` 同级的 `his-lib/`）
- 手动测试 HIS 推送流程见 [04-HIS模拟推送全流程.md](docs/测试/04-HIS模拟推送全流程.md)。

### 默认账号与演示数据

> 仓库内全部为模拟数据，仅用于演示与联调。

| 账号 | 初始口令 | 说明 |
|------|----------|------|
| `Admin` | `Admin@0315` | `createSheetTables` 创建的保留超管，可登录系统平台 / 质控端（按对应入口） |
| `H3001` | `H3001@0315` | `neusoft_mock` 推送演示组织与职工后的护理演示账号（呼吸一病区 W01，需先推送组织/职工） |
| HIS 同步新建职工 | `工号@0315` | HIS 入站新建临床职工账号时的默认口令（以演示环境为准） |

推荐体验路径：

1. 按「快速开始」重建数据库并启动后端、HIS 模拟器与 Web 端。
2. 打开 `http://127.0.0.1:8081/` 操作台，先推组织/职工，再推入院、医嘱等演示数据。
3. 用 `H3001 / H3001@0315` 登录护理 PC（`:5173`）或大屏（`:5174`）；质控端（`:5175`）与系统平台（`:5176`）用 `Admin / Admin@0315`。

## 快速开始（本地联调）

前置：JDK 25+、Node.js / pnpm、MySQL 或 OceanBase；移动端另需 Flutter 环境，ASR 另需外置模型（见下方「语音录入与模型下载」）。

> **自行运行前需先解决 npm 引用问题**：前端宿主依赖 `@sheet/*`、`@lijian/*`（源码在 `web/library/*`）。若 `pnpm install` 无法解析这些包，可在对应库目录按各库 README 构建并发布到自己的 npm registry 后，将宿主 `package.json` 指向该版本。

```powershell
# 以下命令均在仓库根执行
# 1) 建库并初始化表/平台基线（首次或重建时）
cd server\nursing-server
.\gradlew.bat createSheetTables
cd ..\..

# 2) 一键启动后端 + HIS 模拟器 + 4 个 Web 端
powershell -NoProfile -ExecutionPolicy Bypass -File .\startapp.ps1
```

也可单独启动：

```powershell
cd server/nursing-server; .\gradlew.bat bootRun      # :8080
cd server/neusoft_mock;   .\gradlew.bat bootRun      # :8081
cd web/nursing;           pnpm install; pnpm dev     # :5173
cd web/nur_dash;          pnpm install; pnpm dev     # :5174
cd web/nurqctl;           pnpm install; pnpm dev     # :5175
cd web/nursys-plat;       pnpm install; pnpm dev     # :5176
cd mobile/mobile_nursing; flutter pub get; flutter run
cd mobile/mob_nur_qc;     flutter pub get; flutter run
```

## 语音录入与模型下载

语音录入（ASR）依赖外置的 **SenseVoice-Small** 模型（`model.int8.onnx` + `tokens.txt`，合计约 230MB）。模型文件**不随仓库分发**（体积超过 GitHub 单文件限制），需要体验语音录入时请按下面方式下载并放置：

```powershell
# 在仓库根执行：下载到 nursing-server 默认模型目录
$dir = "server\nursing-server\model\sense-voice"
New-Item -ItemType Directory -Force $dir | Out-Null
$base = "https://hf-mirror.com/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main"
curl.exe -L -o "$dir\model.int8.onnx" "$base/model.int8.onnx"
curl.exe -L -o "$dir\tokens.txt" "$base/tokens.txt"
```

- 本地 `bootRun` 检测到 `server/nursing-server/model/sense-voice/model.int8.onnx` 会自动设置 `NURSING_ASR_MODEL_DIR`；IDE 运行或生产部署请用环境变量 `NURSING_ASR_MODEL_DIR` 或外置配置 `nursing.asr.model-dir` 指定模型目录绝对路径。
- 未配置模型（`nursing.asr.model-dir` 为空）时，语音接口 `POST /api/asr/transcribe` 不可用，但后端其余功能正常启动；配置非空但模型文件缺失会启动失败。
- JDK 25 加载原生库需加 `--enable-native-access=ALL-UNNAMED`（`bootRun` / 单测已配置；生产 `java -jar` 需自行加上）。
- 移动端护理 / 质控 App 的语音录入同样调用后端 `/api/asr/transcribe`，需先完成后端模型配置。
- 模型目录结构、来源与许可说明见 [server/lijian-asr/README.md](server/lijian-asr/README.md)；后端 ASR 接口参数见 [server/nursing-server/README.md](server/nursing-server/README.md)。

## 文档地图

| 主题 | 路径 |
|------|------|
| 文档总索引 | [AI产品知识库/00-导航.md](docs/实施与AI/AI产品知识库/00-导航.md) |
| **AI 产品知识库**（流程 / 配置 / 可测） | [00-导航](docs/实施与AI/AI产品知识库/00-导航.md) · [床旁执行](docs/实施与AI/AI产品知识库/13-床旁执行.md) · [HIS 对接](docs/实施与AI/AI产品知识库/17-HIS-对接.md) · [测试剧本](docs/实施与AI/AI产品知识库/20-端到端与自动化测试剧本.md) |
| 数据库与配置 | [01-配置规范.md](docs/实施与AI/AI产品知识库/01-配置规范.md) · [19-配置方案手册.md](docs/实施与AI/AI产品知识库/19-配置方案手册.md) · [库表浏览器](docs/实施与AI/database/) |
| 测试指导与覆盖矩阵 | [测试/README.md](docs/测试/README.md) · [冒烟](docs/测试/01-冒烟清单.md) · [主链](docs/测试/02-主链剧本.md) · [矩阵](docs/测试/03-覆盖矩阵.md) |
| HIS Adapter 开发 | [护理出入站-Adapter开发指南.md](docs/护理出入站-Adapter开发指南.md) |
| 代码审查 | [审查规则.md](审查规则.md) |
| 打包交付 | [打包规则.md](打包规则.md) |
| 开发规范入口 | [AGENTS.md](AGENTS.md) · `.rule/` |

## 开发约束

- 以用户当前需求为先；仓库硬约束见 [AGENTS.md](AGENTS.md) 与 `.rule/`（API 必须以 `/api` 开头、上传 URL 只存 `/uploads/...`、禁止旧版本兼容分支、依赖版本固定等）。
- 改表结构只改 `server/nursing-server/src/seed/resources/db/*-mysql.sql`；禁止启动时自动 Ensure/Patch 改库。
- 前端构建基线 Chromium 108，禁止 `color-mix()`，生产不生成 sourcemap。
- 移动端遵循 MVVM（View → ViewModel → Repository），优先使用 TDesign 组件。
- 插件库源码在 `web/library/*`，宿主按 `package.json` 固定版本引用；发版与接入方式见各库 README。

## 开源协议与声明

- 本项目基于 [MIT License](LICENSE) 开源（Copyright 2026 LiJian）。
- 仓库内患者、职工、医嘱、文书、质控等全部数据均为**模拟假数据**（由 `server/neusoft_mock` 模拟推送或种子生成），仅用于学习、演示、开发联调，不作为医疗器械或临床使用依据。
- 欢迎提交 Issue / PR 反馈问题或改进；改动前建议先读 [AGENTS.md](AGENTS.md)、`.rule/` 与对应子项目 README。
