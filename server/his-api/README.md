# his-api · HIS 对接契约库

Kotlin JVM 库（无 Spring）。定义护理与厂家 adapter 之间的**标准出入站契约**，由 `server/his-mock-adapter` 等独立厂家工程实现，护理主工程依赖本模块类型。

## 职责

| 类型 | 说明 |
|------|------|
| `IntegrationMessage<P>` | 入站、出站共用的唯一标准消息：`category + action + data` |
| `IntegrationPayload` / `IntegrationReceipt` | 按 category 定义的强类型业务载荷与标准回执 |
| `HisIntegrationAdapter` | 厂家实现：`inbound`（厂家原文→标准消息）/ `deliver`（标准出站→HIS） |
| `HisInboundCallback` | adapter 入站转好标准消息后投递护理 |
| `IntegrationCategories` / 类别 `*Actions` | 固定 category 与固定 action 常量；不同 category 可有同名 action |
| `IntegrationRegistry` | 按 `direction + category + action` 校验契约、载荷与回执类型 |
| `DeliveryAck<R>` | 出站统一应答；只有 `ACCEPTED` / `DUPLICATE` 表示 HIS 业务已确认 |

业务口径与字段形状见 [17-HIS-对接.md](../../docs/实施与AI/AI产品知识库/17-HIS-对接.md)。

## 标准消息

```kotlin
IntegrationMessage(
    messageId, direction, messageKind,
    category, action, contractVersion,
    occurredAt, aggregate, subject,
    data, correlationId, hospitalCode,
)
```

- `data` 是该 category/action 注册的强类型 `IntegrationPayload`，不是无约束 Map，也不承载厂家私有报文。
- 路由顺序：精确 `direction + category + action` → 开放 category 契约 → 明确失败；禁止按全局裸 action 路由。
- 固定 action 在 `his-api` 的类别 Action 对象中声明，例如 `BloodActions`、`InfusionActions`、`SpecimenActions`、`OrderActions`、`SkinActions`。
- 医院自定义 action 保持开放字符串，由流程配置与 adapter 映射；不得为医院步骤另建封闭厂家枚举。

## 出站 category 与 ACK-first

| category | action |
|----------|--------|
| `MED_ORAL` / `MED_INJECT` / `INFUSION` / `SKIN` / `SPECIMEN` / `CARE_OP` / `CARE_OP_SCAN` | 床旁流程配置的开放 action；默认 `EXEC` / `START` / `TOUR` / `END` / `VERIFY` / `RESULT` / `SEND` 只是配置示例 |
| `BLOOD` | 血袋流程配置的开放 action；核收、输注、巡视、回收、反应、记录、销毁等均可配置 |
| `ORDER` | 固定 `OrderActions.REVIEW_SUBMITTED`（`ORDER_REVIEW_SUBMITTED`） |

- 只有 `his_writeback=1` 的床旁/输血步骤产生真实 HIS 出站；`0` 只落本地事件。
- adapter `deliver` 只归一厂家业务应答。HTTP 2xx、已入队或技术投递成功均不算确认；仅 `ACCEPTED` 或幂等 `DUPLICATE` 可继续。
- 未确认时整条业务链回滚：零业务事件、零指针推进、零最终文书归档。失败后只允许操作人重新提交原 action 并复用原幂等号，不提供独立重试入口或自动重试。
- 护理任务完成、危急值签收等通知型动作不产生真实 HIS 出站，没有最终一致例外。

**幂等号**：

| 业务 | messageId |
|------|-----------|
| 床旁单作业 | `BE-WORK:{workId}:{action}` |
| 成组输液成员 | `BE-WORK:{workId}:{action}:{execPlanId}` |
| 输血血袋 | `BE-BAG:{bagId}:{action}` |

HIS 已 ACK、本地短事务未提交时，重提相同 messageId 应得到缓存成功或 HIS `DUPLICATE`，不得重复记账。

## CUSTOM 类别：HIS 报事实、护理规则决策

长尾厂家事件走**仅入站**的 `CUSTOM` category：

- action 为开放字符串，必须 `CUSTOM_` 前缀；载荷使用 `CustomEventData`，`sourceRefId` 是厂家业务唯一号。
- 无业务 handler 时进入 `RULE_ONLY`，由护理规则按 `source_type=HIS`、`source_code=action` 监听；规则业务字段只从 `Data` 读取，`category` / `action` 使用顶层标准值。
- 病人上下文与就诊必须存在；不同帧补发靠 `sourceRefId` 幂等，不能只依赖同帧 messageId。
- 与 `NURSING_TASK` 的边界：`NURSING_TASK` 是 HIS 直接派任务；`CUSTOM` 只报事实，是否生效、生成什么由护理规则决定。

## 如何接入（新厂家 adapter）

1. 在 `server/` 下新建独立工程（例 `server/his-acme-adapter`），在自己的 `settings.gradle.kts` 中引入契约库：

```kotlin
includeBuild("../his-api")
```

`build.gradle.kts` 使用坐标依赖：

```kotlin
dependencies {
    compileOnly("com.ljq:his-api:0.0.1-SNAPSHOT")
    // webmvc / jackson 等按厂家协议需要自行加，建议 compileOnly，避免把运行期依赖打进 adapter
}
```

2. 实现 `HisIntegrationAdapter`：

```kotlin
interface HisIntegrationAdapter {
    fun inbound(raw: InboundRawRequest): List<IntegrationMessage<out IntegrationPayload>>
    fun deliver(
        message: IntegrationMessage<IntegrationPayload>,
        context: AdapterContext,
    ): DeliveryAck<IntegrationReceipt>
}
```

入站解析厂家报文后调 `HisInboundCallback.accept`；出站按 `message.category + message.action` 映射厂家接口，并返回厂家业务应答的归一 `DeliveryAck`。

3. 护理主应用通过 `includeBuild` + `hisAdapterRuntime` 装配该 adapter（与现行 `server/his-mock-adapter` 同模式）。**禁止**在业务 Service 内解析厂家私有报文。
4. 联调可对标 [neusoft_mock](../neusoft_mock/) + [his-mock-adapter](../his-mock-adapter/)。

## 构建

```powershell
cd server/his-api
.\gradlew.bat build
```

JDK 25+。本模块不单独发 Maven 中央仓；护理与各厂家 adapter 通过组合构建（`includeBuild`）或发布到自有 Maven 仓库使用。
