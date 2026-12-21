# nursing-server · 护理业务 API

护理业务单体后端：Kotlin 2.3 + Spring Boot 4.x + WebMVC + **JdbcTemplate**（无 JPA / MyBatis），MySQL 语法（MySQL 8.x / OceanBase MySQL 模式）。

- 接口前缀 `/api/**`，上传文件静态映射 `/uploads/**`；统一返回 `ApiResult<T>`（成功码 `1`），业务失败抛 `BizException`。
- 鉴权：JWT + Spring Security，权限点 `@PreAuthorize("@authz.allow('${PermissionCodes.X}')")`。
- HIS 厂家实现通过外置 `his-lib/` 加载（生产用 `PropertiesLauncher` 的 `loader.path=his-lib/`）；本地 `bootRun` 自动带上 `server/his-mock-adapter`。
- 可选语音转写：`server/lijian-asr` + 外置 SenseVoice 模型（未配置时服务照常启动）。

**库名约定**：同一实例下本地开发用 `nursing_dev`，服务器 / 测试发布用 `nursing`（外置 `application-mysql.properties` 改 JDBC URL 库名）。默认连接配置为本地占位值，按本机修改；说明见 [部署文档](../../doc/实施与AI/部署/部署文档.md) §3。

## 模块结构

```text
src/main/kotlin/com/ljq/nursing/
  modules/<域>/
    api/            Controller（薄：收参 / 鉴权 / 调 Service / 回 ApiResult）
    application/    Service、业务编排、事务
    infra/          JDBC 仓储实现
  security/         JWT、权限、公开路径
  config/           配置与启动装配
src/main/resources/ application.properties / application-mysql.properties / logback
src/seed/           DDL、存储过程、种子与数据库重建任务（不进可执行 jar）
restore/            平台配置基线 SQL（布局 / 护理计划 / 交班 / 文书 / 流程步骤等）
```

业务模块覆盖 `patient`、`bed`、`sheet`、`bedside`、`transfusion`、`nursetask`、`handover`、`vital`、`qc`、`dash`、`his`、`asr`、`user` 等域。数据库只有 `*/src/seed/resources/db/*-mysql.sql` 一份权威 DDL，禁止启动时 Ensure/Patch 改库。

## 常用命令

```bash
cd server/nursing-server
./gradlew bootRun
./gradlew test
./gradlew createSheetTables          # 重建 DDL + restorePlatBaseline（默认不含业务；要写回业务设 NURSING_RESTORE_BUSINESS=1）
./gradlew exportPlatBaseline         # 导出平台基线 → restore/
./gradlew restorePlatBaseline        # 从 restore/ 全量覆盖平台配置
./gradlew clearBusinessData          # 清业务运行时（默认含病人主数据+科室人员）
./gradlew clearBusinessDataKeepPatientOrg  # 清业务运行时，但保留病人列表与科室病区
# 等价写法：$env:NURSING_KEEP_PATIENT_ORG='1'; .\gradlew.bat clearBusinessData
./gradlew clearHisClinicalRepush     # 清可再推临床（含病人），便于 HIS/mock 全量再推
./gradlew clearHisClinicalRepushKeepPatient  # 清临床业务，但保留已推送病人与科室病区状态
# 演示：体温单 + 一般护理记录（默认呼吸一病区张敏 · 近 14 天）
./gradlew seedPatientClinicalDemo
# ./gradlew seedPatientClinicalDemo -PpatientName=张敏 -PwardCode=W01 -Pdays=14
```

- 病人 / 科室 / 医嘱不走本地 seed，一律 HIS 入站；平台配置只走 `exportPlatBaseline` / `restorePlatBaseline`。
- `./gradlew tasks --group=database` 查看完整数据库任务；建库前需先创建空库（见根 [README](../../README.md)「数据库与数据初始化」）。
- 错误日志：`logs/nursing-error.log`（按天滚动、保留 30 天；目录见 `logging.file.path`）。

## 默认账号

| 账号 | 初始口令 | 说明 |
|------|----------|------|
| `Admin` | `Admin@0315` | `createSheetTables` 重置的保留超管（reserved=1），可登录系统平台 / 质控端 |
| HIS 入站新建职工 | `工号@0315` | 仅插入时设置；例如 `neusoft_mock` 推送演示职工后可用 `H3001 / H3001@0315` 登录护理端（需挂病区） |

> 以上为演示用模拟数据与默认口令；修改初始口令逻辑见 `security/DefaultAccountPassword.kt`、`src/seed/CreateSheetTables.kt`。

## 语音转写（ASR）

`POST /api/asr/transcribe` 把一次录音按字段抽取成 `key → 数值 / 文本`，供前端只填草稿；`number` 取关键词子句里最后一个数字，`text` 取关键词后到下一个关键词前的文本。服务端不落库、不写 `/uploads`、不打日志。底层为 [../lijian-asr](../lijian-asr/)，字段抽取在护理侧完成。

### 配置

| 键 | 默认 | 说明 |
|---|---|---|
| `nursing.asr.model-dir` | 空 | SenseVoice 模型目录。**空 = 接口不可用（服务照常启动）**；非空但文件缺失 = 启动失败 |
| `nursing.asr.language` | `auto` | `zh/en/ja/ko/yue/auto` |
| `nursing.asr.threads` | 空 | 空 = CPU 一半（至少 2） |
| `nursing.asr.max-audio-seconds` | 60 | 单次录音时长上限 |
| `nursing.asr.max-audio-bytes` | 10485760 | 上传字节上限 |
| `nursing.asr.max-fields` | 50 | 单次 key 数量上限 |
| `nursing.asr.queue-timeout-ms` | 30000 | 引擎排队超时，超时返回 429 |

模型**不随仓库分发**，需自行下载 SenseVoice-Small 模型（约 230MB）；下载命令与放置位置见根 [README](../../README.md)「语音录入与模型下载」及 [lijian-asr README](../lijian-asr/README.md)。本地开发把模型放到 `model/sense-voice/`（模型不入库；`bootRun` 检测到 `model.int8.onnx` 会自动设置 `NURSING_ASR_MODEL_DIR`）；IDE 运行或生产部署用环境变量 `NURSING_ASR_MODEL_DIR` / 外置配置指定绝对路径。

### 接口

`multipart/form-data`：

- `audio`：WAV（PCM16 / float32，单 / 双声道，任意采样率）
- `fields`：JSON 数组，`[{"key":"体温","type":"number","min":34,"max":42},{"key":"备注","type":"text"}]`；`type` 取 `number` / `text`（默认 `number`），`min` / `max` 可空。`text` 抽取关键词后到下一个关键词前的文本，空文本计入 `missing`。

返回 `values`（保留全部请求 key，未识别为 `null`；`number` 为数字，`text` 为字符串）、`outOfRange`、`missing`、`text`、`costMs`、`audioMs`。`outOfRange` 只对 `number` 类型按 min/max 判断；越界不报错，由前端高亮后让护士确认。

```bash
curl -X POST http://127.0.0.1:8080/api/asr/transcribe \
  -H "Authorization: Bearer $TOKEN" \
  -F "audio=@vitals.wav" \
  -F 'fields=[{"key":"体温","type":"number","min":34,"max":42},{"key":"身高","type":"number","min":50,"max":250},{"key":"备注","type":"text"}]'
```

边界：客户端必须自行录 WAV；`number` 取关键词所在子句的最后一个数字，允许「体温3额37.1度」取 `37.1`，只支持阿拉伯数字与 ITN 已归一的口语数字（如「三十七度二」），「一米七」「血压一百二八十」暂不支持；`text` 从关键词后截到下一个关键词前，首尾标点会去掉。

### 启动参数

JDK 25 加载原生库必须加 `--enable-native-access=ALL-UNNAMED`：`bootRun` 与测试已在 `build.gradle.kts` 配置；生产 `java -jar` 需加到 `JAVA_OPTS` 或 systemd `ExecStart`。

## 文档索引

业务与部署正文在仓库根 `doc/`；配置基线 SQL 在本模块 `restore/`。

| 文档 | 说明 |
|------|------|
| [AI 产品知识库](../../doc/实施与AI/AI产品知识库/00-导航.md) | 模块流程、配置、可测剧本（导航入口） |
| [04-评估与文书](../../doc/实施与AI/AI产品知识库/04-评估与文书.md) | 文书填写 / 归档 / 规则抽数 |
| [13-床旁执行](../../doc/实施与AI/AI产品知识库/13-床旁执行.md) | 床旁作业边界 / 扫码步骤 / 端入口 |
| [17-HIS-对接](../../doc/实施与AI/AI产品知识库/17-HIS-对接.md) | HIS 标准出入站与 adapter 口径 |
| [护理出入站-Adapter 开发指南](../../doc/护理出入站-Adapter开发指南.md) | 新厂家 adapter 接入步骤 |
| [部署/](../../doc/实施与AI/部署/) | 应用机 / OceanBase / 运维备忘 |
| [database/](../../doc/实施与AI/database/) | 表结构浏览器（`node doc/实施与AI/database/gen-data.js` 生成数据） |
| [restore/](restore/) | 平台基线 SQL（布局 / 护理计划 / 交班 / 数据维护 / 文书 / 流程步骤） |
| [his-api/](../his-api/) | HIS 标准出入站契约库（厂家 adapter 依赖） |
| [his-mock-adapter/](../his-mock-adapter/) | HIS 模拟器适配器（独立工程） |
| [neusoft_mock/](../neusoft_mock/) | HIS 模拟器（HTTP 模拟）与造数操作台 |
| [lijian-asr/](../lijian-asr/) | 离线语音转写库与模型准备 |
| [AGENTS.md](../../AGENTS.md) · `.rule/10-服务器.md` | 工程约束、接口与权限约定 |
