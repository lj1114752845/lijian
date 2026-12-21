# AGENTS.md · 护理项目 AI 开发入口

本文件是 AI 在本仓库工作的唯一入口。**先读本文件，再按任务路由读 `.rule/`，不要整仓扫描。**

## 一、读取优先级

```text
1. 用户本次明确需求（如与规范冲突，按第五节指出，不静默执行）
2. .rule/00-通用.md      全局契约：/api 与 /uploads、禁兼容、依赖 version
3. .rule/10-服务器.md    nursing-server / HIS / 质控表
4. .rule/20-前端.md      Web 构建基线、移动端 MVVM、文书注入
5. .rule/21-前端编码规范.md  Vue 3 + TS 编码写法
6. .rule/22-设计规范.md  视觉 token、皮肤色板、组件与页面模板（与 20/21 配合）
7. .rule/30-业务.md      护理知识库、闭环/扫码/量表要求
8. .rule/40-代码质量.md  过度设计、应复用未抽离
9. AGENTS.md（本文件）的任务路由与交付门禁
10. 通用行业惯例
```

同层冲突时：具体文件 > 本文件；业务正确性 > 性能 > 风格。

## 二、任务路由

只读与任务相关的那几份。

| 任务 | 必读 | 补充 |
|---|---|---|
| 新增/修改业务 API | `00`、`10` | `server/nursing-server/.../modules/<域>/` 按 api → application → infra |
| 改表结构/种子 | `00`、`10` | 只改 `src/seed/resources/db/*-mysql.sql`，禁 `*Ensure`/启动改库 |
| HIS 入站/出站/adapter | `00`、`10` | 护理侧只认 `server/his-api`，不写厂家报文；adapter 工程在 `server/` 下独立 |
| 语音转写 / ASR | `00`、`10`、`30`（二） | 唯一入口 `modules/asr` 的 `/api/asr/transcribe`，引擎库在 `server/lijian-asr`；按 key 抽数值/文本、人工确认后回填，禁止与业务模块/业务表交叉，音频/文本不落盘 |
| 质控模块 | `10` | 表名必须 `lmn_qc_`，权限码 `qc:*` + `domain=QC` |
| Vue 页面/组件 | `20`、`21`、`22` | 构建基线 Chromium 108；禁 `color-mix()`；视觉 token/布局以 `22-设计规范.md` 为准 |
| 前端库改动/发版 | `00`（第 3 节）、`20` | bump → 构建/发布 → 宿主改 version |
| 文书挂载/打印/`$Param` | `20`（文书节）、`30` | 必须注入 `externalParams` |
| Flutter App | `20`（移动端节）、`30`、`22` | 用 TDesign，不引入 BLoC/GetIt |
| 配色 / 布局 / 页面视觉规范 | `22`（`.rule/22-设计规范.md`） | 与 `20`、`21` 配合；冲突时以 `.rule/` 硬约束为准 |
| 护理业务语义、指标、量表 | `30` | 先开对应知识库章节，不整库塞上下文 |
| 代码质量 / 重复抽象 | `40` | 过度设计、应复用未抽离 |
| 代码审查 | `审查规则.md` + `00`、`10`、`20`、`21`、`30`、`40` | 条款以 `.rule/` 为准，审查方法与豁免见 `审查规则.md` |
| 打包/交付 | `打包规则.md` | 只打 8 个项目，产物到 `out_file/` |
| 跨端/多模块新功能 | 本文件第四节 + 上述各层 | 走 spec-kit 流程 |

## 三、事实源（不要重新发明）

- 后端：Kotlin + Spring Boot 4.x + WebMVC + **JDBC**（无 JPA/MyBatis），MySQL/OceanBase。
- 返回体：`ApiResult<T>`，成功码 `1`；业务失败抛 `BizException`。
- 鉴权：`@PreAuthorize("@authz.allow('${PermissionCodes.X}')")`。
- 前端：Vue 3 + TS + Vite；路由是手写 `createRouter`，**不是**文件路由。
- 移动端：Flutter + Riverpod + `tdesign_flutter`。
- 依赖：`@sheet/*`、`@lijian/*` 通过固定版本引用（源码在 `web/library/**`），主分支禁 `file:`/本地 alias。

## 四、spec-kit 流程（`.specify/` 存在时）

1. 先读 `.specify/memory/constitution.md`；宪法只写原则，**具体契约以 `.rule/` 为准**。
2. 功能按 `/specify` → `/clarify` → `/plan` → `/tasks` → `/implement` 执行，产物在 `specs/<NNN>-<feature>/`（`spec.md`、`plan.md`、`tasks.md`）。
3. `plan.md` 里的技术选型不得偏离第三节的事实源；偏离必须在计划里写明理由。
4. 小修（单文件、明确 bug、纯样式）不走全套流程，直接改并跑回归，避免流程税。
5. `/implement` 按 `tasks.md` 顺序执行，每完成一项标记完成，不要跳步合并。

## 五、需求与规范冲突

按此格式回答后，继续给符合规范的实现：

```text
冲突：<用户要求 vs 规则>
依据：.rule/xx.md 第几节
风险：<不改会怎样>
建议：<符合规范的替代方案>
```

## 六、交付门禁

**后端**

- [ ] Controller 薄：只收参/鉴权/调 Service/回 `ApiResult`
- [ ] `@RequestMapping` 以 `/api` 开头；上传 URL 只存 `/uploads/...`
- [ ] 免登录 / 免权限码接口只放 `publicapi` / `lookup` 模块；新增匿名路径只改 `security/PublicPaths`（口径见 `.rule/10-服务器.md`「特殊访问级别接口」）
- [ ] 构造器注入；无 `@Autowired` 字段注入
- [ ] `@Transactional` 只在 application Service，不跨 HIS 等远程调用
- [ ] 新增/修改业务 API 同批带 Service 单测：主路径 + 缺参 + 越权 + 空结果 + 错误码
- [ ] 改库只改当前 `*-mysql.sql`，无旧字段兼容分支

**前端**

- [ ] 请求走 `api/*.ts` + `request`，不引入 axios
- [ ] 列表页有 loading / empty / error 三态
- [ ] 按钮权限码与后端一致
- [ ] 有未保存草稿的页面：keepLocal，禁止整单重拉冲掉草稿
- [ ] 构建 `target: chrome108`，无 sourcemap，无 `color-mix()`

**移动端**

- [ ] View → ViewModel → Repository，View 不编排多步业务
- [ ] 有等价 TDesign 组件时不用 Material 原生
- [ ] 提交成功在 ViewModel 本地更新证据，不 `force` hydrate

**业务**

- [ ] 闭环含异常分支；扫码先腕带再药品/标本，失败拦截
- [ ] 量表/分值与知识库章节一致，可配置项不写死为唯一常量

**输出**

- [ ] 变更文件清单
- [ ] 数据库 / 权限 / 接口变更（没有就写「无」）
- [ ] 验证方式与结果（`gradlew test --tests ...`、`pnpm test`、`vue-tsc` 等）
- [ ] 剩余风险

## 七、禁止

- 为通过需求而破坏 `.rule/` 的硬约束（`/api` 前缀、禁兼容、依赖 version）。
- 把业务逻辑写进 Controller、Vue 页面、Flutter View。
- 生成伪代码、`// TODO` 占位、未使用的 import 或方法。
- 在日志/异常消息里输出密码、Token、身份证、完整手机号。
- 未经确认执行破坏性操作（删表、重置数据、force push）。
