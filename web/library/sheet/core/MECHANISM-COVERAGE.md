# sheet/core 机制覆盖台账

> 日期：2026-11-15 · 全量回归 **238/238（35 文件）**。
> 口径：按机制清单覆盖（正+负+边界），非行覆盖率承诺。
> 本轮新增 4 个机制测试文件（35 例）：validateMechanism / lifecycleExportMechanism / writeLinkageMechanism / emitterMechanism。

## 机制 ↔ 测试映射

| 组 | 机制 | 测试文件 | 本轮新增 |
|---|---|---|---|
| 校验 | 不可见不校验/必填/数字完整性/CustomRegex/补充说明/媒体判空/TableSheet 至少一行 | validateMechanism.test.ts | ✅ 18 |
| 生命周期 | draft→submit、2→1 禁、重复归档禁、签名/时间 | archivedGuard.test.ts | 既有 |
| 生命周期 | 操作者戳 create/update、submit 签名回退 | lifecycleExportMechanism.test.ts | ✅ |
| import/export | changedOnly（新建全量/有id增量/无id克隆全量）、空字段不持久化 | lifecycleExportMechanism.test.ts | ✅ 7 |
| 写值联动 | triggerFields 链式、preload 链/越界/按状态 | features.test.ts + writeLinkageMechanism.test.ts | ✅ 链式 |
| 写值联动 | uiExpr 动态显隐+HideClear 清空、动态必填、项级只读、整张写锁 | writeLinkageMechanism.test.ts + hideClear.test.ts | ✅ 6 |
| 隐藏/Hidden | 隐藏不校验、Hidden 存储项、hideClear 解析/回显 | hiddenField.test.ts + hideClear.test.ts | 既有 |
| 交互锁 | isWriteLocked/interactionMode/归档只读 | interactionLock.test.ts + archivedGuard.test.ts | 既有 |
| 选项/评分 | 单多选/补充说明/加权分/NA 分母 | choice.test.ts + scoring.test.ts | 既有 |
| 脚本 | JS 沙箱/越界/缓存/方言/trigger | js.test.ts + dialect.test.ts + scriptCache.test.ts + linkage.test.ts | 既有 |
| SQL | tokenizer/rewrite/sqlEngine/注入边界 | sql.test.ts + sqlRewriteOps.test.ts | 既有 |
| DataSource/子表 | 列投影/子必填/hostRuntime/选项桥/preloadRows 预载优先（快照投影不打后端，未命中 id 才 loadRecords） | tableSheet*.test.ts + dataSource.test.ts + subSheetBridgeOptions.test.ts | 既有+✅ 2 |
| 事件 | 分发带参/退订/同函数二次订阅/异常隔离 | emitterMechanism.test.ts | ✅ 4 |
| 工具 | numberInput/mediaUpload/combobox/内置函数 | numberInput.test.ts + mediaUpload.test.ts + combobox.test.ts + builtins.test.ts | 既有 |
| CE 文档 | clone/bridge/brackets/requiredMark/placeholder/underline/sanitize/formDocument | ce*.test.ts + formDocument.test.ts + requiredMark/previewUnderline.test.ts | 既有 |

## 本轮发现与处理
- 无新发现引擎缺陷。新增测试均为既有正确行为的特征化（先写断言→核对语义→GREEN）。
- 两处测试夹具/断言修正（非产品缺陷）：validate 夹具须 resetRuntime 初始化 ui 标志；changedOnly「全量」指不按 changed 过滤，空字段不导出（shouldPersist）。

## GUI↔引擎同步层（dom-gui 组件测试，12/12）
| 机制 | 测试文件 |
|---|---|
| visible 显隐渲染/required 星号/errors 渲染/只读与 formLocked 阻断 update/Number allow-input/输入回写引擎 | dom-gui/tests/formFieldSync.test.ts（8） |
| validateAll 宿主 boolean 契约（必填未填=false/填值=true）/归档行禁删/changedOnly 增量 | dom-gui/tests/sheetTableSync.test.ts（4） |

> 同步层组件测试已建立（jsdom+@vue/test-utils）。此前「保存归档被前端校验拦截」的宿主契约面（validateAll boolean）已被锁定；浏览器自动化「值注入不同步」属自动化键入局限，组件层输入→引擎回写已验证同步。

## CE 显隐同步（修复：脚本显隐对 CE 生效）
| 机制 | 测试文件 |
|---|---|
| uiExpr/脚本 visible → CE control.hide（订阅 onVisibilityChange）；pushAll 对齐初始 visible（静态 Hide） | core/tests/ceVisibilitySync.test.ts（2，TDD RED→GREEN） |

> 缺陷根因：CeSheetBridge 只订阅 fieldChange/options/readonly/required，漏 onVisibilityChange，push 不读 ui.visible → dom 生效 CE 不生效。修复：bridge 订阅 onVisibilityChange 推 `control.hide`（CE 原生支持 hide），pushAll 对齐初始 visible。core 240/240、ce-gui 6/6。

## 边界说明
- mobile-embed 与浏览器/真机 UI 仍未组件化覆盖；dom-gui 与 CE bridge 已覆盖核心同步面。
