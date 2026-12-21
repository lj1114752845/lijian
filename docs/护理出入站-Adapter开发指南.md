# 护理出入站 · HIS Adapter 开发指南

> **读者**：后续开发人员或 AI。**用法**：本文档 + 目标医院的 HIS 对接文档（接口清单、字段表）→ 可独立完成一个新 HIS 的 adapter 开发。
> **核心思想**：护理只认 `his-api` 定义的 `category + action` 标准消息；厂家 action/path/HL7 编码一律止步于 adapter。HIS 模拟器只是参照实现（`server/his-mock-adapter`），换 HIS = 在 `server/` 下新建独立 adapter 工程，护理主程序零改动。
>
> 配套文档：知识库 [17-HIS-对接](实施与AI/AI产品知识库/17-HIS-对接.md)、[19-配置方案手册 §D/§Q](实施与AI/AI产品知识库/19-配置方案手册.md)、[测试/04-HIS模拟推送全流程](测试/04-HIS模拟推送全流程.md)。

---

## 一、总体架构与铁律

```
厂家报文
  → 【adapter】厂家报文 → IntegrationMessage（category + action + payload）
  → 【HisInboundCallback / HisInboundService】messageId 幂等 + 标准校验 + 业务事务
  → 【护理域 handler】按 category + action 分派；提交后触发护理规则
护理出站
  → 【业务服务】事务外构造 IntegrationMessage 并调用 HisOutboundGateway
  → 【adapter.deliver】标准消息 → 厂家报文 / path / 鉴权
  → 仅 SUCCESS / DUPLICATE 才进入本地短事务：事件、指针、状态、最终文书
```

**铁律（违反即换厂失败）：**

1. 护理主程序禁止出现厂家词；厂家翻译只写在 adapter。
2. **单键映射**：厂家字段 → 护理字段一对一；禁止同义多键互备（不要 `orderId ?: orderNo`）。
3. 所有真实 HIS 出站 **ACK-first**：HTTP 2xx、入队、最终一致都不算确认；未取得明确 ACK 不推进、不完成、不归档最终文书。
4. 失败后只能重新提交原业务动作，复用同一幂等键；不存在独立“重试回写”入口或自动重试调度。
5. 床旁/输血流程配置的 `his_writeback=1`（床旁步骤表、输血步骤表逐行，无流程级总阀）才是真实出站；`action` 原样作为标准 action，厂家编码由 adapter 换。步骤为 `his_writeback=0` 时护理侧根本不调用出站，adapter 不应收到消息。
6. 医院自定义步骤允许任意 action 字符串；adapter 用字符串判断和映射，不能用封闭枚举限制医院扩展。输血独立入口只能是文书步骤（`is_entry=1` 必须 `RECORD` + `sheetCode`）。

## 二、入站开发

### 2.0 接缝契约（his-api）

```kotlin
interface HisIntegrationAdapter {
    fun inbound(raw: InboundRawRequest): List<IntegrationMessage<IntegrationPayload>>
    fun deliver(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt>
}

interface HisInboundCallback {
    fun accept(
        events: List<IntegrationMessage<IntegrationPayload>>,
        requestId: String? = null,
    ): HisInboundBatchAck
}

data class InboundRawRequest(headers, contentType, bodyText)

data class IntegrationMessage<out P : IntegrationPayload>(
    val messageId: String,
    val direction: Direction,
    val messageKind: MessageKind,
    val category: String,
    val action: String,
    val contractVersion: Int = 1,
    val occurredAt: Instant,
    val aggregate: AggregateRef,
    val subject: SubjectRef? = null,
    val data: P,
    val correlationId: String? = null,
    val hospitalCode: String? = null,
)
```

- `messageId` 是唯一幂等键；同一批 HTTP 请求的追踪号放 `requestId`，两者不得混用。
- `subject` 携带完整就诊快照（patientId/visitId/visitNo/wardCode/bedNo 等），病人上下文以护理落库快照为权威。
- `IntegrationRegistry` 解析顺序：精确 `direction + category + action` → 开放 category → 明确失败。

### 2.1 标准 category / action（入站）

动作常量集中在 `his-api` 的 `IntegrationActions.kt`，adapter 可继续用 hospital 私有字符串扩展开放类别。

| category | action 常量组 | 护理消费 |
|---|---|---|
| `ORG` | `ORG_UNIT_REGISTERED`、`STAFF_REGISTERED`、`DICT_SNAPSHOT_SYNCED` 等 | `HisMasterDataSyncService` |
| `PATIENT` | `PATIENT_REGISTERED`、`PATIENT_UPDATED` | `HisPatientVisitSyncService` |
| `VISIT` | `VISIT_ADMITTED`、`VISIT_INFO_UPDATED`、`VISIT_TRANSFER_OUT_NOTIFIED`、`VISIT_TRANSFERRED`、`VISIT_BED_CHANGED`、`VISIT_DISCHARGED` 等 | `HisPatientVisitSyncService` |
| `DIAGNOSIS` / `ALLERGY` / `ISOLATION` | `DIAGNOSIS_RECORDED/UPDATED`、`ALLERGY_RECORDED/CORRECTED/SNAPSHOT_REPLACED`、`ISOLATION_STARTED/UPDATED/ENDED` | `HisPatientVisitSyncService` |
| `ORDER` | `ORDER_CREATED`、`ORDER_INFO_UPDATED`、`ORDER_CLINICAL_UPDATED`、`ORDER_VERIFIED`、`ORDER_STOPPED`、`ORDER_CANCELLED`、`ORDER_VOIDED` | `HisClinicalSyncService` |
| `EXECUTION` | `EXEC_PLAN_CREATED`、`EXEC_PLAN_UPDATED`、`EXEC_PLAN_RESCHEDULED`、`EXEC_PLAN_CANCELLED`、`EXEC_PLAN_VOIDED` | `HisClinicalSyncService` |
| `LAB` / `SPECIMEN` / `EXAM` | `LAB_REQUESTED`、`LAB_RESULT`、`LAB_RESULT_UPSERT`、`SPECIMEN_REGISTERED`、`EXAM_REQUESTED`、`EXAM_RESULT` 等 | `HisClinicalSyncService` |
| `CRITICAL` | `CRITICAL_RAISED`、`CRITICAL_UPDATED`、`CRITICAL_CANCELLED` | `HisClinicalSyncService` |
| `BLOOD` | `BLOOD_ISSUED`、`BLOOD_ISSUE_UPDATED`、`BLOOD_ISSUE_CANCELLED`、`BLOOD_TASK_ASSIGNED`、`BLOOD_TASK_UPDATED`、`BLOOD_TASK_CANCELLED` | `TransfusionInboundService` |
| `SURGERY` | `SURGERY_SCHEDULED`、`SURGERY_STARTED`、`SURGERY_COMPLETED`、`SURGERY_CANCELLED` 等 | `HisClinicalSyncService` |
| `NURSING_TASK` | `NURSING_TASK_ASSIGNED`、`NURSING_TASK_UPDATED`、`NURSING_TASK_CANCELLED` | 外部护理任务 |
| `NOTICE` | `NOTICE_PUBLISHED`、`NOTICE_WITHDRAWN` | 通知 |
| `CUSTOM` | 任意 `CUSTOM_*` | 不落业务表；有规则触发时为 `RULE_ONLY`，无触发时为 `RECEIVED` |

**合同字段要点**（payload 见 `IntegrationPayloads.kt`）：

- 就诊：`VisitEventData` 带显式 `status`：`IN / OUT / WARD_IN / WARD_OUT / TRANSFER / CANCEL_WARD_IN / CANCEL_WARD_OUT`；转科必须成对推「转出通知 + 转入确认」，转出通知不带 `visit` 块。
- 医嘱：`OrderData.orderId` 必填（映射到护理规则变量 `hisOrderId`）；作废按医嘱号关停关联作业/任务。
- 执行计划：`ExecPlanBatchData.plans[]`（元素为 `ExecPlanData`）必填 `execPlanId / orderId / visitNo / plannedExecTime`（分别映射到护理规则变量 `execPlanId / hisOrderId / cureNo / plannedExecTime`）；用血执行单作废级联取消未开始血袋。
- 报告：`LabRequestData/ExamRequestData.requestId`、`LabReportData/ExamReportData.reportId` 必填；医嘱作废靠 `applyNo/orderId`（规则变量 `hisOrderId`）关任务；更正用 `*_UPSERT` 宽口径，不另造私有码。
- 危急值：`criticalId` 必填，`CRITICAL_CANCELLED` 仅允许未签收作废。
- 自定义：`CUSTOM_*` 必须带 `visitNo` 且就诊存在；`CUSTOM_*_UPDATE` 另要求 `sourceRefId`，用于规则防重。

### 2.2 忽略类 action（adapter 直接 ACK）

住院发药/退药记录、作废检验/检查申请、摆药、审方状态、药品不良反应、删除医嘱，以及与护理无关的门诊/分诊/会诊/EMR/确费等厂家 action，全部由 adapter 直接 ACK，不生成标准消息。

真院每一条无法映射的 action 都必须进入 adapter 的忽略清单，否则护理返回 400 会导致 HIS 整帧重推。

### 2.3 入站硬约束

1. `EXEC_PLAN_*` 的 `orderId`（规则变量 `hisOrderId`）必填；缺失直接 400。
2. 检验/检查申请、标本、报告都要带申请号；医嘱作废靠它关任务。
3. 时间格式：ISO8601 / OffsetDateTime / `yyyy-MM-dd HH:mm:ss`。
4. 病情等级、护理等级在 adapter 换算成护理标准词表。
5. 入站状态（his-api `InboundStatus` 全部 8 个值）：`APPLIED` 落业务；`RULE_ONLY` 无业务 handler 仅规则；`RECEIVED` 无 handler 且无规则触发；`IGNORED` adapter 显式忽略、护理不消费；`DUPLICATE` 幂等挡回；`NO_CHANGE` 数据无变化；`REJECTED` 参数/契约不合法；`FAILED` 落库异常。
6. 规则发布失败不回滚已提交业务，也不把事件改成 FAILED。
7. 入站审计 `lmn_his_inbound_log` 的关键列：`message_id`（唯一幂等）、`direction`、`message_kind`、`category`、`action`、`contract_version`、`aggregate_type/id`、`subject_key`、`hospital_code`、`request_id`、`payload_json`（标准消息）、`process_status`、`error_message`、`received_at/processed_at`。

### 2.4 规则引擎对接

规则源 `source_type=HIS`，`source_code=trigger.eventCode`；触发码透传实际入站 action。可用变量：

| 变量 | 含义 |
|---|---|
| `Data.*` | 归一报文全量 + 落库派生字段 + `cureNo/patientId/visitId/at` |
| `category` / `action` | 标准业务域 / 入站动作 |
| `Patient.*` / `Visit.*` | 落库后快照 |
| `eventType` | 恒为 `HIS_INBOUND`，勿用于 when |

## 三、出站开发

### 3.1 标准 category / action

| category | action | payload | 幂等键 |
|---|---|---|---|
| `ORDER` | `ORDER_REVIEW_SUBMITTED` | `OrderReviewSubmitData` | `OR-{hisOrderId}-{result}-g{generation}` |
| `BLOOD` | 流程步骤动态 action | `BloodEventReportData` | `BE-BAG:{bagId}:{ACTION}` |
| `MED_ORAL` / `MED_INJECT` / `INFUSION` / `SKIN` / `SPECIMEN` / `CARE_OP` / `CARE_OP_SCAN` | 流程步骤动态 action | `ExecutionReportData` 或 `SkinTestResultData` | `BE-WORK:{workId}:{ACTION}`；成组成员追加 `:{execPlanId}` |

- 床旁类别由流程配置决定，医院可新增任意 action；adapter 用 `message.action` 字符串判断，不依赖封闭枚举。
- 不同 category 允许同名 action，例如 `INFUSION.START` 与 `BLOOD.START`。
- 输血 `action` 可为默认或医院自定义步骤；HIS 模拟器 adapter 仅对已知步骤映射厂家码，未知步骤原样透传。

### 3.2 步骤码翻译

adapter 从 `message.action` 取护理步骤码，再按医院接口映射成厂家状态/事件码；**不得让厂家码进入护理数据库或前端**。若医院新增步骤，只改 adapter 映射或透传，不改护理流程引擎。

### 3.3 ACK-first 与出站流水

**`lmn_his_outbound_log`**（唯一键 `request_id + category + action`）：

| 列 | 说明 |
|---|---|
| `request_id` | 标准 `messageId` / 业务幂等键 |
| `category` / `action` | 标准类别与动作，允许自定义步骤 |
| `path` | adapter 实际调用的 HIS 路径 |
| `status` | `PENDING/SUCCESS/DUPLICATE/FAILED/UNSUPPORTED` |
| `request_json` | 标准 `IntegrationMessage` JSON |
| `response_json` | HIS 原始应答体 |
| `error_msg` | 错误短摘要 |

**ACK 判定看业务应答**：HTTP 2xx 不代表业务成功。adapter 必须解析并返回 his-api 的 `DeliveryStatus.ACCEPTED` 或 `DUPLICATE`；其余 `RETRYABLE_FAILURE / PERMANENT_FAILURE / UNSUPPORTED` 均不得放行业务。his-api 的 `DeliveryStatus` **没有** `FAILED` 和 `PENDING` 取值（那是护理侧出站流水 `HisOutboundStatus` 的值，不是 adapter 回执）。空体、非 JSON、缺 `code/ackCode/success` 均按失败处理。

**事务顺序**：

1. 事务外加载血袋/作业、校验、扫码、双核、构造标准消息并取得 ACK。
2. 只有 `SUCCESS/DUPLICATE` 才进入本地短事务。
3. 同一短事务写事件、推进指针、更新状态、标记反应、归档最终文书。
4. 任一步失败整链回滚；操作人重新提交原动作，requestId 固定，HIS 侧幂等。

## 四、动态 action 与新医院扩展

- 通用语义动作在 `server/his-api/src/main/kotlin/com/ljq/his/api/integration/IntegrationActions.kt` 按类别声明为静态字符串常量。
- 床旁七类与 `BLOOD` 出站采用开放 category；未知 action 仍进入标准消息。
- 入站 `CUSTOM` 是开放 category，允许任意 `CUSTOM_*`。
- 不再存在运行时 Intent 注册器、`nursing.his.intent-actions.*` 配置或旧双模型。

## 五、新 adapter 开发步骤

1. **建工程**：`server/his-<vendor>-adapter/`，`includeBuild("../his-api")` 并依赖 `com.ljq:his-api`，自动装配 `HisIntegrationAdapter` Bean。
2. **入站入口**：自建 Controller/MQ 入口，解析鉴权后调用 `HisInboundCallback.accept`。
3. **映射器**：厂家报文 → `IntegrationMessage(category/action/payload)`；单键映射；缺必填字段直接抛错。
4. **忽略清单**：无法映射的 action 全部 ACK。
5. **出站路由**：按 `category + action` 组厂家报文并返回 `DeliveryAck`。
6. **测试**：
   - mapper 单测：每条厂家 action → 断言标准 `category/action/payload`；
   - 忽略清单测试；
   - 出站 ACK 非成功阻断测试；
   - `./gradlew test` 全量回归。
7. **部署**：adapter jar 放 `build/dist/his-lib`；主工程构建会拷贝。

## 六、常见坑

| 坑 | 后果 | 规避 |
|---|---|---|
| 执行单不带医嘱号 | 停嘱关不掉床旁作业 | 契约必填，护理 400 兜底 |
| 忽略 action 不 ACK | HIS 整帧重推死循环 | 进 adapter 忽略清单 |
| 同义多键互备 | 字段二义性 | 单键映射 |
| HTTP 200 当成功 | 业务未落库却显示已确认 | 只认业务 ACK / DUPLICATE |
| HIS 失败后仍推进指针 | 护理与 HIS 不一致 | ACK 后才进本地短事务 |
| 最终文书先归档后回写 | HIS 失败留下已归档文书 | 归档与业务推进同一短事务 |
| 用枚举限制医院自定义步骤 | 换院即改护理代码 | 开放 category + 字符串 action |
| 旧 Intent / hisEcho 回退 | 双模型污染 | 新契约直接失败，不做兼容读取 |
