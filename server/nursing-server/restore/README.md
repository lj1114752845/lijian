# 平台配置基线（restore/）

本目录是**可版本管理的平台基线**，覆盖 nursys-plat：

- 布局维护（`lmn_ui_layout`、体温单日项目、体温单体征项）
- 护理计划（模板 / 规则）
- 交班配置（班次模板、病人填写模型与规则）
- 数据维护：**除科室维护、登录记录外**（文书、床旁/输血流程步骤、系统配置、元数据、质量指标、移动端版本、平台账号、角色权限）

组织（科室/病区 `lmn_sys_dept`）**不进**本目录，也**不进** `createSheetTables` 业务快照；只认 HIS 同步。临床运行时其余表走业务快照。

## 主入口

在仓库根或 `server/nursing-server`：

```text
gradlew exportPlatBaseline    # 从当前库覆盖写出本目录 SQL
gradlew restorePlatBaseline   # 用本目录 SQL 全量覆盖写回当前库
gradlew createSheetTables     # 重建 DDL 后强制 restorePlatBaseline（默认不写回业务）
gradlew seedPsychSheets       # 增量写入 PSYCH 精神科量表（NOSIE/NGASR/BVC/BPRS），再 exportPlatBaseline 固化
```

`createSheetTables` 默认只保留平台基线；若要连业务运行时一并导出写回，再设 `NURSING_RESTORE_BUSINESS=1`。

| 文件 | 内容 |
|------|------|
| `lmn_sys_metadata.sql` | 元数据 |
| `lmn_sys_config.sql` | 系统业务配置 |
| `lmn_sys_rbac.sql` | 角色 + 权限点 + 角色权限 |
| `lmn_sys_user_plat.sql` | 平台账号（PLAT / reserved）及角色、scope |
| `lmn_ui_layout.sql` | 布局 JSON |
| `lmn_vital_day_item.sql` | 体温单日项目（含上下限） |
| `lmn_vital_sign_item.sql` | 体温单体征项（图内 CHART + 扩充 EXTRA） |
| `lmn_care_tpl.sql` / `lmn_care_tpl_item.sql` / `lmn_care_rule.sql` | 护理计划 |
| `lmn_hand_shift_tpl.sql` / `lmn_hand_patient_model.sql` / `lmn_hand_patient_model_rule.sql` | 交班配置 |
| `lmn_sheet.sql` / `lmn_sheet_item.sql` / `lmn_sheet_item_option.sql` | 文书定义（含 TEST 机制类、PSYCH 精神科类） |
| `lmn_bedside_flow_step.sql` | 床旁流程步骤（全院唯一；扫码/单步回写标记；VERIFY 种子默认停用） |
| `lmn_blood_flow_step.sql` | 输血流程步骤（全院唯一；单步回写；观察门控/销毁默认停用；独立入口仅 RECORD + sheetCode） |
| `lmn_qc_kpi_indicator.sql` / `lmn_qc_kpi_target.sql` | 质量指标定义与目标 |
| `lmn_app_release.sql` | 移动端版本 |

`alter_*.sql` 仅为历史存量库手工参考，**新建库只认 seed DDL**，禁止启动 Ensure/Patch。

## 当前基线核对（2026-11-25 重建验证）

```text
metadata=51  config=22  role=6  permission=37  role_permission=102
sheet=45  sheet_item=501  sheet_item_option=946
care_tpl=17  care_tpl_item=71  care_rule=38
bedside_flow_step=11  blood_flow_step=13  ui_layout=2
kpi_indicator=5  kpi_target=5  vital_day_item=8  vital_sign_item=6
users=Admin（仅 reserved/PLAT）
dept=0  patient=0  visit=0  med_team=0  nurse_task=0  bedside_work=0  blood_bag=0  surgery=0  app_notice=0
```

- `config=22` 含 `TASK.his_task` 与 `TASK.his_skin_result`；`lmn_bedside_flow_step` 已承接床旁步骤说明（原 `lmn_bedside_phase_def` 已废弃）。
- 2026-11-26 起 HIS 出站只由步骤行 `his_writeback` 控制（无流程级总阀，`lmn_bedside_flow` / `lmn_blood_flow` 已删除）；所有步骤均可停用、删除或改动作编码，无受保护核心节点。
- `permission=37 / role_permission=102` 为含 DASH 通道与最新通知权限的当前基线；旧记录里的 34/99 属历史核对，不再作为判定依据。
- `createSheetTables` 重建后不会带入科室病区、人员、病人与业务运行时；这些由 HIS 重新推送。
- 如需连业务一起保留，显式设 `NURSING_RESTORE_BUSINESS=1`（默认关闭）。

## 约定

- 文书项 `ext_properties.AsrKey` 为语音提取关键词；种子对 `Number/Text/Memo` 未配置时按标题去掉末尾括号单位生成。
- 文书可见性只认 `lmn_sheet.record_visible`（记录页）与 `assess_hidden`（评估目录/历史）；分类与 `ext_properties.HideInHistory` 不再参与。存量库执行 `gradlew migrateSheetVisibility` 回填，并清空 `SHEET_CATEGORY.reserved1`。
- 还原脚本为先 `DELETE` 再 `INSERT`（与导出时一致）
- 改完平台维护页后跑 `exportPlatBaseline` 再提交
- `lmn_sys_rbac.sql` 不含临床 `lmn_sys_user_role`；平台账号角色在 `lmn_sys_user_plat.sql`；临床账号角色靠 HIS `EMPLOYEE_SYNC`（还原 RBAC 时按工号+角色编码重绑已有绑定）
- 文书/护理计划若尚无对应 SQL，`restorePlatBaseline` 会回退内置种子一次；导出后即固化到本目录
