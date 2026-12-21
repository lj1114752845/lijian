# HIS 模拟器（neusoft_mock）

HIS 模拟器：医院信息平台侧 **HTTP 模拟**（Java + Spring Boot；**不模拟 IBM MQ**）。  
出入站契约见 [`17-HIS-对接.md`](../../docs/实施与AI/AI产品知识库/17-HIS-对接.md)；手测流程见 [`04-HIS模拟推送全流程.md`](../../docs/测试/04-HIS模拟推送全流程.md)。

## 演示数据规模（简化）

科室病区字典不变：3 科室 / 6 病区。推送的演示数据按病区分档：

| 病区 | 病人 | 人员 |
|------|------|------|
| 呼吸内科-呼吸一病区（W01） | 20 | 完整 13 人：2 医生 + 1 护士长 + 10 护士 |
| 其余 5 个病区 | 各 1（合计 5） | 各 3 人：1 医生 + 1 护士长 + 1 护士 |

合计 25 病人 / 28 职工。工号与入院报文的责任医 / 责任护编码一致：W01 护士 N2001–N2010，其余病区沿用各病区 nurseCode（如 W02 为 N2011）。

组织字典每次启动重新种子。本机已有的 `./data/neusoft-mock.db` 若残留旧演示病人，请在操作台「收发日志 → 清空临床账」后重新「一键全部入院」；护理侧（8080）同样需清掉旧的 HIS 镜像病人才能只看到这 25 人。

## 统一出入站模型（IntentData）

47 个 HIS 模拟器动作收敛成护理侧 31 个标准动作，归 9 个业务域（`PATIENT / ORDER / TASK / DISPENSE / LAB / EXAM / BLOOD / SURGERY / DICT`）：

- `IntentData(category, action, obj)`，`action.code` 沿用护理现行字符串值（`PATIENT_ADMIT` 等），规则引擎 / 种子 / 前端下拉 / 流水表都靠这些值工作，**不得改名**。
- 动作是 **开放集合**（不是 enum）：`IntentActionRegistry.register/unregister` 运行时增删。
- 也可从配置新增（同 code 覆盖内置项的分类 / 方向 / 必填字段）：

```properties
neusoft.mock.intent-actions.definitions[0].code=PATIENT_PRE_DISCHARGE
neusoft.mock.intent-actions.definitions[0].category=PATIENT
neusoft.mock.intent-actions.definitions[0].direction=IN
neusoft.mock.intent-actions.definitions[0].required-fields[0]=expectedDate
```

键名与护理侧 `nursing.his.intent-actions.*` 一致（`direction` 收 `IN` / `OUT` / `IN,OUT`），同一份定义两侧可直接复用。
覆盖内置项时仍算内置（`builtIn` 不变），只是分类 / 方向 / 必填字段按配置生效。

配错会直接让启动失败：缺 `code` / `category`、`direction` 不是 IN/OUT、或方向为空，都会抛错并退出（且是**先全量校验再注册**，不会留下半套定义）。
但键名拼错（例如写成 `required-field`）按 Spring Boot 默认行为会被静默忽略，需要以 `GET /api/console/intents` 的实际结果为准。

核对入口：

- `GET /api/console/intents` → 内置 31 + 配置项，含分类 / 方向 / 必填字段 / 来源
- 操作台「收发日志」→ 全部收发流水多了「分类 / 标准动作」两列，底部「动作字典」列出同一份注册表

注意：新增动作只解决模型层开放。要让它真能推给护理，还需在 `IntentActionRegistry.fromVendorAction` 里补厂家动作映射。

## 启动

```bash
cd server/neusoft_mock
.\gradlew.bat test
.\gradlew.bat bootRun
```

## 打 JAR（服务器直接启动）

```bash
cd server/neusoft_mock
.\gradlew.bat bootJar
java -jar build/libs/neusoft-mock-0.1.0-SNAPSHOT.jar
```

HIS 账本在进程工作目录下的 `./data/neusoft-mock.db`（相对启动时的 cwd，不是 jar 内部）。换机器部署不会自动带上本机已推过的病人；组织字典启动时会重新种子，演示病人模板在代码里，需在操作台再推一次才会进服务器上的库。

- 操作台：http://127.0.0.1:8081/（`#bind` `#org` `#visit` `#order` `#lab` `#other` `#io`；以 `server.port` 为准）
- 联调全流程手测：[`docs/测试/04-HIS模拟推送全流程.md`](../../docs/测试/04-HIS模拟推送全流程.md)
- HIS 账本：`./data/neusoft-mock.db`（SQLite）。推护理、护理回写改同一库。
- 默认推送：`http://127.0.0.1:8080/api/integration/his/events`（护理入站，需 `X-HIS-Token`）
- 默认推送格式：`json`（对接 `server/his-mock-adapter`）；可改 `soap` / `hl7` 仅看报文形态

需 JDK 17+（本仓可用与 nursing 相同 JDK）。

## Day-2 能力

| 能力 | 说明 |
|------|------|
| 推 | 消息头 + **SOAP HIPMessageServer** + **HL7 V3 骨架**；操作台可选 json 调试包 |
| 拉 | `/api/v1/common/dept|ward|employee/query` |
| 回执 | `/Order/OrderExecuteEvent`、`/LabPoint/LabCrisisDealRes`、`/ExamPoint/ExaminationCrisisDealRes`、`/HIPMessageServer` |
| ACK 形状 | `POST /ack`（仅记录，无真 MQ） |
| 一键开医嘱 | 选在院病人 → 只推 `bedsideDrugTemplateIds` 药品包（成组拆多行，含溶媒）；不审、不开执行单；`POST /api/console/fire-open-orders` |
| 一键开执行单 | 已审且尚无开放执行单的**非溶媒**药品行（溶媒跳过；成组非溶媒共用袋码）；`POST /api/console/fire-open-exec-forms` |
| 用血 | 「一键用血闭环」另页；抽血点检验模板。与发药链分开 |

## 配置

见 `src/main/resources/application.properties`（`neusoft.mock.*`，含 `intent-actions.definitions[*]` 动作扩展）。
