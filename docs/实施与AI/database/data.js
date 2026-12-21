/* 数据库设计介绍 · 由 docs/实施与AI/database/gen-data.js 根据 seed MySQL DDL 生成 */
/* 源：server/nursing-server/src/seed/resources/db/*-schema-mysql.sql · 共 77 张表（解析到 78） */
(function () {
  'use strict'

  function f(name, type, nullable, def, comment) {
    return { name, type, nullable, def, comment }
  }

  /** 表节点：无字段子树；点表即看字段表格 */
  function t(name, def) {
    return {
      id: 'table-' + name,
      label: name,
      kind: 'table',
      blocks: [{
        type: 'tableDef',
        name,
        comment: def.comment,
        use: def.use,
        pk: def.pk,
        uk: def.uk,
        ck: def.ck,
        fk: def.fk,
        idx: def.idx,
        fields: def.fields,
        notes: def.notes,
      }],
    }
  }

  const overview = {
    id: 'overview',
    label: '数据库总览',
    open: true,
    blocks: [
      { type: 'h', text: '数据库选型' },
      {
        type: 'p',
        text: '立健护理系统共 77 张表，分十五域：职工权限/通知发版 lmn_sys_+lmn_app_（15）、文书 lmn_sheet_（6）、病人 lmn_（4）、交班 lmn_hand_（5）、医疗组 lmn_med_（2）、护理计划 lmn_care_/lmn_nurse_task（6）、危急值 lmn_critical_value（1）、床旁执行 lmn_bedside_（3）、输血执行 lmn_blood_（5）、手术台账 lmn_surgery（1）、体温体征 lmn_vital_（4）、UI 布局 lmn_ui_layout（1）、HIS 镜像 his_（6）、上传 lmn_upload_（1）、质控 lmn_qc_（17）。立健自有表前缀 lmn_（质控强制 lmn_qc_），HIS 镜像前缀 his_。DDL/业务 SQL 一律 MySQL 语法；部署可用 OceanBase MySQL 模式。输血已独立到 lmn_blood_*（不再用床旁 BLOOD 作业）；床旁与输血流程配置均为全院唯一一套，无病区维度。发药/退药核对表（lmn_dispense_check / his_dispense*）已随 2026-11-12 模块下线移除，本字典不含相关表；存量库可能仍保留 his_dispense* 残留旧表，业务不用。HIS 的 OI0089/OI0223 报文由 adapter 接收即忽略、不落库。',
      },
      { type: 'table', caption: '库连接（同一实例两库名）', head: ['场景', '库名', 'JDBC URL 示例', '账号'], rows: [
        ['本地开发（仓库默认）', 'nursing_dev', 'jdbc:mysql://主机:2883/nursing_dev', '见 application-mysql.properties'],
        ['服务器 / 测试发布', 'nursing', 'jdbc:mysql://主机:2883/nursing', '外置 application-mysql.properties'],
      ] },
      {
        type: 'pre',
        text: '# application.properties\nspring.profiles.active=mysql',
      },
      { type: 'h', text: '建表与补齐' },
      { type: 'ul', items: [
        '权威 DDL：server/nursing-server/src/seed/resources/db/*-schema-mysql.sql（含 care / bedside-work / transfusion / vital / bed-layout / his / upload / qc）',
        '重建：gradlew createSheetTables（先删后建；仅保留超管 Admin，演示账号口令规则见 docs/实施与AI/AI产品知识库/18-附录.md）',
        '平台基线：gradlew restorePlatBaseline（含 lmn_bedside_flow_step / lmn_blood_flow_step 流程步骤表，his_writeback 逐步骤回写）',
        '床旁流程：gradlew restoreBedsideFlowStep；输血文书：gradlew seedTransfusionSheets；文书基线：gradlew seedNhcNursingSheets（含 EVENT + AE_*）',
        '组织/病人：HIS 或手工；清空业务（含病人）：gradlew clearBusinessData；再扫组织：clearOrgPatientData',
        'HIS 演示镜像：gradlew seedHisClinicalDemo（需已有在院就诊）',
        '跨域优先软关联；同模块内可用 FK + CASCADE；质控台账不进病历；用药/皮试/抽血走床旁、输血走 lmn_blood_*，均不进护理任务',
      ] },
      { type: 'table', caption: '表域', head: ['域', '表数', '代表表'], rows: [
        ['lmn_sys_ / lmn_app_', '15', 'lmn_sys_user / lmn_app_notice / lmn_app_release'],
        ['lmn_sheet_', '6', 'lmn_sheet / lmn_sheet_record'],
        ['lmn_ 病人', '4', 'lmn_patient / lmn_visit'],
        ['lmn_hand_', '5', 'lmn_hand_shift / lmn_hand_shift_tpl'],
        ['lmn_med_', '2', 'lmn_med_team / lmn_med_team_member'],
        ['lmn_care_ / lmn_nurse_task', '6', 'lmn_care_rule / lmn_nurse_task'],
        ['lmn_critical_value', '1', 'lmn_critical_value'],
        ['lmn_bedside_', '3', 'lmn_bedside_flow_step / work / event'],
        ['lmn_blood_', '5', 'transfusion / bag / check / event / flow_step'],
        ['lmn_surgery', '1', 'lmn_surgery'],
        ['lmn_vital_', '4', 'lmn_vital_sign_item / day_item / item / record'],
        ['lmn_ui_layout', '1', 'lmn_ui_layout'],
        ['his_', '6', 'his_order / lmn_his_outbound_log'],
        ['lmn_upload_', '1', 'lmn_upload_resource'],
        ['lmn_qc_', '17', 'adverse / check* / risk* / kpi*'],
      ] },
      { type: 'p', text: '类型约定：VARCHAR(n)、LONGTEXT/MEDIUMTEXT、AUTO_INCREMENT、TINYINT(0/1)、DATETIME。禁止达梦写法（IDENTITY / FROM DUAL / NVL / VARCHAR(n CHAR) / CLOB）。' },
      { type: 'note', text: '侧栏点表名即可查看字段表。表之间的硬 FK / 软关联见「表关系」。重新生成：node docs/实施与AI/database/gen-data.js' },
    ],
  }

  const relations = {
    id: 'relations',
    label: '表关系',
    blocks: [
      { type: 'h', text: '总览（硬 FK 实线 · 软关联虚线）' },
      { type: 'p', text: '同模块内用外键保证一致性；跨 HIS / 跨模块用业务码软关联，避免删建顺序与同步卡死。' },
      {
        type: 'pre',
        text:
          '【权限】\n' +
          'lmn_sys_user ──FK──> lmn_sys_dept (default_dept_id)\n' +
          'lmn_sys_user <── lmn_sys_user_role ──> lmn_sys_role <── lmn_sys_role_permission ──> lmn_sys_permission\n' +
          'lmn_sys_user <── lmn_sys_user_scope ···> lmn_sys_dept.code（软）\n' +
          'lmn_sys_user <── lmn_sys_login_log（成功登录）\n' +
          'lmn_sys_dept ──FK──> lmn_sys_dept (parent_id)\n' +
          'lmn_app_notice <──FK── recipient / read；lmn_app_release（发版独立）\n' +
          '\n' +
          '【病人】\n' +
          'lmn_patient <──FK── lmn_visit <──FK── lmn_visit_risk\n' +
          'lmn_allergy：medical_record_no + cure_no（无 FK）\n' +
          'lmn_visit.ward_code ···> lmn_sys_dept.his_code（软；API 双码解析）\n' +
          '\n' +
          '【文书】\n' +
          'lmn_sheet <──FK── lmn_sheet_item <──FK── lmn_sheet_item_option\n' +
          'lmn_sheet <──FK── lmn_sheet_record <──FK── lmn_sheet_record_detail\n' +
          'lmn_sheet_record.patient_id / visit_id ···> lmn_patient / lmn_visit（软）\n' +
          'lmn_sheet_usage ···> user_code / sheet_code（软；目录「常用」）\n' +
          'category=EVENT（AE_*）归档 → care.createAdverse ···> lmn_qc_adverse_event\n' +
          '\n' +
          '【交班】\n' +
          'lmn_hand_shift <──FK── lmn_hand_patient\n' +
          'lmn_hand_shift.active_key UNIQUE（有效单）；ward ···> lmn_sys_dept（软）\n' +
          'lmn_hand_shift_tpl（GLOBAL|WARD）···> lmn_hand_shift.shift_type\n' +
          '\n' +
          '【医疗组】\n' +
          'lmn_med_team <──FK── lmn_med_team_member ···> lmn_sys_user.id（软）\n' +
          'lmn_med_team.ward_code ···> lmn_sys_dept.his_code（软）\n' +
          '\n' +
          '【护理计划】（全软关联，无 FK）\n' +
          'lmn_care_tpl 1···* lmn_care_tpl_item\n' +
          'lmn_care_rule.then.addTpl/stopTpl ···> lmn_care_tpl.code\n' +
          'lmn_care_rule.ward_scope ···> lmn_sys_dept.code（* 或逗号多选；引擎按 lmn_visit.ward_code 过滤）\n' +
          '归档/任务完成命中 → lmn_care_plan ···> lmn_care_item ···> lmn_nurse_task（CARE_RULE）\n' +
          'lmn_sheet_record 归档 → SHEET+sheet_code；任务完成 → TASK+TASK_COMPLETED\n' +
          '\n' +
          '【床旁执行】（全院唯一流程）\n' +
          'lmn_bedside_flow_step（category × action；his_writeback 逐步骤回写；无 ward_code）\n' +
          '入站 upsert → lmn_bedside_work（current_action 单指针）←FK── lmn_bedside_event（时间轴/幂等箱）\n' +
          'EXEC_PLAN_*（口服/注射/输液/皮试/护理治疗两类）/ SPECIMEN_* → bedside；未映射 orderClass 跳过（映射归 adapter）\n' +
          '统一执行：POST /api/bedside/works/{id}/steps/{action} → StepService → 类别 StepHandler → 事件出站\n' +
          '\n' +
          '【输血执行】（独立，不写床旁作业）\n' +
          'lmn_blood_flow_step（全院唯一流程）→ lmn_blood_transfusion 1···* lmn_blood_bag（current_action）\n' +
          'lmn_blood_bag ←FK── lmn_blood_check（核收/床旁双核）；lmn_blood_event（BE-BAG:{bagId}:{ACTION} 幂等）\n' +
          '发血/血袋入站 → transfusion + bag；完成节点按 action 出站，adapter 映射厂家编码\n' +
          '\n' +
          '【护理任务仍入站直写】\n' +
          'CRITICAL_RAISED → lmn_critical_value（独立危急值表）；SURGERY_SCHEDULED / SURGERY_INFO_UPDATED → lmn_surgery 台账 + 1 条 his_surgery_notice 纯告知任务（status=6；术前包/风险标由规则派生）\n' +
          'CARE_RULE → NurseTaskRollService；质控交证亦可挂 nurse_task\n' +
          '\n' +
          '【体温 / 出入量】（软关联就诊）\n' +
          'lmn_vital_sign_item（体征项配置）···> lmn_vital_item.item_code\n' +
          'lmn_vital_day_item（配置）···> lmn_vital_item.item_code\n' +
          'lmn_vital_record（总表，当前版 items_json + CA 预留）···> lmn_vital_item.group_id\n' +
          'lmn_vital_record / lmn_vital_item ···> lmn_visit（visit_id / cure_no）\n' +
          '\n' +
          '【UI 布局】\n' +
          'lmn_ui_layout UNIQUE(layout_type, scope, ward_code)；WARD.ward_code ···> lmn_sys_dept\n' +
          'layout_type=BED_CARD / LABEL_* 等\n' +
          '\n' +
          '【上传】\n' +
          'lmn_upload_resource（文件落盘；category / url）\n' +
          '\n' +
          '【质控】（台账非病历；前缀 lmn_qc_）\n' +
          'AE_* → adverse_event <── rca / action\n' +
          'checklist → plan → record → score / issue；assignee_tpl\n' +
          'risk_case → risk_measure；kpi_indicator / target / period → value\n' +
          '\n' +
          '【HIS 镜像】his_* 与 lmn_* 同库；入站/出站流水为 lmn_his_inbound_log / lmn_his_outbound_log',
      },
      { type: 'h', text: '硬外键（库级）' },
      { type: 'table', head: ['从表', '列', '主表', '策略'], rows: [
        ['lmn_sys_dept', 'parent_id', 'lmn_sys_dept', 'RESTRICT'],
        ['lmn_sys_user', 'default_dept_id', 'lmn_sys_dept', 'SET NULL / 应用约束'],
        ['lmn_sys_user_role', 'user_id / role_id', 'lmn_sys_user / lmn_sys_role', 'CASCADE'],
        ['lmn_sys_role_permission', 'role_id / permission_id', 'lmn_sys_role / lmn_sys_permission', 'CASCADE'],
        ['lmn_sys_user_scope', 'user_id', 'lmn_sys_user', 'CASCADE'],
        ['lmn_sys_refresh_token', 'user_id', 'lmn_sys_user', 'CASCADE'],
        ['lmn_sys_login_log', 'user_id', 'lmn_sys_user', 'CASCADE'],
        ['lmn_app_notice_recipient / read', 'notice_id', 'lmn_app_notice', 'CASCADE'],
        ['lmn_sheet_item', 'sheet_code', 'lmn_sheet(code)', 'CASCADE'],
        ['lmn_sheet_item_option', 'item', 'lmn_sheet_item', 'CASCADE'],
        ['lmn_sheet_record', 'sheet_code', 'lmn_sheet(code)', 'RESTRICT'],
        ['lmn_sheet_record_detail', 'record_id', 'lmn_sheet_record', 'CASCADE'],
        ['lmn_visit', 'patient_id', 'lmn_patient', 'CASCADE'],
        ['lmn_visit_risk', 'visit_id', 'lmn_visit', 'CASCADE'],
        ['lmn_hand_patient', 'shift_id', 'lmn_hand_shift', 'CASCADE'],
        ['lmn_med_team_member', 'team_id', 'lmn_med_team', 'CASCADE'],
        ['lmn_bedside_event', 'work_id', 'lmn_bedside_work', 'CASCADE'],
        ['lmn_blood_bag', 'transfusion_id', 'lmn_blood_transfusion', 'CASCADE'],
        ['lmn_blood_check', 'transfusion_id / bag_id', 'lmn_blood_transfusion / lmn_blood_bag', 'CASCADE'],
        ['lmn_blood_event', 'transfusion_id', 'lmn_blood_transfusion', 'CASCADE'],
        ['his_lab_result_item', 'report_id', 'his_lab_report', 'CASCADE'],
        ['lmn_qc_adverse_rca / action', 'event_id', 'lmn_qc_adverse_event', 'CASCADE'],
        ['lmn_qc_checklist_item', 'checklist_id', 'lmn_qc_checklist', 'CASCADE'],
        ['lmn_qc_check_plan', 'checklist_id', 'lmn_qc_checklist', 'RESTRICT'],
        ['lmn_qc_check_score / issue', 'record_id', 'lmn_qc_check_record', 'CASCADE'],
        ['lmn_qc_check_assignee_tpl_item', 'tpl_id', 'lmn_qc_check_assignee_tpl', 'CASCADE'],
        ['lmn_qc_risk_measure', 'case_id', 'lmn_qc_risk_case', 'CASCADE'],
        ['lmn_qc_kpi_value', 'period_id', 'lmn_qc_kpi_period', 'CASCADE'],
      ] },
      { type: 'h', text: '软关联（应用约定）' },
      { type: 'table', head: ['从', '到', '说明'], rows: [
        ['lmn_sys_user_scope.scope_code', 'lmn_sys_dept.code', '数据范围；只挂 WARD'],
        ['lmn_visit.ward_code', 'lmn_sys_dept.his_code', '业务优先 his；API 双码'],
        ['lmn_visit.dept_code', 'lmn_sys_dept.his_code / code', '科室'],
        ['lmn_visit.nurse_level', 'lmn_sys_metadata(NURSE_LEVEL)', '护理等级'],
        ['lmn_allergy.allergy_type', 'lmn_sys_metadata(ALLERGY_TYPE)', '过敏类型'],
        ['lmn_sheet.category', 'lmn_sys_metadata(SHEET_CATEGORY)', '含 EVENT 事件发生'],
        ['lmn_sheet_record.patient_id / visit_id / cure_no', 'lmn_patient / lmn_visit', '文书挂病人'],
        ['lmn_sheet_usage.user_code / sheet_code', 'lmn_sys_user / lmn_sheet', '常用文书计数'],
        ['lmn_hand_shift.ward_code', 'lmn_sys_dept.his_code', '交班病区'],
        ['lmn_hand_shift.from/to_emp_no', 'lmn_sys_user.emp_no', '交/接班人'],
        ['lmn_hand_shift.shift_type', 'lmn_hand_shift_tpl.code', '班次'],
        ['lmn_hand_patient.visit_id', 'lmn_visit.id', '快照来源'],
        ['lmn_med_team.ward_code', 'lmn_sys_dept.his_code', '医疗组病区'],
        ['lmn_med_team_member.user_id', 'lmn_sys_user.id', '成员（无 FK）'],
        ['lmn_care_tpl_item.tpl_code', 'lmn_care_tpl.code', '模板措施'],
        ['lmn_care_rule.then.addTpl/stopTpl', 'lmn_care_tpl.code', '开/停计划包'],
        ['lmn_care_rule.then.createAdverse', 'lmn_qc_adverse_event', 'AE_* 归档立案'],
        ['lmn_care_rule.source_code', 'lmn_sheet.code', '触发文书（source_type=SHEET）'],
        ['lmn_care_rule.ward_scope', 'lmn_sys_dept.code', '* 全部，或逗号多选病区码；匹配 lmn_visit.ward_code'],
        ['lmn_care_plan.tpl_code', 'lmn_care_tpl.code', '病人计划实例'],
        ['lmn_care_plan.cure_no / visit_id / ward_code', 'lmn_visit', '计划挂就诊；ward_code 开计划时抄自就诊'],
        ['lmn_critical_value.cure_no / ward_code', 'lmn_visit', '危急值报告时就诊/病区快照；本地签收，不出站'],
        ['lmn_care_item.plan_id', 'lmn_care_plan.id', '计划下措施'],
        ['lmn_nurse_task.plan_id', 'lmn_care_item.id', 'CARE_RULE 待办归属措施'],
        ['lmn_nurse_task.source_ref_id', 'qc…', '非床旁入站（质控交证等）'],
        ['lmn_surgery.cure_no / visit_id', 'lmn_visit', '手术挂就诊；一台手术一行'],
        ['lmn_bedside_work.source_ref_id', 'execPlanId / 标本申请号…', '床旁幂等键'],
        ['lmn_bedside_work.cure_no', 'lmn_visit.cure_no', '作业挂就诊'],
        ['lmn_bedside_event.subject_key', 'BE-WORK:{workId}:{ACTION}', '幂等键，非 FK'],
        ['lmn_blood_transfusion.cure_no / request_no', 'lmn_visit / HIS 用血申请', '软关联；申请单只读'],
        ['lmn_blood_bag.current_action', 'lmn_blood_flow_step.action', '活配置指针'],
        ['lmn_blood_event.subject_key', 'BE-BAG:{bagId}:{ACTION}', '幂等键，非 FK'],
        ['lmn_vital_item', 'lmn_visit', 'visit_id + cure_no'],
        ['lmn_vital_item.item_code', 'lmn_vital_sign_item.code', '体征项配置（图内/扩充）'],
        ['lmn_vital_item.item_code', 'lmn_vital_day_item.code', '日项目配置'],
        ['lmn_vital_record.group_id', 'lmn_vital_item.group_id', '总表 ↔ 项表（一次保存批次，软关联）'],
        ['lmn_vital_record', 'lmn_visit', 'visit_id + cure_no；同一时点/日唯一'],
        ['lmn_ui_layout.ward_code', 'lmn_sys_dept', 'WARD 布局（按 layout_type）'],
        ['lmn_upload_resource.ward_code', 'lmn_sys_dept', '可选病区过滤'],
        ['lmn_qc_adverse_event.source_record_id', 'lmn_sheet_record.id', '发生报告幂等'],
        ['lmn_qc_adverse_event.ward_code', 'lmn_sys_dept.code', '质控数据范围'],
        ['lmn_qc_risk_case.cure_no', 'lmn_visit.cure_no', '高危个案挂就诊'],
        ['lmn_qc_check_plan.ward_code', 'lmn_sys_dept.code', '检查计划病区'],
        ['lmn_allergy.medical_record_no', 'lmn_patient.medical_record_no', '过敏挂人；同时存 cure_no'],
        ['his_order / his_* .cure_no', 'lmn_visit.cure_no', 'HIS 镜像挂就诊'],
      ] },
      { type: 'h', text: '护理计划频次（lmn_care_tpl_item / lmn_care_item.freq）' },
      { type: 'table', head: ['频次', '效果'], rows: [
        ['ST', '生成一条待办，执行一次，不滚动'],
        ['QD / BID / TID / QID / HS / QN / QOD / QW / BIW', '国标命名码（及临床 TID/QN），按等分间隔滚动'],
        ['q2h / q12h / q24h / Q6H / q30m / 分钟数', '生成待办并按固定间隔滚动（NurseTaskRollService）'],
      ] },
      { type: 'h', text: '规则病区范围（lmn_care_rule.ward_scope）' },
      { type: 'table', head: ['取值', '效果'], rows: [
        ['*', '匹配全部病区（空串保存时亦规范为 *）'],
        ['码1,码2,…', '仅当病人 lmn_visit.ward_code 落在名单内才应用（忽略大小写）'],
        ['病区未知', '仅 * 可命中；限定名单的规则跳过'],
      ] },
      { type: 'p', text: '详细规则与 when/then 见 web/nursing/nursing-config 配置手册「计划规则」。' },
      { type: 'h', text: '编码双轴（重要）' },
      { type: 'ul', items: [
        'lmn_sys_dept.code：系统内稳定编码；JWT dataScope、lmn_sys_user_scope 用它',
        'lmn_sys_dept.his_code：对接 HIS；lmn_visit / lmn_hand_shift / lmn_med_team 落库优先写它（非空唯一）',
        'API 请求病区码：his 与 code 均可，服务端双码解析',
      ] },
      { type: 'note', text: '删病区前应用层检查软引用（就诊/交班/医疗组）；有业务数据请停用勿物理删。' },
    ],
  }

  const sysModel = {
    id: 'sys-model',
    label: '权限模型',
    blocks: [
      { type: 'h', text: 'RBAC + 数据范围' },
      { type: 'pre', text: 'lmn_sys_user ──< user_role >── lmn_sys_role ──< role_permission >── lmn_sys_permission\nlmn_sys_user ──< user_scope ···> lmn_sys_dept.code（仅 WARD）\nreserved 超管 → PermissionCodes.ALL，不依赖角色挂载' },
    ],
  }

  const sheetModel = {
    id: 'sheet-model',
    label: '文书模型',
    blocks: [
      { type: 'h', text: '模板与填写' },
      {
        type: 'pre',
        text:
          'lmn_sheet (code, category←SHEET_CATEGORY) → lmn_sheet_item → lmn_sheet_item_option\n' +
          'lmn_sheet_record → lmn_sheet_record_detail（软对齐 item.code）\n' +
          '病人挂在 record，与 lmn_patient / lmn_visit 软关联\n' +
          'EVENT/AE_* 归档 → createAdverse → lmn_qc_adverse_event（评估 RISK_* 不立案）',
      },
    ],
  }

  const patientModel = {
    id: 'patient-model',
    label: '病人与床位',
    blocks: [
      { type: 'h', text: '人 / 就诊' },
      { type: 'pre', text: 'lmn_patient 1──* lmn_visit 1──* staff / risk\nlmn_allergy 挂 medical_record_no + cure_no\n床位卡 = visit + patient + staff 联查' },
    ],
  }

  const handModel = {
    id: 'hand-model',
    label: '交班模型',
    blocks: [
      { type: 'h', text: '模板 + 交班单' },
      { type: 'pre', text: 'lmn_hand_shift_tpl (GLOBAL|WARD)\nlmn_hand_shift (active_key 唯一) → lmn_hand_patient\n建单只纳在床病人' },
    ],
  }

  const medteamModel = {
    id: 'medteam-model',
    label: '医疗组模型',
    blocks: [
      { type: 'h', text: '组与成员' },
      { type: 'pre', text: 'lmn_med_team (ward) → lmn_med_team_member ···> lmn_sys_user\n成员须在该病区 scope 内' },
    ],
  }

  const careModel = {
    id: 'care-model',
    label: '护理计划模型',
    blocks: [
      { type: 'h', text: '模板 → 规则 → 病人实例 → 待办' },
      {
        type: 'pre',
        text:
          'lmn_care_tpl → lmn_care_tpl_item（freq: ST | QD/BID/TID | q2h/q12h/q24h）\n' +
          '事件 → lmn_care_rule（ward_scope → when → then）──addTpl──> lmn_care_plan → lmn_care_item → lmn_nurse_task(CARE_RULE)\n' +
          'AE_* 归档 then.createAdverse → lmn_qc_adverse_event\n' +
          'ward_scope=*|逗号多选病区码；对照 lmn_visit.ward_code\n' +
          'SHEET 归档 / TASK 完成 afterCommit 触发；失败不回滚主业务\n' +
          'NurseTaskRollService 按 lmn_care_item.next_plan_time 继续排间隔待办\n' +
          '入站：CRITICAL → lmn_critical_value；HIS_TASK → lmn_nurse_task；用药/皮试/标本/护理治疗两类 → lmn_bedside_work；输血 → lmn_blood_*',
      },
      { type: 'p', text: '说明文档：web/nursing/nursing-config 配置手册「计划规则」；床旁见 AI 知识库 13' },
    ],
  }

  const bedsideModel = {
    id: 'bedside-model',
    label: '床旁执行模型',
    blocks: [
      { type: 'h', text: '活配置流程 → 单指针作业 → 事件台账' },
      {
        type: 'pre',
        text:
          'lmn_bedside_flow_step（一条作业类型=一条流程；EXEC/TOUR/RECORD + is_entry；全院唯一，无 ward_code）\n' +
          '  UNIQUE(category, flow_version, action)，按 sort_no 线性推进\n' +
          'lmn_bedside_work（status=-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废；current_action 单指针，无 phase_snapshot）\n' +
          '  category=七类床旁类别；改配置立即影响在途作业（停用节点自动跳步）\n' +
          'lmn_bedside_event（subject_key=BE-WORK:{workId}:{ACTION}；FK work_id CASCADE）\n' +
          '  HIS 已 ACK 才落事件（SUCCESS/LOCAL）；失败零事件、零推进，重新提交原动作\n' +
          '统一入口 POST /api/bedside/works/{id}/steps/{action}；action 即出站动作，adapter 映射厂家编码\n' +
          'category：MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN；输血已独立 lmn_blood_*',
      },
      { type: 'p', text: '产品说明见 AI 知识库 13-床旁执行；平台配置见 14-维护管理 §14.3a' },
    ],
  }

  const transfusionModel = {
    id: 'transfusion-model',
    label: '输血执行模型',
    blocks: [
      { type: 'h', text: '病例 → 血袋 → 核对/事件' },
      {
        type: 'pre',
        text:
          'lmn_blood_transfusion（一次输血过程）1···* lmn_blood_bag（血袋，current_action 单指针）\n' +
          'lmn_blood_bag ←FK── lmn_blood_check（核收/退血/床旁双人核对）\n' +
          'lmn_blood_event（BE-BAG:{bagId}:{ACTION} 唯一；SUCCESS/LOCAL + 时间轴）\n' +
          'lmn_blood_flow_step（category=BLOOD；RECEIVE→…→RECORD 主链，is_entry 独立入口）\n' +
          '通用步骤完成 POST /api/blood/bags/{id}/steps/{action}；HIS 失败时事件与指针均不落库\n' +
          'TOUR 按 ui_options.intervalMinutes 卡点：END 前用 started_at、END 后用 ended_at',
      },
      { type: 'p', text: '输血文书：TRANSFUSION_RECORD / PRE_ASSESS / VITAL / POST_ASSESS / REACTION（gradlew seedTransfusionSheets）' },
    ],
  }

  const vitalModel = {
    id: 'vital-model',
    label: '体温与出入量模型',
    blocks: [
      { type: 'h', text: '配置 + 时点录入' },
      {
        type: 'pre',
        text:
          'lmn_vital_sign_item（体征项配置）···> item_code\n' +
          'lmn_vital_day_item（日项目配置）···> item_code\n' +
          'lmn_vital_record（总表；同一时点/日一条，items_json 当前版）···> lmn_vital_item.group_id\n' +
          'lmn_visit 1···* lmn_vital_item（体征 item_code + 值）\n' +
          '每次保存覆盖项表 + 更新总表 items_json；不做历史；ca_sign_json 待第三方 CA 写入\n' +
          '出入量亦可走文书 IO_RECORD；按 cure_no + record_time 列表；无硬 FK',
      },
    ],
  }

  const bedlayoutModel = {
    id: 'bedlayout-model',
    label: 'UI 布局模型',
    blocks: [
      { type: 'h', text: 'layout_type + GLOBAL / WARD' },
      {
        type: 'pre',
        text:
          'lmn_ui_layout\n' +
          '  layout_type=BED_CARD（床卡；后续可扩其它类别）\n' +
          '  scope=GLOBAL, ward_code=\'\' → 全院默认\n' +
          '  scope=WARD, ward_code=病区码 → 覆盖\n' +
          'layout_json = 对应类别的前端布局 JSON',
      },
    ],
  }

  const hisModel = {
    id: 'his-model',
    label: 'HIS 镜像',
    blocks: [
      { type: 'h', text: '同库、前缀区分；床旁与任务分流' },
      {
        type: 'pre',
        text:
          'lmn_his_inbound_log：入站报文与幂等\n' +
          'lmn_his_outbound_log：出站回写流水\n' +
          'his_order + EXEC_PLAN_* → 床旁（用药/皮试/标本/护理治疗两类）；未映射跳过\n' +
          '标本 → SPECIMEN；发血/血袋 → lmn_blood_*（不进床旁）\n' +
          'SURGERY_SCHEDULED / SURGERY_INFO_UPDATED → lmn_surgery 台账 + his_surgery_notice 通知任务；CRITICAL_RAISED → lmn_critical_value\n' +
          'his_lab_* / his_exam_report 只读报告镜像',
      },
    ],
  }

  const uploadModel = {
    id: 'upload-model',
    label: '上传模型',
    blocks: [
      { type: 'h', text: '元数据 + 落盘' },
      {
        type: 'pre',
        text:
          'lmn_upload_resource\n' +
          '  category=USER_AVATAR | DASH_EDU | …\n' +
          '  storage_path 相对 nursing.upload.dir；url 对外唯一',
      },
    ],
  }

  const qcModel = {
    id: 'qc-model',
    label: '质控四域模型',
    blocks: [
      { type: 'h', text: '不良 / 检查 / 高危 / KPI' },
      {
        type: 'pre',
        text:
          '不良：AE_* 归档 → adverse_event → rca → action\n' +
          '检查：checklist → plan → record → score/issue（交证可挂护理质控任务）\n' +
          '高危：risk_case（ACTIVE）→ risk_measure；RISK_TAG.reserved2=QC\n' +
          'KPI：indicator + target → period → value（calc_proc）\n' +
          '评估 RISK_* ≠ 事件；质控表不进病历',
      },
      { type: 'p', text: '产品见 web/nurqctl/README.md；AI 知识库 10–12' },
    ],
  }

  /* ---- 职工与权限 / 通知发版（lmn_sys_ · lmn_app_） ---- */
  const lmnSysDept = t('lmn_sys_dept', {
      comment: '科室/病区主数据；本地维护，his_code 用于对接 HIS',
      use: '科室/病区主数据；code 本地唯一，his_code 对接 HIS（非空唯一）。',
      pk: ['id'],
      uk: ['uk_lmn_sys_dept_code (code)', 'uk_lmn_sys_dept_his_code (his_code)'],
      ck: ['CHECK (type IN (\'DEPT\', \'WARD\'))', 'CHECK (enabled IN (0, 1))'],
      fk: ['FOREIGN KEY (parent_id) REFERENCES lmn_sys_dept (id)'],
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('code', 'VARCHAR(64)', false, null, '本地科室/病区编码，系统内唯一；数据范围、默认科室按此关联'),
        f('his_code', 'VARCHAR(64)', true, null, 'HIS 科室编码；接 HIS 后按此同步'),
        f('name', 'VARCHAR(100)', false, null, '科室/病区名称'),
        f('type', 'VARCHAR(16)', false, null, 'DEPT 科室 / WARD 病区'),
        f('parent_id', 'BIGINT', true, null, '上级科室；病区挂科室'),
        f('enabled', 'TINYINT', false, '1', '0 停用 / 1 启用'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('remark', 'VARCHAR(200)', true, null, '备注'),
        f('source', 'VARCHAR(16)', false, '\'LOCAL\'', 'LOCAL 手工维护 / HIS 同步'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['uk_lmn_sys_dept_code / uk_lmn_sys_dept_his_code（his 可空，多 NULL 允许）。', '业务表 ward_code 优先写 his_code；权限 scope 写 code。'],
    })

  const lmnSysMetadata = t('lmn_sys_metadata', {
      comment: '通用元数据字典（类别+代码）',
      use: '通用字典（护理等级、风险标、SHEET_CATEGORY 文书分类等）；类别+代码。业务参数见 lmn_sys_config。',
      pk: ['id'],
      uk: ['uk_lmn_sys_metadata_cat_code (category,code)'],
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('enabled', 'TINYINT', false, '1', '1 有效 / 0 无效'),
        f('category', 'VARCHAR(64)', false, null, '类别编码'),
        f('code', 'VARCHAR(64)', false, null, '条目代码，类别内唯一'),
        f('name', 'VARCHAR(100)', false, null, '显示名称'),
        f('unit', 'VARCHAR(16)', true, null, '单位'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('reserved1', 'TEXT', true, null, '保留字段1；ADVERSE_EVENT_TYPE 存该类抽数 JSONata'),
        f('reserved2', 'VARCHAR(500)', true, null, '保留字段2'),
        f('remark', 'VARCHAR(500)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['SHEET_CATEGORY 含 RISK（评估）、EVENT（事件发生报告 AE_*）、ASSESS/RECORD/EDU 等；分类仅分组，文书可见性看 lmn_sheet.record_visible/assess_hidden（reserved1 已废弃）。', '基线：server/nursing-server/restore/lmn_sys_metadata.sql；元数据表与分类口径见 docs/实施与AI/AI产品知识库/01-配置规范.md。'],
    })

  const lmnSysConfig = t('lmn_sys_config', {
      comment: '系统业务配置（非字典）',
      use: '系统业务配置（院名、ST 超时、体温单时限、任务类型 TASK.{taskType} JSON 等）；分组+键；非字典。',
      pk: ['id'],
      uk: ['uk_lmn_sys_config (cfg_group,cfg_key)'],
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('enabled', 'TINYINT', false, '1', '1 有效 / 0 无效'),
        f('cfg_group', 'VARCHAR(64)', false, null, '配置组：HOSPITAL / TASK / VITAL / QC'),
        f('cfg_key', 'VARCHAR(64)', false, null, '配置键，组内唯一'),
        f('cfg_value', 'VARCHAR(1024)', true, null, '配置值'),
        f('name', 'VARCHAR(100)', false, null, '显示名称'),
        f('remark', 'VARCHAR(256)', true, null, '备注'),
        f('sort_no', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['TASK.{taskType}：任务类型配置 JSON（键即类型名）。beforeComplete=完成前扫码；sheetCode=文书码。', '床旁扫码步骤与 TASK.* 同源 DSL；步骤配置见 lmn_bedside_flow_step / lmn_blood_flow_step（全院唯一，无病区维度）。'],
    })

  const lmnSysUser = t('lmn_sys_user', {
      comment: '职工账号（护士/医生/管理员），不是病人',
      use: '职工账号（护士/医生/管理员），不是病人。',
      pk: ['id'],
      uk: ['uk_lmn_sys_user_emp_no (emp_no)'],
      ck: ['CHECK (status IN (0, 1))', 'CHECK (reserved IN (0, 1))', 'CHECK (account_realm IN (\'CLINICAL\', \'QC\', \'PLAT\'))'],
      fk: ['FOREIGN KEY (default_dept_id) REFERENCES lmn_sys_dept (id)'],
      idx: ['idx_lmn_sys_user_account_realm (account_realm)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('emp_no', 'VARCHAR(64)', false, null, '工号，登录名，全库唯一；与文书 create_by、signer_id 对齐'),
        f('name', 'VARCHAR(100)', false, null, '姓名'),
        f('password_hash', 'VARCHAR(128)', false, null, '密码哈希，不存明文'),
        f('status', 'TINYINT', false, '1', '1 启用 / 0 停用；内置超管禁止改为停用'),
        f('reserved', 'TINYINT', false, '0', '1 内置超管：权限始终全开，不可删除、停用、降权'),
        f('phone', 'VARCHAR(32)', true, null, '手机号'),
        f('job_title', 'VARCHAR(64)', true, null, '人事职务或职称，单值，如主管护师'),
        f('email', 'VARCHAR(128)', true, null, '邮箱'),
        f('avatar', 'VARCHAR(512)', true, null, '头像访问路径，如 /uploads/yyyyMMdd/...；对应 lmn_upload_resource'),
        f('default_dept_id', 'BIGINT', true, null, '默认科室 id，关联 lmn_sys_dept；展示用'),
        f('account_realm', 'VARCHAR(16)', false, '\'CLINICAL\'', '账号归属：CLINICAL 护理 / QC 质控 / PLAT 系统平台；决定可登录端与维护入口'),
        f('source', 'VARCHAR(16)', false, '\'LOCAL\'', 'LOCAL 手工维护 / HIS 同步'),
        f('last_login_time', 'DATETIME', true, null, '最近登录时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['reserved=1 内置超管：权限全开。', 'avatar 存 data URL（MEDIUMTEXT）。'],
    })

  const lmnSysRole = t('lmn_sys_role', {
      comment: '系统角色（功能模板），不是人事职务',
      use: '功能角色模板；数据范围不在本表。',
      pk: ['id'],
      uk: ['uk_lmn_sys_role_code (code)'],
      ck: ['CHECK (enabled IN (0, 1))', 'CHECK (reserved IN (0, 1))', 'CHECK (domain IN (\'CLINICAL\', \'QC\', \'PLAT\'))'],
      fk: null,
      idx: ['idx_lmn_sys_role_domain (domain)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('code', 'VARCHAR(64)', false, null, '角色编码，如 NURSE、HEAD_NURSE、DOCTOR、ADMIN'),
        f('name', 'VARCHAR(100)', false, null, '显示名'),
        f('domain', 'VARCHAR(16)', false, null, '业务域：CLINICAL / QC / PLAT；与权限域一致，只挂同域权限'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('reserved', 'TINYINT', false, '0', '1 内置角色：不允许停用、改权限、删除'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('remark', 'VARCHAR(200)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['已无 data_scope 列；范围见 lmn_sys_user_scope。'],
    })

  const lmnSysPermission = t('lmn_sys_permission', {
      comment: '权限点：菜单或按钮；domain 区分护理与质控，同一套用户体系',
      use: '菜单/按钮权限点，与 @PreAuthorize 对齐。',
      pk: ['id'],
      uk: ['uk_lmn_sys_permission_code (code)'],
      ck: ['CHECK (domain IN (\'CLINICAL\', \'QC\', \'PLAT\'))', 'CHECK (type IN (1, 2))', 'CHECK (enabled IN (0, 1))'],
      fk: ['FOREIGN KEY (parent_id) REFERENCES lmn_sys_permission (id)'],
      idx: ['idx_lmn_sys_permission_domain (domain)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('code', 'VARCHAR(64)', false, null, '权限编码，如 beds:view'),
        f('name', 'VARCHAR(100)', false, null, '显示名'),
        f('domain', 'VARCHAR(16)', false, null, '业务域：CLINICAL 护理+大屏 / QC 护理质控 / PLAT 系统平台'),
        f('type', 'TINYINT', false, null, '1 菜单 / 2 按钮'),
        f('parent_id', 'BIGINT', true, null, '父权限，顶级为空'),
        f('path', 'VARCHAR(200)', true, null, '前端路由，按钮可空'),
        f('icon', 'VARCHAR(64)', true, null, '菜单图标'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSysUserRole = t('lmn_sys_user_role', {
      comment: '用户-角色，多对多',
      use: '用户 ↔ 角色。',
      pk: ['user_id,role_id'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (user_id) REFERENCES lmn_sys_user (id) ON DELETE CASCADE', 'FOREIGN KEY (role_id) REFERENCES lmn_sys_role (id) ON DELETE CASCADE'],
      idx: null,
      fields: [
        f('user_id', 'BIGINT', false, null, '职工'),
        f('role_id', 'BIGINT', false, null, '系统角色'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSysRolePermission = t('lmn_sys_role_permission', {
      comment: '角色-权限，多对多；用户不直接挂权限',
      use: '角色 ↔ 权限。',
      pk: ['role_id,permission_id'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (role_id) REFERENCES lmn_sys_role (id) ON DELETE CASCADE', 'FOREIGN KEY (permission_id) REFERENCES lmn_sys_permission (id) ON DELETE CASCADE'],
      idx: null,
      fields: [
        f('role_id', 'BIGINT', false, null, '系统角色'),
        f('permission_id', 'BIGINT', false, null, '权限点'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSysUserScope = t('lmn_sys_user_scope', {
      comment: '职工关联的病区/科室；看病人按此过滤。科室病区主数据见 lmn_sys_dept',
      use: '账号数据范围：仅挂病区（WARD），存 lmn_sys_dept.code。',
      pk: ['user_id,scope_type,scope_code'],
      uk: null,
      ck: ['CHECK (scope_type IN (\'DEPT\', \'WARD\'))'],
      fk: ['FOREIGN KEY (user_id) REFERENCES lmn_sys_user (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_sys_user_scope_code (scope_type,scope_code)'],
      fields: [
        f('user_id', 'BIGINT', false, null, '职工'),
        f('scope_type', 'VARCHAR(16)', false, null, 'DEPT 科室 / WARD 病区'),
        f('scope_code', 'VARCHAR(64)', false, null, '科室或病区 code，见 lmn_sys_dept'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['scope_code = lmn_sys_dept.code，软关联，无 FK。'],
    })

  const lmnSysRefreshToken = t('lmn_sys_refresh_token', {
      comment: '刷新令牌，哈希入库；过期或注销后夜间清理',
      use: '刷新令牌哈希；注销或轮换后作废；过期/已注销超天数夜间清理。',
      pk: ['id'],
      uk: ['uk_lmn_sys_refresh_token_hash (token_hash)'],
      ck: ['CHECK (revoked IN (0, 1))'],
      fk: ['FOREIGN KEY (user_id) REFERENCES lmn_sys_user (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_sys_refresh_token_user (user_id,revoked)', 'idx_lmn_sys_refresh_token_expires (expires_at)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('user_id', 'BIGINT', false, null, '职工'),
        f('token_hash', 'VARCHAR(64)', false, null, '刷新令牌 SHA-256 十六进制'),
        f('expires_at', 'DATETIME', false, null, '过期时间'),
        f('revoked', 'TINYINT', false, '0', '1 已注销或已轮换'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSysLoginLog = t('lmn_sys_login_log', {
      comment: '成功登录审计；失败不记；夜间清理超三个月',
      use: '成功登录审计（IP、UA、设备类型）；失败不记；超三个月夜间清理。',
      pk: ['id'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (user_id) REFERENCES lmn_sys_user (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_sys_login_log_time (login_time)', 'idx_lmn_sys_login_log_user (user_id,login_time)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('user_id', 'BIGINT', false, null, '职工'),
        f('emp_no', 'VARCHAR(64)', false, null, '工号快照'),
        f('user_name', 'VARCHAR(100)', false, null, '姓名快照'),
        f('login_time', 'DATETIME', false, null, '登录成功时间'),
        f('client_ip', 'VARCHAR(64)', true, null, '客户端 IP（优先 X-Forwarded-For 首段）'),
        f('forwarded_for', 'VARCHAR(512)', true, null, 'X-Forwarded-For 原文'),
        f('user_agent', 'VARCHAR(512)', true, null, 'User-Agent，截断'),
        f('device_type', 'VARCHAR(16)', false, null, 'WEB/ANDROID/IOS/TABLET/UNKNOWN'),
        f('client_channel', 'VARCHAR(16)', false, null, 'WEB/APP/UNKNOWN'),
        f('os_name', 'VARCHAR(64)', true, null, '操作系统解析'),
        f('browser_name', 'VARCHAR(64)', true, null, '浏览器或运行时（Chrome/Safari/Flutter 等）'),
        f('device_name', 'VARCHAR(128)', true, null, '设备名/机型（能解析则填）')
      ],
      notes: null,
    })

  const lmnAppNotice = t('lmn_app_notice', {
      comment: '院内通知正文；全员/病区/指定人可见',
      use: '院内通知正文；护理顶栏/通知栏；scope=ALL 全员 / WARD 本病区 / LIST 指定收件人；重要消息需客户端确认。',
      pk: ['id'],
      uk: ['uk_lmn_app_notice_biz (biz_type,biz_ref_id)'],
      ck: ['CHECK (scope IN (\'ALL\', \'WARD\', \'LIST\'))', 'CHECK (level IN (\'NORMAL\', \'IMPORTANT\'))'],
      fk: null,
      idx: ['idx_lmn_app_notice_time (id)', 'idx_lmn_app_notice_ward (scope,ward_code,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('title', 'VARCHAR(200)', false, null, '标题'),
        f('content', 'VARCHAR(1000)', true, null, '正文'),
        f('biz_type', 'VARCHAR(32)', true, null, '业务类型，如 QC_CHECK_START；手工广播可空'),
        f('biz_ref_id', 'VARCHAR(64)', true, null, '业务主键，如检查计划 id'),
        f('ward_code', 'VARCHAR(64)', true, null, '相关病区 code'),
        f('plan_no', 'VARCHAR(64)', true, null, '展示用单号'),
        f('scope', 'VARCHAR(16)', false, null, 'ALL 全员 / WARD 病区 / LIST 指定收件人'),
        f('level', 'VARCHAR(16)', false, '\'NORMAL\'', 'NORMAL 普通 / IMPORTANT 重要（客户端强制弹窗需确认）'),
        f('screen_enabled', 'TINYINT(1)', false, '0', '是否发往大屏；0 仅护士端可见'),
        f('withdrawn_at', 'DATETIME', true, null, '撤回时间；非空即对客户端不可见'),
        f('withdraw_by', 'VARCHAR(64)', true, null, '撤回人工号'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名')
      ],
      notes: ['uk (biz_type, biz_ref_id) 业务通知幂等；手工广播 biz 可空。', 'scope=WARD 时按 ward_code 实时匹配，不写 recipient；LIST 才写行（不含发送人本人）。', 'level=NORMAL/IMPORTANT；screen_enabled=1 才进大屏（DASH）；withdrawn_at 非空即对客户端不可见。', '与 SSE 有关：发送/撤回/确认推 NOTICE_CHANGED（全连接广播，客户端按 scope/wardCode/empNos/screenEnabled 过滤）；质控下发等可写 biz_type=QC_CHECK_START。', '列表、已读、确认共用同一可见性判定；DASH 或 forScreen=true 时 screenOnly 生效，未发往大屏的通知不能在大屏已读或确认。'],
    })

  const lmnAppNoticeRecipient = t('lmn_app_notice_recipient', {
      comment: '指定收件人（scope=LIST）；ALL 无行',
      use: '指定收件人（scope=LIST）；ALL 无行，WARD 不写行。',
      pk: ['notice_id,emp_no'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (notice_id) REFERENCES lmn_app_notice (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_app_notice_recipient_emp (emp_no,notice_id)'],
      fields: [
        f('notice_id', 'BIGINT', false, null, 'lmn_app_notice.id'),
        f('emp_no', 'VARCHAR(64)', false, null, '收件人工号')
      ],
      notes: ['FK notice_id CASCADE；emp_no 软关联工号。'],
    })

  const lmnAppNoticeRead = t('lmn_app_notice_read', {
      comment: '通知已读回执',
      use: '通知已读/重要消息确认回执（read_at / ack_at）。',
      pk: ['notice_id,emp_no'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (notice_id) REFERENCES lmn_app_notice (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_app_notice_read_emp (emp_no,notice_id)'],
      fields: [
        f('notice_id', 'BIGINT', false, null, 'lmn_app_notice.id'),
        f('emp_no', 'VARCHAR(64)', false, null, '已读人工号'),
        f('read_at', 'DATETIME', false, null, '已读时间'),
        f('ack_at', 'DATETIME', true, null, '重要消息确认时间；普通消息恒空')
      ],
      notes: ['FK notice_id CASCADE；主键 (notice_id, emp_no)；ack_at 仅 IMPORTANT 确认，普通消息恒空。'],
    })

  const lmnAppRelease = t('lmn_app_release', {
      comment: '移动端版本发布（Android APK）',
      use: '移动端 Android APK 发版；平台维护，App 公开拉 latest。',
      pk: ['id'],
      uk: ['uk_lmn_app_release_app_plat_code (app_id,platform,version_code)'],
      ck: ['CHECK (platform IN (\'ANDROID\'))', 'CHECK (force_update IN (0, 1))', 'CHECK (published IN (0, 1))', 'CHECK (version_code > 0)'],
      fk: null,
      idx: ['idx_lmn_app_release_latest (app_id,platform,published,version_code)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('app_id', 'VARCHAR(64)', false, null, 'mob_nur_qc / mobile_nursing'),
        f('platform', 'VARCHAR(16)', false, '\'ANDROID\'', '先仅 ANDROID'),
        f('version_name', 'VARCHAR(32)', false, null, '展示版本号 1.0.1'),
        f('version_code', 'INT', false, null, '整数版本，App 比较用（对应 pubspec +N）'),
        f('force_update', 'TINYINT', false, '0', '1 强制更新不可跳过'),
        f('apk_url', 'VARCHAR(512)', false, null, '相对路径 /uploads/...'),
        f('changelog', 'VARCHAR(2000)', true, null, '更新说明'),
        f('published', 'TINYINT', false, '0', '1 已发布可见 / 0 草稿'),
        f('published_at', 'DATETIME', true, null, '最近发布时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['app_id：mob_nur_qc / mobile_nursing；platform 现仅 ANDROID。', 'apk_url 存 /uploads/...；published=1 才对 App 可见。'],
    })

  /* ---- 医疗文书（lmn_sheet_） ---- */
  const lmnSheet = t('lmn_sheet', {
      comment: '文书模板，一码一行',
      use: '文书模板，一码一行（无版本）；category 对齐 SHEET_CATEGORY（含 EVENT/AE_*）。',
      pk: ['code'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_lmn_sheet_enabled_sort (enabled,sort_order,code)', 'idx_lmn_sheet_cat (category)', 'idx_lmn_sheet_name (name)'],
      fields: [
        f('code', 'VARCHAR(64)', false, null, '文书编码（主键）'),
        f('name', 'VARCHAR(200)', false, null, '显示名'),
        f('category', 'VARCHAR(64)', true, null, '分类'),
        f('enabled', 'TINYINT', false, '1', '0 停用 / 1 启用；不是填写状态'),
        f('sort_order', 'INT', false, '0', '列表排序'),
        f('tags', 'VARCHAR(500)', true, null, '标签，逗号分隔'),
        f('record_visible', 'TINYINT', false, '0', '1=护理记录页可见并可查询；0=记录页不出现'),
        f('assess_hidden', 'TINYINT', false, '0', '1=评估目录与评估历史不可见；0=可见'),
        f('ext_properties', 'LONGTEXT', true, null, '模板扩展 JSON：PrintMargin、IsLandscape、NeedAudit、AppSource、HideUnderlineInPreview、PrintEditable'),
        f('ce_document', 'LONGTEXT', true, null, 'CE 版式文档 JSON（canvas-editor getValue().data）；单表填写/预览/设计器'),
        f('record_ce_document', 'LONGTEXT', true, null, '记录模块 CE 预览版式（横版表格；与 ce_document 独立）'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['主键 code；维护列表直接读本表。', 'category=EVENT 为事件发生报告（AE_FALL 等）；归档后 care 规则 createAdverse → lmn_qc_adverse_event。', 'RISK_* 仅评估开停措施，不立案；评估 ≠ 事件。'],
    })

  const lmnSheetItem = t('lmn_sheet_item', {
      comment: '文书字段定义',
      use: '文书字段定义与脚本。',
      pk: ['sheet_code,code'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (sheet_code) REFERENCES lmn_sheet (code) ON DELETE CASCADE'],
      idx: ['idx_lmn_sheet_item_sort (sheet_code,sort_order)', 'idx_lmn_sheet_item_mapping (mapping_code)'],
      fields: [
        f('sheet_code', 'VARCHAR(64)', false, null, '所属文书编码'),
        f('code', 'VARCHAR(64)', false, null, '字段编码，同文书内唯一；明细 field_code 对应该码'),
        f('caption', 'VARCHAR(200)', false, null, '标题'),
        f('control_type', 'VARCHAR(32)', false, null, '控件类型：Text/Number/Memo/Date/DateTime/Time/Bool/Select/Combobox/MultiSelect/Radio/Checkbox/DataSource/Hidden/TableSheet/Image/Video/File'),
        f('sort_order', 'INT', false, '0', '字段排序'),
        f('group_name', 'VARCHAR(100)', true, null, '分组显示名，不拆分组表'),
        f('mapping_code', 'VARCHAR(64)', true, null, '可选业务映射码（列保留；抽数走 EXTRACT / Item.<项码>）'),
        f('option_source_script', 'LONGTEXT', true, null, '动态选项脚本；有值则不插 lmn_sheet_item_option'),
        f('preload_script', 'LONGTEXT', true, null, '新建预填脚本；打开已有记录不执行，后台只存原文'),
        f('trigger_fields', 'VARCHAR(500)', true, null, '依赖字段码，逗号分隔，可含 $PARAM'),
        f('ui_expr', 'LONGTEXT', true, null, '显隐/必填等 UI 脚本'),
        f('data_expr', 'LONGTEXT', true, null, '赋值/计算脚本'),
        f('on_click_script', 'LONGTEXT', true, null, '按钮点击脚本'),
        f('ext_properties', 'LONGTEXT', true, null, '字段扩展 JSON：Hide、Required、ReadOnly、Unit、ColSpan 等，不拆列'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSheetItemOption = t('lmn_sheet_item_option', {
      comment: '静态选项；有 option_source_script 的字段不插；动态选项不入库',
      use: '静态选项；动态脚本选项不入库。',
      pk: ['id'],
      uk: ['uk_lmn_sheet_item_option (sheet_code,item_code,value)'],
      ck: null,
      fk: ['FOREIGN KEY (sheet_code, item_code) REFERENCES lmn_sheet_item (sheet_code, code) ON DELETE CASCADE'],
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('sheet_code', 'VARCHAR(64)', false, null, '所属文书编码'),
        f('item_code', 'VARCHAR(64)', false, null, '所属字段编码'),
        f('value', 'VARCHAR(128)', false, null, '选项编码'),
        f('text', 'VARCHAR(200)', false, null, '选项显示名'),
        f('parent', 'VARCHAR(128)', true, null, '树父节点的 value，不是 id'),
        f('sort_order', 'INT', false, '0', '选项排序'),
        f('is_default', 'TINYINT', false, '0', '1 默认选中 / 0 否'),
        f('weighted_score', 'DECIMAL(12,2)', false, '0', '加权分'),
        f('allow_additional', 'TINYINT', false, '0', '1 允许「其他」手输备注 / 0 否'),
        f('ext_properties', 'LONGTEXT', true, null, '选项扩展 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnSheetRecord = t('lmn_sheet_record', {
      comment: '一次填写；病人挂在本表',
      use: '一次填写；病人挂在本表。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (1, 2))'],
      fk: ['FOREIGN KEY (sheet_code) REFERENCES lmn_sheet (code)'],
      idx: ['idx_lmn_sheet_record_cure (cure_no,sheet_code,status)', 'idx_lmn_sheet_record_patient (patient_id,visit_id,sheet_code,status)', 'idx_lmn_sheet_record_sheet (sheet_code)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '服务端生成的时间有序 UUID（32位hex，无横线）'),
        f('sheet_code', 'VARCHAR(64)', false, null, '文书编码'),
        f('patient_id', 'VARCHAR(64)', false, null, 'HIS 患者主索引，必填；首次暂存后不准改'),
        f('visit_id', 'VARCHAR(64)', true, null, '可选内部就诊 ID 快照；业务关联以 cure_no 为准'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号，必填；跨业务主关联对齐 lmn_visit.cure_no'),
        f('record_time', 'DATETIME', true, null, '文书业务记录时间'),
        f('submit_time', 'DATETIME', true, null, '归档时间'),
        f('score', 'DECIMAL(12,2)', false, '0', '本次文书总分'),
        f('status', 'TINYINT', false, null, '1 草稿 / 2 归档；库中不存未保存状态 0'),
        f('signer_id', 'VARCHAR(64)', true, null, '签名人工号（临床签署，与操作人不是同一套）'),
        f('signer_name', 'VARCHAR(100)', true, null, '签名人姓名'),
        f('sign_time', 'DATETIME', true, null, '签名时间'),
        f('ca_sign_json', 'LONGTEXT', true, null, 'CA 签名结果 JSON（未签为空；与 signer_* 业务签名分开；接厂商后再写）'),
        f('details_json', 'LONGTEXT', true, null, '填写明细整单快照 JSON（fieldCode→cell）；打开/预览优先读此列，与 lmn_sheet_record_detail 同事务双写'),
        f('create_time', 'DATETIME', false, null, '入库时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建操作人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建操作人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新操作人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新操作人姓名')
      ],
      notes: ['patient_id / cure_no 必填，visit_id 可空；软关联 lmn_patient / lmn_visit，无 FK。保存时按 cure_no 查询权威就诊身份，拒绝显式身份或历史身份不一致。', '有填写时模板不能硬删（FK 无 CASCADE）。', 'AE_* 归档：source_record_id = 本表 id，质控侧幂等。', 'ca_sign_json：CA 证据位，建议含 provider/contentHash/certSn/signedAt/raw/sealUrl；现阶段可空，不接厂商。', '草稿保存 / 归档均为条件更新（status + 归属）：并发改状态命中 0 行 → 409；重复归档 → 409；recordId 或子文书不属于该 cure_no → 400。TableSheet 子文书随父请求由类级 ConstraintValidator 逐项校验，不依赖 JVM 泛型级联。'],
    })

  const lmnSheetRecordDetail = t('lmn_sheet_record_detail', {
      comment: '填写明细，不含病人列；不要外键到 lmn_sheet_item',
      use: '填写明细；不含病人列。',
      pk: ['record_id,field_code'],
      uk: null,
      ck: null,
      fk: ['FOREIGN KEY (record_id) REFERENCES lmn_sheet_record (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_sheet_record_detail_field (field_code)', 'idx_lmn_sheet_record_detail_mapping (mapping_code)'],
      fields: [
        f('record_id', 'CHAR(32)', false, null, '所属填写记录 ID'),
        f('field_code', 'VARCHAR(64)', false, null, '字段编码，对应 lmn_sheet_item.code'),
        f('mapping_code', 'VARCHAR(64)', true, null, '保存时快照的可选业务映射码（列保留）'),
        f('value', 'LONGTEXT', true, null, '存储值；多选逗号分隔'),
        f('text', 'LONGTEXT', true, null, '显示文本（选项名或自由文本；不含「其他」手输）'),
        f('additional_text', 'LONGTEXT', true, null, '「其他」类补充说明'),
        f('score', 'DECIMAL(12,2)', false, '0', '分项分值'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['field_code 软对齐 lmn_sheet_item.code。'],
    })

  const lmnSheetUsage = t('lmn_sheet_usage', {
      comment: '护士个人文书使用次数（目录常用）',
      use: '护士个人文书使用次数；评估页「常用」排序，不进 SHEET_CATEGORY。',
      pk: ['user_code,sheet_code'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_lmn_sheet_usage_user_rank (user_code,use_countDESC,last_used_atDESC)'],
      fields: [
        f('user_code', 'VARCHAR(64)', false, null, '护士工号'),
        f('sheet_code', 'VARCHAR(64)', false, null, '文书码'),
        f('use_count', 'INT', false, '0', '使用次数'),
        f('last_used_at', 'DATETIME', false, null, '最近使用时间')
      ],
      notes: ['主键 (user_code, sheet_code)；工号/文书码软关联。'],
    })

  /* ---- 病人与就诊（lmn_） ---- */
  const lmnPatient = t('lmn_patient', {
      comment: '患者主索引（人）；跨多次住院不变',
      use: '患者主索引（人）；跨多次住院不变。病案号 medical_record_no。',
      pk: ['patient_id'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_lmn_patient_mrn (medical_record_no)'],
      fields: [
        f('patient_id', 'VARCHAR(64)', false, null, 'HIS 患者主索引，与 lmn_sheet_record.patient_id 对齐'),
        f('medical_record_no', 'VARCHAR(64)', true, null, '病案号 medicalRecordNo；人跨次住院常不变'),
        f('name', 'VARCHAR(100)', false, null, '姓名'),
        f('sex', 'VARCHAR(8)', true, null, '性别原文，如 男/女；以 HIS 为准'),
        f('sex_code', 'VARCHAR(8)', true, null, '性别码：可存 HIS 1|2|9 或院内 M/F，由同步层约定'),
        f('birth_date', 'DATE', true, null, '出生日期；有则优先用其算年龄'),
        f('age_text', 'VARCHAR(32)', true, null, '年龄展示串（同步快照，如 45岁）；无生日时用'),
        f('phone', 'VARCHAR(32)', true, null, '联系电话'),
        f('id_no', 'VARCHAR(32)', true, null, '证件号；敏感，按院权限控制是否同步'),
        f('sensitivity', 'VARCHAR(500)', true, null, '过敏信息摘要；结构化见 lmn_allergy'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展 JSON，对方特有杂项'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnVisit = t('lmn_visit', {
      comment: '一次住院/就诊；床位卡一行主要来自本表+主表；责医责护为当前镜像',
      use: '一次住院/就诊；床位卡主数据源。诊疗号 cure_no；HIS 就诊号 his_visit_id。责医/责护为当前镜像列。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (danger_level IN (\'DANGER\', \'SERIOUS\'))'],
      fk: ['FOREIGN KEY (patient_id) REFERENCES lmn_patient (patient_id)'],
      idx: ['idx_lmn_visit_patient (patient_id)', 'uk_lmn_visit_cure (cure_no)', 'uk_lmn_visit_his (his_visit_id)', 'idx_lmn_visit_ward_bed (ward_code,status,bed_no)', 'idx_lmn_visit_status_ward (status,ward_code,bed_no)', 'idx_lmn_visit_dept (dept_code,status)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地就诊主键；lmn_sheet_record.visit_id 可存此 id 的字符串'),
        f('patient_id', 'VARCHAR(64)', false, null, '患者主索引'),
        f('his_visit_id', 'VARCHAR(64)', true, null, 'HIS visitId；有则与对方对齐（勿与 visit_sq_no 混用）'),
        f('cure_no', 'VARCHAR(64)', false, null, '护理业务主键；对接映射自 HIS inpatientNo（住院业务号）'),
        f('visit_sq_no', 'VARCHAR(64)', true, null, 'HIS 模拟器 visitSqNo 就诊流水；独立列，勿默认等于 cure_no'),
        f('visit_type_code', 'VARCHAR(32)', true, null, '就诊类型码：门诊/住院/体检等'),
        f('visit_type_name', 'VARCHAR(64)', true, null, '就诊类型名称'),
        f('status', 'VARCHAR(32)', false, null, '就诊状态：存 lmn_sys_metadata(VISIT_STATUS).code'),
        f('dept_code', 'VARCHAR(64)', true, null, '入院/当前科室编码，对齐 lmn_sys_dept.his_code 或 code'),
        f('dept_name', 'VARCHAR(100)', true, null, '科室名称快照'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区编码，对齐 lmn_sys_dept.his_code'),
        f('ward_name', 'VARCHAR(100)', true, null, '病区名称快照'),
        f('bed_no', 'VARCHAR(32)', true, null, '当前床号；转床直接更新本列'),
        f('room_no', 'VARCHAR(32)', true, null, '房间号（HIS 有则落）'),
        f('in_time', 'DATETIME', true, null, '入院时间'),
        f('out_time', 'DATETIME', true, null, '出院时间；在院可空'),
        f('ward_in_time', 'DATETIME', true, null, '入病区时间'),
        f('in_diag', 'VARCHAR(500)', true, null, '入院诊断'),
        f('in_diag_code', 'VARCHAR(32)', true, null, '入院诊断 ICD 等编码'),
        f('main_diag', 'VARCHAR(500)', true, null, '主诊断'),
        f('main_diag_code', 'VARCHAR(32)', true, null, '主诊断 ICD 等编码'),
        f('admit_source', 'VARCHAR(32)', true, null, '入院途径/来源原文'),
        f('insurance_type', 'VARCHAR(64)', true, null, '费别/医保类型'),
        f('nurse_level', 'VARCHAR(32)', true, null, '护理等级：存 lmn_sys_metadata(NURSE_LEVEL).code'),
        f('danger_level', 'VARCHAR(32)', true, null, '病危/病重等'),
        f('duty_doctor_emp_no', 'VARCHAR(64)', true, null, '责医工号；HIS 当前镜像'),
        f('duty_doctor_name', 'VARCHAR(100)', true, null, '责医姓名快照'),
        f('duty_nurse_emp_no', 'VARCHAR(64)', true, null, '责护工号；HIS 当前镜像'),
        f('duty_nurse_name', 'VARCHAR(100)', true, null, '责护姓名快照'),
        f('diet_code', 'VARCHAR(32)', true, null, '饮食编码（HIS 有则落）'),
        f('diet_name', 'VARCHAR(64)', true, null, '饮食名称快照'),
        f('risk_tags', 'VARCHAR(200)', true, null, '床位卡风险小标拼接快照；结构化见 lmn_visit_risk'),
        f('visit_times', 'INT', true, null, 'HIS 第几次住院快照'),
        f('his_sync_time', 'DATETIME', true, null, '最近一次从 HIS 同步时间'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['ward_code 对齐 lmn_sys_dept.his_code（读侧兼容 code）。', '床位卡 SQL 默认只查在床状态（VisitStatuses）。', 'nurse_level 对齐 lmn_sys_metadata(NURSE_LEVEL).code。', 'duty_doctor_* / duty_nurse_* 为 HIS 当前镜像，无责任医护子表。', 'his_visit_id 唯一；可空时多个 NULL 允许。无 hosp_no。'],
    })

  const lmnVisitRisk = t('lmn_visit_risk', {
      comment: '就诊风险标签明细',
      use: '就诊风险标签。',
      pk: ['id'],
      uk: ['uk_lmn_visit_risk (visit_id,tag_code)'],
      ck: null,
      fk: ['FOREIGN KEY (visit_id) REFERENCES lmn_visit (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_visit_risk_visit (visit_id)'],
      fields: [
        f('id', 'BIGINT', false, null, '主键'),
        f('visit_id', 'BIGINT', false, null, '就诊 ID'),
        f('tag_code', 'VARCHAR(32)', false, null, '风险标签编码'),
        f('tag_name', 'VARCHAR(64)', true, null, '风险标签名称'),
        f('source', 'VARCHAR(32)', true, null, '来源：当前恒为 SHEET（规则产物）；uk(visit_id,tag_code) 决定同一标签只存一条'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnAllergy = t('lmn_allergy', {
      comment: '过敏史主档；≠皮试',
      use: '过敏史：同时挂病案号 medical_record_no 与来源就诊诊疗号 cure_no。',
      pk: ['id'],
      uk: ['uk_lmn_allergy (medical_record_no,allergen_code)'],
      ck: null,
      fk: null,
      idx: ['idx_lmn_allergy_cure (cure_no)', 'idx_lmn_allergy_patient (patient_id)', 'idx_lmn_allergy_mrn_status (medical_record_no,status)', 'idx_lmn_allergy_cure_status (cure_no,status)'],
      fields: [
        f('id', 'BIGINT', false, null, '主键'),
        f('patient_id', 'VARCHAR(64)', true, null, '有则关联主索引'),
        f('medical_record_no', 'VARCHAR(64)', false, null, '病案号；跨次住院查过敏主键之一'),
        f('cure_no', 'VARCHAR(64)', false, null, '写入时的住院业务号（来源就诊）；下次入院仍用 medical_record_no 查'),
        f('allergen_code', 'VARCHAR(64)', false, null, '过敏原编码'),
        f('allergen_name', 'VARCHAR(200)', false, null, '过敏原名称'),
        f('allergy_type', 'VARCHAR(32)', true, null, 'DRUG/FOOD/OTHER'),
        f('reaction', 'VARCHAR(500)', true, null, '过敏反应描述'),
        f('severity_code', 'VARCHAR(16)', true, null, '严重程度编码'),
        f('severity_name', 'VARCHAR(32)', true, null, '严重程度名称'),
        f('recorded_time', 'DATETIME', true, null, '登记时间'),
        f('source', 'VARCHAR(32)', true, null, 'HIS / MANUAL'),
        f('status', 'TINYINT', false, '1', '1有效 0作废'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(medical_record_no, allergen_code)。', 'patient_id 可空，无外键。'],
    })

  /* ---- 护理交班（lmn_hand_） ---- */
  const lmnHandShiftTpl = t('lmn_hand_shift_tpl', {
      comment: '交班班次模板：全院默认 GLOBAL + 病区覆盖 WARD',
      use: '班次模板：全院 GLOBAL + 病区覆盖 WARD。',
      pk: ['id'],
      uk: ['uk_lmn_hand_shift_tpl (scope,ward_code,code)'],
      ck: ['CHECK (scope IN (\'GLOBAL\', \'WARD\'))', 'CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_hand_shift_tpl_ward (scope,ward_code,enabled,sort_order)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('scope', 'VARCHAR(16)', false, null, 'GLOBAL 全院默认 / WARD 病区覆盖'),
        f('ward_code', 'VARCHAR(64)', false, '\'\'', '病区编码；GLOBAL 存空串'),
        f('code', 'VARCHAR(32)', false, null, '班次编码，写入 lmn_hand_shift.shift_type'),
        f('name', 'VARCHAR(64)', false, null, '显示名'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('start_time', 'VARCHAR(8)', false, null, '开始时刻 HH:mm，可跨日'),
        f('end_time', 'VARCHAR(8)', false, null, '结束时刻 HH:mm（半开区间）'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['病区有启用模板则整套覆盖全院，不混拼。', 'GLOBAL 的 ward_code 存空串。'],
    })

  const lmnHandShift = t('lmn_hand_shift', {
      comment: '护理交班单（病区+日期+班次）',
      use: '某病区某日某班次交班单。',
      pk: ['id'],
      uk: ['uk_lmn_hand_shift_active (active_key)'],
      ck: ['CHECK (status IN (\'DRAFT\', \'SUBMITTED\', \'ACCEPTED\', \'CANCELLED\'))'],
      fk: null,
      idx: ['idx_lmn_hand_shift_ward_date (ward_code,shift_date,shift_type)', 'idx_lmn_hand_shift_status (status,shift_date)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('ward_code', 'VARCHAR(64)', false, null, '病区编码，对齐 lmn_sys_dept.his_code 或 code，软关联'),
        f('ward_name', 'VARCHAR(100)', true, null, '病区名称快照'),
        f('shift_date', 'DATE', false, null, '交班所属业务日期'),
        f('shift_type', 'VARCHAR(16)', false, null, '班次：DAY 白班 / EVENING 小夜 / NIGHT 大夜（可扩展）'),
        f('status', 'VARCHAR(16)', false, null, 'DRAFT 拟稿 / SUBMITTED 已交班 / ACCEPTED 已接班 / CANCELLED 作废'),
        f('from_emp_no', 'VARCHAR(64)', true, null, '交班人工号，对齐 lmn_sys_user.emp_no'),
        f('from_name', 'VARCHAR(100)', true, null, '交班人姓名快照'),
        f('to_emp_no', 'VARCHAR(64)', true, null, '接班人工号'),
        f('to_name', 'VARCHAR(100)', true, null, '接班人姓名快照'),
        f('submit_time', 'DATETIME', true, null, '交班确认时间'),
        f('accept_time', 'DATETIME', true, null, '接班确认时间'),
        f('summary', 'VARCHAR(2000)', true, null, '本班病区综述（可自动生成后人工改）'),
        f('in_count', 'INT', false, '0', '在院人数快照'),
        f('out_count', 'INT', false, '0', '本班出院人数快照'),
        f('transfer_in', 'INT', false, '0', '本班转入'),
        f('transfer_out', 'INT', false, '0', '本班转出'),
        f('admit_count', 'INT', false, '0', '本班新入'),
        f('critical_count', 'INT', false, '0', '病危/病重等重点人数快照'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展 JSON'),
        f('active_key', 'VARCHAR(160)', true, null, '有效单唯一键 ward|date|type；CANCELLED 置空'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['active_key = UPPER(ward)|date|UPPER(type)，有效单唯一；CANCELLED 置空可再建。', 'ward_code / 工号软关联。'],
    })

  const lmnHandPatient = t('lmn_hand_patient', {
      comment: '交班单病人行（交班时刻快照+要点）',
      use: '交班病人行：时刻快照 + 要点/SBAR。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (included IN (0, 1))'],
      fk: ['FOREIGN KEY (shift_id) REFERENCES lmn_hand_shift (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_hand_patient_shift (shift_id,sort_order,id)', 'idx_lmn_hand_patient_cure (cure_no)', 'uk_lmn_hand_patient_shift_cure (shift_id,cure_no)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('shift_id', 'BIGINT', false, null, '所属交班单'),
        f('visit_id', 'BIGINT', true, null, '可选：对齐 lmn_visit.id 快照，业务关联以 cure_no 为准'),
        f('patient_id', 'VARCHAR(64)', true, null, '对齐 lmn_patient.patient_id，软关联'),
        f('his_visit_id', 'VARCHAR(64)', true, null, 'HIS 就诊流水快照'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号；业务主关联，对齐 lmn_visit.cure_no'),
        f('bed_no', 'VARCHAR(32)', true, null, '床号快照'),
        f('patient_name', 'VARCHAR(100)', true, null, '姓名快照'),
        f('sex', 'VARCHAR(8)', true, null, '性别快照'),
        f('age_text', 'VARCHAR(32)', true, null, '年龄快照'),
        f('nurse_level', 'VARCHAR(32)', true, null, '护理等级 code 快照'),
        f('danger_level', 'VARCHAR(32)', true, null, '病危病重等快照'),
        f('diagnosis', 'VARCHAR(500)', true, null, '诊断快照'),
        f('category', 'VARCHAR(32)', false, '\'IN_WARD\'', 'IN_WARD/ADMIT/DISCHARGE/TRANSFER_IN/TRANSFER_OUT/FOCUS'),
        f('model_code', 'VARCHAR(32)', true, null, '病人填写模型快照'),
        f('sort_order', 'INT', false, '0', '排序，通常按床号'),
        f('included', 'TINYINT', false, '1', '1 列入本班宣读 / 0 仅存档不念'),
        f('focus_note', 'VARCHAR(2000)', true, null, '交班要点（普通病人够用）'),
        f('situation', 'VARCHAR(1000)', true, null, 'SBAR-S 现状'),
        f('background', 'VARCHAR(1000)', true, null, 'SBAR-B 背景'),
        f('assessment', 'VARCHAR(1000)', true, null, 'SBAR-A 评估'),
        f('recommendation', 'VARCHAR(1000)', true, null, 'SBAR-R 建议'),
        f('todo_text', 'VARCHAR(1000)', true, null, '下班待办摘要'),
        f('risk_tags', 'VARCHAR(200)', true, null, '风险小标快照，如 危,重,坠'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['快照保证历史不随转床失真；visit_id 软关联。'],
    })

  const lmnHandPatientModel = t('lmn_hand_patient_model', {
      comment: '交班病人填写模型',
      use: '交班填写模型（普通/SBAR/出院等）。',
      pk: ['id'],
      uk: ['uk_lmn_hand_patient_model_code (code)'],
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('code', 'VARCHAR(32)', false, null, '模型编码：NORMAL / SBAR / DISCHARGE…'),
        f('name', 'VARCHAR(64)', false, null, '显示名'),
        f('fields_json', 'LONGTEXT', false, null, '字段清单 JSON，如 [{"code":"focus_note","required":true}]'),
        f('default_json', 'LONGTEXT', true, null, '逐字段默认文案 JSON；每个值可为固定文字或 JSONata 表达式'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const lmnHandPatientModelRule = t('lmn_hand_patient_model_rule', {
      comment: '交班病人模型匹配规则（全院/病区）',
      use: '模型匹配规则（JSONata；病区 scope + when）。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_hand_patient_model_rule_ward (ward_code,enabled,priority)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('model_code', 'VARCHAR(32)', false, null, '命中后采用的模型编码，软关联 lmn_hand_patient_model.code'),
        f('priority', 'INT', false, '100', '优先级；数值越大优先（higher wins）'),
        f('match_json', 'LONGTEXT', false, null, 'JSONata 布尔表达式；输入开班就诊快照(lmn_visit+patient)+category/hasDanger；空或 true=兜底'),
        f('ward_code', 'VARCHAR(64)', false, '\'\'', '病区编码；空串=全院；非空=仅该病区覆盖'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['match 上下文见 HandPatientModelResolver.buildEvalInput：visitId/patientId/cureNo/bedNo/name/sex/ageText/nurseLevel/dangerLevel/diagnosis/riskTags/status + category/hasDanger。', '字段语义对齐本页 lmn_visit、lmn_patient；concrete 规则先于 true 兜底。'],
    })

  /* ---- 医疗组（lmn_med_） ---- */
  const lmnMedTeam = t('lmn_med_team', {
      comment: '医疗组挂病区；成员须属该病区；一人可多组',
      use: '医疗组挂病区；ward_code 优先 his。',
      pk: ['id'],
      uk: ['uk_lmn_med_team_code (code)'],
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_med_team_ward (ward_code,enabled)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('code', 'VARCHAR(64)', false, null, '医疗组编码'),
        f('name', 'VARCHAR(100)', false, null, '医疗组名称'),
        f('ward_code', 'VARCHAR(64)', false, null, '所属病区，对齐 lmn_sys_dept.his_code 或 code，软关联'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('remark', 'VARCHAR(500)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['索引 (ward_code, enabled)。', '成员须属该病区 scope（应用层校验）。'],
    })

  const lmnMedTeamMember = t('lmn_med_team_member', {
      comment: '医疗组成员',
      use: '组成员；user_id 软关联 lmn_sys_user。',
      pk: ['id'],
      uk: ['uk_lmn_med_team_member (team_id,user_id)'],
      ck: null,
      fk: ['FOREIGN KEY (team_id) REFERENCES lmn_med_team (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_med_team_member_user (user_id)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('team_id', 'BIGINT', false, null, '所属医疗组'),
        f('user_id', 'BIGINT', false, null, '对齐 lmn_sys_user.id，软关联，无 FK'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['同组 UNIQUE(team_id, user_id)；删组 CASCADE 成员。'],
    })

  /* ---- 护理计划（lmn_care_ / lmn_nurse_task） ---- */
  const lmnCareTpl = t('lmn_care_tpl', {
      comment: '护理计划模板',
      use: '计划包模板；规则 then 使用 applyTpl / stopTpl 引用 code，计划糖衣 addTpl 展开为 applyTpl。',
      pk: ['code'],
      uk: null,
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('code', 'VARCHAR(64)', false, null, '计划模板编码'),
        f('name', 'VARCHAR(100)', false, null, '显示名'),
        f('memo', 'VARCHAR(256)', true, null, '备注'),
        f('ward_scope', 'VARCHAR(512)', false, '\'*\'', '病区范围：* 全部；否则逗号分隔多选病区码'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('sort_no', 'INT', false, '0', '排序，小先'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['mutex_group 只在开计划时可能抄到 lmn_care_plan；引擎互斥只看 lmn_care_rule.mutex_group。', 'ward_scope：* 全部；否则逗号分隔多选病区码（配置字段；触发过滤以规则 ward_scope 为准）。', '无 FK；与 lmn_care_tpl_item / lmn_care_plan 软关联。'],
    })

  const lmnCareTplItem = t('lmn_care_tpl_item', {
      comment: '计划模板措施',
      use: '模板措施；patrol 用 freq（ST / 国标命名码 / qNh）；exec_type 区分类型。',
      pk: ['id'],
      uk: ['uk_lmn_care_tpl_item (tpl_code,item_code)'],
      ck: ['CHECK (enabled IN (0, 1))', 'CHECK (auto_exec IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_care_tpl_item_tpl (tpl_code,enabled,sort_no)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('tpl_code', 'VARCHAR(64)', false, null, '所属模板'),
        f('item_code', 'VARCHAR(64)', false, null, '措施编码'),
        f('item_name', 'VARCHAR(200)', false, null, '措施名称'),
        f('freq', 'VARCHAR(64)', true, null, '仅 patrol：ST / QD·BID·TID / q2h·q30m'),
        f('exec_type', 'VARCHAR(32)', false, '\'patrol\'', 'patrol|sheet|risk_tag'),
        f('exec_ref', 'VARCHAR(64)', true, null, 'sheet 码或风险标 code'),
        f('exec_action', 'VARCHAR(32)', true, null, 'risk_tag:set|clear；普通 sheet 空；皮试结果 sheet=his_skin_result'),
        f('auto_exec', 'TINYINT', false, '0', '1=开模板直接执行，不进勾选'),
        f('exec_limit', 'INT', true, null, '仅间隔措施本就诊累计生成次数：NULL/-1=不限；N≥1=上限；ST 忽略'),
        f('evidence_reqs', 'MEDIUMTEXT', true, null, '可选证据要求 JSON：[{name,requireNote,requirePhoto,requireVideo,requireFile}]；空=无需交证'),
        f('before_complete', 'MEDIUMTEXT', true, null, '完成前置扫码 JSON 数组：[{op,label,expect,scope}]；空=开任务快照为空数组（不跟类型默认）'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('sort_no', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['频次对齐 CV06.00.228 值含义 + TID/QN；exec_type 见 care-schema。', 'UNIQUE(tpl_code, item_code)。'],
    })

  const lmnCareRule = t('lmn_care_rule', {
      comment: '护理计划触发规则（实施配置）',
      use: '触发规则（SHEET 归档 / TASK 完成 / HIS 入站 / HIS 出站）；branches_json 有序分支；ward_scope 限定病区。',
      pk: ['code'],
      uk: null,
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_care_rule_source (source_type,source_code,enabled,priority)'],
      fields: [
        f('code', 'VARCHAR(64)', false, null, '规则编码'),
        f('name', 'VARCHAR(100)', false, null, '显示名'),
        f('source_type', 'VARCHAR(32)', false, null, '触发源：SHEET（二期可扩 ADVICE/TPR）'),
        f('source_code', 'VARCHAR(64)', false, null, '源对象码，如文书 RISK_FALL'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('priority', 'INT', false, '100', '同触发源内越大越先求值'),
        f('ward_scope', 'VARCHAR(512)', false, '\'*\'', '病区范围：* 全部；否则逗号分隔多选病区码'),
        f('branches_json', 'LONGTEXT', false, null, '有序分支 [{when,then},…]；短路取首个命中，皆不命中空操作'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['source_type=SHEET 时 source_code=文书码（如 RISK_FALL）；source_type=TASK 时 source_code=TASK_COMPLETED。', 'ward_scope：*（或空）匹配全部病区；否则逗号分隔多选病区码（忽略大小写）。引擎按病人当前 lmn_visit.ward_code 过滤；病区未知时仅 * 可命中。', '匹配顺序：ward_scope → branches_json（短路取首个命中）→ 同 mutex_group 只应用优先级最高的一条。', 'then 动作白名单仅 applyTpl / stopTpl / riskTag / createAdverse；promptMeasures 不是独立动作，而是 applyTpl 命中非默认措施时返回的勾选提示。', 'AE_* 归档：createAdverse → lmn_qc_adverse_event（source_record_id 幂等）；可并列 applyTpl 复评。', '跌倒中高危用 applyTpl 开 FALL_CARE；皮试结果已由床旁结果步骤出站，不创建皮试任务。'],
    })

  const lmnCarePlan = t('lmn_care_plan', {
      comment: '患者护理计划实例',
      use: '病人身上的计划包实例。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (1, 2, 3))'],
      fk: null,
      idx: ['idx_lmn_care_plan_cure (cure_no,status)', 'idx_lmn_care_plan_visit_tpl (visit_id,tpl_code,status)', 'uk_lmn_care_plan_cure_tpl (cure_no,tpl_code)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('status', 'TINYINT', false, null, '1 生效 / 2 已停止 / 3 已取消'),
        f('patient_id', 'VARCHAR(64)', false, null, '患者主索引'),
        f('visit_id', 'VARCHAR(64)', true, null, '就诊 ID'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区编码'),
        f('tpl_code', 'VARCHAR(64)', false, null, '计划包模板编码'),
        f('tpl_name', 'VARCHAR(100)', false, null, '计划包模板名称'),
        f('source_rule_code', 'VARCHAR(64)', true, null, '来源规则编码'),
        f('source_reason', 'VARCHAR(255)', true, null, '开立原因说明'),
        f('source_record_id', 'CHAR(32)', true, null, '来源文书记录 ID'),
        f('source_sheet_code', 'VARCHAR(64)', true, null, '来源文书编码'),
        f('start_time', 'DATETIME', false, null, '计划开始时间'),
        f('stop_time', 'DATETIME', true, null, '计划停止时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['status：1 生效 / 2 已停止 / 3 已取消。', 'cure_no / visit_id 软关联就诊；开计划时写入 ward_code（来自就诊）。'],
    })

  const lmnCareItem = t('lmn_care_item', {
      comment: '患者护理措施实例；按 freq 生成 lmn_nurse_task',
      use: '病人措施实例；next_plan_time 是间隔滚动水位。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (1, 2, 3))'],
      fk: null,
      idx: ['idx_lmn_care_item_plan (plan_id,status)', 'idx_lmn_care_item_roll (status,next_plan_time)', 'idx_lmn_care_item_cure (plan_id,item_code,status)', 'uk_lmn_care_item_open_event (open_event_id,plan_id,item_code)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('plan_id', 'CHAR(32)', false, null, '所属 lmn_care_plan.id'),
        f('status', 'TINYINT', false, null, '1 生效 / 2 已停止 / 3 已取消'),
        f('item_code', 'VARCHAR(64)', false, null, '措施编码'),
        f('item_name', 'VARCHAR(200)', false, null, '措施名称'),
        f('freq', 'VARCHAR(64)', true, null, 'ST 单次 / QD·BID·TID / q2h·q12h·q24h 间隔'),
        f('exec_limit', 'INT', true, null, '开立时次数快照：仅间隔措施，-1=不限，N≥1=上限'),
        f('open_event_id', 'VARCHAR(128)', false, null, '本次开立事件；同事件同措施只开一次'),
        f('source_record_id', 'CHAR(32)', true, null, '来源评估文书记录 ID'),
        f('source_record_time', 'DATETIME(6)', true, null, '来源评估记录时间快照；新旧评估排序'),
        f('source_submit_time', 'DATETIME(6)', true, null, '来源评估提交时间快照；同秒排序'),
        f('next_plan_time', 'DATETIME', true, null, '间隔滚动水位；ST 为空'),
        f('horizon_hours', 'INT', false, '24', '保留字段；追赶上限见滚动服务单次最多 48 条'),
        f('start_time', 'DATETIME', false, null, '措施开始时间'),
        f('stop_time', 'DATETIME', true, null, '措施停止时间'),
        f('source_rule_code', 'VARCHAR(64)', true, null, '来源规则编码'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['freq=ST 时 next_plan_time 为空，不参与滚动。', 'source_record_time/source_submit_time 保存来源评估时间快照，用于新旧批次比较，避免回查文书缺失时间。', '索引 idx_lmn_care_item_roll (status, next_plan_time)。'],
    })

  const lmnNurseTask = t('lmn_nurse_task', {
      comment: '护理执行任务实例',
      use: '统一护理任务队列（巡视/文书/危急/手术/HIS通知/质控交证等）；用药/皮试/标本/护理治疗两类走 lmn_bedside_work、输血走 lmn_blood_*，均不进本表（his_care 已退役）。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (-1, 1, 2, 4, 5, 6))'],
      fk: null,
      idx: ['idx_lmn_nurse_task_cure (cure_no,status,plan_time)', 'idx_lmn_nurse_task_visit (visit_id,status)', 'idx_lmn_nurse_task_overdue (status,due_time)', 'idx_lmn_nurse_task_type (task_type,status)', 'idx_lmn_nurse_task_care_item (care_item_id,status,plan_time)', 'uk_lmn_nurse_task_care_item_time (care_item_id,plan_time)', 'uk_lmn_nurse_task_source_ref (source_type,source_ref_id)', 'idx_lmn_nurse_task_source (source_type,status,plan_time)', 'idx_lmn_nurse_task_assignee (assignee_emp_no,status)', 'idx_lmn_nurse_task_ward_list (ward_code,list_open,list_rank_time)', 'idx_lmn_nurse_task_cure_list (cure_no,list_open,list_rank_time)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('care_item_id', 'CHAR(32)', true, null, '所属 lmn_care_item.id（TASK 措施）；非护理措施任务为空'),
        f('task_type', 'VARCHAR(64)', false, null, '业务类型：his_* / patrol / sheet'),
        f('title', 'VARCHAR(200)', false, null, '任务标题'),
        f('content', 'VARCHAR(1000)', true, null, '任务内容'),
        f('usage_text', 'VARCHAR(200)', true, null, '用法说明'),
        f('freq', 'VARCHAR(64)', true, null, '频次'),
        f('status', 'TINYINT', false, null, '结论码(WorkStatus)：-1 未完成 / 1 已完成 / 2 未执行取消 / 4 已执行作废 / 5 未执行(拒药挂起) / 6 无需执行(手术通知等告知任务)；逾期与超时完成不落库，按 due_time/complete_time 推导'),
        f('list_open', 'TINYINT', false, '1', '1 待办(status=-1) / 0 其余；列表 ORDER BY 用'),
        f('list_rank_time', 'DATETIME', false, null, '列表排序时间；写路径随状态维护'),
        f('patient_id', 'VARCHAR(64)', false, '\'\'', '病人主索引；病区级任务可空串'),
        f('visit_id', 'VARCHAR(64)', true, null, '就诊 ID'),
        f('cure_no', 'VARCHAR(64)', false, '\'\'', '诊疗号；病区级任务可空串'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区级任务锚点（无就诊号时病区列表用）'),
        f('plan_time', 'DATETIME', true, null, '计划执行时间'),
        f('due_time', 'DATETIME', true, null, '截止时间'),
        f('assignee_emp_no', 'VARCHAR(64)', true, null, '指派责任人工号；有值仅本人可见；空则病区列表再按就诊责护过滤'),
        f('assignee_name', 'VARCHAR(100)', true, null, '指派责任人姓名'),
        f('executor_emp_no', 'VARCHAR(64)', true, null, '执行人工号'),
        f('executor_name', 'VARCHAR(100)', true, null, '执行人姓名'),
        f('source_type', 'VARCHAR(32)', false, '\'CARE_RULE\'', 'CARE_RULE/HIS_EXEC/HIS_TASK/MANUAL/SHEET/RISK_MEASURE/SURGERY'),
        f('source_ref_id', 'VARCHAR(128)', true, null, '外部主键：execPlanId/dispense_no/cureNo:surgeryId:step 等；危急值主键在 lmn_critical_value'),
        f('source_event', 'VARCHAR(64)', true, null, '来源事件码'),
        f('source_record_id', 'CHAR(32)', true, null, '来源文书记录 ID'),
        f('source_sub_code', 'VARCHAR(64)', true, null, '来源规则 code'),
        f('sheet_code', 'VARCHAR(64)', true, null, '关联文书编码'),
        f('payload', 'LONGTEXT', true, null, '任务载荷 JSON'),
        f('complete_time', 'DATETIME', true, null, '完成时间'),
        f('complete_by', 'VARCHAR(64)', true, null, '完成人工号'),
        f('complete_name', 'VARCHAR(100)', true, null, '完成人姓名'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['status：1 待办 / 2 已完成 / 3 已取消 / 4 已超时 / 5 不需要执行 / 6 执行已取消 / 7 超时执行。', 'source_type + source_ref_id UNIQUE（source_ref_id 可空，MySQL 允许多 NULL）。', 'task_type 现行：his_task / patrol / sheet / 质控交证类等；危急值独立表 lmn_critical_value；床旁类见 lmn_bedside_work，输血见 lmn_blood_*。', '任务类型配置在 TASK.{taskType}（beforeComplete / sheetCode 等）。', 'CRITICAL：写独立表 lmn_critical_value，通知型本地签收留痕（零出站）。SURGERY：入站落 lmn_surgery 台账并同步 1 条 his_surgery_notice 纯告知任务（source_type=SURGERY、status=6、source_ref_id=surgeryId；取消置 2）；术前护理包与 SURGERY 风险标由规则（hasOpenSurgery）派生，取消走 stopTpl；旧的可执行 his_surgery 任务已退役。', 'EXEC_PLAN_* 全部走床旁（用药/皮试/标本/护理治疗两类）；未映射 orderClass 跳过不建任务（映射归 adapter）；发血/血袋入站写 lmn_blood_*。', '完成：待办→2；超时→7。外部取消：待办/超时→3；已完成/超时执行→6。', '间隔任务由 NurseTaskRollService 滚动；status=5 仍可用于其它业务「无需执行」。', '批量完成单次上限 50 条（超出 400「请分批提交」）；证据表单按 payload 做 CAS，并发被改 → 409。'],
    })

  /* ---- 危急值（lmn_critical_value） ---- */
  const lmnCriticalValue = t('lmn_critical_value', {
      comment: '危急值（HIS 入站 / 签收 / 作废）',
      use: 'HIS 危急值入站台账与本地签收状态；通知型业务，不进护理任务、不回写 HIS。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (-1, 1, 2, 4))'],
      fk: null,
      idx: ['uk_lmn_critical_value_critical_id (critical_id)', 'idx_lmn_critical_value_cure (cure_no,status,report_time)', 'idx_lmn_critical_value_open (status,due_time)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('critical_id', 'VARCHAR(128)', false, null, 'HIS 危急值唯一号（幂等键）'),
        f('kind', 'VARCHAR(16)', false, '\'LAB\'', 'LAB 检验 / EXAM 检查'),
        f('status', 'TINYINT', false, '-1', 'WorkStatus：-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废'),
        f('patient_id', 'VARCHAR(64)', false, '\'\'', ''),
        f('visit_id', 'VARCHAR(64)', true, null, ''),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('ward_code', 'VARCHAR(64)', true, null, '报告时病区快照'),
        f('item_code', 'VARCHAR(64)', true, null, ''),
        f('item_name', 'VARCHAR(200)', true, null, ''),
        f('result_value', 'VARCHAR(200)', true, null, ''),
        f('result_unit', 'VARCHAR(64)', true, null, ''),
        f('critical_level', 'VARCHAR(64)', true, null, ''),
        f('apply_no', 'VARCHAR(64)', true, null, '关联申请单号'),
        f('notify_remark', 'VARCHAR(500)', true, null, ''),
        f('report_time', 'DATETIME', false, null, '报告时间（HIS reportTime）'),
        f('due_time', 'DATETIME', true, null, '签收截止'),
        f('sign_off_time', 'DATETIME', true, null, ''),
        f('sign_off_by', 'VARCHAR(64)', true, null, ''),
        f('sign_off_name', 'VARCHAR(100)', true, null, ''),
        f('source_event', 'VARCHAR(64)', true, null, ''),
        f('payload', 'LONGTEXT', true, null, 'HIS 标准消息业务字段 JSON'),
        f('create_time', 'DATETIME', false, null, ''),
        f('create_by', 'VARCHAR(64)', false, null, ''),
        f('create_name', 'VARCHAR(100)', false, null, ''),
        f('update_time', 'DATETIME', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['critical_id 唯一幂等；kind=LAB 检验 / EXAM 检查。', 'status=-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废；签收只写本地 sign_off_*。', 'ward_code / cure_no 是报告时快照；payload 保留标准 IntegrationMessage 中的业务字段。'],
    })

  /* ---- 床旁执行（lmn_bedside_） ---- */
  const lmnBedsideFlowStep = t('lmn_bedside_flow_step', {
      comment: '床旁流程步骤配置（全院唯一流程）',
      use: '床旁流程步骤配置（全院唯一一套）；category 为七类标准类别，按 sort_no 线性推进；action 为开放标准动作，配置动作与实际出站分离。',
      pk: ['id'],
      uk: ['uk_bedside_flow_step (category,flow_version,action)'],
      ck: ['CHECK (step_type IN (\'EXEC\',\'TOUR\',\'RECORD\'))', 'CHECK (is_entry IN (0, 1))', 'CHECK (required IN (0, 1))', 'CHECK (enabled IN (0, 1))', 'CHECK (his_writeback IN (0, 1))'],
      fk: null,
      idx: ['idx_bedside_flow_step_order (category,flow_version,sort_no)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, ''),
        f('category', 'VARCHAR(32)', false, null, 'MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN'),
        f('flow_version', 'INT', false, '1', '流程版本；建单时冻结'),
        f('action', 'VARCHAR(128)', false, null, '护理步骤码，即标准出站 action'),
        f('action_name', 'VARCHAR(64)', false, null, ''),
        f('step_type', 'VARCHAR(16)', false, null, 'EXEC 执行 / TOUR 巡视 / RECORD 文书'),
        f('is_entry', 'TINYINT', false, '0', '1=独立入口：不参与主链推进，由页面按钮单独触发'),
        f('sort_no', 'INT', false, null, ''),
        f('required', 'TINYINT', false, '0', '1=核心步骤标记（仅标识，不限制停用/删除）'),
        f('enabled', 'TINYINT', false, '1', '0=从链上移除（在途作业自动跳步）'),
        f('scan_json', 'TEXT', true, null, '扫码步骤 JSON 数组'),
        f('ui_options', 'TEXT', true, null, 'JSON：requireSecondCheck/intervalMinutes/enforceInterval/sheetCode/resultStep/extractJsonata/promptRates'),
        f('his_writeback', 'TINYINT', false, '0', '1=执行前必须取得 HIS 明确 ACK'),
        f('name', 'VARCHAR(64)', true, null, ''),
        f('remark', 'VARCHAR(255)', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(64)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(64)', true, null, '')
      ],
      notes: ['category：MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN；UNIQUE(category, flow_version, action)。', '流程配置无 ward_code：全院只有一套流程；病区编码只用于双人核对与数据权限。', 'step_type：EXEC / TOUR（intervalMinutes + enforceInterval 满时长闸门）/ RECORD（仅此类型可配 sheetCode，打开并归档文书）；is_entry=1 为独立入口，不推进主链。', 'his_writeback 是该步骤唯一的回写开关（无流程级总阀）：1=执行前必须取得 HIS 明确 ACK；0=只记 LOCAL；ACK-first 失败不落事件、不推进指针。', 'ui_options JSON：requireSecondCheck / intervalMinutes / enforceInterval / sheetCode / resultStep / extractJsonata / promptRates；scan_json 与 TASK.* 同源 DSL。', '活配置：改排序或停用步骤立即影响在途作业，没有 phase_snapshot 快照；任何步骤都可停用、删除或改动作编码（编辑按行 id 原地更新，改码与既有动作冲突会被拒绝）。', '灌数：gradlew restoreBedsideFlowStep 或 restorePlatBaseline；平台端「数据维护 → 床旁流程」。'],
    })

  const lmnBedsideWork = t('lmn_bedside_work', {
      comment: '床旁作业',
      use: '床旁作业主表（口服/注射/输液/皮试/抽血/护理治疗）；只存 current_action 单指针，不进护理任务清单。',
      pk: ['id'],
      uk: ['uk_bedside_work_source (source_type,source_ref_id)'],
      ck: ['CHECK (status IN (-1, 1, 2, 3, 4))'],
      fk: null,
      idx: ['idx_bedside_work_ward (ward_code,status,plan_time)', 'idx_bedside_work_cure (cure_no,status)', 'idx_bedside_work_group (group_id,status)', 'idx_bedside_work_barcode (cure_no,barcode,status)', 'idx_bedside_work_due (status,due_time)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, ''),
        f('category', 'VARCHAR(32)', false, null, 'MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN'),
        f('flow_version', 'INT', false, '1', '建单时冻结的流程版本'),
        f('status', 'TINYINT', false, null, '-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废'),
        f('current_action', 'VARCHAR(128)', true, null, '当前待完成 action；空=已完成或未配置'),
        f('group_id', 'VARCHAR(64)', true, null, '可选批次；成组输液=comboId'),
        f('cure_no', 'VARCHAR(64)', false, null, ''),
        f('patient_id', 'VARCHAR(64)', false, null, ''),
        f('visit_id', 'VARCHAR(64)', true, null, ''),
        f('ward_code', 'VARCHAR(64)', true, null, ''),
        f('title', 'VARCHAR(200)', false, null, ''),
        f('barcode', 'VARCHAR(128)', true, null, ''),
        f('source_type', 'VARCHAR(32)', false, null, ''),
        f('source_ref_id', 'VARCHAR(128)', false, null, ''),
        f('payload', 'TEXT', true, null, ''),
        f('plan_time', 'DATETIME(3)', true, null, ''),
        f('due_time', 'DATETIME(3)', true, null, ''),
        f('started_at', 'DATETIME(3)', true, null, ''),
        f('ended_at', 'DATETIME(3)', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(64)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(64)', true, null, '')
      ],
      notes: ['status：-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废；逾期不改状态，按 due_time 在读路径计算（idx_bedside_work_due）。', 'category / flow_version 建单时写入；current_action 是当前待完成动作，步骤配置变更即时生效。', 'source_type + source_ref_id UNIQUE 幂等；输血独立 lmn_blood_*。', '统一执行入口 POST /api/bedside/works/{id}/steps/{action}；各 StepHandler 只承载类别语义差异。', '任意可编辑的最后一步完成即结束作业，不依赖固定 END/RESULT 节点；末步先保留 current_action，再以 status+current_action 条件 markDone，CAS 失败回滚为 409。', 'RECORD 步骤只认当前 step_type=RECORD 且 ui_options.sheetCode 匹配的文书；归档联动与作业推进同事务，重复或错步归档不推进。'],
    })

  const lmnBedsideEvent = t('lmn_bedside_event', {
      comment: '床旁执行事件与出站幂等',
      use: '执行时间轴 + 出站幂等箱；subject_key=BE-WORK:{workId}:{ACTION}。',
      pk: ['id'],
      uk: ['uk_bedside_event_subject (subject_key)'],
      ck: ['CHECK (outbound_status IN (\'SUCCESS\',\'LOCAL\'))'],
      fk: ['FOREIGN KEY (work_id) REFERENCES lmn_bedside_work (id) ON DELETE CASCADE'],
      idx: ['idx_bedside_event_work (work_id,event_at)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, ''),
        f('work_id', 'VARCHAR(32)', false, null, ''),
        f('category', 'VARCHAR(32)', false, null, ''),
        f('action', 'VARCHAR(128)', false, null, '标准出站 action'),
        f('action_name', 'VARCHAR(64)', false, null, ''),
        f('subject_key', 'VARCHAR(192)', false, null, 'BE-WORK:{workId}:{action}'),
        f('event_at', 'DATETIME(3)', false, null, ''),
        f('oper_emp_no', 'VARCHAR(64)', true, null, ''),
        f('oper_name', 'VARCHAR(64)', true, null, ''),
        f('other_emp_no', 'VARCHAR(64)', true, null, '复核人工号'),
        f('other_name', 'VARCHAR(64)', true, null, '复核人姓名'),
        f('payload_json', 'TEXT', true, null, '事件业务快照（滴速/文书抽数/皮试结果等）'),
        f('outbound_status', 'VARCHAR(16)', false, '\'SUCCESS\'', 'SUCCESS/LOCAL；HIS 未 ACK 不落事件'),
        f('request_id', 'VARCHAR(255)', false, null, '出站幂等号'),
        f('his_ack', 'LONGTEXT', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(64)', true, null, '')
      ],
      notes: ['FK work_id → lmn_bedside_work ON DELETE CASCADE；UNIQUE(subject_key)。', 'outbound_status 只有 SUCCESS/LOCAL；request_id=BE-WORK:{workId}:{ACTION}，HIS 未 ACK 时不落事件。', 'EXEC 步骤 HIS 失败阻断本地推进；重新提交原动作并复用同一 requestId。', '双人核对真校验写 oper_*/other_*；staff.* 扫码项不参与自校验。'],
    })

  /* ---- 输血执行（lmn_blood_） ---- */
  const lmnBloodTransfusion = t('lmn_blood_transfusion', {
      comment: '输血执行病例（护理视角，一次输血过程）',
      use: '输血执行病例（护理视角，一次输血过程）；HIS 发血/申请单号只读快照。',
      pk: ['id'],
      uk: ['uk_blood_transfusion_no (transfusion_no)'],
      ck: ['CHECK (status IN (\'ISSUED\',\'RECEIVED\',\'INFUSING\',\'ENDED\',\'COMPLETED\',\'REACTION\',\'CANCELLED\',\'VOIDED\'))', 'CHECK (category = \'BLOOD\')', 'CHECK (reaction_flag IN (0, 1))'],
      fk: null,
      idx: ['idx_blood_transfusion_cure (cure_no,status)', 'idx_blood_transfusion_ward (ward_code,status)', 'idx_blood_transfusion_request (request_no)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, '本地主键'),
        f('transfusion_no', 'VARCHAR(64)', false, null, '输血病例号'),
        f('request_no', 'VARCHAR(64)', true, null, 'HIS 用血申请单号（只读，不维护申请）'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('patient_id', 'VARCHAR(64)', false, null, '病人主索引'),
        f('visit_id', 'VARCHAR(64)', true, null, '就诊 ID'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区编码'),
        f('bed_no', 'VARCHAR(32)', true, null, '床号快照'),
        f('patient_name', 'VARCHAR(100)', true, null, '姓名快照'),
        f('sex', 'VARCHAR(8)', true, null, '性别快照'),
        f('age_text', 'VARCHAR(32)', true, null, '年龄快照'),
        f('product_summary', 'VARCHAR(200)', true, null, '本次输血成分摘要'),
        f('total_volume', 'VARCHAR(64)', true, null, '本次输血总量描述'),
        f('status', 'VARCHAR(16)', false, null, 'ISSUED/RECEIVED/INFUSING/ENDED/COMPLETED/REACTION/CANCELLED/VOIDED'),
        f('category', 'VARCHAR(32)', false, '\'BLOOD\'', '输血通信类别，固定 BLOOD'),
        f('flow_version', 'INT', false, '1', '建单时流程版本'),
        f('started_at', 'DATETIME(3)', true, null, '本次输血开始时间'),
        f('ended_at', 'DATETIME(3)', true, null, '本次输血结束时间'),
        f('reaction_flag', 'TINYINT', false, '0', '1=发生输血反应'),
        f('source', 'VARCHAR(16)', false, '\'HIS\'', 'HIS/MANUAL'),
        f('ext_json', 'LONGTEXT', true, null, '扩展 JSON'),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(100)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['status：ISSUED/RECEIVED/INFUSING/ENDED/COMPLETED/REACTION/CANCELLED/VOIDED；reaction_flag 标记输血反应。', 'UNIQUE(transfusion_no)；category 默认 BLOOD、flow_version 建单时写入。', '不维护 HIS 用血申请：request_no 仅作只读快照。'],
    })

  const lmnBloodBag = t('lmn_blood_bag', {
      comment: '输血血袋执行',
      use: '血袋执行主表；status + current_action 单指针驱动流程；一病例多袋。',
      pk: ['id'],
      uk: ['uk_blood_bag_case_no (transfusion_id,bag_no)'],
      ck: ['CHECK (status IN (-1, 1, 2, 3))'],
      fk: ['FOREIGN KEY (transfusion_id) REFERENCES lmn_blood_transfusion (id) ON DELETE CASCADE'],
      idx: ['idx_blood_bag_no (bag_no)', 'idx_blood_bag_case_status (transfusion_id,status)', 'idx_blood_bag_ward_status (status,issue_time)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, '本地主键'),
        f('transfusion_id', 'VARCHAR(32)', false, null, '所属输血病例'),
        f('bag_no', 'VARCHAR(128)', false, null, '血袋号'),
        f('donation_code', 'VARCHAR(64)', true, null, '献血码'),
        f('request_no', 'VARCHAR(64)', true, null, '用血申请单号快照'),
        f('issue_no', 'VARCHAR(64)', true, null, '发血单号/发血业务键'),
        f('out_store_no', 'VARCHAR(64)', true, null, '出库单号'),
        f('product_code', 'VARCHAR(64)', true, null, '血液成分编码'),
        f('product_name', 'VARCHAR(200)', false, null, '血液成分名称'),
        f('abo', 'VARCHAR(8)', true, null, '血袋 ABO'),
        f('rh', 'VARCHAR(8)', true, null, '血袋 Rh'),
        f('volume_text', 'VARCHAR(32)', true, null, '血量描述'),
        f('expire_at', 'DATETIME', true, null, '有效期'),
        f('crossmatch_result', 'VARCHAR(64)', true, null, '配血结论快照'),
        f('receptor_abo', 'VARCHAR(8)', true, null, '受血者 ABO'),
        f('receptor_rh', 'VARCHAR(8)', true, null, '受血者 Rh'),
        f('status', 'TINYINT', false, null, '结论码(WorkStatus)：-1 未走完 / 1 末步完成 / 2 未执行取消 / 3 执行中作废；走到哪一步由 received_at/started_at/ended_at/returned_at 推导'),
        f('current_action', 'VARCHAR(128)', true, null, '当前待完成的动态流程动作'),
        f('plan_time', 'DATETIME(3)', true, null, 'HIS 下发输血任务携带的计划输血时间'),
        f('issue_time', 'DATETIME(3)', true, null, '发血时间'),
        f('received_at', 'DATETIME(3)', true, null, '核收时间'),
        f('started_at', 'DATETIME(3)', true, null, '开始输注时间'),
        f('ended_at', 'DATETIME(3)', true, null, '结束输注时间'),
        f('returned_at', 'DATETIME(3)', true, null, '回收时间'),
        f('ext_json', 'LONGTEXT', true, null, '扩展 JSON'),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(100)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['UNIQUE(transfusion_id, bag_no)；FK transfusion_id → lmn_blood_transfusion CASCADE。', 'current_action 指向当前待完成动作；流程为活配置，停用节点自动跳步。', 'started_at / ended_at 作为 TOUR 巡视时长卡点基准（END 前用开始、END 后用结束）。', 'status=CANCELLED/VOIDED/已完成(1) 时自定义 EXEC/TOUR 步骤一律 409 且不出站；RETURNED 不拦（回收后仍要执行 DESTROY）。DESTROY 不是状态：完成只把 status 置 1，环节仍为 RETURNED。', 'markStarted/markEnded/markReturned/advanceAction 均带状态与 current_action 条件，命中 0 行 → 409；迟到 ACK 不能回写旧指针。无 markObserving 独立阶段。', '末步无下一步时，同一条 status + current_action 条件 UPDATE 将 current_action 置空并写结论 1，不要求必须存在名为 END 的步骤。'],
    })

  const lmnBloodCheck = t('lmn_blood_check', {
      comment: '输血核对（核收/床旁双人核对）',
      use: '输血核对（核收 / 退血 / 床旁双人核对）；按 bag_id + check_type 唯一。',
      pk: ['id'],
      uk: ['uk_blood_check_bag_type (bag_id,check_type)'],
      ck: ['KEY idx_blood_check_ward (ward_code, status, plan_time)', 'KEY idx_blood_check_cure (cure_no, status)', 'KEY idx_blood_check_case (transfusion_id, check_type, status)', 'FOREIGN KEY (transfusion_id) REFERENCES lmn_blood_transfusion (id) ON DELETE CASCADE', 'FOREIGN KEY (bag_id) REFERENCES lmn_blood_bag (id) ON DELETE CASCADE', 'CHECK (check_type IN (\'ISSUE\',\'BEDSIDE\'))', 'CHECK (status IN (-1, 1, 2, 5))'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'VARCHAR(32)', false, null, '本地主键'),
        f('transfusion_id', 'VARCHAR(32)', false, null, '所属输血病例'),
        f('bag_id', 'VARCHAR(32)', false, null, '所属血袋'),
        f('check_type', 'VARCHAR(16)', false, null, 'ISSUE 核收 / BEDSIDE 床旁双人核对'),
        f('status', 'TINYINT', false, null, '结论码(WorkStatus)：-1 待核对 / 1 已核对 / 5 未通过(可重做) / 2 已取消'),
        f('cure_no', 'VARCHAR(64)', false, null, ''),
        f('patient_id', 'VARCHAR(64)', false, null, ''),
        f('visit_id', 'VARCHAR(64)', true, null, ''),
        f('ward_code', 'VARCHAR(64)', true, null, ''),
        f('title', 'VARCHAR(200)', false, null, ''),
        f('barcode', 'VARCHAR(128)', true, null, '血袋条码'),
        f('issue_no', 'VARCHAR(64)', true, null, '发血业务键'),
        f('check_by', 'VARCHAR(64)', true, null, '核对人工号'),
        f('check_name', 'VARCHAR(100)', true, null, '核对人姓名'),
        f('other_by', 'VARCHAR(64)', true, null, '复核人工号'),
        f('other_name', 'VARCHAR(100)', true, null, '复核人姓名'),
        f('check_time', 'DATETIME(3)', true, null, '核对完成时间'),
        f('result', 'VARCHAR(16)', true, null, 'PASS/FAIL'),
        f('remark', 'VARCHAR(500)', true, null, ''),
        f('proof_json', 'LONGTEXT', true, null, '扫码/核对明细快照'),
        f('plan_time', 'DATETIME(3)', true, null, ''),
        f('due_time', 'DATETIME(3)', true, null, ''),
        f('ended_at', 'DATETIME(3)', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(100)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['check_type：BEDSIDE 床旁双人核对 / ISSUE 核收核对等；双人核对校验复核人≠操作人、在职、本病区。', 'FK transfusion_id / bag_id → 病例 / 血袋 CASCADE。'],
    })

  const lmnBloodEvent = t('lmn_blood_event', {
      comment: 'BLOOD 输血执行事件与出站幂等',
      use: '输血执行事件与出站幂等；时间轴 + 标准 ACK 留痕；无独立重试流水。',
      pk: ['id'],
      uk: ['uk_blood_event_subject (subject_key)'],
      ck: ['CHECK (category = \'BLOOD\')', 'CHECK (outbound_status IN (\'SUCCESS\',\'LOCAL\'))'],
      fk: ['FOREIGN KEY (transfusion_id) REFERENCES lmn_blood_transfusion (id) ON DELETE CASCADE'],
      idx: ['idx_blood_event_case (transfusion_id,event_at)', 'idx_blood_event_bag (bag_id,event_at)', 'idx_blood_event_bag_action (bag_id,action)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, '本地主键'),
        f('transfusion_id', 'VARCHAR(32)', false, null, '所属输血病例'),
        f('bag_id', 'VARCHAR(32)', true, null, '血袋级事件必填；病例级事件可空'),
        f('subject_key', 'VARCHAR(200)', false, null, 'BE-BAG:{bagId}:{action} 或 BE-CASE:{transfusionId}:{action}'),
        f('category', 'VARCHAR(64)', false, null, '标准出站类别，固定 BLOOD'),
        f('action', 'VARCHAR(128)', false, null, '护理动态流程动作，支持医院自定义扩展'),
        f('action_name', 'VARCHAR(64)', false, null, '动作显示名称'),
        f('event_at', 'DATETIME(3)', false, null, ''),
        f('oper_emp_no', 'VARCHAR(64)', true, null, ''),
        f('oper_name', 'VARCHAR(100)', true, null, ''),
        f('other_emp_no', 'VARCHAR(64)', true, null, ''),
        f('other_name', 'VARCHAR(100)', true, null, ''),
        f('payload_json', 'LONGTEXT', true, null, '事件业务快照（体征/核对/回收等）'),
        f('outbound_status', 'VARCHAR(16)', false, '\'LOCAL\'', 'SUCCESS=HIS 已确认；LOCAL=未出站；HIS 未 ACK 不落事件'),
        f('request_id', 'VARCHAR(200)', false, null, '出站幂等号，与 subject_key 同值'),
        f('his_ack', 'LONGTEXT', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['UNIQUE(subject_key)=BE-BAG:{bagId}:{ACTION}；FK transfusion_id CASCADE。', 'outbound_status 只有 SUCCESS/LOCAL；HIS 非 ACK 时不落事件、不推进，操作人重新提交原动作。', 'action 为流程/医院自定义步骤；adapter 负责映射厂家事件码，护理库不存厂家编码。', '输血反应事件按 bag_id + action 幂等；已有反应事件时重复提交返回 409，不再次出站或归档。'],
    })

  const lmnBloodFlowStep = t('lmn_blood_flow_step', {
      comment: '输血流程步骤配置（全院唯一流程）',
      use: '输血流程步骤配置（全院唯一一套）；category=BLOOD，action 即出站动作，is_entry 标记独立入口。',
      pk: ['id'],
      uk: ['uk_blood_flow_step (category,flow_version,action)'],
      ck: ['CHECK (category = \'BLOOD\')', 'CHECK (step_type IN (\'EXEC\',\'TOUR\',\'RECORD\'))', 'CHECK (is_entry IN (0, 1))', 'CHECK (required IN (0, 1))', 'CHECK (enabled IN (0, 1))', 'CHECK (his_writeback IN (0, 1))'],
      fk: null,
      idx: ['idx_blood_flow_step_order (category,flow_version,sort_no)'],
      fields: [
        f('id', 'VARCHAR(32)', false, null, ''),
        f('category', 'VARCHAR(32)', false, '\'BLOOD\'', '输血流程类别，固定 BLOOD'),
        f('flow_version', 'INT', false, '1', ''),
        f('action', 'VARCHAR(128)', false, null, '动态动作码，支持医院自定义扩展'),
        f('action_name', 'VARCHAR(64)', false, null, '动作显示名称'),
        f('step_type', 'VARCHAR(16)', false, null, 'EXEC 执行 / TOUR 巡视 / RECORD 文书；按 sort_no 线性推进'),
        f('is_entry', 'TINYINT', false, '0', '1=独立入口：不参与主链推进；仅允许 RECORD 且必须配置 sheetCode，由文书归档触发'),
        f('sort_no', 'INT', false, null, ''),
        f('required', 'TINYINT', false, '0', '保留字段（历史），当前不参与流程判定'),
        f('enabled', 'TINYINT', false, '1', ''),
        f('his_writeback', 'TINYINT', false, '0', '1=执行前必须取得 HIS 明确 ACK；0=仅记 LOCAL'),
        f('scan_json', 'LONGTEXT', true, null, '扫码步骤 JSON 数组'),
        f('ui_options', 'LONGTEXT', true, null, 'UI 选项 JSON：requireSecondCheck / intervalMinutes / enforceInterval / sheetCode'),
        f('name', 'VARCHAR(64)', true, null, ''),
        f('remark', 'VARCHAR(255)', true, null, ''),
        f('create_time', 'DATETIME(3)', false, null, ''),
        f('create_by', 'VARCHAR(64)', true, null, ''),
        f('create_name', 'VARCHAR(100)', true, null, ''),
        f('update_time', 'DATETIME(3)', true, null, ''),
        f('update_by', 'VARCHAR(64)', true, null, ''),
        f('update_name', 'VARCHAR(100)', true, null, '')
      ],
      notes: ['UNIQUE(category, flow_version, action)；无 ward_code，全院唯一流程；所有步骤均可停用、删除或改动作编码，没有受保护核心节点。', '默认线性主链 RECEIVE → PRE_ASSESS → START → TOUR → OBSERVE → VITAL → END → POST_OBSERVE → POST_ASSESS → RECYCLE → DESTROY → RECORD；is_entry=1 的步骤（如 REACTION）不参与推进，且入口必须是 RECORD 并配 sheetCode（保存校验）。', 'ui_options：requireSecondCheck / intervalMinutes / enforceInterval / sheetCode / availableStages / extractJsonata。', 'his_writeback 是该步骤唯一的回写开关（无流程级总阀）：1=执行前必须取得 HIS 明确 ACK，0=只记 LOCAL；ACK 前零写入。', '灌数：restore/lmn_blood_flow_step.sql（进平台基线）；gradlew seedBloodFlowRecordSteps 可补文书节点。'],
    })

  /* ---- 手术台账（lmn_surgery） ---- */
  const lmnSurgery = t('lmn_surgery', {
      comment: '手术安排台账；一台手术一行',
      use: '手术安排台账：一台手术一行；HIS SURGERY_SCHEDULED / SURGERY_INFO_UPDATED 幂等写入，取消/完成只改状态不删行；术前动作由规则 PRE_OP_CARE 护理包派生（不再建可执行任务投影），另同步一条 his_surgery_notice 纯告知任务（source_type=SURGERY、status=6）；交班手术重点读本表。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (-1, 1, 2))'],
      fk: null,
      idx: ['uk_lmn_surgery_his (cure_no,his_surgery_id)', 'idx_lmn_surgery_visit (visit_id,scheduled_time)', 'idx_lmn_surgery_status (status,scheduled_time)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('his_surgery_id', 'VARCHAR(64)', false, null, 'HIS 手术安排号'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('patient_id', 'VARCHAR(64)', false, null, '病人主索引'),
        f('visit_id', 'BIGINT', true, null, 'lmn_visit.id；床号等就诊信息按此关联，不在本表冗余'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区编码快照（按病区统计手术用）'),
        f('surgery_name', 'VARCHAR(200)', false, null, '手术名称'),
        f('surgery_code', 'VARCHAR(64)', true, null, 'HIS 手术编码（报文暂未推，预留）'),
        f('surgery_level', 'VARCHAR(32)', true, null, '手术等级（报文暂未推，预留）'),
        f('scheduled_time', 'DATETIME', true, null, '排期时间（HIS scheduledTime）'),
        f('actual_start_time', 'DATETIME', true, null, '实际开始时间（HIS 报手术中时写入，只补不清；「手术中」看这个）'),
        f('actual_end_time', 'DATETIME', true, null, '实际结束时间（HIS 报完成时写入，只补不清）'),
        f('or_name', 'VARCHAR(100)', true, null, '手术室'),
        f('surgeon_name', 'VARCHAR(100)', true, null, '主刀医生'),
        f('anesthesia_type', 'VARCHAR(64)', true, null, '麻醉方式（报文暂未推，预留）'),
        f('incision_grade', 'VARCHAR(32)', true, null, '切口等级（报文暂未推，预留）'),
        f('pre_op_prep', 'VARCHAR(500)', true, null, '术前准备要求（HIS preOpPrep）'),
        f('status', 'TINYINT', false, '-1', '结论码(WorkStatus)：-1 未结束（已排期/手术中）/ 1 已完成 / 2 已取消；手术中看 actual_start_time'),
        f('status_reason', 'VARCHAR(255)', true, null, '取消或终止原因'),
        f('source_event', 'VARCHAR(64)', false, '\'INTEGRATION\'', '来源事件码'),
        f('last_payload', 'LONGTEXT', true, null, '最近一次原始报文 JSON；入站流水 30 天清理后仍可追溯'),
        f('first_received_at', 'DATETIME', false, null, '首次接收时间'),
        f('last_received_at', 'DATETIME', false, null, '最后接收时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', true, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', true, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(cure_no, his_surgery_id)：同一就诊内手术号唯一，跨就诊互不影响。', 'status：SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED；归一在应用层 SurgeryStatuses，DDL 不设 CHECK（可扩展）。', '体温单手术日/术后日数由 usp_temp_sheet_week 从本表取最早未取消手术排期日。', 'last_payload 留最近原始报文；入站流水 30 天清理后仍可追溯。'],
    })

  /* ---- 体温单与出入量（lmn_vital_） ---- */
  const lmnVitalSignItem = t('lmn_vital_sign_item', {
      comment: '体温单时点体征配置',
      use: '体温单体征项配置：图内 CHART 固定项与扩充 EXTRA；启用/单位/上下限/排序。',
      pk: ['id'],
      uk: ['uk_lmn_vital_sign_item_code (code)'],
      ck: ['CHECK (kind IN (\'CHART\', \'EXTRA\'))', 'CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_vital_sign_item_sort (enabled,sort_order,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('code', 'VARCHAR(64)', false, null, '写入 lmn_vital_item.item_code'),
        f('name', 'VARCHAR(100)', false, null, '侧栏标签'),
        f('kind', 'VARCHAR(16)', false, null, 'CHART|EXTRA'),
        f('unit', 'VARCHAR(32)', true, null, '展示单位'),
        f('value_min', 'DECIMAL(12, 4)', true, null, '最小值；空=不校下界'),
        f('value_max', 'DECIMAL(12, 4)', true, null, '最大值；空=不校上界'),
        f('sort_order', 'INT', false, '0', '排序，小在前'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['code 写入 lmn_vital_item.item_code；kind=CHART|EXTRA；UNIQUE(code)。', 'CHART 仅 temp/pulse/hr/resp/bp/pain，保存时 6 项必须齐全（可停用）；EXTRA 不可占用保留码。', '维护页 PUT /api/vital-sign-items 全量替换（plat:access）；扩充项只录表不进曲线。'],
    })

  const lmnVitalDayItem = t('lmn_vital_day_item', {
      comment: '体温单日项目配置',
      use: '体温单日项目配置（底栏槽 / 文书 mapping）；唯一真相。',
      pk: ['id'],
      uk: ['uk_lmn_vital_day_item_code (code)'],
      ck: ['CHECK (widget IN (\'NUMBER\', \'TEXT\', \'SUGGEST\'))', 'CHECK (source IN (\'HAND\', \'IO_SHEET\', \'ALLERGY\'))', 'CHECK (span IN (\'HALF\', \'FULL\'))', 'CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_vital_day_item_sort (enabled,sort_order,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '本地主键'),
        f('code', 'VARCHAR(64)', false, null, '写入 lmn_vital_item.item_code，可配置'),
        f('name', 'VARCHAR(100)', false, null, '侧栏标签'),
        f('widget', 'VARCHAR(32)', false, null, 'NUMBER|TEXT|SUGGEST'),
        f('source', 'VARCHAR(32)', false, null, 'HAND|IO_SHEET|ALLERGY'),
        f('chart_key', 'VARCHAR(64)', true, null, '体温单底栏槽：intake|output|urine|stool|drainage|height|weight|allergy；空=不进标准底栏'),
        f('mapping', 'VARCHAR(64)', true, null, '可选保留键；IO_SHEET 拉数主路径为 EXTRACT.IO_LINE'),
        f('unit', 'VARCHAR(32)', true, null, 'NUMBER 展示单位'),
        f('value_min', 'DECIMAL(12, 4)', true, null, 'NUMBER 最小值；空=不校下界'),
        f('value_max', 'DECIMAL(12, 4)', true, null, 'NUMBER 最大值；空=不校上界'),
        f('span', 'VARCHAR(16)', false, '\'HALF\'', 'HALF 半行 / FULL 整行'),
        f('sort_order', 'INT', false, '0', '排序，小在前'),
        f('enabled', 'TINYINT', false, '1', '1 启用 / 0 停用'),
        f('suggest_options', 'VARCHAR(2000)', true, null, 'SUGGEST 选项 JSON 字符串数组'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['code 写入 lmn_vital_item.item_code；chart_key 进标准底栏；mapping 对齐 SHEET_MAPPING。', '缺省行随 createSheetTables / 种子灌入当前 DDL，禁止启动 Ensure 补丁。'],
    })

  const lmnVitalItem = t('lmn_vital_item', {
      comment: '体温单项明细（归属/时点见 lmn_vital_record）',
      use: '体征/出入量时点明细；item_code 区分体温脉搏等与入出量；按 cure_no + record_time 查询。',
      pk: ['id'],
      uk: ['uk_lmn_vital_item_group_code (group_id,item_code)'],
      ck: null,
      fk: null,
      idx: null,
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('group_id', 'CHAR(32)', false, null, '关联 lmn_vital_record.group_id'),
        f('item_code', 'VARCHAR(64)', false, null, '指标码：temp/pulse/hr/resp/bp/pain/urine 等（程序约定）'),
        f('value', 'VARCHAR(64)', true, null, '主值'),
        f('value1', 'VARCHAR(64)', true, null, '体征值 1'),
        f('value2', 'VARCHAR(64)', true, null, '体征值 2'),
        f('value3', 'VARCHAR(64)', true, null, '体征值 3'),
        f('value4', 'VARCHAR(64)', true, null, '体征值 4'),
        f('remark', 'VARCHAR(500)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['visit_id / cure_no / patient_id 软关联就诊与病人，无 FK。', '出入量独立模块已下线；入出量可走文书 IO_RECORD 或本表历史 item。', '每次保存先删同逻辑记录旧项再写新项；项表只保留当前版，不做历史。'],
    })

  const lmnVitalRecord = t('lmn_vital_record', {
      comment: '体温单保存记录（总表）',
      use: '体温单保存记录（总表）：一个逻辑记录（同一时点 / 同一天）一条，存当前版 items_json 与 CA 签名预留位；与项表按 group_id 软关联。',
      pk: ['id'],
      uk: ['uk_lmn_vital_record_group (group_id)', 'uk_lmn_vital_record_key (cure_no,record_kind,record_time)'],
      ck: ['CHECK (record_kind IN (\'SLOT\', \'DAY\'))'],
      fk: null,
      idx: ['idx_vital_record_cure_time (cure_no,record_time)', 'idx_vital_record_visit_time (visit_id,record_time)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('group_id', 'CHAR(32)', false, null, '与 lmn_vital_item.group_id 一致'),
        f('visit_id', 'BIGINT', false, null, '就诊 ID'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('patient_id', 'VARCHAR(64)', false, null, '患者主索引'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区编码'),
        f('record_kind', 'VARCHAR(16)', false, null, 'SLOT 时点体征 / DAY 日项目'),
        f('record_time', 'DATETIME', false, null, '时点（DAY 取当日 00:00）'),
        f('record_date', 'DATE', true, null, '日项目日期；SLOT 为空'),
        f('entry_mode', 'VARCHAR(16)', true, null, '录入模式：ROUTINE|FREE|H24；DAY 为空'),
        f('items_json', 'LONGTEXT', false, null, '当前版项快照（JSON）'),
        f('ca_sign_json', 'LONGTEXT', true, null, '第三方 CA 签名结果（未接入为空）'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(group_id)；UNIQUE(cure_no, record_kind, record_time) 保证同一时点/同一天只有一条总表。', 'record_kind=SLOT 时点体征 / DAY 日项目；items_json 为当前版项快照，每次保存覆盖更新。', 'ca_sign_json 为第三方 CA 签名结果预留位（未接入时为空）；本期不实现签名逻辑。', '总表与项表按 group_id 软关联，不新增 record_id，兼容现有周视图存储过程。'],
    })

  /* ---- UI 布局（lmn_ui_layout） ---- */
  const lmnUiLayout = t('lmn_ui_layout', {
      comment: '通用 UI 布局 JSON（按 layout_type 区分）',
      use: '通用 UI 布局 JSON；layout_type 区分类别（BED_CARD 床卡等）；GLOBAL 全院默认，WARD 病区覆盖。',
      pk: ['id'],
      uk: ['uk_lmn_ui_layout (layout_type,scope,ward_code,code)'],
      ck: null,
      fk: null,
      idx: null,
      fields: [
        f('id', 'CHAR(32)', false, null, '主键'),
        f('layout_type', 'VARCHAR(32)', false, null, 'BED_CARD / DASH_APP / QC_HOME 等'),
        f('code', 'VARCHAR(64)', false, '\'DEFAULT\'', '同 scope 下布局编码'),
        f('scope', 'VARCHAR(16)', false, null, 'GLOBAL/WARD'),
        f('ward_code', 'VARCHAR(64)', false, '\'\'', 'GLOBAL 时空串'),
        f('name', 'VARCHAR(100)', true, null, '布局名称'),
        f('is_default', 'TINYINT', false, '0', '1 默认选中 / 0 否'),
        f('layout_json', 'LONGTEXT', false, null, '布局定义 JSON'),
        f('version', 'INT', false, '1', '布局版本号'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(layout_type, scope, ward_code)；GLOBAL 的 ward_code 存空串。', '读：有 WARD 用病区，否则 GLOBAL；都无则前端程序内置。'],
    })

  /* ---- HIS 镜像（his_） ---- */
  const lmnHisInboundLog = t('lmn_his_inbound_log', {
      comment: 'HIS 标准入站流水（报文审计与幂等）；夜间按 received_at 清理',
      use: '入站报文审计与幂等；夜间按 received_at 清理。',
      pk: ['id'],
      uk: ['uk_lmn_his_inbound_log (message_id)'],
      ck: null,
      fk: null,
      idx: ['idx_lmn_his_inbound_log_code (category,action,received_at)', 'idx_lmn_his_inbound_log_received (received_at)'],
      fields: [
        f('id', 'BIGINT', false, null, '主键'),
        f('message_id', 'VARCHAR(128)', false, null, '标准 IntegrationMessage.messageId，消息幂等键'),
        f('direction', 'VARCHAR(16)', false, null, '消息方向，入站只接收 IN'),
        f('message_kind', 'VARCHAR(16)', false, null, 'EVENT/COMMAND'),
        f('category', 'VARCHAR(64)', false, null, '标准 category'),
        f('action', 'VARCHAR(128)', false, null, '标准 action'),
        f('contract_version', 'INT', false, null, '标准契约版本'),
        f('aggregate_type', 'VARCHAR(64)', false, null, '聚合类型'),
        f('aggregate_id', 'VARCHAR(128)', false, null, '聚合 ID'),
        f('subject_key', 'VARCHAR(128)', true, null, 'visitNo/patientId/aggregateId 病人定位键'),
        f('hospital_code', 'VARCHAR(64)', true, null, '医院编码'),
        f('request_id', 'VARCHAR(128)', true, null, 'HTTP 请求追踪，可空'),
        f('payload_json', 'LONGTEXT', true, null, '标准 IntegrationMessage JSON'),
        f('process_status', 'VARCHAR(32)', false, '\'RECEIVED\'', 'RECEIVED/APPLIED/RULE_ONLY/DUPLICATE/REJECTED/FAILED'),
        f('error_message', 'VARCHAR(500)', true, null, '失败短摘要（类名+message，非全量堆栈）'),
        f('received_at', 'DATETIME', false, null, '接收时间'),
        f('processed_at', 'DATETIME', true, null, '处理完成时间')
      ],
      notes: ['入站幂等与报文留存；夜间按 received_at 删除。'],
    })

  const lmnHisOutboundLog = t('lmn_his_outbound_log', {
      comment: '护理出站投递审计流水',
      use: '护理出站投递审计；幂等键为 request_id + category + action。',
      pk: ['id'],
      uk: ['uk_lmn_his_outbound_log (request_id,category,action)'],
      ck: null,
      fk: null,
      idx: ['idx_lmn_his_outbound_status (category,action,status,create_time)', 'idx_lmn_his_outbound_create (create_time)'],
      fields: [
        f('id', 'BIGINT', false, null, '主键'),
        f('request_id', 'VARCHAR(255)', false, null, '标准消息 messageId / 业务幂等键'),
        f('category', 'VARCHAR(64)', false, null, '标准 category'),
        f('action', 'VARCHAR(128)', false, null, '标准 action，允许医院自定义步骤'),
        f('path', 'VARCHAR(256)', true, null, 'adapter 实际调用的 HIS 路径'),
        f('status', 'VARCHAR(32)', false, null, 'PENDING/SUCCESS/DUPLICATE/FAILED/UNSUPPORTED'),
        f('request_json', 'LONGTEXT', true, null, '标准 IntegrationMessage JSON'),
        f('response_json', 'LONGTEXT', true, null, 'HIS 原始应答体'),
        f('error_msg', 'VARCHAR(500)', true, null, '错误短摘要'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('update_time', 'DATETIME', true, null, '最后更新时间')
      ],
      notes: ['UNIQUE(request_id, category, action)；status=PENDING/SUCCESS/DUPLICATE/FAILED/UNSUPPORTED。无 next_retry_at 或自动重试调度；失败后只允许重新提交原业务动作并复用原幂等键。'],
    })

  const hisOrder = t('his_order', {
      comment: 'HIS 医嘱',
      use: 'HIS 医嘱镜像；护理只读列表。饮食/护理级别不进本表（写就诊属性）。',
      pk: ['his_order_id'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_his_order_cure (cure_no,order_status)', 'idx_his_order_combo (cure_no,combo_id)', 'idx_his_order_recipe (recipe_id)', 'idx_his_order_apply (apply_no)', 'idx_his_order_visit (his_visit_id)', 'idx_his_order_review (cure_no,review_status,order_time)'],
      fields: [
        f('his_order_id', 'VARCHAR(64)', false, null, 'HIS 医嘱 ID'),
        f('combo_id', 'VARCHAR(64)', true, null, '成组给药（一组液体）；审嘱/配伍/展示按此成块'),
        f('combo_seq', 'INT', true, null, '组内顺序'),
        f('recipe_id', 'VARCHAR(64)', true, null, '处方号（发药/收费对照，可空）'),
        f('recipe_seq', 'VARCHAR(64)', true, null, '处方内流水，可空'),
        f('patient_id', 'VARCHAR(64)', true, null, '患者主索引'),
        f('his_visit_id', 'VARCHAR(64)', true, null, 'HIS 就诊号'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('order_class', 'VARCHAR(32)', false, null, 'DRUG/CARE/LAB/EXAM/...'),
        f('long_temp_flag', 'VARCHAR(8)', true, null, 'LONG/TEMP'),
        f('order_control', 'VARCHAR(8)', true, null, 'NW/SC/XO/DC/CA'),
        f('order_status', 'VARCHAR(32)', true, null, 'NEW/VERIFIED/STOPPED/...'),
        f('item_code', 'VARCHAR(64)', true, null, '项目编码'),
        f('item_name', 'VARCHAR(200)', true, null, '项目名称'),
        f('dose', 'VARCHAR(64)', true, null, '剂量'),
        f('dose_unit', 'VARCHAR(32)', true, null, '剂量单位'),
        f('freq_code', 'VARCHAR(32)', true, null, '频次编码'),
        f('freq_name', 'VARCHAR(64)', true, null, '频次名称'),
        f('route_code', 'VARCHAR(32)', true, null, '给药途径编码'),
        f('route_name', 'VARCHAR(64)', true, null, '给药途径名称'),
        f('start_time', 'DATETIME', true, null, '医嘱执行开始时间'),
        f('stop_time', 'DATETIME', true, null, '医嘱停止时间'),
        f('order_time', 'DATETIME', true, null, '开立时间'),
        f('verify_time', 'DATETIME', true, null, '核对时间'),
        f('doctor_id', 'VARCHAR(64)', true, null, '开立医生工号'),
        f('doctor_name', 'VARCHAR(100)', true, null, '开立医生姓名'),
        f('verify_nurse_id', 'VARCHAR(64)', true, null, '核对护士工号'),
        f('verify_nurse_name', 'VARCHAR(100)', true, null, '核对护士姓名'),
        f('apply_no', 'VARCHAR(64)', true, null, '检验/检查申请单号'),
        f('apply_status', 'VARCHAR(16)', true, null, '申请展示态（adapter归一）：APPLIED/SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED'),
        f('apply_status_raw', 'VARCHAR(16)', true, null, '申请状态原始码（HIRP012/003/011），供查阅'),
        f('specimen_type', 'VARCHAR(64)', true, null, '标本类型'),
        f('blood_component', 'VARCHAR(64)', true, null, '血液成分'),
        f('skin_test_required', 'TINYINT', true, '0', '是否需皮试：1 是 / 0 否'),
        f('skin_test_result', 'VARCHAR(32)', true, null, '皮试结果'),
        f('qty', 'DECIMAL(18,4)', true, null, '数量'),
        f('qty_unit', 'VARCHAR(32)', true, null, '数量单位'),
        f('remark', 'VARCHAR(500)', true, null, '备注'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('review_status', 'VARCHAR(16)', false, '\'PENDING\'', '护理审嘱：PENDING/APPROVED/REJECTED（非 HIS verify_*）'),
        f('review_time', 'DATETIME', true, null, '复核时间'),
        f('reviewer_id', 'VARCHAR(64)', true, null, '审嘱护士工号'),
        f('reviewer_name', 'VARCHAR(100)', true, null, '复核人姓名'),
        f('review_remark', 'VARCHAR(500)', true, null, '退回原因等'),
        f('review_outbound_request_id', 'VARCHAR(128)', true, null, '最近一次 ORDER_REVIEW 出站 request_id'),
        f('review_changed', 'TINYINT', false, '0', '已审后HIS改开立内容，需护士重审'),
        f('review_prior_item', 'VARCHAR(200)', true, null, '变更前项目名（知情：原A现B）'),
        f('pharm_review_status', 'VARCHAR(16)', true, null, '药师审方：PENDING/APPROVED/REJECTED；空=未推'),
        f('his_sync_time', 'DATETIME', true, null, 'HIS 同步时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['可带 skin_test_required / skin_test_result（HIS 镜像字段）。', '无独立执行计划镜像表：床旁类（含护理治疗两类）写 lmn_bedside_work，输血写 lmn_blood_*；危急值写 lmn_critical_value；HIS_TASK 写 lmn_nurse_task；手术安排写 lmn_surgery，由护理规则派生术前措施。'],
    })

  const hisLabReport = t('his_lab_report', {
      comment: '检验报告头',
      use: '检验报告头。',
      pk: ['report_id'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_his_lab_report_cure (cure_no)', 'idx_his_lab_report_apply (apply_no)'],
      fields: [
        f('report_id', 'VARCHAR(64)', false, null, '检验报告 ID'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('apply_no', 'VARCHAR(64)', true, null, '申请单号'),
        f('his_order_id', 'VARCHAR(64)', true, null, 'HIS 医嘱 ID'),
        f('report_time', 'DATETIME', true, null, '报告时间'),
        f('lab_doctor_id', 'VARCHAR(64)', true, null, '检验医生工号'),
        f('lab_doctor_name', 'VARCHAR(100)', true, null, '检验医生姓名'),
        f('source_system', 'VARCHAR(32)', true, null, 'LIS'),
        f('source_url', 'VARCHAR(1000)', true, null, '报告资源URL/PDF（院内域名，LI0046 sourceUrl），供预览不存图像'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  const hisLabResultItem = t('his_lab_result_item', {
      comment: '检验结果明细',
      use: '检验结果明细。',
      pk: ['id'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_his_lab_result_report (report_id)'],
      fields: [
        f('id', 'BIGINT', false, null, '主键'),
        f('report_id', 'VARCHAR(64)', false, null, '检验报告 ID'),
        f('item_code', 'VARCHAR(64)', true, null, '检验项编码'),
        f('item_name', 'VARCHAR(200)', true, null, '检验项名称'),
        f('result_value', 'VARCHAR(200)', true, null, '结果值'),
        f('result_unit', 'VARCHAR(32)', true, null, '结果单位'),
        f('ref_range', 'VARCHAR(64)', true, null, '参考范围'),
        f('abnormal_flag', 'VARCHAR(16)', true, null, '异常标志'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名')
      ],
      notes: null,
    })

  const hisExamReport = t('his_exam_report', {
      comment: '检查报告',
      use: '检查报告。',
      pk: ['report_id'],
      uk: null,
      ck: null,
      fk: null,
      idx: ['idx_his_exam_report_cure (cure_no)'],
      fields: [
        f('report_id', 'VARCHAR(64)', false, null, '检查报告 ID'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号'),
        f('apply_no', 'VARCHAR(64)', true, null, '申请单号'),
        f('exam_code', 'VARCHAR(64)', true, null, '检查项目编码'),
        f('exam_name', 'VARCHAR(200)', true, null, '检查项目名称'),
        f('findings', 'TEXT', true, null, '影像所见'),
        f('conclusion', 'TEXT', true, null, '检查结论'),
        f('report_time', 'DATETIME', true, null, '报告时间'),
        f('report_doctor_id', 'VARCHAR(64)', true, null, '报告医生工号'),
        f('report_doctor_name', 'VARCHAR(100)', true, null, '报告医生姓名'),
        f('source_system', 'VARCHAR(32)', true, null, 'PACS/RIS'),
        f('report_image_url', 'VARCHAR(1000)', true, null, '报告图像位置URL（院内域名，CI0064 reportImageUrl），供预览不存图像'),
        f('image_no', 'VARCHAR(64)', true, null, '影像唯一号（CI0064 imageNo）'),
        f('ext_properties', 'LONGTEXT', true, null, '扩展属性 JSON'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: null,
    })

  /* ---- 上传资源（lmn_upload_） ---- */
  const lmnUploadResource = t('lmn_upload_resource', {
      comment: '通用上传资源元数据；文件落盘，按 category 区分模块',
      use: '通用上传元数据；文件落盘 nursing.upload.dir，按 category 区分模块。',
      pk: ['id'],
      uk: ['uk_upload_url (url)'],
      ck: null,
      fk: null,
      idx: ['idx_upload_category_time (category,create_time)', 'idx_upload_category_ward (category,ward_code)'],
      fields: [
        f('id', 'CHAR(32)', false, null, '时间有序 UUID'),
        f('category', 'VARCHAR(32)', false, null, '类别：USER_AVATAR / DASH_EDU 等'),
        f('file_name', 'VARCHAR(255)', false, null, '原始文件名'),
        f('content_type', 'VARCHAR(128)', false, null, 'MIME，如 image/jpeg、video/mp4'),
        f('size_bytes', 'BIGINT', false, null, '字节数'),
        f('storage_path', 'VARCHAR(512)', false, null, '相对 nursing.upload.dir 的路径'),
        f('url', 'VARCHAR(512)', false, null, '对外访问路径，如 /uploads/yyyyMMdd/文件名'),
        f('ward_code', 'VARCHAR(64)', true, null, '可选病区编码；大屏宣教等可按病区过滤'),
        f('sha256', 'CHAR(64)', true, null, '可选内容摘要'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名')
      ],
      notes: ['category 如 USER_AVATAR / DASH_EDU；url 对外唯一。', 'ward_code 可选，大屏宣教等按病区过滤。'],
    })

  /* ---- 护理质控（lmn_qc_） ---- */
  const lmnQcAdverseEvent = t('lmn_qc_adverse_event', {
      comment: '护理不良事件（质控台账，非病历）',
      use: '不良事件台账（非病历）；立案来自护理 AE_* 归档 createAdverse。',
      pk: ['id'],
      uk: ['uk_lmn_qc_adverse_event_no (event_no)', 'uk_lmn_qc_adverse_event_source (source_record_id)'],
      ck: ['CHECK (CHAR_LENGTH(TRIM(event_type)) > 0)', 'CHECK (severity IN (\'I\', \'II\', \'III\', \'IV\'))', 'CHECK (occurrence_kind IN (\'HAPPENED\', \'HAZARD\'))', 'CHECK (status IN ( \'DRAFT\', \'SUBMITTED\', \'RETURNED\', \'ANALYZING\', \'IMPROVING\', \'CLOSED\' ))'],
      fk: null,
      idx: ['idx_lmn_qc_adverse_event_status (status,occurred_at)', 'idx_lmn_qc_adverse_event_ward (ward_code,occurred_at)', 'idx_lmn_qc_adverse_event_dept (dept_code,occurred_at)', 'idx_lmn_qc_adverse_event_kind (occurrence_kind,occurred_at)', 'idx_lmn_qc_adverse_event_source_sheet (source_sheet_code)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('event_no', 'VARCHAR(32)', false, null, '事件单号，如 AE202610100001'),
        f('event_type', 'VARCHAR(32)', false, null, '类型码；合法值见元数据 ADVERSE_EVENT_TYPE'),
        f('severity', 'VARCHAR(8)', false, null, 'I/II/III/IV'),
        f('occurrence_kind', 'VARCHAR(16)', false, null, 'HAPPENED已发生/HAZARD隐患'),
        f('status', 'VARCHAR(16)', false, null, 'DRAFT/SUBMITTED待处理/RETURNED/ANALYZING/IMPROVING整改/CLOSED'),
        f('occurred_at', 'DATETIME', false, null, '发生时间'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区 code，数据范围过滤'),
        f('dept_code', 'VARCHAR(64)', true, null, '科室 code'),
        f('cure_no', 'VARCHAR(64)', true, null, '诊疗号，可选关联'),
        f('patient_name', 'VARCHAR(100)', true, null, '患者姓名快照'),
        f('bed_no', 'VARCHAR(32)', true, null, '床号快照'),
        f('title', 'VARCHAR(200)', false, null, '标题摘要'),
        f('description', 'VARCHAR(2000)', false, null, '经过描述'),
        f('immediate_action', 'VARCHAR(1000)', true, null, '即时处置'),
        f('review_comment', 'VARCHAR(1000)', true, null, '审核/退回意见'),
        f('source_sheet_code', 'VARCHAR(64)', true, null, '来源发生报告文书码 AE_*'),
        f('source_record_id', 'VARCHAR(32)', true, null, '来源 lmn_sheet_record.id；同单幂等'),
        f('reporter_emp_no', 'VARCHAR(64)', false, null, '上报人工号'),
        f('reporter_name', 'VARCHAR(100)', false, null, '上报人姓名'),
        f('reviewer_emp_no', 'VARCHAR(64)', true, null, '当前处理人工号'),
        f('reviewer_name', 'VARCHAR(100)', true, null, '当前处理人姓名'),
        f('submitted_at', 'DATETIME', true, null, '首次提交时间'),
        f('closed_at', 'DATETIME', true, null, '关闭时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['前缀强制 lmn_qc_（见 .cursor/rules/nursing-server.mdc）；不进 lmn_sheet_*。', 'occurrence_kind：HAPPENED / HAZARD；status：SUBMITTED→REVIEWING→ANALYZING→IMPROVING→TRACKING→CLOSED（可退回 RETURNED）。', 'source_record_id UNIQUE 幂等；source_sheet_code=AE_*；ward_code 数据范围。', '质控不做手工上报；权限 qc:access + qc:adverse:view。'],
    })

  const lmnQcAdverseRca = t('lmn_qc_adverse_rca', {
      comment: '不良事件分析与RCA',
      use: '事件分析与 RCA；1 事件 ≤1 行。',
      pk: ['id'],
      uk: ['uk_lmn_qc_adverse_rca_event (event_id)'],
      ck: ['CHECK ( responsibility IS NULL OR responsibility IN (\'WARD\', \'PROCESS\', \'PERSON\', \'MIXED\') )', 'CHECK (finalized IN (0, 1))'],
      fk: ['FOREIGN KEY (event_id) REFERENCES lmn_qc_adverse_event (id) ON DELETE CASCADE'],
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('event_id', 'BIGINT', false, null, 'lmn_qc_adverse_event.id'),
        f('review_summary', 'VARCHAR(2000)', true, null, '经过复核/损害评估'),
        f('direct_cause', 'VARCHAR(2000)', true, null, '直接原因'),
        f('root_cause', 'VARCHAR(2000)', true, null, '根本原因'),
        f('fishbone_json', 'TEXT', true, null, '鱼骨因素 JSON（分类码→文案数组；分类由 QC_CATEGORY）'),
        f('responsibility', 'VARCHAR(32)', true, null, 'WARD/PROCESS/PERSON/MIXED'),
        f('finalized', 'TINYINT', false, '0', '1=已定稿'),
        f('analyst_emp_no', 'VARCHAR(64)', true, null, '分析人工号'),
        f('analyst_name', 'VARCHAR(100)', true, null, '分析人姓名'),
        f('analyzed_at', 'DATETIME', true, null, '定稿时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK event_id → lmn_qc_adverse_event CASCADE。', 'responsibility：WARD / PROCESS / PERSON / MIXED；finalized=1 定稿后进整改。'],
    })

  const lmnQcAdverseAction = t('lmn_qc_adverse_action', {
      comment: '不良事件整改措施与追踪',
      use: '整改措施与效果追踪；1 事件 N 行。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (-1, 1, 2))', 'CHECK ( followup_result IS NULL OR followup_result IN (\'EFFECTIVE\', \'PARTIAL\', \'INEFFECTIVE\') )'],
      fk: ['FOREIGN KEY (event_id) REFERENCES lmn_qc_adverse_event (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_qc_adverse_action_event (event_id,sort_order,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('event_id', 'BIGINT', false, null, 'lmn_qc_adverse_event.id'),
        f('content', 'VARCHAR(1000)', false, null, '措施内容'),
        f('owner_emp_no', 'VARCHAR(64)', true, null, '责任人工号'),
        f('owner_name', 'VARCHAR(100)', true, null, '责任人姓名'),
        f('due_date', 'DATE', true, null, '计划完成日'),
        f('evidence_forms', 'MEDIUMTEXT', true, null, '证据子措施 JSON：[{key,name,config,data}]，可多份'),
        f('status', 'TINYINT', false, '-1', '结论码(WorkStatus)：-1 未完成 / 1 已完成 / 2 已取消'),
        f('done_at', 'DATETIME', true, null, '完成时间'),
        f('followup_result', 'VARCHAR(16)', true, null, 'EFFECTIVE/PARTIAL/INEFFECTIVE'),
        f('followup_note', 'VARCHAR(1000)', true, null, '追踪意见'),
        f('followup_emp_no', 'VARCHAR(64)', true, null, '追踪人工号'),
        f('followup_name', 'VARCHAR(100)', true, null, '追踪人姓名'),
        f('followup_at', 'DATETIME', true, null, '追踪时间'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK event_id CASCADE；status OPEN/DONE；followup_result EFFECTIVE/PARTIAL/INEFFECTIVE。', '措施齐 → start-tracking；追踪齐 → close。'],
    })

  const lmnQcChecklist = t('lmn_qc_checklist', {
      comment: '质控检查表模板',
      use: '质控检查表模板（INSPECT/SELF/MIXED）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_checklist_code (code)'],
      ck: ['CHECK (mode IN (\'INSPECT\', \'SELF\', \'MIXED\'))', 'CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: ['idx_lmn_qc_checklist_mode (mode,enabled)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('code', 'VARCHAR(32)', false, null, '检查表编码，如 CL_WARD_WEEK'),
        f('name', 'VARCHAR(200)', false, null, '检查表名称'),
        f('mode', 'VARCHAR(16)', false, null, 'INSPECT检查/SELF自查/MIXED检查与自查'),
        f('standard_ref', 'VARCHAR(200)', true, null, '标准/制度文号锚点'),
        f('description', 'VARCHAR(1000)', true, null, '说明'),
        f('enabled', 'TINYINT', false, '1', '1=启用'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['mode：INSPECT/SELF/MIXED；uk code。'],
    })

  const lmnQcChecklistItem = t('lmn_qc_checklist_item', {
      comment: '质控检查表条目（可挂证据要求；混合表按 item_role 分检查/自查）',
      use: '检查表条目；可挂证据要求；混合表按 item_role 分检查/自查。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (max_score >= 0 AND max_score <= 100)', 'CHECK (required IN (0, 1))', 'CHECK (item_role IN (\'INSPECT\', \'SELF\'))', 'FOREIGN KEY (checklist_id) REFERENCES lmn_qc_checklist (id) ON DELETE CASCADE'],
      fk: null,
      idx: ['idx_lmn_qc_checklist_item_cl (checklist_id,sort_order,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('checklist_id', 'BIGINT', false, null, 'lmn_qc_checklist.id'),
        f('content', 'VARCHAR(500)', false, null, '检查条目'),
        f('item_role', 'VARCHAR(16)', false, '\'INSPECT\'', 'INSPECT检查项/SELF自查项；纯模式表由服务端按 mode 对齐'),
        f('max_score', 'INT', false, '1', '满分（PASS 计满分，FAIL=0，NA 不计）；自查项可为 0'),
        f('required', 'TINYINT', false, '1', '1=提交时必须打分（自查项可仅交证据）'),
        f('evidence_reqs', 'MEDIUMTEXT', true, null, '证据要求 JSON：[{name,requireNote,requirePhoto,requireVideo,requireFile}]，可空表示无需证据'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK checklist_id CASCADE；item_role=INSPECT|SELF；evidence_reqs JSON。'],
    })

  const lmnQcCheckPlan = t('lmn_qc_check_plan', {
      comment: '质控检查计划',
      use: '质控检查计划（病区×日×执行人）；可同批 batch_no。',
      pk: ['id'],
      uk: ['uk_lmn_qc_check_plan_no (plan_no)'],
      ck: ['CHECK (status IN ( \'PLANNED\', \'IN_PROGRESS\', \'DONE\', \'IMPROVING\', \'CLOSED\', \'CANCELLED\' ))', 'FOREIGN KEY (checklist_id) REFERENCES lmn_qc_checklist (id)'],
      fk: null,
      idx: ['idx_lmn_qc_check_plan_st (status,planned_date)', 'idx_lmn_qc_check_plan_ward (ward_code,planned_date)', 'idx_lmn_qc_check_plan_cl (checklist_id)', 'idx_lmn_qc_check_plan_batch (batch_no,planned_date)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('plan_no', 'VARCHAR(32)', false, null, '计划单号，如 CP202610150001'),
        f('batch_no', 'VARCHAR(32)', true, null, '下发批次号，同批多病区共享，如 CB202610200001'),
        f('checklist_id', 'BIGINT', false, null, 'lmn_qc_checklist.id'),
        f('title', 'VARCHAR(200)', false, null, '计划标题'),
        f('ward_code', 'VARCHAR(64)', true, null, '检查病区'),
        f('dept_code', 'VARCHAR(64)', true, null, '检查科室'),
        f('planned_date', 'DATE', false, null, '计划检查日'),
        f('assignee_emp_no', 'VARCHAR(64)', true, null, '执行人工号'),
        f('assignee_name', 'VARCHAR(100)', true, null, '执行人姓名'),
        f('status', 'VARCHAR(16)', false, null, 'PLANNED/IN_PROGRESS/DONE/IMPROVING/CLOSED/CANCELLED'),
        f('remark', 'VARCHAR(1000)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['status：PLANNED→IN_PROGRESS→DONE→IMPROVING→CLOSED（可 CANCELLED）。', 'FK checklist_id；ward_code 数据范围。'],
    })

  const lmnQcCheckRecord = t('lmn_qc_check_record', {
      comment: '质控检查执行记录',
      use: '检查执行记录（打分汇总）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_check_record_plan (plan_id)'],
      ck: ['CHECK (status IN (\'DRAFT\', \'SUBMITTED\'))', 'FOREIGN KEY (plan_id) REFERENCES lmn_qc_check_plan (id) ON DELETE CASCADE', 'FOREIGN KEY (checklist_id) REFERENCES lmn_qc_checklist (id)'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('plan_id', 'BIGINT', false, null, 'lmn_qc_check_plan.id'),
        f('checklist_id', 'BIGINT', false, null, '检查时所用检查表'),
        f('status', 'VARCHAR(16)', false, null, 'DRAFT/SUBMITTED'),
        f('score_got', 'INT', false, '0', '得分（不含 NA）'),
        f('score_max', 'INT', false, '0', '满分（不含 NA）'),
        f('summary', 'VARCHAR(2000)', true, null, '执行小结'),
        f('checker_emp_no', 'VARCHAR(64)', true, null, '实际检查人工号'),
        f('checker_name', 'VARCHAR(100)', true, null, '实际检查人姓名'),
        f('checked_at', 'DATETIME', true, null, '提交完成时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK plan_id / checklist_id；status DRAFT/SUBMITTED。'],
    })

  const lmnQcCheckScore = t('lmn_qc_check_score', {
      comment: '质控检查条目得分与证据',
      use: '条目得分与证据 JSON。',
      pk: ['id'],
      uk: ['uk_lmn_qc_check_score_item (record_id,item_id)'],
      ck: ['CHECK ( result IS NULL OR result IN (\'PASS\', \'FAIL\', \'NA\') )', 'FOREIGN KEY (record_id) REFERENCES lmn_qc_check_record (id) ON DELETE CASCADE', 'FOREIGN KEY (item_id) REFERENCES lmn_qc_checklist_item (id)'],
      fk: null,
      idx: ['idx_lmn_qc_check_score_rec (record_id,item_id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('record_id', 'BIGINT', false, null, 'lmn_qc_check_record.id'),
        f('item_id', 'BIGINT', false, null, 'lmn_qc_checklist_item.id'),
        f('result', 'VARCHAR(8)', true, null, 'PASS/FAIL/NA；空=未打分'),
        f('score', 'INT', false, '0', '本项得分'),
        f('remark', 'VARCHAR(500)', true, null, '条目备注'),
        f('evidence_forms', 'MEDIUMTEXT', true, null, '本条目证据 JSON：[{key,name,config,data,status}]，自模板 evidence_reqs 生成'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(record_id, item_id)；result PASS/FAIL/NA；evidence_forms JSON。'],
    })

  const lmnQcCheckIssue = t('lmn_qc_check_issue', {
      comment: '质控检查问题与整改（仅证据，同步护理任务）',
      use: '检查问题与整改（证据交证，可同步护理任务）。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (severity IN (\'MINOR\', \'MAJOR\', \'CRITICAL\'))', 'CHECK (status IN (-1, 1, 2))', 'CHECK ( followup_result IS NULL OR followup_result IN (\'EFFECTIVE\', \'INEFFECTIVE\') )', 'FOREIGN KEY (record_id) REFERENCES lmn_qc_check_record (id) ON DELETE CASCADE'],
      fk: null,
      idx: ['idx_lmn_qc_check_issue_rec (record_id,id)', 'idx_lmn_qc_check_issue_owner (owner_emp_no,status)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('record_id', 'BIGINT', false, null, 'lmn_qc_check_record.id'),
        f('item_id', 'BIGINT', true, null, '关联条目，可空'),
        f('item_content', 'VARCHAR(500)', true, null, '条目快照'),
        f('description', 'VARCHAR(1000)', false, null, '问题描述'),
        f('severity', 'VARCHAR(16)', false, '\'MINOR\'', 'MINOR/MAJOR/CRITICAL'),
        f('owner_emp_no', 'VARCHAR(64)', true, null, '整改责任人工号'),
        f('owner_name', 'VARCHAR(100)', true, null, '整改责任人姓名'),
        f('due_date', 'DATE', true, null, '计划完成日'),
        f('cure_no', 'VARCHAR(64)', true, null, '可选关联就诊号（展示用；任务不依赖）'),
        f('evidence_forms', 'MEDIUMTEXT', true, null, '整改证据 JSON：[{key,name,config,data,status}]，可多份；无文书'),
        f('status', 'TINYINT', false, '-1', '结论码(WorkStatus)：-1 待整改 / 1 已完成 / 2 已取消'),
        f('done_note', 'VARCHAR(1000)', true, null, '完成说明'),
        f('done_at', 'DATETIME', true, null, '完成时间'),
        f('done_by', 'VARCHAR(64)', true, null, '完成人工号'),
        f('done_name', 'VARCHAR(100)', true, null, '完成人姓名'),
        f('followup_result', 'VARCHAR(16)', true, null, 'EFFECTIVE/INEFFECTIVE'),
        f('followup_note', 'VARCHAR(1000)', true, null, '追踪意见；无效时为打回原因'),
        f('followup_emp_no', 'VARCHAR(64)', true, null, '追踪人工号'),
        f('followup_name', 'VARCHAR(100)', true, null, '追踪人姓名'),
        f('followup_at', 'DATETIME', true, null, '追踪时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['severity MINOR/MAJOR/CRITICAL；整改证据 evidence_forms；可同步护理质控任务。'],
    })

  const lmnQcCheckAssigneeTpl = t('lmn_qc_check_assignee_tpl', {
      comment: '质控检查病区执行人模板',
      use: '病区+执行人模板（新建计划套用）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_check_assignee_tpl_name (name)'],
      ck: null,
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('name', 'VARCHAR(100)', false, null, '模板名称'),
        f('remark', 'VARCHAR(500)', true, null, '备注'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['uk name；下发计划时套用病区执行人。'],
    })

  const lmnQcCheckAssigneeTplItem = t('lmn_qc_check_assignee_tpl_item', {
      comment: '质控检查病区执行人模板明细',
      use: '模板明细：病区 → 执行人。',
      pk: ['id'],
      uk: ['uk_lmn_qc_check_assignee_tpl_ward (tpl_id,ward_code)'],
      ck: ['FOREIGN KEY (tpl_id) REFERENCES lmn_qc_check_assignee_tpl (id) ON DELETE CASCADE'],
      fk: null,
      idx: ['idx_lmn_qc_check_assignee_tpl_item_tpl (tpl_id,sort_order,id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('tpl_id', 'BIGINT', false, null, 'lmn_qc_check_assignee_tpl.id'),
        f('ward_code', 'VARCHAR(64)', false, null, '病区 code'),
        f('assignee_emp_no', 'VARCHAR(64)', false, null, '执行人工号'),
        f('assignee_name', 'VARCHAR(100)', false, null, '执行人姓名'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名')
      ],
      notes: ['UNIQUE(tpl_id, ward_code)；FK tpl CASCADE。'],
    })

  const lmnQcRiskCase = t('lmn_qc_risk_case', {
      comment: '高危风险个案（质控台账：认定/在监/转归）',
      use: '高危风险个案（认定/在监/转归）；风险码对齐 RISK_TAG。',
      pk: ['id'],
      uk: ['uk_lmn_qc_risk_case_no (case_no)', 'uk_lmn_qc_risk_case_active (active_key)'],
      ck: ['CHECK (risk_level IN (\'HIGH\', \'MEDIUM\'))', 'CHECK (status IN (\'ACTIVE\', \'CLEARED\', \'CANCELLED\'))', 'CHECK (source IN (\'RULE\', \'MANUAL\', \'ASSESS\'))', 'CHECK ( clear_reason IS NULL OR clear_reason IN ( \'REASSESS_LOW\', \'DISCHARGE\', \'TRANSFER\', \'MANUAL\', \'OTHER\' ) )'],
      fk: null,
      idx: ['idx_lmn_qc_risk_case_st (status,enrolled_at)', 'idx_lmn_qc_risk_case_ward (ward_code,status)', 'idx_lmn_qc_risk_case_cure (cure_no,risk_code,status)', 'idx_lmn_qc_risk_case_owner (owner_emp_no,status)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('case_no', 'VARCHAR(32)', false, null, '个案单号，如 RK202610160001'),
        f('risk_code', 'VARCHAR(32)', false, null, 'FALL/BED_FALL/PRESSURE/PIPE/RESTRAINT/VTE/…'),
        f('risk_name', 'VARCHAR(64)', true, null, '风险名称快照'),
        f('risk_level', 'VARCHAR(16)', false, null, 'HIGH/MEDIUM'),
        f('status', 'VARCHAR(16)', false, null, 'ACTIVE在监/CLEARED转归/CANCELLED取消'),
        f('source', 'VARCHAR(16)', false, null, 'RULE规则打标/MANUAL手工认定/ASSESS评估'),
        f('cure_no', 'VARCHAR(64)', false, null, '诊疗号；软关联 lmn_visit.cure_no，姓名/床号读时联查不落镜像'),
        f('visit_id', 'BIGINT', true, null, 'lmn_visit.id 可选'),
        f('ward_code', 'VARCHAR(64)', true, null, '病区（范围过滤；转科随就诊更新）'),
        f('dept_code', 'VARCHAR(64)', true, null, '科室（范围过滤；转科随就诊更新）'),
        f('owner_emp_no', 'VARCHAR(64)', true, null, '责任护工号'),
        f('owner_name', 'VARCHAR(100)', true, null, '责任护姓名'),
        f('enrolled_at', 'DATETIME', false, null, '认定时间'),
        f('latest_assess_record_id', 'CHAR(32)', true, null, '当前展示批次：来源评估文书记录 ID'),
        f('latest_assess_at', 'DATETIME(6)', true, null, '当前展示批次：评估记录时间，缺省用归档时间'),
        f('latest_assess_submitted_at', 'DATETIME(6)', true, null, '当前展示批次：评估提交时间，用于同秒评估排序'),
        f('cleared_at', 'DATETIME', true, null, '转归时间'),
        f('clear_reason', 'VARCHAR(32)', true, null, 'REASSESS_LOW/DISCHARGE/TRANSFER/MANUAL/OTHER'),
        f('clear_note', 'VARCHAR(1000)', true, null, '转归说明'),
        f('remark', 'VARCHAR(1000)', true, null, '备注'),
        f('active_key', 'VARCHAR(160)', true, null, 'ACTIVE 时=cureNo#RISK_CODE，转归/取消置空；防并发双开'),
        f('reopen_count', 'INT', false, '0', '转归后再入监次数；首次入册为 0'),
        f('last_reopened_at', 'DATETIME', true, null, '最近一次再入监时间'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['status ACTIVE/CLEARED/CANCELLED；source RULE/MANUAL/ASSESS。', 'active_key=cureNo#RISK_CODE 防并发双开；转归/取消置空。', 'cure_no 软关联就诊；RISK_TAG.reserved2=QC 可入册。'],
    })

  const lmnQcRiskMeasure = t('lmn_qc_risk_measure', {
      comment: '高危加码措施：自定义一次性或引用护理模板；定时巡视开到护理计划',
      use: '高危加码措施；自定义一次性或引用 care_tpl；可交证。',
      pk: ['id'],
      uk: null,
      ck: ['CHECK (status IN (-1, 1, 2))', 'CHECK (source IN (\'CUSTOM\', \'CARE_TPL\'))'],
      fk: ['FOREIGN KEY (case_id) REFERENCES lmn_qc_risk_case (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_qc_risk_measure_case (case_id,sort_order,id)', 'idx_lmn_qc_risk_measure_batch (case_id,source,source_record_id,status)', 'idx_lmn_qc_risk_measure_owner (owner_emp_no,status)', 'idx_lmn_qc_risk_measure_tpl (case_id,tpl_code,item_code)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('case_id', 'BIGINT', false, null, 'lmn_qc_risk_case.id'),
        f('content', 'VARCHAR(1000)', false, null, '防护/复评措施'),
        f('source', 'VARCHAR(16)', false, '\'CUSTOM\'', 'CUSTOM自定义一次性/CARE_TPL引用护理模板项'),
        f('tpl_code', 'VARCHAR(64)', true, null, '来源 care_tpl.code'),
        f('item_code', 'VARCHAR(64)', true, null, '来源 care_tpl_item.item_code'),
        f('care_item_id', 'CHAR(32)', true, null, 'CARE_TPL 关联的 lmn_care_item.id；停开不复活旧待办'),
        f('freq', 'VARCHAR(32)', true, null, '频次快照；CUSTOM 须空或 ST；定时项走护理计划不落 OPEN'),
        f('source_record_id', 'CHAR(32)', true, null, '来源评估文书记录 ID'),
        f('owner_emp_no', 'VARCHAR(64)', true, null, '责任人工号'),
        f('owner_name', 'VARCHAR(100)', true, null, '责任人姓名'),
        f('due_date', 'DATE', true, null, '计划完成日（仅一次性待办）'),
        f('status', 'TINYINT', false, '-1', '结论码(WorkStatus)：-1 待完成 / 1 已完成 / 2 已取消'),
        f('done_note', 'VARCHAR(1000)', true, null, '完成说明（遗留；交证走 evidence_forms）'),
        f('evidence_forms', 'MEDIUMTEXT', true, null, '完成证据 JSON：[{key,name,config,data,status}]；空=无需交证；CARE_TPL 自模板 evidence_reqs 快照'),
        f('done_at', 'DATETIME', true, null, '完成时间'),
        f('done_by', 'VARCHAR(64)', true, null, '完成人工号'),
        f('done_name', 'VARCHAR(100)', true, null, '完成人姓名'),
        f('sort_order', 'INT', false, '0', '排序'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK case_id CASCADE；source CUSTOM|CARE_TPL；status -1 待完成 / 1 已完成 / 2 已取消。', 'care_item_id 精确关联 CARE_TPL 的 lmn_care_item.id；关联实例停止后旧台账投影为已取消，同码重开不复活旧台账。', '详情返回全部评估批次；PC/质控 App 默认筛选未执行+已执行，取消项切全部/已取消查看，高危来源措施再次勾选时重开。', '定时巡视开到护理计划，不落 OPEN 措施行。'],
    })

  const lmnQcKpiIndicator = t('lmn_qc_kpi_indicator', {
      comment: '质量指标定义（核算口径在 calc_proc）',
      use: '质量指标定义（核算口径在 calc_proc）。',
      pk: ['code'],
      uk: null,
      ck: ['CHECK (unit_code IN (\'PER_MILL\', \'PERCENT\', \'COUNT\'))', 'CHECK (direction IN (\'DOWN\', \'UP\'))', 'CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('code', 'VARCHAR(32)', false, null, '指标码 NQI_07A/…'),
        f('name', 'VARCHAR(100)', false, null, '显示名'),
        f('unit_code', 'VARCHAR(16)', false, null, 'PER_MILL/PERCENT/COUNT（落库快照与前端）'),
        f('unit_label', 'VARCHAR(16)', false, null, '‰/%/件'),
        f('multiplier', 'DECIMAL(12,4)', false, null, '率换算倍率：1000/100/1'),
        f('rate_scale', 'INT', false, '6', '率小数位'),
        f('direction', 'VARCHAR(8)', false, '\'DOWN\'', 'DOWN越低越好/UP越高越好'),
        f('enabled', 'TINYINT', false, '1', '1=启用参与核算'),
        f('sort_order', 'INT', false, '100', '列表排序'),
        f('description', 'VARCHAR(1000)', true, null, '口径说明（写入 value.note 默认）'),
        f('calc_proc', 'VARCHAR(64)', false, '\'usp_qc_kpi_calc\'', '核算存储过程（契约：ward,from,to→indicator_code/numerator/denominator）'),
        f('formula_rev', 'INT', false, '1', '定义版本（改过程或配置后可 bump）'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['主键 code（NQI_*）；unit PER_MILL/PERCENT/COUNT；calc_proc 默认 usp_qc_kpi_calc。'],
    })

  const lmnQcKpiTarget = t('lmn_qc_kpi_target', {
      comment: '质量指标目标值（院配）',
      use: '质量指标目标值（院配；空 ward=全院）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_kpi_target (indicator_code,ward_code)'],
      ck: ['CHECK (enabled IN (0, 1))'],
      fk: null,
      idx: null,
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('indicator_code', 'VARCHAR(32)', false, null, 'NQI_07A/NQI_08/…'),
        f('ward_code', 'VARCHAR(64)', true, null, '空=全院默认目标'),
        f('target_value', 'DECIMAL(12,4)', false, null, '目标阈值（与指标单位一致）'),
        f('enabled', 'TINYINT', false, '1', '1=启用'),
        f('remark', 'VARCHAR(500)', true, null, '说明'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(indicator_code, ward_code)；ward 空=全院。'],
    })

  const lmnQcKpiPeriod = t('lmn_qc_kpi_period', {
      comment: '质量指标统计周期（病区×粒度×键）',
      use: '质量指标统计周期（病区×月）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_kpi_period (period_type,period_key,ward_code)'],
      ck: ['CHECK (status IN (\'DRAFT\', \'CONFIRMED\'))', 'CHECK (period_type IN (\'WEEK\', \'MONTH\', \'QUARTER\', \'YEAR\'))'],
      fk: null,
      idx: ['idx_lmn_qc_kpi_period_key (period_type,period_key,status)', 'idx_lmn_qc_kpi_period_range (range_from,status)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('period_type', 'VARCHAR(16)', false, null, 'WEEK周/MONTH月/QUARTER季/YEAR年'),
        f('period_key', 'VARCHAR(16)', false, null, '周YYYY-Www/月YYYY-MM/季YYYY-Qn/年YYYY'),
        f('range_from', 'DATE', false, null, '核算半开区间起点[from,to)'),
        f('range_to', 'DATE', false, null, '核算半开区间终点（不含）'),
        f('ward_code', 'VARCHAR(64)', false, null, '病区'),
        f('ward_name', 'VARCHAR(100)', true, null, '病区名称快照'),
        f('status', 'VARCHAR(16)', false, null, 'DRAFT草稿/CONFIRMED已确认'),
        f('indicator_codes', 'VARCHAR(2000)', false, null, '本周期核算指标码 JSON 数组'),
        f('facts_json', 'MEDIUMTEXT', true, null, '最近一次核算过程结果快照（JSON 数组）'),
        f('remark', 'VARCHAR(1000)', true, null, '备注'),
        f('confirmed_at', 'DATETIME', true, null, '确认时间'),
        f('confirmed_by', 'VARCHAR(64)', true, null, '确认人工号'),
        f('confirmed_name', 'VARCHAR(100)', true, null, '确认人姓名'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['UNIQUE(period_ym, ward_code)；status DRAFT/CONFIRMED。周键非法（序号越界或该年无第 53 周的 W53）直接 400，不再静默滚到次年。'],
    })

  const lmnQcKpiValue = t('lmn_qc_kpi_value', {
      comment: '质量指标核算值',
      use: '质量指标核算值（分子分母/率/告警）。',
      pk: ['id'],
      uk: ['uk_lmn_qc_kpi_value (period_id,indicator_code)'],
      ck: ['CHECK (source IN (\'AUTO\', \'MANUAL\', \'MIXED\'))', 'CHECK (unit IN (\'PER_MILL\', \'PERCENT\', \'COUNT\'))', 'CHECK (alert IN (0, 1))', 'CHECK (calc_status IN (\'OK\', \'FAILED\', \'NO_DENOM\'))'],
      fk: ['FOREIGN KEY (period_id) REFERENCES lmn_qc_kpi_period (id) ON DELETE CASCADE'],
      idx: ['idx_lmn_qc_kpi_value_alert (alert,period_id)'],
      fields: [
        f('id', 'BIGINT', false, null, '自增主键'),
        f('period_id', 'BIGINT', false, null, 'lmn_qc_kpi_period.id'),
        f('indicator_code', 'VARCHAR(32)', false, null, '指标码'),
        f('indicator_name', 'VARCHAR(100)', false, null, '指标名称快照'),
        f('numerator', 'DECIMAL(14,4)', false, '0', '分子（确认值）'),
        f('denominator', 'DECIMAL(14,4)', false, '0', '分母（确认值）'),
        f('rate', 'DECIMAL(14,6)', true, null, '率值（按 multiplier 换算后）'),
        f('unit', 'VARCHAR(16)', false, null, 'PER_MILL‰/PERCENT%/COUNT件数'),
        f('source', 'VARCHAR(16)', false, null, 'AUTO/MANUAL/MIXED'),
        f('auto_numerator', 'DECIMAL(14,4)', true, null, '系统核算分子'),
        f('auto_denominator', 'DECIMAL(14,4)', true, null, '系统核算分母'),
        f('target_value', 'DECIMAL(12,4)', true, null, '确认时目标快照'),
        f('alert', 'TINYINT', false, '0', '1=超目标'),
        f('calc_status', 'VARCHAR(16)', false, '\'OK\'', 'OK/FAILED/NO_DENOM'),
        f('error_message', 'VARCHAR(500)', true, null, 'FAILED 时错误摘要'),
        f('formula_rev', 'INT', true, null, '核算时公式版本'),
        f('note', 'VARCHAR(1000)', true, null, '口径/调整说明'),
        f('create_time', 'DATETIME', false, null, '创建时间'),
        f('create_by', 'VARCHAR(64)', false, null, '创建人工号'),
        f('create_name', 'VARCHAR(100)', false, null, '创建人姓名'),
        f('update_time', 'DATETIME', true, null, '最后更新时间'),
        f('update_by', 'VARCHAR(64)', true, null, '更新人工号'),
        f('update_name', 'VARCHAR(100)', true, null, '更新人姓名')
      ],
      notes: ['FK period_id CASCADE；UNIQUE(period_id, indicator_code)。', 'source AUTO/MANUAL/MIXED；alert=1 超目标；calc_status OK/FAILED/NO_DENOM。'],
    })


  const conventions = {
    id: 'conventions',
    label: '约定速查',
    blocks: [
      { type: 'h', text: '通用' },
      { type: 'ul', items: [
        '开关 TINYINT：0=否，1=是',
        '时间 DATETIME；日期 DATE',
        '插入主键：JDBC getGeneratedKeys（insertWithIdentity）',
        '审计：新建 create_*；修改 update_*（列可空）',
      ] },
      { type: 'h', text: '删除策略' },
      { type: 'table', head: ['操作', '结果'], rows: [
        ['删 lmn_sheet', 'CASCADE item/option；有 record 则删不掉'],
        ['删 record / hand_shift / med_team', 'CASCADE 明细/成员'],
        ['删 lmn_qc_adverse_event', 'CASCADE rca / action'],
        ['删 lmn_qc_checklist', 'CASCADE item；计划引用须先处理'],
        ['删 lmn_qc_risk_case / kpi_period', 'CASCADE measure / value'],
        ['删 lmn_bedside_work', 'CASCADE lmn_bedside_event'],
        ['删 lmn_blood_transfusion', 'CASCADE bag / check / event'],
        ['删用户', 'CASCADE 角色、scope、refresh'],
        ['删病区', '须无下级、无 scope、无业务软引用；否则先停用'],
      ] },
      { type: 'note', text: '重新生成：node docs/实施与AI/database/gen-data.js' },
    ],
  }

  const DOC = {
    nodes: [
      overview,
      relations,
      {
        id: 'sys',
        label: '职工与权限 / 通知发版（15）',
        open: true,
        children: [
          sysModel,
          lmnSysDept,
          lmnSysMetadata,
          lmnSysConfig,
          lmnSysUser,
          lmnSysRole,
          lmnSysPermission,
          lmnSysUserRole,
          lmnSysRolePermission,
          lmnSysUserScope,
          lmnSysRefreshToken,
          lmnSysLoginLog,
          lmnAppNotice,
          lmnAppNoticeRecipient,
          lmnAppNoticeRead,
          lmnAppRelease,
        ],
      },
      {
        id: 'sheet',
        label: '医疗文书（lmn_sheet_ · 6）',
        open: true,
        children: [
          sheetModel,
          lmnSheet,
          lmnSheetItem,
          lmnSheetItemOption,
          lmnSheetRecord,
          lmnSheetRecordDetail,
          lmnSheetUsage,
        ],
      },
      {
        id: 'patient',
        label: '病人与就诊（lmn_ · 4）',
        open: true,
        children: [
          patientModel,
          lmnPatient,
          lmnVisit,
          lmnVisitRisk,
          lmnAllergy,
        ],
      },
      {
        id: 'hand',
        label: '护理交班（lmn_hand_ · 5）',
        open: true,
        children: [
          handModel,
          lmnHandShiftTpl,
          lmnHandShift,
          lmnHandPatient,
          lmnHandPatientModel,
          lmnHandPatientModelRule,
        ],
      },
      {
        id: 'medteam',
        label: '医疗组（lmn_med_ · 2）',
        open: true,
        children: [
          medteamModel,
          lmnMedTeam,
          lmnMedTeamMember,
        ],
      },
      {
        id: 'care',
        label: '护理计划（lmn_care_ · 6）',
        open: true,
        children: [
          careModel,
          lmnCareTpl,
          lmnCareTplItem,
          lmnCareRule,
          lmnCarePlan,
          lmnCareItem,
          lmnNurseTask,
        ],
      },
      {
        id: 'critical',
        label: '危急值（1）',
        open: true,
        children: [
          lmnCriticalValue,
        ],
      },
      {
        id: 'bedside',
        label: '床旁执行（lmn_bedside_ · 3）',
        open: true,
        children: [
          bedsideModel,
          lmnBedsideFlowStep,
          lmnBedsideWork,
          lmnBedsideEvent,
        ],
      },
      {
        id: 'transfusion',
        label: '输血执行（lmn_blood_ · 5）',
        open: true,
        children: [
          transfusionModel,
          lmnBloodTransfusion,
          lmnBloodBag,
          lmnBloodCheck,
          lmnBloodEvent,
          lmnBloodFlowStep,
        ],
      },
      {
        id: 'surgery',
        label: '手术台账（lmn_surgery · 1）',
        open: true,
        children: [
          lmnSurgery,
        ],
      },
      {
        id: 'vital',
        label: '体温体征（lmn_vital_ · 4）',
        open: true,
        children: [
          vitalModel,
          lmnVitalSignItem,
          lmnVitalDayItem,
          lmnVitalItem,
          lmnVitalRecord,
        ],
      },
      {
        id: 'bedlayout',
        label: 'UI 布局（1）',
        open: true,
        children: [
          bedlayoutModel,
          lmnUiLayout,
        ],
      },
      {
        id: 'his',
        label: 'HIS 镜像（his_ · 6）',
        open: true,
        children: [
          hisModel,
          lmnHisInboundLog,
          lmnHisOutboundLog,
          hisOrder,
          hisLabReport,
          hisLabResultItem,
          hisExamReport,
        ],
      },
      {
        id: 'upload',
        label: '上传资源（lmn_upload_ · 1）',
        open: true,
        children: [
          uploadModel,
          lmnUploadResource,
        ],
      },
      {
        id: 'qc',
        label: '护理质控（lmn_qc_ · 17）',
        open: true,
        children: [
          qcModel,
          lmnQcAdverseEvent,
          lmnQcAdverseRca,
          lmnQcAdverseAction,
          lmnQcChecklist,
          lmnQcChecklistItem,
          lmnQcCheckPlan,
          lmnQcCheckRecord,
          lmnQcCheckScore,
          lmnQcCheckIssue,
          lmnQcCheckAssigneeTpl,
          lmnQcCheckAssigneeTplItem,
          lmnQcRiskCase,
          lmnQcRiskMeasure,
          lmnQcKpiIndicator,
          lmnQcKpiTarget,
          lmnQcKpiPeriod,
          lmnQcKpiValue,
        ],
      },
      conventions,
    ],
  }

  window.DOC = DOC
})()
