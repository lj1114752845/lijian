# 17 · HIS 对接

> 标准契约见 `server/his-api`，厂家实现见 `server/his-<厂家>-adapter`；护理只认 `his-api`，不解析厂家报文。
> **AI 配方**：[19 §D](19-配置方案手册.md)。**禁令**：不保留旧 Intent、旧双模型、别名兼容、字段探测或 legacy 回退。

---

## 模块卡（AI 30 秒）

| 项 | 内容 |
|----|------|
| 干什么 | adapter 隔离厂家协议；护理按标准 `category + action` 入站 / 出站 |
| 主流程 | 入站 adapter → `HisInboundCallback` → 业务；业务完成 → Gateway → adapter → HIS ACK |
| 怎么配 | 替换 adapter jar 与厂家配置；固定 action 在 `his-api`，自定义 action 由 adapter 映射 |
| 可测 | [20](20-端到端与自动化测试剧本.md) §I |

## 17.1 标准消息

```kotlin
IntegrationMessage(
    messageId, direction, messageKind,
    category, action, contractVersion,
    occurredAt, aggregate, subject,
    data, correlationId, hospitalCode,
)
```

- 入站、出站共用同一 envelope；`data` 是按 category 定义的强类型 `IntegrationPayload`。
- 路由顺序：精确 `direction + category + action` → 开放 category 契约 → 明确失败。
- 固定 category / action 在 `his-api` 按类别声明，例如 `BloodActions`、`InfusionActions`、`SpecimenActions`、`NursingTaskActions`、`OrderActions`、`SkinActions`。
- 医院自定义 action 是开放字符串，不用封闭厂家枚举限制。不同 category 可有同名 action，例如 `INFUSION.START` 与 `BLOOD.START`。
- 当前开放出站 category：`BLOOD`、`MED_ORAL`、`MED_INJECT`、`INFUSION`、`SKIN`、`SPECIMEN`、`CARE_OP`、`CARE_OP_SCAN`；固定审嘱 action 为 `ORDER_REVIEW_SUBMITTED`。开放入站 `CUSTOM` 允许 `CUSTOM_*`。
- 标准模型不再有 `IntentData`、`RoutedIntent`、`AckResult`、`hisEcho`、`outboundIntent` 等旧载体。

## 17.2 adapter 边界

```kotlin
interface HisIntegrationAdapter {
    fun inbound(raw: InboundRawRequest): List<IntegrationMessage<out IntegrationPayload>>
    fun deliver(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt>
}

interface HisInboundCallback {
    fun accept(
        events: List<IntegrationMessage<out IntegrationPayload>>,
        requestId: String? = null,
    ): HisInboundBatchAck
}
```

- 入站 HTTP 入口 `POST /api/integration/his/events` 位于 adapter 包，使用 adapter 自己的入站 token，不属护理业务 JWT。
- 厂家 action / path / 信封、字段别名和码值映射只在 adapter 内完成；护理核心不识别 HIS 模拟器 Action、HIRP 编号或私有键。
- 换医院只新增或替换 adapter jar 与专用配置，不改护理业务代码。
- 模拟器仅用于测试，可按标准契约自由重构。

## 17.3 入站

- adapter 将厂家报文归一为标准 `IntegrationMessage`，一次可返回多条事件；护理按 category/action 分发给对应 SyncService。
- 就诊、医嘱、执行计划、检验检查、过敏、组织人员等事实落到护理同一语义；HTTP 成功但业务未落库不算入站成功。
- 入站审计使用标准 `message_id/category/action`；幂等按 request + category + action，不按旧 eventCode 单字段。
- 标准码没有业务 handler 时明确失败或进入既定的规则旁路；不得回退到 legacy 模型。`CUSTOM_*` 用于护理不建模的长尾事实，按规则监听处理。
- 入站同步产生的护理规则只能在本地业务事务提交后触发。
- 就诊写库成功后的领域副作用由 `HisVisitSideEffects` 统一分发；`VISIT_DISCHARGED` / `VISIT_NO_FEE_DISCHARGED` 调用 `PatientDischargeCoordinator`，由它编排护理计划关闭、高危个案转归及后续出院操作。协调服务、护理关闭和高危转归均使用 `REQUIRED`，与 HIS 就诊写入同一业务事务：任一步失败都整体回滚，不能把部分关闭当作入站成功；同一 `messageId` 可重新提交并重放。护理规则仍在业务事务 afterCommit 执行，规则失败不改变已提交业务终态。
- 就诊写事件必须携带非空 `visit` 块；缺失或为空时直接拒绝，不得把扁平报文的默认值当作就诊事实后误确认，否则会永久漏掉出院关闭。仅 `VISIT_TRANSFER_OUT_NOTIFIED` 属于纯通知，可无 `visit`。

## 17.4 出站与 ACK-first

1. 事务外加载并校验业务状态、权限、扫码和双核凭据，构造标准消息。
2. Gateway 调 adapter `deliver`；adapter 只返回厂家业务应答的归一结果。
3. 仅 `ACCEPTED` 或幂等 `DUPLICATE` 可继续；HTTP 2xx、空响应、非 JSON、非对象、缺业务码、`FAIL/FAILED`、`ackCode != AA`、`success=false` 均失败。
4. 拿到 ACK 后，本地短事务写事件、ACK、推进指针、更新状态、归档最终文书；任一步失败不留下业务半成品。
5. 技术投递日志可审计，但不驱动业务重试；护理规则在提交后触发。

**幂等号**：

| 业务 | messageId |
|------|-----------|
| 床旁单作业 | `BE-WORK:{workId}:{action}` |
| 成组输液成员 | `BE-WORK:{workId}:{action}:{execPlanId}` |
| 输血血袋 | `BE-BAG:{bagId}:{action}` |

- 床旁 / 输血事件的 `subject_key` 唯一；HIS 已 ACK、本地未提交时，重提相同 messageId 应得到缓存成功或 HIS `DUPLICATE`。
- 出站审计 `lmn_his_outbound_log` 记录 category/action 与标准消息，不保存 `retryCount/nextRetryAt` 等调度状态。
- 不存在「重试回写」按钮、独立 retry API、自动重试调度或流水驱动业务重试。失败只允许重新提交原业务动作并复用原幂等键。

## 17.5 床旁、输血与审嘱

| category | action | 说明 |
|----------|--------|------|
| 七类床旁 category | 流程配置 `action` | `his_writeback=1` 才出站；默认 EXEC/START/END/RESULT 等只是配置，不是封闭枚举 |
| `BLOOD` | 血袋流程 `action` | 核收、输注、巡视、回收、反应、记录、销毁等均可配置；adapter 做厂家字符串映射 |
| `ORDER` | `ORDER_REVIEW_SUBMITTED` | 护理审嘱结果 |

护理任务完成、危急值签收等通知型动作不产生真实 HIS 出站；`DeliveryPolicy` 只有 `ACK_FIRST`，不存在绕过 ACK-first 的策略。

**出站开关只在步骤行**：床旁 `lmn_bedside_flow_step.his_writeback`、输血 `lmn_blood_flow_step.his_writeback`，每个 action 一个开关，无流程级总阀；`1` 则执行前必须取得 HIS 明确 ACK，`0` 只记 `LOCAL` 不调用出站代码。平台两页步骤表「节点回写 HIS」开关即写此列（`POST /api/bedside/flow-steps`、`POST /api/blood/flow-steps`），均需 `plat:access`。

## 17.6 联调与 mock

- 模拟器默认 `8081`，护理 `8080`；操作台造数后推 `POST /api/integration/his/events`。
- 药品链：HIS 开立 → 护理审嘱（`ORDER_REVIEW_SUBMITTED`）→ HIS 开执行单 → 床旁扫码执行（对应 category + action）。
- 检验 / 危急值、过敏、用血、标本等链按操作台对应模板造数；发药 / 退药等已下线事件由 adapter 在边界 ACK 忽略，不产生标准事件。
- 模拟器业务失败可返回 HTTP 200 + `code=FAIL` / `ackCode=AE`；adapter 必须据此判失败，护理不能显示「已确认」。
- 手测清单见 `docs/测试/04-HIS模拟推送全流程.md`。

## 17.7 验收重点

1. 入站与出站均可在日志看到标准 category/action，护理代码无厂家 action/path。
2. 自定义输血 / 床旁 action 能经 adapter 映射，不因封闭枚举失败。
3. HIS 业务失败时业务零推进、零事件、零最终文书归档。
4. 重复提交使用相同幂等号，不重复记账。
5. 全仓无旧 Intent 模型、hisEcho、独立重试入口或自动重试调度；床旁/输血业务事件不落 PENDING/FAILED 态，出站审计流水允许 PENDING/FAILED/UNSUPPORTED。
6. 关闭某一步骤的 `his_writeback` 后，仅该动作不产生出站消息并记 `LOCAL`；同流程其它已开启步骤仍按各自开关出站，独立入口也不例外。

剧本见 [20](20-端到端与自动化测试剧本.md)；四端联调见 `docs/测试/`。
