# sheet 库修改规则（改代码前必读）

> 适用：`web/library/sheet/` 下 core / dom-gui / ce-gui / mobile-embed 及引用它们的宿主、后端种子。
> 目的：把字段语义与引擎边界固化下来，避免改配置/改引擎时凭印象猜语义（曾发生把 `Score` 误当文本、给数值加多余 CAST 的错误）。
> 每条都标了权威源码；**与本文件冲突时以源码为准，并回头修订本文件**。

## 1. 字段存储模型（权威：`core/src/types/record.ts`、`core/src/choice/selection.ts`）

每个填写项（`FieldValue`）四个属性，别混用：

| 属性 | 语义 | 普通文本 | 单选/下拉 | 多选 |
|---|---|---|---|---|
| `value` | 编码/存储值 | 手输文本 | 选项代码 | 代码半角逗号 `,` 分隔 |
| `text` | 显示文本 | 手输文本 | 选项名称 | 名称全角逗号 `，` 拼接 |
| `additionalText` | 「其他」选项的手输补充 | — | 选「其他」才有 | 同左 |
| `score` | 分项分值，**number** | 默认 0 | 选中项 `weighted_score` | 累加 |

- `text` **不含**「其他」手输（那在 `additionalText`，脚本别名 `additionaltext`，见 `core/src/types/selfChange.ts`）。
- 整单总分在 `record.score`，不在某个字段上。
- 无选项的项（Number/Text/Memo…）`score` 默认 0；只有 `dataExpr` 显式写 `score` 时才有值。**汇总别取这类项的 `.Score`**。
- `setFieldValue(code, value, text?, additionalText?)`：`text` 省略时**默认取 value**（不是选项名）；选择类控件由 GUI 用 `composeChoice` 组装 value/text 再调引擎。脚本/测试直接写值时要自己带对 text。

## 2. 脚本 SQL 语义（权威：`core/src/script/sql/rewrite.ts`、`sqlEngine.ts`、`core/src/script/index.ts`）

- 内部 SQL 是**真 SQLite**（sql.js asm 构建）：括号分组、运算符优先级、CASE/IN/UNION 全部正常。不存在「括号是函数调用」的限制。
- `@Item.X.Score` → `ITEM_FIELD(code,'score')`，运行时返回 **number**（`script/index.ts` sqlState），**直接参与算术，无需 CAST**。
- **但 Score 可能为 NULL**：字段不存在/未填时 `getItemField` 返回 null（script/index.ts:224）；字段存在但未选为 0。SQLite 里 NULL 参与算术会**把整式拖成 NULL**（`40−NULL=NULL`）。因此聚合/因子公式必须 `COALESCE(@Item.X.Score,0)` 兜底（见 `scoreBindProbe.test.ts` NULL 用例）；引用可能不存在的字段时同理。
- `@Item.X.Value` / `.Text` / `.AdditionalText` 返回**文本**；参与加减乘除前必须 `CAST(... AS REAL)`，否则 SQLite 按前导数字截断（`'1 有时有'`→1）。
- `$Score` → `SHEET_SCORE()`（整单总分，number）；`$Param.x`、`$Data.源.属性`、`$now()` 等见 rewrite.ts 映射表。
- 脚本只读、**单语句约定**（sql.js `prepare` 只执行首条语句，写多语句后面的会被静默忽略）；单条模板出错整条降级跳过（不会抛到宿主）。
- 改语义前先看 `scoreBindProbe.test.ts` 这类探针怎么验证，**别靠猜**。

## 3. 计分与自动分层（权威：`core/src/engine/sheetEngine.ts`）

- 选项加权分配置在 `option.weightedScore`（种子 DSL 为 `Opt(value, text, score)`）；选中即记入该项 `score`，Σ 得 `record.score`。
- **被 `$SCORE` 触发的项（triggerFields 含 `$SCORE`）不得再配选项加权分**：引擎强制清零并 warn（防「改分→再触发」递归）。分层项 LEVEL 用 `readOnly + dataExpr(CASE WHEN $Score …)`，选项只作展示、score 配 0。
- 服务端**不按选项权重重算分值**：总分优先用请求 `score`（前端引擎算好随 exportJSON 传来）；**缺省时服务端按明细 score 求和兜底**（`SheetAssessmentService` persist）。改分层切档改种子/配置，不要改后端。
- 汇总链：因子项 `dataExpr` 写 value → 汇总项取因子 `.Value`（文本要 CAST）→ 总分估计再取汇总 `.Value`。参考 `SeedPsychSheets.kt` NOSIE。

## 4. 显隐与联动（权威：sheetEngine.ts、`core/src/utils/extBool.ts`）

- `uiExpr` 返回 `visible/required/readonly`；`toFlag(null)=0`。SQL 三值逻辑：触发项未选时 `NULL != '0'` 为 UNKNOWN → 走 ELSE 分支。**写条件显隐先想清楚未选状态落哪个分支**。
- `HideClear=1`：隐藏即清值；**仅「隐藏且 HideClear=1」的项跳过 dataExpr**（`skipsDataWhenHidden`）。隐藏但 HideClear=0 的项仍跑 dataExpr、保留值；`Hidden` 控件是专用存储项，始终跑 dataExpr、不受 HideClear 清空。
- `dataExpr` 仅被 triggerFields 触发时执行；**回显（importJSON）不重跑普通 dataExpr/preload**，只跑选项/uiExpr。preload 仅 createData 跑。
- 静态 `Hide=1` 只是 `resetRuntime` 的初始 visible=0，**uiExpr 可以改回可见**；真正禁止 uiExpr 改可见的只有 `controlType=Hidden`（引擎强制压回 0）。

## 5. 生命周期与导出（权威：sheetEngine.ts、`core/tests/lifecycleExportMechanism.test.ts`）

- `exportJSON/importJSON` 是业务数据**唯一事实**；CE 的 `v-model:document` 只是版式，由宿主保存，**不要拿 CE 整表反读当业务数据**。
- 写锁：`isWriteLocked`（归档 / interactionMode!==edit）阻断 setFieldValue；初始化期间 initializing 不锁。
- `changedOnly`（权威：`entities/meta/Sheet.ts toData`）：`true`＝**只导 changed=1 的字段（含被清空的项）**；`false`/缺省＝按 `shouldPersist` 导（空字段不导）。**门控**：createData 后 `allowChangedOnlyExport=false`，首次导出即使传 true 也强制全量；宿主保存成功后调 `clearChanged()` 才放开增量。TableSheet 父项只导子记录 id 列表（value）、score 记 0。
- 状态：0/空未保存、1 草稿、2 归档；归档守卫是条件更新（`WHERE status=1`），并发冲突返回 0 行→宿主报 409。

## 6. CE / dom / 移动三轨同步（权威：`core/src/ce/bridge.ts`、dom-gui SheetForm/SheetTable）

- 引擎单真源 → CE 投影：改业务态一律走引擎 API，由 bridge 推 CE；**不要绕过 bridge 直接 setControlProperties 改业务态**。
- 显隐：bridge 订阅 `onVisibilityChange` 推 `control.hide`；隐藏时 `underline=false`、恢复还原版式值（`designUnderline` 缓存）。
- 方案A：标题进 `control.preText`、单位进 `postText`，随 hide 一起隐藏；前后置仍带下划线（补丁已撤回，别再加）。
- 同一配置 dom-gui / ce-gui / mobile-embed 三轨共用；改机制必须三轨对照验证（TEST_* 文书就是为此建的）。

## 7. 种子与数据基线（权威：`server/nursing-server/src/seed/…/SeedNhcNursingSheets.kt`、`restore/README.md`）

- 文书配置走种子：`putSheet / clearSheetConfig / ensureSheetCategory`，幂等可重跑；`putSheet` 会同步生成 CE 版式（preText/postText）。
- 改完种子：跑对应 `gradlew seedXxx` → **`gradlew exportPlatBaseline` 固化进 `server/nursing-server/restore/`** → 提交。只改库不导基线＝下次建库丢失。
- 分类只做分组；文书进不进护理记录/评估看 `lmn_sheet.record_visible` / `assess_hidden`，分类 `reserved1` 已废弃（迁移会清空）。
- 量表条目/权重/切档须有公开来源或院方文件，**不得凭记忆编医疗量表内容**。

## 8. 测试规矩（权威：`core/vitest.config.ts`、`core/MECHANISM-COVERAGE.md`）

- core 测试在 `core/tests/*.test.ts`，vitest node 环境（core 不依赖 DOM）；机制改动同步补台账。
- TDD：先写失败测试再改实现。**期望值与实现不符时，先手算/探针核语义，别 reverse 改引擎去凑错误期望**（Score 误判事故根因就是期望值算错：40−2×5=30）。
- 依赖 8080 的集成冒烟必须加存活守卫（`describe.skipIf(!alive)`），服务未起跳过不判失败。
- dom-gui 组件测试经 vitest alias 直连 core 源码（绕旧 dist）；jsdom 缺 scrollTo 等由 setup polyfill。

## 9. 发版与宿主（权威：各包 package.json、宿主 pnpm-workspace.yaml）

- 库改动发版链：bump 版本 → `pnpm install --no-frozen-lockfile` → vite build → `pnpm publish --no-git-checks`（发布到 `publishConfig.registry` 配置的 npm 源）。
- 宿主（nursing/nurqctl/nursys-plat）用**精确版本**引用（`workspace:` 仅库 monorepo 内部互引）；发版后**所有引用宿主同步升级并跑 vue-tsc**。
- 使用当前环境 `PATH` 中的 node/pnpm，确保与宿主、CI 版本一致。

## 10. 改动流程红线

1. 动手前读第 1–6 节对应权威源码，语义不确定就写探针测试实证，再改。
2. 一次只改一个逻辑点；改完跑对应测试 + 全量回归。
3. 配置类改动必须落到种子 + 基线（第 7 节），不留「只在某台库生效」的改动。
4. 医疗内容（量表条目/分值/切档）注明来源；引擎语义注明源码文件。
5. 发现本文件与源码不一致：以源码为准，修订本文件并在提交信息说明。
