# his-mock-adapter · HIS 模拟器适配

实现 [his-api](../his-api/) 契约的独立厂家包，对接仓库 [neusoft_mock](../neusoft_mock/) 模拟 HIS。护理业务只认标准 `IntegrationMessage(category, action, data)`，厂家协议、action/path 与码值映射留在本工程。

## 构建

```powershell
cd server/his-mock-adapter
.\gradlew.bat build
```

产物：`build/libs/his-mock-adapter-*.jar`。

- 本工程是独立 Gradle 工程，`settings.gradle.kts` 通过 `includeBuild("../his-api")` 使用契约库。
- `his-api`、Spring、Jackson 均为 `compileOnly`，保证交付的是瘦 jar；运行期由护理主工程提供这些依赖。
- 护理主工程通过 `includeBuild("../his-mock-adapter")` 和 `hisAdapterRuntime("com.ljq:his-mock-adapter:0.0.1-SNAPSHOT")` 使用本工程，打包时只把本 jar 放进 `his-lib/`。

## 接入约定

1. 入站 HTTP/鉴权入口由 **adapter 自有**；将厂家原文归一为 `List<IntegrationMessage<out IntegrationPayload>>` 后调 `HisInboundCallback.accept`，不得把厂家私有字段透传给护理决策。
2. 出站由护理网关调用 `deliver(message, context)`。固定 action 使用 `his-api` 类别 Action 对象；医院自定义 action 是开放字符串，由 adapter 映射到厂家动作。
3. 床旁七类 category 为 `MED_ORAL` / `MED_INJECT` / `INFUSION` / `SKIN` / `SPECIMEN` / `CARE_OP` / `CARE_OP_SCAN`；输血使用 `category=BLOOD` 与血袋流程配置的开放 action。不同 category 的同名 action 必须分别路由。
4. adapter 只返回厂家业务应答的归一 `DeliveryAck`；仅 `ACCEPTED` / `DUPLICATE` 算确认。HTTP 2xx、入队或技术投递成功均不能伪装成业务成功。
5. 真实出站失败时护理整链回滚，零业务事件、零推进、零最终文书归档；只允许操作人重提原 action 并复用原幂等号，不提供独立重试入口或自动重试。
6. 新厂家按同样方式在 `server/` 下新建独立工程（例 `server/his-acme-adapter`），`includeBuild("../his-api")` 并使用 `com.ljq:his-api` 坐标；护理主工程再增加对应的 `includeBuild` 与 `hisAdapterRuntime` 依赖。
7. 业务与字段：[17-HIS-对接.md](../../doc/实施与AI/AI产品知识库/17-HIS-对接.md) · [20-端到端与自动化测试剧本.md](../../doc/实施与AI/AI产品知识库/20-端到端与自动化测试剧本.md)。
8. 现场部署：[部署文档.md](../../doc/实施与AI/部署/部署文档.md)。
