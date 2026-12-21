/**
 * 从 seed MySQL DDL 生成 docs/实施与AI/database/data.js
 * 运行（仓库根）：node docs/实施与AI/database/gen-data.js
 *
 * 文档约定：
 * - 侧栏只到「表」一级，点表右侧出字段表格（不再为每个字段建叶子节点）
 * - 「表关系」独立页：硬 FK + 软关联一览
 */
const fs = require('fs')
const path = require('path')

const root = path.resolve(__dirname, '../../../server/nursing-server/src/seed/resources/db')
const files = [
  'sys-schema-mysql.sql',
  'sheet-schema-mysql.sql',
  'patient-schema-mysql.sql',
  'hand-schema-mysql.sql',
  'med-team-schema-mysql.sql',
  'care-schema-mysql.sql',
  'bedside-work-schema-mysql.sql',
  'transfusion-schema-mysql.sql',
  'surgery-schema-mysql.sql',
  'his-schema-mysql.sql',
  'vital-schema-mysql.sql',
  'bed-layout-schema-mysql.sql',
  'upload-schema-mysql.sql',
  'qc-schema-mysql.sql',
  'critical-schema-mysql.sql',
]

function esc(s) {
  return String(s ?? '')
    .replace(/\\/g, '\\\\')
    .replace(/'/g, "\\'")
    .replace(/\r?\n/g, ' ')
}

function parseSql(text) {
  const tables = []
  const indexes = []
  // 先剥 /* */ 块注释（DDL 用 /** ... */ 标注列），再剥 -- 行注释；
  // 否则块注释会粘到下一列行首导致该列解析失败（如 lmn_nurse_task.list_open）。
  const noBlock = text.replace(/\/\*[\s\S]*?\*\//g, '')
  const lines = noBlock.split(/\r?\n/).map((l) => l.replace(/--.*$/, ''))
  const body = lines.join('\n')

  const idxRe = /CREATE\s+(?:UNIQUE\s+)?INDEX\s+(\w+)\s+ON\s+(\w+)\s*\(([^)]+)\)/gi
  let m
  while ((m = idxRe.exec(body))) {
    indexes.push({ name: m[1], table: m[2], cols: m[3].replace(/\s+/g, '') })
  }

  const createRe =
    /CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?(\w+)\s*\(([\s\S]*?)\)\s*ENGINE[\s\S]*?COMMENT='([^']*)'/gi
  while ((m = createRe.exec(body))) {
    const name = m[1]
    const inner = m[2]
    const tableComment = m[3]
    const fields = []
    const pk = []
    const uk = []
    const ck = []
    const fk = []
    const inlineIdx = []
    const parts = splitTopLevel(inner)
    for (const part of parts) {
      const p = part.trim().replace(/,\s*$/, '')
      if (!p) continue
      if (/^CONSTRAINT\s+/i.test(p) || /^(PRIMARY|UNIQUE|CHECK|FOREIGN|KEY|INDEX)\s+/i.test(p)) {
        if (/PRIMARY\s+KEY/i.test(p)) {
          const cols = (p.match(/\(([^)]+)\)/) || [])[1]
          if (cols) pk.push(cols.replace(/\s+/g, ''))
        } else if (/UNIQUE/i.test(p)) {
          const nm = (p.match(/CONSTRAINT\s+(\w+)/i) || p.match(/UNIQUE\s+(?:KEY|INDEX)\s+(\w+)/i) || [])[1] || ''
          const cols = (p.match(/\(([^)]+)\)/) || [])[1]
          uk.push((nm ? nm + ' ' : '') + '(' + (cols || '').replace(/\s+/g, '') + ')')
        } else if (/CHECK/i.test(p)) {
          ck.push(p.replace(/^CONSTRAINT\s+\w+\s+/i, '').replace(/\s+/g, ' '))
        } else if (/FOREIGN\s+KEY/i.test(p)) {
          fk.push(p.replace(/^CONSTRAINT\s+\w+\s+/i, '').replace(/\s+/g, ' '))
        } else if (/^(KEY|INDEX)\s+/i.test(p)) {
          const nm = (p.match(/^(?:KEY|INDEX)\s+(\w+)/i) || [])[1] || ''
          const cols = (p.match(/\(([^)]+)\)/) || [])[1]
          if (nm && cols) inlineIdx.push(`${nm} (${cols.replace(/\s+/g, '')})`)
        }
        continue
      }
      const fm = p.match(/^`?(\w+)`?\s+([A-Z]+(?:\([^)]*\))?)\s*(.*)$/i)
      if (!fm) continue
      const col = fm[1]
      const typ = fm[2].toUpperCase()
      const rest = fm[3] || ''
      const nullable = !/\bNOT\s+NULL\b/i.test(rest)
      const defM = rest.match(/\bDEFAULT\s+((?:'[^']*')|(?:NULL)|(?:CURRENT_TIMESTAMP)|(?:-?\d+(?:\.\d+)?))/i)
      let def = defM ? defM[1] : null
      if (def === 'NULL') def = null
      const cm = rest.match(/COMMENT\s+'((?:\\'|[^'])*)'/i)
      const comment = cm ? cm[1].replace(/\\'/g, "'") : ''
      fields.push({ name: col, type: typ, nullable, def, comment })
    }
    const idx = [
      ...indexes.filter((i) => i.table === name).map((i) => `${i.name} (${i.cols})`),
      ...inlineIdx,
    ]
    tables.push({ name, comment: tableComment, fields, pk, uk, ck, fk, idx })
  }
  return tables
}

function splitTopLevel(s) {
  const out = []
  let cur = ''
  let depth = 0
  let inStr = false
  for (let i = 0; i < s.length; i++) {
    const c = s[i]
    if (c === "'" && s[i - 1] !== '\\') inStr = !inStr
    if (!inStr) {
      if (c === '(') depth++
      if (c === ')') depth--
      if (c === ',' && depth === 0) {
        out.push(cur)
        cur = ''
        continue
      }
    }
    cur += c
  }
  if (cur.trim()) out.push(cur)
  return out
}

const allTables = []
for (const file of files) {
  const text = fs.readFileSync(path.join(root, file), 'utf8')
  allTables.push(...parseSql(text))
}

const byName = Object.fromEntries(allTables.map((t) => [t.name, t]))

const groups = {
  sys: {
    label: '职工与权限 / 通知发版（lmn_sys_ · lmn_app_）',
    names: [
      'lmn_sys_dept',
      'lmn_sys_metadata',
      'lmn_sys_config',
      'lmn_sys_user',
      'lmn_sys_role',
      'lmn_sys_permission',
      'lmn_sys_user_role',
      'lmn_sys_role_permission',
      'lmn_sys_user_scope',
      'lmn_sys_refresh_token',
      'lmn_sys_login_log',
      'lmn_app_notice',
      'lmn_app_notice_recipient',
      'lmn_app_notice_read',
      'lmn_app_release',
    ],
    use: {
      lmn_sys_dept: '科室/病区主数据；code 本地唯一，his_code 对接 HIS（非空唯一）。',
      lmn_sys_metadata: '通用字典（护理等级、风险标、SHEET_CATEGORY 文书分类等）；类别+代码。业务参数见 lmn_sys_config。',
      lmn_sys_config: '系统业务配置（院名、ST 超时、体温单时限、任务类型 TASK.{taskType} JSON 等）；分组+键；非字典。',
      lmn_sys_user: '职工账号（护士/医生/管理员），不是病人。',
      lmn_sys_role: '功能角色模板；数据范围不在本表。',
      lmn_sys_permission: '菜单/按钮权限点，与 @PreAuthorize 对齐。',
      lmn_sys_user_role: '用户 ↔ 角色。',
      lmn_sys_role_permission: '角色 ↔ 权限。',
      lmn_sys_user_scope: '账号数据范围：仅挂病区（WARD），存 lmn_sys_dept.code。',
      lmn_sys_refresh_token: '刷新令牌哈希；注销或轮换后作废；过期/已注销超天数夜间清理。',
      lmn_sys_login_log: '成功登录审计（IP、UA、设备类型）；失败不记；超三个月夜间清理。',
      lmn_app_notice: '院内通知正文；护理顶栏/通知栏；scope=ALL 全员 / WARD 本病区 / LIST 指定收件人；重要消息需客户端确认。',
      lmn_app_notice_recipient: '指定收件人（scope=LIST）；ALL 无行，WARD 不写行。',
      lmn_app_notice_read: '通知已读/重要消息确认回执（read_at / ack_at）。',
      lmn_app_release: '移动端 Android APK 发版；平台维护，App 公开拉 latest。',
    },
    notes: {
      lmn_sys_dept: [
        'uk_lmn_sys_dept_code / uk_lmn_sys_dept_his_code（his 可空，多 NULL 允许）。',
        '业务表 ward_code 优先写 his_code；权限 scope 写 code。',
      ],
      lmn_sys_config: [
        'TASK.{taskType}：任务类型配置 JSON（键即类型名）。beforeComplete=完成前扫码；sheetCode=文书码。',
        '床旁扫码步骤与 TASK.* 同源 DSL；步骤配置见 lmn_bedside_flow_step / lmn_blood_flow_step（全院唯一，无病区维度）。',
      ],
      lmn_sys_metadata: [
        'SHEET_CATEGORY 含 RISK（评估）、EVENT（事件发生报告 AE_*）、ASSESS/RECORD/EDU 等；分类仅分组，文书可见性看 lmn_sheet.record_visible/assess_hidden（reserved1 已废弃）。',
        '基线：server/nursing-server/restore/lmn_sys_metadata.sql；元数据表与分类口径见 docs/实施与AI/AI产品知识库/01-配置规范.md。',
      ],
      lmn_sys_user_scope: ['scope_code = lmn_sys_dept.code，软关联，无 FK。'],
      lmn_sys_user: ['reserved=1 内置超管：权限全开。', 'avatar 存 data URL（MEDIUMTEXT）。'],
      lmn_sys_role: ['已无 data_scope 列；范围见 lmn_sys_user_scope。'],
      lmn_app_notice: [
        'uk (biz_type, biz_ref_id) 业务通知幂等；手工广播 biz 可空。',
        'scope=WARD 时按 ward_code 实时匹配，不写 recipient；LIST 才写行（不含发送人本人）。',
        'level=NORMAL/IMPORTANT；screen_enabled=1 才进大屏（DASH）；withdrawn_at 非空即对客户端不可见。',
        '与 SSE 有关：发送/撤回/确认推 NOTICE_CHANGED（全连接广播，客户端按 scope/wardCode/empNos/screenEnabled 过滤）；质控下发等可写 biz_type=QC_CHECK_START。',
        '列表、已读、确认共用同一可见性判定；DASH 或 forScreen=true 时 screenOnly 生效，未发往大屏的通知不能在大屏已读或确认。',
      ],
      lmn_app_notice_recipient: ['FK notice_id CASCADE；emp_no 软关联工号。'],
      lmn_app_notice_read: ['FK notice_id CASCADE；主键 (notice_id, emp_no)；ack_at 仅 IMPORTANT 确认，普通消息恒空。'],
      lmn_app_release: [
        'app_id：mob_nur_qc / mobile_nursing；platform 现仅 ANDROID。',
        'apk_url 存 /uploads/...；published=1 才对 App 可见。',
      ],
    },
  },
  sheet: {
    label: '医疗文书（lmn_sheet_）',
    names: [
      'lmn_sheet',
      'lmn_sheet_item',
      'lmn_sheet_item_option',
      'lmn_sheet_record',
      'lmn_sheet_record_detail',
      'lmn_sheet_usage',
    ],
    use: {
      lmn_sheet: '文书模板，一码一行（无版本）；category 对齐 SHEET_CATEGORY（含 EVENT/AE_*）。',
      lmn_sheet_item: '文书字段定义与脚本。',
      lmn_sheet_item_option: '静态选项；动态脚本选项不入库。',
      lmn_sheet_record: '一次填写；病人挂在本表。',
      lmn_sheet_record_detail: '填写明细；不含病人列。',
      lmn_sheet_usage: '护士个人文书使用次数；评估页「常用」排序，不进 SHEET_CATEGORY。',
    },
    notes: {
      lmn_sheet: [
        '主键 code；维护列表直接读本表。',
        'category=EVENT 为事件发生报告（AE_FALL 等）；归档后 care 规则 createAdverse → lmn_qc_adverse_event。',
        'RISK_* 仅评估开停措施，不立案；评估 ≠ 事件。',
      ],
      lmn_sheet_record: [
        'patient_id / cure_no 必填，visit_id 可空；软关联 lmn_patient / lmn_visit，无 FK。保存时按 cure_no 查询权威就诊身份，拒绝显式身份或历史身份不一致。',
        '有填写时模板不能硬删（FK 无 CASCADE）。',
        'AE_* 归档：source_record_id = 本表 id，质控侧幂等。',
        'ca_sign_json：CA 证据位，建议含 provider/contentHash/certSn/signedAt/raw/sealUrl；现阶段可空，不接厂商。',
        '草稿保存 / 归档均为条件更新（status + 归属）：并发改状态命中 0 行 → 409；重复归档 → 409；recordId 或子文书不属于该 cure_no → 400。TableSheet 子文书随父请求由类级 ConstraintValidator 逐项校验，不依赖 JVM 泛型级联。',
      ],
      lmn_sheet_record_detail: ['field_code 软对齐 lmn_sheet_item.code。'],
      lmn_sheet_usage: ['主键 (user_code, sheet_code)；工号/文书码软关联。'],
    },
  },
  patient: {
    label: '病人与就诊（lmn_）',
    names: ['lmn_patient', 'lmn_visit', 'lmn_visit_risk', 'lmn_allergy'],
    use: {
      lmn_patient: '患者主索引（人）；跨多次住院不变。病案号 medical_record_no。',
      lmn_visit: '一次住院/就诊；床位卡主数据源。诊疗号 cure_no；HIS 就诊号 his_visit_id。责医/责护为当前镜像列。',
      lmn_visit_risk: '就诊风险标签。',
      lmn_allergy: '过敏史：同时挂病案号 medical_record_no 与来源就诊诊疗号 cure_no。',
    },
    notes: {
      lmn_visit: [
        'ward_code 对齐 lmn_sys_dept.his_code（读侧兼容 code）。',
        '床位卡 SQL 默认只查在床状态（VisitStatuses）。',
        'nurse_level 对齐 lmn_sys_metadata(NURSE_LEVEL).code。',
        'duty_doctor_* / duty_nurse_* 为 HIS 当前镜像，无责任医护子表。',
        'his_visit_id 唯一；可空时多个 NULL 允许。无 hosp_no。',
      ],
      lmn_allergy: ['UNIQUE(medical_record_no, allergen_code)。', 'patient_id 可空，无外键。'],
    },
  },
  hand: {
    label: '护理交班（lmn_hand_）',
    names: [
      'lmn_hand_shift_tpl',
      'lmn_hand_shift',
      'lmn_hand_patient',
      'lmn_hand_patient_model',
      'lmn_hand_patient_model_rule',
    ],
    use: {
      lmn_hand_shift_tpl: '班次模板：全院 GLOBAL + 病区覆盖 WARD。',
      lmn_hand_shift: '某病区某日某班次交班单。',
      lmn_hand_patient: '交班病人行：时刻快照 + 要点/SBAR。',
      lmn_hand_patient_model: '交班填写模型（普通/SBAR/出院等）。',
      lmn_hand_patient_model_rule: '模型匹配规则（JSONata；病区 scope + when）。',
    },
    notes: {
      lmn_hand_shift_tpl: [
        '病区有启用模板则整套覆盖全院，不混拼。',
        'GLOBAL 的 ward_code 存空串。',
      ],
      lmn_hand_shift: [
        'active_key = UPPER(ward)|date|UPPER(type)，有效单唯一；CANCELLED 置空可再建。',
        'ward_code / 工号软关联。',
      ],
      lmn_hand_patient: ['快照保证历史不随转床失真；visit_id 软关联。'],
      lmn_hand_patient_model_rule: [
        'match 上下文见 HandPatientModelResolver.buildEvalInput：visitId/patientId/cureNo/bedNo/name/sex/ageText/nurseLevel/dangerLevel/diagnosis/riskTags/status + category/hasDanger。',
        '字段语义对齐本页 lmn_visit、lmn_patient；concrete 规则先于 true 兜底。',
      ],
    },
  },
  medteam: {
    label: '医疗组（lmn_med_）',
    names: ['lmn_med_team', 'lmn_med_team_member'],
    use: {
      lmn_med_team: '医疗组挂病区；ward_code 优先 his。',
      lmn_med_team_member: '组成员；user_id 软关联 lmn_sys_user。',
    },
    notes: {
      lmn_med_team: ['索引 (ward_code, enabled)。', '成员须属该病区 scope（应用层校验）。'],
      lmn_med_team_member: ['同组 UNIQUE(team_id, user_id)；删组 CASCADE 成员。'],
    },
  },
  care: {
    label: '护理计划（lmn_care_ / lmn_nurse_task）',
    names: [
      'lmn_care_tpl',
      'lmn_care_tpl_item',
      'lmn_care_rule',
      'lmn_care_plan',
      'lmn_care_item',
      'lmn_nurse_task',
    ],
    use: {
      lmn_care_tpl: '计划包模板；规则 then 使用 applyTpl / stopTpl 引用 code，计划糖衣 addTpl 展开为 applyTpl。',
      lmn_care_tpl_item: '模板措施；patrol 用 freq（ST / 国标命名码 / qNh）；exec_type 区分类型。',
      lmn_care_rule: '触发规则（SHEET 归档 / TASK 完成 / HIS 入站 / HIS 出站）；branches_json 有序分支；ward_scope 限定病区。',
      lmn_care_plan: '病人身上的计划包实例。',
      lmn_care_item: '病人措施实例；next_plan_time 是间隔滚动水位。',
      lmn_nurse_task: '统一护理任务队列（巡视/文书/危急/手术/HIS通知/质控交证等）；用药/皮试/标本/护理治疗两类走 lmn_bedside_work、输血走 lmn_blood_*，均不进本表（his_care 已退役）。',
    },
    notes: {
      lmn_care_tpl: [
        'mutex_group 只在开计划时可能抄到 lmn_care_plan；引擎互斥只看 lmn_care_rule.mutex_group。',
        'ward_scope：* 全部；否则逗号分隔多选病区码（配置字段；触发过滤以规则 ward_scope 为准）。',
        '无 FK；与 lmn_care_tpl_item / lmn_care_plan 软关联。',
      ],
      lmn_care_tpl_item: [
        '频次对齐 CV06.00.228 值含义 + TID/QN；exec_type 见 care-schema。',
        'UNIQUE(tpl_code, item_code)。',
      ],
      lmn_care_rule: [
        'source_type=SHEET 时 source_code=文书码（如 RISK_FALL）；source_type=TASK 时 source_code=TASK_COMPLETED。',
        'ward_scope：*（或空）匹配全部病区；否则逗号分隔多选病区码（忽略大小写）。引擎按病人当前 lmn_visit.ward_code 过滤；病区未知时仅 * 可命中。',
        '匹配顺序：ward_scope → branches_json（短路取首个命中）→ 同 mutex_group 只应用优先级最高的一条。',
        'then 动作白名单仅 applyTpl / stopTpl / riskTag / createAdverse；promptMeasures 不是独立动作，而是 applyTpl 命中非默认措施时返回的勾选提示。',
        'AE_* 归档：createAdverse → lmn_qc_adverse_event（source_record_id 幂等）；可并列 applyTpl 复评。',
        '跌倒中高危用 applyTpl 开 FALL_CARE；皮试结果已由床旁结果步骤出站，不创建皮试任务。',
      ],
      lmn_care_plan: [
        'status：1 生效 / 2 已停止 / 3 已取消。',
        'cure_no / visit_id 软关联就诊；开计划时写入 ward_code（来自就诊）。',
      ],
      lmn_care_item: [
        'freq=ST 时 next_plan_time 为空，不参与滚动。',
        'source_record_time/source_submit_time 保存来源评估时间快照，用于新旧批次比较，避免回查文书缺失时间。',
        '索引 idx_lmn_care_item_roll (status, next_plan_time)。',
      ],
      lmn_nurse_task: [
        'status：1 待办 / 2 已完成 / 3 已取消 / 4 已超时 / 5 不需要执行 / 6 执行已取消 / 7 超时执行。',
        'source_type + source_ref_id UNIQUE（source_ref_id 可空，MySQL 允许多 NULL）。',
        'task_type 现行：his_task / patrol / sheet / 质控交证类等；危急值独立表 lmn_critical_value；床旁类见 lmn_bedside_work，输血见 lmn_blood_*。',
        '任务类型配置在 TASK.{taskType}（beforeComplete / sheetCode 等）。',
        'CRITICAL：写独立表 lmn_critical_value，通知型本地签收留痕（零出站）。SURGERY：入站落 lmn_surgery 台账并同步 1 条 his_surgery_notice 纯告知任务（source_type=SURGERY、status=6、source_ref_id=surgeryId；取消置 2）；术前护理包与 SURGERY 风险标由规则（hasOpenSurgery）派生，取消走 stopTpl；旧的可执行 his_surgery 任务已退役。',
        'EXEC_PLAN_* 全部走床旁（用药/皮试/标本/护理治疗两类）；未映射 orderClass 跳过不建任务（映射归 adapter）；发血/血袋入站写 lmn_blood_*。',
        '完成：待办→2；超时→7。外部取消：待办/超时→3；已完成/超时执行→6。',
        '间隔任务由 NurseTaskRollService 滚动；status=5 仍可用于其它业务「无需执行」。',
        '批量完成单次上限 50 条（超出 400「请分批提交」）；证据表单按 payload 做 CAS，并发被改 → 409。',
      ],
    },
  },
  critical: {
    label: '危急值（lmn_critical_value）',
    names: ['lmn_critical_value'],
    use: {
      lmn_critical_value: 'HIS 危急值入站台账与本地签收状态；通知型业务，不进护理任务、不回写 HIS。',
    },
    notes: {
      lmn_critical_value: [
        'critical_id 唯一幂等；kind=LAB 检验 / EXAM 检查。',
        'status=-1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废；签收只写本地 sign_off_*。',
        'ward_code / cure_no 是报告时快照；payload 保留标准 IntegrationMessage 中的业务字段。',
      ],
    },
  },
  bedside: {
    label: '床旁执行（lmn_bedside_）',
    names: ['lmn_bedside_flow_step', 'lmn_bedside_work', 'lmn_bedside_event'],
    use: {
      lmn_bedside_flow_step: '床旁流程步骤配置（全院唯一一套）；category 为七类标准类别，按 sort_no 线性推进；action 为开放标准动作，配置动作与实际出站分离。',
      lmn_bedside_work: '床旁作业主表（口服/注射/输液/皮试/抽血/护理治疗）；只存 current_action 单指针，不进护理任务清单。',
      lmn_bedside_event: '执行时间轴 + 出站幂等箱；subject_key=BE-WORK:{workId}:{ACTION}。',
    },
    notes: {
      lmn_bedside_flow_step: [
        'category：MED_ORAL|MED_INJECT|INFUSION|SKIN|SPECIMEN|CARE_OP|CARE_OP_SCAN；UNIQUE(category, flow_version, action)。',
        '流程配置无 ward_code：全院只有一套流程；病区编码只用于双人核对与数据权限。',
        'step_type：EXEC / TOUR（intervalMinutes + enforceInterval 满时长闸门）/ RECORD（仅此类型可配 sheetCode，打开并归档文书）；is_entry=1 为独立入口，不推进主链。',
        'his_writeback 是该步骤唯一的回写开关（无流程级总阀）：1=执行前必须取得 HIS 明确 ACK；0=只记 LOCAL；ACK-first 失败不落事件、不推进指针。',
        'ui_options JSON：requireSecondCheck / intervalMinutes / enforceInterval / sheetCode / resultStep / extractJsonata / promptRates；scan_json 与 TASK.* 同源 DSL。',
        '活配置：改排序或停用步骤立即影响在途作业，没有 phase_snapshot 快照；任何步骤都可停用、删除或改动作编码（编辑按行 id 原地更新，改码与既有动作冲突会被拒绝）。',
        '灌数：gradlew restoreBedsideFlowStep 或 restorePlatBaseline；平台端「数据维护 → 床旁流程」。',
      ],
      lmn_bedside_work: [
        'status：-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废；逾期不改状态，按 due_time 在读路径计算（idx_bedside_work_due）。',
        'category / flow_version 建单时写入；current_action 是当前待完成动作，步骤配置变更即时生效。',
        'source_type + source_ref_id UNIQUE 幂等；输血独立 lmn_blood_*。',
        '统一执行入口 POST /api/bedside/works/{id}/steps/{action}；各 StepHandler 只承载类别语义差异。',
        '任意可编辑的最后一步完成即结束作业，不依赖固定 END/RESULT 节点；末步先保留 current_action，再以 status+current_action 条件 markDone，CAS 失败回滚为 409。',
        'RECORD 步骤只认当前 step_type=RECORD 且 ui_options.sheetCode 匹配的文书；归档联动与作业推进同事务，重复或错步归档不推进。',
      ],
      lmn_bedside_event: [
        'FK work_id → lmn_bedside_work ON DELETE CASCADE；UNIQUE(subject_key)。',
        'outbound_status 只有 SUCCESS/LOCAL；request_id=BE-WORK:{workId}:{ACTION}，HIS 未 ACK 时不落事件。',
        'EXEC 步骤 HIS 失败阻断本地推进；重新提交原动作并复用同一 requestId。',
        '双人核对真校验写 oper_*/other_*；staff.* 扫码项不参与自校验。',
      ],
    },
  },
  transfusion: {
    label: '输血执行（lmn_blood_）',
    names: [
      'lmn_blood_transfusion',
      'lmn_blood_bag',
      'lmn_blood_check',
      'lmn_blood_event',
      'lmn_blood_flow_step',
    ],
    use: {
      lmn_blood_transfusion: '输血执行病例（护理视角，一次输血过程）；HIS 发血/申请单号只读快照。',
      lmn_blood_bag: '血袋执行主表；status + current_action 单指针驱动流程；一病例多袋。',
      lmn_blood_check: '输血核对（核收 / 退血 / 床旁双人核对）；按 bag_id + check_type 唯一。',
      lmn_blood_event: '输血执行事件与出站幂等；时间轴 + 标准 ACK 留痕；无独立重试流水。',
      lmn_blood_flow_step: '输血流程步骤配置（全院唯一一套）；category=BLOOD，action 即出站动作，is_entry 标记独立入口。',
    },
    notes: {
      lmn_blood_transfusion: [
        'status：ISSUED/RECEIVED/INFUSING/ENDED/COMPLETED/REACTION/CANCELLED/VOIDED；reaction_flag 标记输血反应。',
        'UNIQUE(transfusion_no)；category 默认 BLOOD、flow_version 建单时写入。',
        '不维护 HIS 用血申请：request_no 仅作只读快照。',
      ],
      lmn_blood_bag: [
        'UNIQUE(transfusion_id, bag_no)；FK transfusion_id → lmn_blood_transfusion CASCADE。',
        'current_action 指向当前待完成动作；流程为活配置，停用节点自动跳步。',
        'started_at / ended_at 作为 TOUR 巡视时长卡点基准（END 前用开始、END 后用结束）。',
        'status=CANCELLED/VOIDED/已完成(1) 时自定义 EXEC/TOUR 步骤一律 409 且不出站；RETURNED 不拦（回收后仍要执行 DESTROY）。DESTROY 不是状态：完成只把 status 置 1，环节仍为 RETURNED。',
        'markStarted/markEnded/markReturned/advanceAction 均带状态与 current_action 条件，命中 0 行 → 409；迟到 ACK 不能回写旧指针。无 markObserving 独立阶段。',
        '末步无下一步时，同一条 status + current_action 条件 UPDATE 将 current_action 置空并写结论 1，不要求必须存在名为 END 的步骤。',
      ],
      lmn_blood_check: [
        'check_type：BEDSIDE 床旁双人核对 / ISSUE 核收核对等；双人核对校验复核人≠操作人、在职、本病区。',
        'FK transfusion_id / bag_id → 病例 / 血袋 CASCADE。',
      ],
      lmn_blood_event: [
        'UNIQUE(subject_key)=BE-BAG:{bagId}:{ACTION}；FK transfusion_id CASCADE。',
        'outbound_status 只有 SUCCESS/LOCAL；HIS 非 ACK 时不落事件、不推进，操作人重新提交原动作。',
        'action 为流程/医院自定义步骤；adapter 负责映射厂家事件码，护理库不存厂家编码。',
        '输血反应事件按 bag_id + action 幂等；已有反应事件时重复提交返回 409，不再次出站或归档。',
      ],
      lmn_blood_flow_step: [
        'UNIQUE(category, flow_version, action)；无 ward_code，全院唯一流程；所有步骤均可停用、删除或改动作编码，没有受保护核心节点。',
        '默认线性主链 RECEIVE → PRE_ASSESS → START → TOUR → OBSERVE → VITAL → END → POST_OBSERVE → POST_ASSESS → RECYCLE → DESTROY → RECORD；is_entry=1 的步骤（如 REACTION）不参与推进，且入口必须是 RECORD 并配 sheetCode（保存校验）。',
        'ui_options：requireSecondCheck / intervalMinutes / enforceInterval / sheetCode / availableStages / extractJsonata。',
        'his_writeback 是该步骤唯一的回写开关（无流程级总阀）：1=执行前必须取得 HIS 明确 ACK，0=只记 LOCAL；ACK 前零写入。',
        '灌数：restore/lmn_blood_flow_step.sql（进平台基线）；gradlew seedBloodFlowRecordSteps 可补文书节点。',
      ],
    },
  },
  surgery: {
    label: '手术台账（lmn_surgery）',
    names: ['lmn_surgery'],
    use: {
      lmn_surgery: '手术安排台账：一台手术一行；HIS SURGERY_SCHEDULED / SURGERY_INFO_UPDATED 幂等写入，取消/完成只改状态不删行；术前动作由规则 PRE_OP_CARE 护理包派生（不再建可执行任务投影），另同步一条 his_surgery_notice 纯告知任务（source_type=SURGERY、status=6）；交班手术重点读本表。',
    },
    notes: {
      lmn_surgery: [
        'UNIQUE(cure_no, his_surgery_id)：同一就诊内手术号唯一，跨就诊互不影响。',
        'status：SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED；归一在应用层 SurgeryStatuses，DDL 不设 CHECK（可扩展）。',
        '体温单手术日/术后日数由 usp_temp_sheet_week 从本表取最早未取消手术排期日。',
        'last_payload 留最近原始报文；入站流水 30 天清理后仍可追溯。',
      ],
    },
  },
  vital: {
    label: '体温单与出入量（lmn_vital_）',
    names: ['lmn_vital_sign_item', 'lmn_vital_day_item', 'lmn_vital_item', 'lmn_vital_record'],
    use: {
      lmn_vital_sign_item: '体温单体征项配置：图内 CHART 固定项与扩充 EXTRA；启用/单位/上下限/排序。',
      lmn_vital_day_item: '体温单日项目配置（底栏槽 / 文书 mapping）；唯一真相。',
      lmn_vital_item: '体征/出入量时点明细；item_code 区分体温脉搏等与入出量；按 cure_no + record_time 查询。',
      lmn_vital_record: '体温单保存记录（总表）：一个逻辑记录（同一时点 / 同一天）一条，存当前版 items_json 与 CA 签名预留位；与项表按 group_id 软关联。',
    },
    notes: {
      lmn_vital_sign_item: [
        'code 写入 lmn_vital_item.item_code；kind=CHART|EXTRA；UNIQUE(code)。',
        'CHART 仅 temp/pulse/hr/resp/bp/pain，保存时 6 项必须齐全（可停用）；EXTRA 不可占用保留码。',
        '维护页 PUT /api/vital-sign-items 全量替换（plat:access）；扩充项只录表不进曲线。',
      ],
      lmn_vital_day_item: [
        'code 写入 lmn_vital_item.item_code；chart_key 进标准底栏；mapping 对齐 SHEET_MAPPING。',
        '缺省行随 createSheetTables / 种子灌入当前 DDL，禁止启动 Ensure 补丁。',
      ],
      lmn_vital_item: [
        'visit_id / cure_no / patient_id 软关联就诊与病人，无 FK。',
        '出入量独立模块已下线；入出量可走文书 IO_RECORD 或本表历史 item。',
        '每次保存先删同逻辑记录旧项再写新项；项表只保留当前版，不做历史。',
      ],
      lmn_vital_record: [
        'UNIQUE(group_id)；UNIQUE(cure_no, record_kind, record_time) 保证同一时点/同一天只有一条总表。',
        'record_kind=SLOT 时点体征 / DAY 日项目；items_json 为当前版项快照，每次保存覆盖更新。',
        'ca_sign_json 为第三方 CA 签名结果预留位（未接入时为空）；本期不实现签名逻辑。',
        '总表与项表按 group_id 软关联，不新增 record_id，兼容现有周视图存储过程。',
      ],
    },
  },
  bedlayout: {
    label: 'UI 布局（lmn_ui_layout）',
    names: ['lmn_ui_layout'],
    use: {
      lmn_ui_layout: '通用 UI 布局 JSON；layout_type 区分类别（BED_CARD 床卡等）；GLOBAL 全院默认，WARD 病区覆盖。',
    },
    notes: {
      lmn_ui_layout: [
        'UNIQUE(layout_type, scope, ward_code)；GLOBAL 的 ward_code 存空串。',
        '读：有 WARD 用病区，否则 GLOBAL；都无则前端程序内置。',
      ],
    },
  },
  his: {
    label: 'HIS 镜像（his_）',
    names: [
      'lmn_his_inbound_log',
      'lmn_his_outbound_log',
      'his_order',
      'his_lab_report',
      'his_lab_result_item',
      'his_exam_report',
    ],
    use: {
      lmn_his_inbound_log: '入站报文审计与幂等；夜间按 received_at 清理。',
      lmn_his_outbound_log: '护理出站投递审计；幂等键为 request_id + category + action。',
      his_order: 'HIS 医嘱镜像；护理只读列表。饮食/护理级别不进本表（写就诊属性）。',
      his_lab_report: '检验报告头。',
      his_lab_result_item: '检验结果明细。',
      his_exam_report: '检查报告。',
    },
    notes: {
      lmn_his_inbound_log: ['入站幂等与报文留存；夜间按 received_at 删除。'],
      lmn_his_outbound_log: ['UNIQUE(request_id, category, action)；status=PENDING/SUCCESS/DUPLICATE/FAILED/UNSUPPORTED。无 next_retry_at 或自动重试调度；失败后只允许重新提交原业务动作并复用原幂等键。'],
      his_order: [
        '可带 skin_test_required / skin_test_result（HIS 镜像字段）。',
        '无独立执行计划镜像表：床旁类（含护理治疗两类）写 lmn_bedside_work，输血写 lmn_blood_*；危急值写 lmn_critical_value；HIS_TASK 写 lmn_nurse_task；手术安排写 lmn_surgery，由护理规则派生术前措施。',
      ],
    },
  },
  upload: {
    label: '上传资源（lmn_upload_）',
    names: ['lmn_upload_resource'],
    use: {
      lmn_upload_resource: '通用上传元数据；文件落盘 nursing.upload.dir，按 category 区分模块。',
    },
    notes: {
      lmn_upload_resource: [
        'category 如 USER_AVATAR / DASH_EDU；url 对外唯一。',
        'ward_code 可选，大屏宣教等按病区过滤。',
      ],
    },
  },
  qc: {
    label: '护理质控（lmn_qc_）',
    names: [
      'lmn_qc_adverse_event',
      'lmn_qc_adverse_rca',
      'lmn_qc_adverse_action',
      'lmn_qc_checklist',
      'lmn_qc_checklist_item',
      'lmn_qc_check_plan',
      'lmn_qc_check_record',
      'lmn_qc_check_score',
      'lmn_qc_check_issue',
      'lmn_qc_check_assignee_tpl',
      'lmn_qc_check_assignee_tpl_item',
      'lmn_qc_risk_case',
      'lmn_qc_risk_measure',
      'lmn_qc_kpi_indicator',
      'lmn_qc_kpi_target',
      'lmn_qc_kpi_period',
      'lmn_qc_kpi_value',
    ],
    use: {
      lmn_qc_adverse_event: '不良事件台账（非病历）；立案来自护理 AE_* 归档 createAdverse。',
      lmn_qc_adverse_rca: '事件分析与 RCA；1 事件 ≤1 行。',
      lmn_qc_adverse_action: '整改措施与效果追踪；1 事件 N 行。',
      lmn_qc_checklist: '质控检查表模板（INSPECT/SELF/MIXED）。',
      lmn_qc_checklist_item: '检查表条目；可挂证据要求；混合表按 item_role 分检查/自查。',
      lmn_qc_check_plan: '质控检查计划（病区×日×执行人）；可同批 batch_no。',
      lmn_qc_check_record: '检查执行记录（打分汇总）。',
      lmn_qc_check_score: '条目得分与证据 JSON。',
      lmn_qc_check_issue: '检查问题与整改（证据交证，可同步护理任务）。',
      lmn_qc_check_assignee_tpl: '病区+执行人模板（新建计划套用）。',
      lmn_qc_check_assignee_tpl_item: '模板明细：病区 → 执行人。',
      lmn_qc_risk_case: '高危风险个案（认定/在监/转归）；风险码对齐 RISK_TAG。',
      lmn_qc_risk_measure: '高危加码措施；自定义一次性或引用 care_tpl；可交证。',
      lmn_qc_kpi_indicator: '质量指标定义（核算口径在 calc_proc）。',
      lmn_qc_kpi_target: '质量指标目标值（院配；空 ward=全院）。',
      lmn_qc_kpi_period: '质量指标统计周期（病区×月）。',
      lmn_qc_kpi_value: '质量指标核算值（分子分母/率/告警）。',
    },
    notes: {
      lmn_qc_adverse_event: [
        '前缀强制 lmn_qc_（见 .cursor/rules/nursing-server.mdc）；不进 lmn_sheet_*。',
        'occurrence_kind：HAPPENED / HAZARD；status：SUBMITTED→REVIEWING→ANALYZING→IMPROVING→TRACKING→CLOSED（可退回 RETURNED）。',
        'source_record_id UNIQUE 幂等；source_sheet_code=AE_*；ward_code 数据范围。',
        '质控不做手工上报；权限 qc:access + qc:adverse:view。',
      ],
      lmn_qc_adverse_rca: [
        'FK event_id → lmn_qc_adverse_event CASCADE。',
        'responsibility：WARD / PROCESS / PERSON / MIXED；finalized=1 定稿后进整改。',
      ],
      lmn_qc_adverse_action: [
        'FK event_id CASCADE；status OPEN/DONE；followup_result EFFECTIVE/PARTIAL/INEFFECTIVE。',
        '措施齐 → start-tracking；追踪齐 → close。',
      ],
      lmn_qc_checklist: ['mode：INSPECT/SELF/MIXED；uk code。'],
      lmn_qc_checklist_item: [
        'FK checklist_id CASCADE；item_role=INSPECT|SELF；evidence_reqs JSON。',
      ],
      lmn_qc_check_plan: [
        'status：PLANNED→IN_PROGRESS→DONE→IMPROVING→CLOSED（可 CANCELLED）。',
        'FK checklist_id；ward_code 数据范围。',
      ],
      lmn_qc_check_record: ['FK plan_id / checklist_id；status DRAFT/SUBMITTED。'],
      lmn_qc_check_score: [
        'UNIQUE(record_id, item_id)；result PASS/FAIL/NA；evidence_forms JSON。',
      ],
      lmn_qc_check_issue: [
        'severity MINOR/MAJOR/CRITICAL；整改证据 evidence_forms；可同步护理质控任务。',
      ],
      lmn_qc_check_assignee_tpl: ['uk name；下发计划时套用病区执行人。'],
      lmn_qc_check_assignee_tpl_item: ['UNIQUE(tpl_id, ward_code)；FK tpl CASCADE。'],
      lmn_qc_risk_case: [
        'status ACTIVE/CLEARED/CANCELLED；source RULE/MANUAL/ASSESS。',
        'active_key=cureNo#RISK_CODE 防并发双开；转归/取消置空。',
        'cure_no 软关联就诊；RISK_TAG.reserved2=QC 可入册。',
      ],
      lmn_qc_risk_measure: [
        'FK case_id CASCADE；source CUSTOM|CARE_TPL；status -1 待完成 / 1 已完成 / 2 已取消。',
        'care_item_id 精确关联 CARE_TPL 的 lmn_care_item.id；关联实例停止后旧台账投影为已取消，同码重开不复活旧台账。',
        '详情返回全部评估批次；PC/质控 App 默认筛选未执行+已执行，取消项切全部/已取消查看，高危来源措施再次勾选时重开。',
        '定时巡视开到护理计划，不落 OPEN 措施行。',
      ],
      lmn_qc_kpi_indicator: [
        '主键 code（NQI_*）；unit PER_MILL/PERCENT/COUNT；calc_proc 默认 usp_qc_kpi_calc。',
      ],
      lmn_qc_kpi_target: ['UNIQUE(indicator_code, ward_code)；ward 空=全院。'],
      lmn_qc_kpi_period: ['UNIQUE(period_ym, ward_code)；status DRAFT/CONFIRMED。周键非法（序号越界或该年无第 53 周的 W53）直接 400，不再静默滚到次年。'],
      lmn_qc_kpi_value: [
        'FK period_id CASCADE；UNIQUE(period_id, indicator_code)。',
        'source AUTO/MANUAL/MIXED；alert=1 超目标；calc_status OK/FAILED/NO_DENOM。',
      ],
    },
  },
}

function emitField(f) {
  const def = f.def == null ? 'null' : `'${esc(f.def)}'`
  return `f('${esc(f.name)}', '${esc(f.type)}', ${f.nullable}, ${def}, '${esc(f.comment)}')`
}

function emitTable(tbl, use, notes) {
  const fields = tbl.fields.map(emitField).join(',\n        ')
  const arr = (a) => (a && a.length ? `[${a.map((x) => `'${esc(x)}'`).join(', ')}]` : 'null')
  return `t('${esc(tbl.name)}', {
      comment: '${esc(tbl.comment)}',
      use: '${esc(use || tbl.comment)}',
      pk: ${arr(tbl.pk)},
      uk: ${arr(tbl.uk)},
      ck: ${arr(tbl.ck)},
      fk: ${arr(tbl.fk)},
      idx: ${arr(tbl.idx)},
      fields: [
        ${fields}
      ],
      notes: ${notes && notes.length ? `[${notes.map((n) => `'${esc(n)}'`).join(', ')}]` : 'null'},
    })`
}

function camel(name) {
  return name.replace(/_([a-z])/g, (_, c) => c.toUpperCase())
}

const counts = {
  sys: groups.sys.names.length,
  sheet: groups.sheet.names.length,
  patient: groups.patient.names.length,
  hand: groups.hand.names.length,
  medteam: groups.medteam.names.length,
  care: groups.care.names.length,
  critical: groups.critical.names.length,
  bedside: groups.bedside.names.length,
  transfusion: groups.transfusion.names.length,
  surgery: groups.surgery.names.length,
  vital: groups.vital.names.length,
  bedlayout: groups.bedlayout.names.length,
  his: groups.his.names.length,
  upload: groups.upload.names.length,
  qc: groups.qc.names.length,
}
const total =
  counts.sys +
  counts.sheet +
  counts.patient +
  counts.hand +
  counts.medteam +
  counts.  care +
  counts.critical +
  counts.bedside +
  counts.transfusion +
  counts.surgery +
  counts.vital +
  counts.bedlayout +
  counts.his +
  counts.upload +
  counts.qc

let out = `/* 数据库设计介绍 · 由 docs/实施与AI/database/gen-data.js 根据 seed MySQL DDL 生成 */
/* 源：server/nursing-server/src/seed/resources/db/*-schema-mysql.sql · 共 ${total} 张表（解析到 ${allTables.length}） */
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
        text: '立健护理系统共 ${total} 张表，分十五域：职工权限/通知发版 lmn_sys_+lmn_app_（${counts.sys}）、文书 lmn_sheet_（${counts.sheet}）、病人 lmn_（${counts.patient}）、交班 lmn_hand_（${counts.hand}）、医疗组 lmn_med_（${counts.medteam}）、护理计划 lmn_care_/lmn_nurse_task（${counts.care}）、危急值 lmn_critical_value（${counts.critical}）、床旁执行 lmn_bedside_（${counts.bedside}）、输血执行 lmn_blood_（${counts.transfusion}）、手术台账 lmn_surgery（${counts.surgery}）、体温体征 lmn_vital_（${counts.vital}）、UI 布局 lmn_ui_layout（${counts.bedlayout}）、HIS 镜像 his_（${counts.his}）、上传 lmn_upload_（${counts.upload}）、质控 lmn_qc_（${counts.qc}）。立健自有表前缀 lmn_（质控强制 lmn_qc_），HIS 镜像前缀 his_。DDL/业务 SQL 一律 MySQL 语法；部署可用 OceanBase MySQL 模式。输血已独立到 lmn_blood_*（不再用床旁 BLOOD 作业）；床旁与输血流程配置均为全院唯一一套，无病区维度。发药/退药核对表（lmn_dispense_check / his_dispense*）已随 2026-11-12 模块下线移除，本字典不含相关表；存量库可能仍保留 his_dispense* 残留旧表，业务不用。HIS 的 OI0089/OI0223 报文由 adapter 接收即忽略、不落库。',
      },
      { type: 'table', caption: '库连接（同一实例两库名）', head: ['场景', '库名', 'JDBC URL 示例', '账号'], rows: [
        ['本地开发（仓库默认）', 'nursing_dev', 'jdbc:mysql://主机:2883/nursing_dev', '见 application-mysql.properties'],
        ['服务器 / 测试发布', 'nursing', 'jdbc:mysql://主机:2883/nursing', '外置 application-mysql.properties'],
      ] },
      {
        type: 'pre',
        text: '# application.properties\\nspring.profiles.active=mysql',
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
        ['lmn_sys_ / lmn_app_', '${counts.sys}', 'lmn_sys_user / lmn_app_notice / lmn_app_release'],
        ['lmn_sheet_', '${counts.sheet}', 'lmn_sheet / lmn_sheet_record'],
        ['lmn_ 病人', '${counts.patient}', 'lmn_patient / lmn_visit'],
        ['lmn_hand_', '${counts.hand}', 'lmn_hand_shift / lmn_hand_shift_tpl'],
        ['lmn_med_', '${counts.medteam}', 'lmn_med_team / lmn_med_team_member'],
        ['lmn_care_ / lmn_nurse_task', '${counts.care}', 'lmn_care_rule / lmn_nurse_task'],
        ['lmn_critical_value', '${counts.critical}', 'lmn_critical_value'],
        ['lmn_bedside_', '${counts.bedside}', 'lmn_bedside_flow_step / work / event'],
        ['lmn_blood_', '${counts.transfusion}', 'transfusion / bag / check / event / flow_step'],
        ['lmn_surgery', '${counts.surgery}', 'lmn_surgery'],
        ['lmn_vital_', '${counts.vital}', 'lmn_vital_sign_item / day_item / item / record'],
        ['lmn_ui_layout', '${counts.bedlayout}', 'lmn_ui_layout'],
        ['his_', '${counts.his}', 'his_order / lmn_his_outbound_log'],
        ['lmn_upload_', '${counts.upload}', 'lmn_upload_resource'],
        ['lmn_qc_', '${counts.qc}', 'adverse / check* / risk* / kpi*'],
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
          '【权限】\\n' +
          'lmn_sys_user ──FK──> lmn_sys_dept (default_dept_id)\\n' +
          'lmn_sys_user <── lmn_sys_user_role ──> lmn_sys_role <── lmn_sys_role_permission ──> lmn_sys_permission\\n' +
          'lmn_sys_user <── lmn_sys_user_scope ···> lmn_sys_dept.code（软）\\n' +
          'lmn_sys_user <── lmn_sys_login_log（成功登录）\\n' +
          'lmn_sys_dept ──FK──> lmn_sys_dept (parent_id)\\n' +
          'lmn_app_notice <──FK── recipient / read；lmn_app_release（发版独立）\\n' +
          '\\n' +
          '【病人】\\n' +
          'lmn_patient <──FK── lmn_visit <──FK── lmn_visit_risk\\n' +
          'lmn_allergy：medical_record_no + cure_no（无 FK）\\n' +
          'lmn_visit.ward_code ···> lmn_sys_dept.his_code（软；API 双码解析）\\n' +
          '\\n' +
          '【文书】\\n' +
          'lmn_sheet <──FK── lmn_sheet_item <──FK── lmn_sheet_item_option\\n' +
          'lmn_sheet <──FK── lmn_sheet_record <──FK── lmn_sheet_record_detail\\n' +
          'lmn_sheet_record.patient_id / visit_id ···> lmn_patient / lmn_visit（软）\\n' +
          'lmn_sheet_usage ···> user_code / sheet_code（软；目录「常用」）\\n' +
          'category=EVENT（AE_*）归档 → care.createAdverse ···> lmn_qc_adverse_event\\n' +
          '\\n' +
          '【交班】\\n' +
          'lmn_hand_shift <──FK── lmn_hand_patient\\n' +
          'lmn_hand_shift.active_key UNIQUE（有效单）；ward ···> lmn_sys_dept（软）\\n' +
          'lmn_hand_shift_tpl（GLOBAL|WARD）···> lmn_hand_shift.shift_type\\n' +
          '\\n' +
          '【医疗组】\\n' +
          'lmn_med_team <──FK── lmn_med_team_member ···> lmn_sys_user.id（软）\\n' +
          'lmn_med_team.ward_code ···> lmn_sys_dept.his_code（软）\\n' +
          '\\n' +
          '【护理计划】（全软关联，无 FK）\\n' +
          'lmn_care_tpl 1···* lmn_care_tpl_item\\n' +
          'lmn_care_rule.then.addTpl/stopTpl ···> lmn_care_tpl.code\\n' +
          'lmn_care_rule.ward_scope ···> lmn_sys_dept.code（* 或逗号多选；引擎按 lmn_visit.ward_code 过滤）\\n' +
          '归档/任务完成命中 → lmn_care_plan ···> lmn_care_item ···> lmn_nurse_task（CARE_RULE）\\n' +
          'lmn_sheet_record 归档 → SHEET+sheet_code；任务完成 → TASK+TASK_COMPLETED\\n' +
          '\\n' +
          '【床旁执行】（全院唯一流程）\\n' +
          'lmn_bedside_flow_step（category × action；his_writeback 逐步骤回写；无 ward_code）\\n' +
          '入站 upsert → lmn_bedside_work（current_action 单指针）←FK── lmn_bedside_event（时间轴/幂等箱）\\n' +
          'EXEC_PLAN_*（口服/注射/输液/皮试/护理治疗两类）/ SPECIMEN_* → bedside；未映射 orderClass 跳过（映射归 adapter）\\n' +
          '统一执行：POST /api/bedside/works/{id}/steps/{action} → StepService → 类别 StepHandler → 事件出站\\n' +
          '\\n' +
          '【输血执行】（独立，不写床旁作业）\\n' +
          'lmn_blood_flow_step（全院唯一流程）→ lmn_blood_transfusion 1···* lmn_blood_bag（current_action）\\n' +
          'lmn_blood_bag ←FK── lmn_blood_check（核收/床旁双核）；lmn_blood_event（BE-BAG:{bagId}:{ACTION} 幂等）\\n' +
          '发血/血袋入站 → transfusion + bag；完成节点按 action 出站，adapter 映射厂家编码\\n' +
          '\\n' +
          '【护理任务仍入站直写】\\n' +
          'CRITICAL_RAISED → lmn_critical_value（独立危急值表）；SURGERY_SCHEDULED / SURGERY_INFO_UPDATED → lmn_surgery 台账 + 1 条 his_surgery_notice 纯告知任务（status=6；术前包/风险标由规则派生）\\n' +
          'CARE_RULE → NurseTaskRollService；质控交证亦可挂 nurse_task\\n' +
          '\\n' +
          '【体温 / 出入量】（软关联就诊）\\n' +
          'lmn_vital_sign_item（体征项配置）···> lmn_vital_item.item_code\\n' +
          'lmn_vital_day_item（配置）···> lmn_vital_item.item_code\\n' +
          'lmn_vital_record（总表，当前版 items_json + CA 预留）···> lmn_vital_item.group_id\\n' +
          'lmn_vital_record / lmn_vital_item ···> lmn_visit（visit_id / cure_no）\\n' +
          '\\n' +
          '【UI 布局】\\n' +
          'lmn_ui_layout UNIQUE(layout_type, scope, ward_code)；WARD.ward_code ···> lmn_sys_dept\\n' +
          'layout_type=BED_CARD / LABEL_* 等\\n' +
          '\\n' +
          '【上传】\\n' +
          'lmn_upload_resource（文件落盘；category / url）\\n' +
          '\\n' +
          '【质控】（台账非病历；前缀 lmn_qc_）\\n' +
          'AE_* → adverse_event <── rca / action\\n' +
          'checklist → plan → record → score / issue；assignee_tpl\\n' +
          'risk_case → risk_measure；kpi_indicator / target / period → value\\n' +
          '\\n' +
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
      { type: 'pre', text: 'lmn_sys_user ──< user_role >── lmn_sys_role ──< role_permission >── lmn_sys_permission\\nlmn_sys_user ──< user_scope ···> lmn_sys_dept.code（仅 WARD）\\nreserved 超管 → PermissionCodes.ALL，不依赖角色挂载' },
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
          'lmn_sheet (code, category←SHEET_CATEGORY) → lmn_sheet_item → lmn_sheet_item_option\\n' +
          'lmn_sheet_record → lmn_sheet_record_detail（软对齐 item.code）\\n' +
          '病人挂在 record，与 lmn_patient / lmn_visit 软关联\\n' +
          'EVENT/AE_* 归档 → createAdverse → lmn_qc_adverse_event（评估 RISK_* 不立案）',
      },
    ],
  }

  const patientModel = {
    id: 'patient-model',
    label: '病人与床位',
    blocks: [
      { type: 'h', text: '人 / 就诊' },
      { type: 'pre', text: 'lmn_patient 1──* lmn_visit 1──* staff / risk\\nlmn_allergy 挂 medical_record_no + cure_no\\n床位卡 = visit + patient + staff 联查' },
    ],
  }

  const handModel = {
    id: 'hand-model',
    label: '交班模型',
    blocks: [
      { type: 'h', text: '模板 + 交班单' },
      { type: 'pre', text: 'lmn_hand_shift_tpl (GLOBAL|WARD)\\nlmn_hand_shift (active_key 唯一) → lmn_hand_patient\\n建单只纳在床病人' },
    ],
  }

  const medteamModel = {
    id: 'medteam-model',
    label: '医疗组模型',
    blocks: [
      { type: 'h', text: '组与成员' },
      { type: 'pre', text: 'lmn_med_team (ward) → lmn_med_team_member ···> lmn_sys_user\\n成员须在该病区 scope 内' },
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
          'lmn_care_tpl → lmn_care_tpl_item（freq: ST | QD/BID/TID | q2h/q12h/q24h）\\n' +
          '事件 → lmn_care_rule（ward_scope → when → then）──addTpl──> lmn_care_plan → lmn_care_item → lmn_nurse_task(CARE_RULE)\\n' +
          'AE_* 归档 then.createAdverse → lmn_qc_adverse_event\\n' +
          'ward_scope=*|逗号多选病区码；对照 lmn_visit.ward_code\\n' +
          'SHEET 归档 / TASK 完成 afterCommit 触发；失败不回滚主业务\\n' +
          'NurseTaskRollService 按 lmn_care_item.next_plan_time 继续排间隔待办\\n' +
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
          'lmn_bedside_flow_step（一条作业类型=一条流程；EXEC/TOUR/RECORD + is_entry；全院唯一，无 ward_code）\\n' +
          '  UNIQUE(category, flow_version, action)，按 sort_no 线性推进\\n' +
          'lmn_bedside_work（status=-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废；current_action 单指针，无 phase_snapshot）\\n' +
          '  category=七类床旁类别；改配置立即影响在途作业（停用节点自动跳步）\\n' +
          'lmn_bedside_event（subject_key=BE-WORK:{workId}:{ACTION}；FK work_id CASCADE）\\n' +
          '  HIS 已 ACK 才落事件（SUCCESS/LOCAL）；失败零事件、零推进，重新提交原动作\\n' +
          '统一入口 POST /api/bedside/works/{id}/steps/{action}；action 即出站动作，adapter 映射厂家编码\\n' +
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
          'lmn_blood_transfusion（一次输血过程）1···* lmn_blood_bag（血袋，current_action 单指针）\\n' +
          'lmn_blood_bag ←FK── lmn_blood_check（核收/退血/床旁双人核对）\\n' +
          'lmn_blood_event（BE-BAG:{bagId}:{ACTION} 唯一；SUCCESS/LOCAL + 时间轴）\\n' +
          'lmn_blood_flow_step（category=BLOOD；RECEIVE→…→RECORD 主链，is_entry 独立入口）\\n' +
          '通用步骤完成 POST /api/blood/bags/{id}/steps/{action}；HIS 失败时事件与指针均不落库\\n' +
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
          'lmn_vital_sign_item（体征项配置）···> item_code\\n' +
          'lmn_vital_day_item（日项目配置）···> item_code\\n' +
          'lmn_vital_record（总表；同一时点/日一条，items_json 当前版）···> lmn_vital_item.group_id\\n' +
          'lmn_visit 1···* lmn_vital_item（体征 item_code + 值）\\n' +
          '每次保存覆盖项表 + 更新总表 items_json；不做历史；ca_sign_json 待第三方 CA 写入\\n' +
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
          'lmn_ui_layout\\n' +
          '  layout_type=BED_CARD（床卡；后续可扩其它类别）\\n' +
          '  scope=GLOBAL, ward_code=\\'\\' → 全院默认\\n' +
          '  scope=WARD, ward_code=病区码 → 覆盖\\n' +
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
          'lmn_his_inbound_log：入站报文与幂等\\n' +
          'lmn_his_outbound_log：出站回写流水\\n' +
          'his_order + EXEC_PLAN_* → 床旁（用药/皮试/标本/护理治疗两类）；未映射跳过\\n' +
          '标本 → SPECIMEN；发血/血袋 → lmn_blood_*（不进床旁）\\n' +
          'SURGERY_SCHEDULED / SURGERY_INFO_UPDATED → lmn_surgery 台账 + his_surgery_notice 通知任务；CRITICAL_RAISED → lmn_critical_value\\n' +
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
          'lmn_upload_resource\\n' +
          '  category=USER_AVATAR | DASH_EDU | …\\n' +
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
          '不良：AE_* 归档 → adverse_event → rca → action\\n' +
          '检查：checklist → plan → record → score/issue（交证可挂护理质控任务）\\n' +
          '高危：risk_case（ACTIVE）→ risk_measure；RISK_TAG.reserved2=QC\\n' +
          'KPI：indicator + target → period → value（calc_proc）\\n' +
          '评估 RISK_* ≠ 事件；质控表不进病历',
      },
      { type: 'p', text: '产品见 web/nurqctl/README.md；AI 知识库 10–12' },
    ],
  }

`

for (const g of Object.values(groups)) {
  out += `  /* ---- ${g.label} ---- */\n`
  for (const name of g.names) {
    const tbl = byName[name]
    if (!tbl) throw new Error('missing table ' + name + ' (parsed: ' + Object.keys(byName).join(',') + ')')
    out += `  const ${camel(name)} = ${emitTable(tbl, g.use[name], g.notes[name])}\n\n`
  }
}

out += `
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
        label: '职工与权限 / 通知发版（${counts.sys}）',
        open: true,
        children: [
          sysModel,
          ${groups.sys.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'sheet',
        label: '医疗文书（lmn_sheet_ · ${counts.sheet}）',
        open: true,
        children: [
          sheetModel,
          ${groups.sheet.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'patient',
        label: '病人与就诊（lmn_ · ${counts.patient}）',
        open: true,
        children: [
          patientModel,
          ${groups.patient.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'hand',
        label: '护理交班（lmn_hand_ · ${counts.hand}）',
        open: true,
        children: [
          handModel,
          ${groups.hand.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'medteam',
        label: '医疗组（lmn_med_ · ${counts.medteam}）',
        open: true,
        children: [
          medteamModel,
          ${groups.medteam.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'care',
        label: '护理计划（lmn_care_ · ${counts.care}）',
        open: true,
        children: [
          careModel,
          ${groups.care.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'critical',
        label: '危急值（${counts.critical}）',
        open: true,
        children: [
          ${groups.critical.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'bedside',
        label: '床旁执行（lmn_bedside_ · ${counts.bedside}）',
        open: true,
        children: [
          bedsideModel,
          ${groups.bedside.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'transfusion',
        label: '输血执行（lmn_blood_ · ${counts.transfusion}）',
        open: true,
        children: [
          transfusionModel,
          ${groups.transfusion.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'surgery',
        label: '手术台账（lmn_surgery · ${counts.surgery}）',
        open: true,
        children: [
          ${groups.surgery.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'vital',
        label: '体温体征（lmn_vital_ · ${counts.vital}）',
        open: true,
        children: [
          vitalModel,
          ${groups.vital.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'bedlayout',
        label: 'UI 布局（${counts.bedlayout}）',
        open: true,
        children: [
          bedlayoutModel,
          ${groups.bedlayout.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'his',
        label: 'HIS 镜像（his_ · ${counts.his}）',
        open: true,
        children: [
          hisModel,
          ${groups.his.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'upload',
        label: '上传资源（lmn_upload_ · ${counts.upload}）',
        open: true,
        children: [
          uploadModel,
          ${groups.upload.names.map(camel).join(',\n          ')},
        ],
      },
      {
        id: 'qc',
        label: '护理质控（lmn_qc_ · ${counts.qc}）',
        open: true,
        children: [
          qcModel,
          ${groups.qc.names.map(camel).join(',\n          ')},
        ],
      },
      conventions,
    ],
  }

  window.DOC = DOC
})()
`

const outPath = path.join(__dirname, 'data.js')
fs.writeFileSync(outPath, out, 'utf8')
console.log('Wrote', outPath)
console.log('tables=', allTables.length, allTables.map((t) => t.name).join(', '))
