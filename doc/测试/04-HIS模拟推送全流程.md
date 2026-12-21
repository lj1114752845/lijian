# 04 · HIS 模拟推送全流程（必测）

> **目的**：走遍 `neusoft_mock` 操作台主推送能力，造齐主链数据，并断言护理侧入站结果。  
> **原则**：业务数据来自模拟器；HIS **不**模拟审嘱；药品链与抽血/用血分开。  
> **对照**：知识库 [17§17.4](../实施与AI/AI产品知识库/17-HIS-对接.md)、[06§6.4](../实施与AI/AI产品知识库/06-医嘱与执行.md)；用 [03 §5](03-覆盖矩阵.md) 核对覆盖 ID，结果写入根目录 `测试报告.md`。

操作台：`http://127.0.0.1:8081/`（以 `server.port` 为准）  
导航（顶部四步）：`#prep` 准备 → `#visit` 入院选人 → `#clinical` 床旁工作台（页签：**医嘱 / 用血 / 检验检查 / 过敏·手术**）→ `#io` 收发日志。快捷操作下拉在页头。

> **幂等键口径**：标准入站消息与 `lmn_his_inbound_log` 审计统一使用 `messageId` / `message_id`；操作台或响应里若显示 `eventId`，仅视为兼容展示别名，不得用它替代标准消息键查重。

---

## 前置

| # | 动作 | 断言 |
|---|------|------|
| P0 | 护理 `8080`、模拟器 `bootRun` 已起 | 操作台可开 |
| P1 | 「准备」页 → 接通护理：推送地址 `http://127.0.0.1:8080/api/integration/his/events`，Token 与护理一致 | 保存成功（`#webhook-url` / `#webhook-token`） |
| P2 | 护理用 `H3001` / `H3001@0315`（CLINICAL，非 Admin，挂目标病区） | 可登录 |

失败：总则 [00 §5.3](00-AI测试总则.md) 喊人，禁止空库硬跑。

---

## H0 · 组织与入院（底盘）

| # | 操作台 | 断言（护理） |
|---|--------|--------------|
| H0.1 | **一键推：科室病区 + 人员** | 病区可选；有可登录护理工号（或沿用已有） |
| H0.2 | `#visit` 入院 ≥3 人（或一键全部入院） | 床卡 / App 病人列表可见 |
| H0.3 | 「选用」一名在床病人，记床号、诊疗号 | 后续全流程对着此人 |
| H0.4 | 「快捷操作…」→ **转科通知（转出）** | 护理**不落数据**：`lmn_visit` 的 `ward_code/bed_no/status` 全不变 |
| H0.5 | 快捷操作 → **转科转入** | `status=TRANSFER`、`ward_code=W01`（呼吸一病区）、`dept_code=D02`、`bed_no` 不变；床卡原病区消失 / W01 出现；未完成任务指派清空 |
| H0.6 | 快捷操作 → **取消转科** | `status` 回 `IN`，病区/床号按报文 `from*` 回到转出前；床卡回原病区 |
| H0.7 | 快捷操作 → **换床** | 同病区 `bed_no` → `02`；床卡床号更新、病区不变 |
| H0.8 | 快捷操作 → **出院登记** | `status=OUT`、`out_time`=操作时刻；床卡离床并进「近期出院（默认近 **14 天**，最长 90 天）」；有在监高危个案则自动转归（清原因=出院） |
| H0.9 | 快捷操作 → **取消出院** | `status` 回 `IN`、`out_time=NULL`（须显式清空，不能依赖普通更新的 `COALESCE`）；床卡回在床、近期出院不再出现 |
| H0.10 | 快捷操作 → **无费退院** | 同 H0.8（`status=OUT`）；**不得**落成 `CANCEL_WARD_IN`；末了用「取消出院」把测试病人放回在院 |
| H0.11 | **入院取消**：下拉无此项，调 `POST /api/console/fire {"action":"cancleAdmissions","inpatientNo":"<诊疗号>"}` | `status=CANCEL_WARD_IN`、`out_time` 补当前时刻；床卡离床。**跑完用「入院」补回来**，否则少一个病人 |

> 顺序照 H0.4→H0.11 走，跑完被测病人回在院，别把在床病人消耗光。**mock 固定值**：转科目标恒为 `W01 / D02 / 原床号`，换床目标恒为 `02` 床；**转科要挑非 W01 病人**，否则是原地转。逐条断言表见 [02 链 0B](02-主链剧本.md)（含异常与 DB 核对 0B.14～0B.16）。

勾矩阵：`CV-HIS-org` / `admit` / `transfer-out` / `transfer-in` / `transfer-cancel` / `bed` / `discharge` / `discharge-nofee` / `discharge-cancel` / `admit-cancel`。

---

## H1 · 药品全流程（开立 → 审 → 执行单 → 床旁）

> 只用「医嘱」页签的「一键开医嘱 / 一键开执行单」+ 护理审嘱；**不要**点已弃用的「模拟审嘱」演示链。  
> **发药/退药核对已下线（2026-11-12）**：原 H1.8/H1.9 与本节的发药、退药断言作废。HIS 若仍推 OI0089/OI0223，adapter 接收即忽略，护理侧不落库、无 SEND/RETURN 可测；药品链终点是床旁作业。

| # | 端 | 动作 | 断言 |
|---|-----|------|------|
| H1.0 | HIS | 选中病人 → **一键开医嘱** | 多条药品医嘱入站；审核态待审（PENDING）；**尚无**执行单 |
| H1.1 | 护理 PC | 医嘱 → 待审 → **整组/逐条通过**（组套须整组） | 出站 `ORDER_REVIEW`；mock 账本 `APPROVED`；未填原因退回应拒 |
| H1.2 | HIS | **一键开执行单**（可先选「执行时间」，不填=当前时刻） | 仅已审药品出执行单+条码；未审跳过；护理床旁出现 OPEN 用药/皮试作业，任务的 `plannedExecTime` 即所选时间 |
| H1.3 **负向** | HIS | 对未审行点「开执行单」或一键时观察 | 失败提示或跳过；不得静默出单 |
| H1.4 | 护理 App | 床旁执行：同条码用药按当前步骤 `scan_json` 扫（床号/腕带/药品） | 作业推进、末步后 `status=1`；出站 `ORDER_EXEC`（按 kind） |
| H1.5 **注射**（2026-11-26 新增） | HIS + App | 选「药品·肌注」模板（`routeCode=IM`，基线 `MED_EXEC.ROUTE_MODE_MAP` 映射 `INJECT`）→ 审嘱 → 开执行单 → App 完成 | 作业 `category=MED_INJECT`、`payload.medExecMode=INJECT`；完成后 `status=1`、出站 `ORDER_EXEC`；把 `ROUTE_MODE_MAP` 临时改成不含 `IM` 再开一单 → 入站 400「途径码未配置 medExecMode 映射：IM」，不落半成品；测完恢复配置 |
| H1.6 **成组输液**（2026-11-26 新增） | HIS + App | 用「一键开医嘱」中的**一组静滴/二组静滴**（同 `comboId`）→ 审嘱 → 开执行单 → App START/END；再停组内一个成员 | 护理只出现**一条**输液作业（`source_ref=COMBO:*`），`payload.comboMembers` 含组内成员；每个成员单独出站、幂等号含 `execPlanId`；模拟器停掉时提交 START → 409 成组回写失败且零推进，恢复后重提成功、不重复回写；停单成员后 `comboMembers`/标题/首执行单收缩，剩最后一个仍可执行，停完转 `2/3`（细则 [02 B3-3c](02-主链剧本.md)） |
| H1.7 **步骤生命周期造数**（2026-11-27 新增） | HIS + 护理 | 为 L11～L18 准备未完成作业：口服、肌注、普通输液、皮试、多管标本、无器具护理治疗、带器具护理治疗各至少 5 条（L11 的 A～E）；启停用必须先改配置再创建新作业，**不得制造执行中停用场景**；删除/改码/排序按 L13 使用明确停在目标步骤的在途作业，不复用已完成作业 | 记录 `workId/category/cureNo/currentAction/nextStep/status`；七类床旁均至少完成一次“加步骤→新对象走→先停用→新对象跳过→先启用→新对象走→先删除→新对象跳过”；RECORD 场景另备可归档文书模板与跨就诊对照；HIS 故障场景只由测试负责人按约定停/启模拟器，护理侧不得自动重试 |

> 通用服务端强校验（文书并发 409、批量 >50 的 400、证据 CAS 409、输血终态 409、KPI 非法周键 400）见 [02 链 B′N1~B′N5](02-主链剧本.md)，不在本条重复。

勾矩阵：`CV-HIS-order` / `CV-HIS-exec` / `CV-HIS-inject` / `CV-HIS-combo` / `CV-HIS-flow-lifecycle`；主链 B、B3、D、L。`CV-HIS-drug*` 与链 B′ 已随模块下线判 N/A。

---

## H2 · 抽血 / 检验 / 危急值（与用药链分开）

> 完整剧本见 [02·链 D′（危急值）/ 链 D″（检查检验）](02-主链剧本.md)。这里只列操作台动作与最短断言。

| # | 操作台 | 断言 |
|---|--------|------|
| H2.1 | 「医嘱」页签点检验类模板开立 / 或「检验检查」页签推**申请** | 护理可见检验相关待办或床旁 `SPECIMEN`；医嘱行落 `apply_no` |
| H2.1b **标本送检**（2026-11-26 新增） | 开**多管抽血**类医嘱 → 审嘱 → 开执行单 → App 依次完成 `EXEC` 与 `SEND` | `EXEC` ACK 后作业仍 `status=-1`、`current_action=SEND`；`SEND` 基线 `his_writeback=0` → 只落 `LOCAL`、`lmn_his_outbound_log` 无新增，完成后 `status=1`；平台停用 `SEND` 后 `EXEC` 即末步（测完恢复基线启用/0） |
| H2.2 | 「检验检查」页签推**检验报告结果** `createCommonLabReport` | 护理 PC「检查检验」→ `labs` 有报告，明细含 WBC/HGB/PLT 等项目、结果值、单位、参考范围、`abnormalFlag=H` 异常标 |
| H2.3 | 「检验检查」页签推**检查报告结果** `createExaminationReport` | `exams` 有报告，含所见/结论/影像地址（`reportImageUrl`）/影像号 |
| H2.4 | 「检验检查」页签推**申请状态**：检查 `007` 完成、`023` 出报告；检验 `01` 已审核、`03` 撤销审核 | 医嘱 `applyStatus` 分别为 IN_PROGRESS / COMPLETED / COMPLETED / IN_PROGRESS，`applyStatusRaw` 保留原码；**不新增任务/作业/通知** |
| H2.5 | 「检验检查」页签推**危急值** `createLabCrisis` | App 危急值队列/弹窗出现待签收（归属责护，`GET /api/critical-values/alerts` 可见；**不再建护理任务**） |
| H2.6 | 护理 App 签收危急值 | `lmn_critical_value.status=1`（已签收）、弹窗出队、跨端消失；**不回写 HIS**（`CRITICAL_ACK`/`EXAM_CRITICAL_ACK` 出站已移除，`/callbacks` 无新增是正确结果） |
| H2.7 | 推**危急值作废** `deleteLabCrisis` | 未签收 `status=2` 且不再弹；已签收 `status=4`（已作废），不回退签收 |

勾矩阵：`CV-HIS-lab` / `CV-HIS-lab-report` / `CV-HIS-lab-status` / `CV-HIS-critical` / `CV-HIS-specimen`。

---

## H3 · 用血闭环

| # | 操作台 | 断言 |
|---|--------|------|
| H3.1 | 「用血」页签 → **一键用血闭环**（可选 1/2/3 袋） | 护理「输血」出现同一病例下多个待执行血袋；核收启用时每袋一条待核收 |
| H3.2 | 护理 App / 输血页：按 `lmn_blood_flow_step` 主链推进（RECEIVE → PRE_ASSESS → START → TOUR → OBSERVE → VITAL → END → POST_OBSERVE → POST_ASSESS → RECYCLE → DESTROY → RECORD；DESTROY 默认停用）；REACTION 为「文书 + 独立入口（is_entry，必须 RECORD + `sheetCode`）」 | EXEC/TOUR/核收可直连 `POST /api/blood/bags/{id}/steps/{action}`；RECORD/REACTION 必须通过 `/api/sheet-assessments/submit` 携带 `bloodBagId + bloodAction` 联动归档；实际出站只看该步骤 `his_writeback`，`BLOOD + action`（adapter 转厂家码）；失败不落事件、不推进，重新提交原动作，无独立重试接口 |
| H3.3 **发血核对**（2026-11-26 新增） | 护理 App 输血页「待核对」/批量核对完成每袋发血核对；再重复提交一次；已核收后再走主链 RECEIVE | 清单 `GET /api/blood/checks?wardCode=…&status=-1&checkType=ISSUE`；完成 `POST /api/blood/checks/{checkId}/complete`；完成后核对 `status=1`、袋阶段 `RECEIVED`；**全部袋核收后**病例才 `RECEIVED`；`RECEIVE` 基线 `his_writeback=1` 须 ACK；重复 409「核对状态不可完成：已完成」；已核收再走主链 `RECEIVE` 409「仅已发血的血袋可核收，当前：已核收」 |
| H3.4 **床旁双核**（2026-11-26 新增） | 输血页对已发血/已核收袋做床旁双人核对：正常、重复、缺/本人/不存在/停用/他病区复核人 | `POST /api/blood/checks/bags/{bagId}/bedside` 成功 `status=1`；重复 PASS 幂等返回既有记录；负向依次 400（见 [02 S-3b](02-主链剧本.md)）；候选排除本人；已开始/终态袋 409「仅已发血/已核收的血袋可做床旁核对，当前：…」 |
| H3.5 **观察闸门**（2026-11-26 新增） | `START` 并完成 `TOUR` 后立即观察；`END` 后立即后观察；再等满 15 分钟各做一次 | 基线 `enforceInterval=true` + 15 分钟：立即做 409「开始后观察须满 15 分钟，还需约 … 分钟」「结束后观察须满 15 分钟，还需约 … 分钟」，零事件/零推进；满时后成功。**必须先验证立即执行被拒，再验证满时通过**；关闸门仅作补充，测完恢复 15/true |
| H3.6 **记录 / 反应前置**（2026-11-26 新增） | `END` 前归档输血记录；归档错误文书码/别就诊文书；`END` 后归档正确记录；对取消袋报告反应 | 前 409「仅结束后的血袋可填写输血记录…」/400「文书类型与当前输血步骤不匹配」/400「文书就诊与血袋就诊不一致」；正确后事件带 `recordId`+`sheetCode`、病例 `COMPLETED`；取消袋反应 409「血袋已取消，不能报告输血反应」；同袋不可重复报告 |
| H3.7 **阶段 / 病例态**（2026-11-26 新增） | 列表按袋阶段（已发血/已核收/输注中/已结束/已回收）与病例态筛选；传非法 `stage`；走完 8 个病例态 | 非法 `stage` 400「血袋环节仅支持 …」；筛选结果与 `received_at/started_at/ended_at/returned_at` 推导一致；`ISSUED→RECEIVED→INFUSING→ENDED→COMPLETED` 与 `CANCELLED/VOIDED/REACTION` 文案/服务端一致（细则 [02 S-10](02-主链剧本.md)） |
| H3.8 **多袋独立**（2026-11-26 新增） | H3 选 2 袋：只推进第 1 袋到 END，第 2 袋保持待核收；再完成第 2 袋 | 两袋 `current_action`/事件/出站互不影响；第 1 袋结束而第 2 袋在途时病例仍 `INFUSING`，全部结束才 `ENDED/COMPLETED` |
| H3.9 **步骤生命周期造数**（2026-11-27 新增） | HIS + 护理：为 L5～L18 每个变更场景推新鲜血袋；启停用先改配置再推新袋，**不制造执行中停用/重新启用场景**；删除/改码/排序按 L13 准备在途袋；至少保留 2 袋用于配置变更互不影响验证；RECORD/REACTION 场景准备正确文书码、错文书码和别就诊文书 | 记录 `bagId/transfusionId/cureNo/currentAction/nextStep/stage/status`；禁止把已 RECEIVE/TOUR/POST_ASSESS 旧袋当作启停用验证的新袋；每次变更后必须真实推进受影响的新袋或在途袋，最后恢复 13 条基线并重走 |

勾矩阵：`CV-HIS-blood` / `CV-HIS-blood-check` / `CV-HIS-blood-gate` / `CV-HIS-blood-case`；主链 S、R。

---

## H4 · 过敏、手术与其它

| # | 操作台 | 断言 |
|---|--------|------|
| H4.1 | 「过敏/手术」页签 → 过敏目录登记过敏 | 护理 PC 过敏史只读可见（App 无过敏模块） |
| H4.2 | （可选）停嘱 / 作废 / 作废执行单各 1 | 护理状态同步；原码不可再执行 |
| H4.3 | 「过敏/手术」页签 → 先选**手术时间**（不填=明天此刻）→ **手术安排**卡（先选中病人）→ 推手术安排 `createOperationPlan` | 护理 `lmn_surgery` 落一行（`status=-1` 未结束＝床卡术标/今日手术口径）；规则派生 `PRE_OP_CARE` 术前护理包 → 护理任务；**任务表无 `surgery_id`**；每台手术另有 1 条 `source_type=SURGERY`、`status=6` 的 `his_surgery_notice` 纯告知任务，与术前执行任务均靠 payload 的 `surgeryId/surgeryName` 关联。报「手术中」写 `actual_start_time`（状态仍是 `-1`），报「完成」落 `1` 并补 `actual_end_time` |
| H4.4 | 手术行「取消手术」`cancleOperationPlan` | `lmn_surgery.status=2`；手术通知任务由同步层置取消（`status=2`），术前执行任务由规则 `stopTpl` 停计划/停任务 |

勾矩阵：`CV-HIS-allergy` / `order-mut` / `surgery`。

---

## H5 · 出入站观测

> **无自动补偿/自动重试**：HIS 重构后已删除 Outbox 调度与 `retry-delay-ms`；失败只允许操作人重新提交原业务动作并复用同一幂等键（`BE-WORK:*` / `BE-BAG:*`）。
> **DeliveryPolicy**：只存在 `ACK_FIRST`。HIS 未明确 `ACCEPTED` / `DUPLICATE` 时，护理不落事件、不推进指针、不完成、不归档最终文书。

| # | 动作 | 断言 |
|---|------|------|
| H5.1 | 操作台 `#io` / `GET /api/console/pushes` | 本轮开立/执行单/危急等有推送记录 |
| H5.2 | `GET /api/console/callbacks`（或护理 outbound 日志） | 审嘱/床旁执行/皮试有回写或按契约失败可解释；**危急值签收无回写**（通知型，出站已移除） |
| H5.3 | 输血 START/END 或床旁强确认步骤人为断网 mock | 接口明确报错，**本地零痕迹**（事件、指针、归档均不落）；恢复 mock 后**不会自动补投**，需重新提交原动作，复用原幂等键且不重复回写 |

勾矩阵：`CV-HIS-io`；主链 I。

---

## H6 · 长尾通知 / 宽口径更新 / 规则观测

| # | 操作台 / API | 断言 |
|---|--------------|------|
| H6.1 | 「过敏/手术」页签下方「康复计划通知」卡，或快捷操作选 `createRehabNotice`（选在院病人，`noticeId` 自动 `RN+时间戳`） | 入站 `RULE_ONLY`（**不落业务表**）；规则 `CUSTOM_REHAB_NOTICE` 开 `REHAB_CARE` 包 → 护理任务出现康复宣教/训练；同 `messageId` 重推 `DUPLICATE` 不叠加 |
| H6.2 | `POST /api/console/fire` `{"action":"createRehabNotice","inpatientNo":…,"noticeId":…}` 换 noticeId 补发 | 新帧使用新 `messageId` 再触发规则（入站幂等只挡同 `messageId`）；规则 then 靠 `sourceRefId` 防重 |
| H6.3 | 负向：`createRehabNotice` 不带 inpatientNo / 就诊不存在 | 400（cureNo 必填/就诊须存在），入站 `FAILED` 留 error_message |
| H6.4 | （真院 adapter）报告更正映射 `LAB_RESULT_UPSERT`/`EXAM_RESULT_UPSERT` | 幂等 upsert 计 updated；**规则源=更新码**（按 `LAB_RESULT_UPSERT` 配的规则命中，按 `LAB_RESULT` 配的不命中） |
| H6.5 | 规则观测：`lmn_his_inbound_log.process_status` | H6.1=`RULE_ONLY`、H6.3=`FAILED`、药品链=`APPLIED`；规则失败不改变入站终态（看规则失败日志） |

勾矩阵：`CV-HIS-custom` / `CV-HIS-upsert`；旅程 `CustomInboundJourneyIT`。

---

## H7 · HIS 下发任务（`his_task`）

> 覆盖 `createNurseTask` → 护理任务的两条性质与扫码配置。mock 环境用 `POST /api/console/fire`，`title`、`taskId`、`plannedTime` 必填，缺任一 400。

| # | 操作 / 报文 | 断言 |
|---|-------------|------|
| H7.1 | `{"action":"createNurseTask","inpatientNo":…,"taskId":"NT-1","title":"复查通知","plannedTime":…}` | 护理任务出现一条 `task_type=his_task`、`status=-1` 待办；`source_ref_id=NT-1`；App/PC 两端可见 |
| H7.2 | 同上报文加 `"execMode":"NOTICE"`（新 `taskId`） | 落 `status=6`「无需执行」、`due_time` 为空（**不进待办、不算逾期、不能点完成**）；`payload.execMode=NOTICE` |
| H7.3 | 同一 `taskId` 先推 `NOTICE`，再推不带 `execMode` | 第二次把它改判为待办 `status=-1`（HIS 即数据源，性质翻转允许；已完成/已作废不回退） |
| H7.4 | 加 `"beforeComplete":[{"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"}]` | 任务 `payload.beforeComplete` 有该步骤、`payload.scanSource=ADAPTER`；完成任务时须扫码（mock 无真机可只看列表的扫码步骤展示） |
| H7.5 | 同一任务**不带** `beforeComplete`，但系统参数 `TASK.his_task` 配了步骤 | 回落系统参数（快照优先、缺省回落；与改造前一致） |
| H7.6 **异常** | `execMode":"SOMETIMES"` / `beforeComplete` 传对象而非数组 / `label` 为空 | 400，入站 `FAILED` 留 `error_message`；**不得**静默降级为「不扫码」 |
| H7.7 **幂等** | 同 `messageId` 重推；再换新 `messageId`、同 `taskId` 重推 | 第一次 `DUPLICATE`，不新增任务；第二次 `UPDATED`（不重复建）；审计查 `lmn_his_inbound_log.message_id` |

勾矩阵：`CV-HIS-task` / `CV-HIS-task-notice`。

### 同键重放工具

服务可用后，在仓库根目录执行：

```bash
node output/api-tests/his-replay.mjs --action <厂家 action> [--inpatientNo <诊疗号>] [--eventId <原 eventId>]
```

工具从模拟器最近 200 条成功推送中选原帧，复用原 `eventId` 与原始报文连续重放两次，要求两次均为 `DUPLICATE`，结果写入 `output/api-tests/results-his-replay.json`。该断言只适用于原事件已成功提交的场景；原帧失败后的首次重放可以正常为 `APPLIED`，第二次才应为 `DUPLICATE`，不能把这种情况误判为幂等缺陷。

---

## 合格标准

1. H0（**含 H0.4～H0.11 病人状态流转**）～H1（**含 H1.5 注射、H1.6 成组输液、H1.7 步骤生命周期造数**）**必跑完**；H2～H7 本环境有按钮则必跑（H3.3～H3.9 输血核对/闸门/记录/反应/阶段/多袋/步骤生命周期为必测），无则矩阵标阻塞原因（H6.4 依赖真院 adapter 映射，mock 环境标 N/A）。
2. 药品链顺序不得颠倒（未审不得依赖 HIS 自动审）。  
3. 床旁按当前步骤 `scan_json`（活配置）扫。  
4. 用 [03 §5](03-覆盖矩阵.md) 核对覆盖 ID，与 [02](02-主链剧本.md) 链 0/B/D/I 交叉核对（B′ 已下线）；结果统一写入根目录 `测试报告.md`，勿重复造假数据跳过。

