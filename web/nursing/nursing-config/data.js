/* 护理 PC 配置手册 · 侧栏数据 */
(function () {
  'use strict'

  const overview = {
    id: 'overview',
    label: '手册说明',
    open: true,
    blocks: [
      { type: 'title', text: '护理 PC 配置手册' },
      {
        type: 'p',
        text: '面向实施与院方管理员，说明护理端（PC）各配置模块「是干什么的、怎么配、注意什么」。入口为护理 Web 侧栏菜单；超管（reserved）不受权限码限制，普通账号须具备对应权限码。',
      },
      {
        type: 'kv',
        caption: '文档与基线',
        rows: [
          ['前端菜单', 'web/nursing/src/data/menus.ts'],
          ['元数据说明', 'docs/程序/业务/元数据类别说明.md（本手册已并入）'],
          ['计划规则详解', '本手册「文书与计划 → 计划规则」'],
          ['元数据基线 SQL', 'server/nursing-server/restore/lmn_sys_metadata.sql'],
          ['RBAC 基线 SQL', 'server/nursing-server/restore/lmn_sys_rbac.sql'],
          ['恢复配置', 'gradlew restoreConfigBaseline'],
        ],
      },
      { type: 'h', text: '模块依赖（先配谁）' },
      {
        type: 'pre',
        text:
          '权限维护 → 角色维护 → 账号维护（病区范围）\n' +
          '科室/病区 → 账号范围 / 医疗组 / 交班班次 / 床位卡&体温单布局\n' +
          '元数据 → 文书分类&映射 / 任务扫码类型 / 护理等级&风险标 / 体温单指标\n' +
          '文书维护 → 计划规则(source_code) → 计划模板(addTpl/stopTpl) → 护理任务',
      },
      { type: 'h', text: '菜单一览' },
      {
        type: 'table',
        caption: '护理 PC 病区维护（仍在 nursing）',
        head: ['菜单', '路径', '权限码'],
        rows: [
          ['交班班次', '/maintain/handover-shifts', 'handover:config'],
          ['医疗组', '/maintain/med-teams', 'med-team:manage'],
          ['护理人员', '/maintain/users', 'clinical:user:manage'],
          ['宣教资源', '/resources/edu', 'edu:manage'],
        ],
      },
      {
        type: 'table',
        caption: '系统平台 nursys-plat（统一 plat:access）',
        head: ['菜单', '路径', '权限码'],
        rows: [
          ['系统配置 / 元数据 / 科室', '平台 · 数据维护', 'plat:access'],
          ['平台账号 / 角色 / 权限点', '平台 · 组织权限', 'plat:access'],
          ['文书 / 计划规则 / 计划模板', '平台 · 文书与计划', 'plat:access'],
          ['床卡 / 体温单 / 标签布局', '平台 · 布局', 'plat:access'],
        ],
      },
      {
        type: 'note',
        text: '临床侧栏叶子一码（clinical:assess/tasks/bedside/records/vitals/orders…），病区菜单与病人页同码。已废 clinical:operate 与 sheet|layout|config|meta:manage。本手册配置章节入口以平台为准；侧栏点章节即可阅读。',
      },
    ],
  }

  const rollout = {
    id: 'rollout',
    label: '新院上线顺序',
    blocks: [
      { type: 'title', text: '新院推荐配置顺序' },
      {
        type: 'ol',
        items: [
          '权限 / 角色：用基线 RBAC，或 restoreConfigBaseline；按岗位裁剪角色权限。',
          '元数据：护理等级、风险标、文书分类、TASK_EXEC_TYPE/BIND、体温单指标等。',
          '科室 / 病区：建树并填 HIS 编码（供同步对照）。',
          '账号：绑定角色 + 勾选可操作病区 + 默认病区。',
          '文书：种子文书或按院方模板维护；确认分类与映射。',
          '计划模板 → 计划规则：先有模板措施，再写归档触发规则；用真实归档/完成任务验证。',
          '交班班次：确认全院默认三班；个别病区再做覆盖。',
          '医疗组（按需）：按病区建组并拉成员。',
          '床位卡 / 体温单布局（按需）：病区微调后保存。',
        ],
      },
      {
        type: 'note',
        text: '未接真 HIS 前，可用手工建科/账号 + his_mock / 桥接演示报文验证任务与文书链路；接真 HIS 后重点核对：病区 HIS 编码、orderClass、条码含义与 TASK_EXEC_* 是否一致。',
      },
    ],
  }

  /* ---------- 元数据 ---------- */

  const metaOverview = {
    id: 'meta-overview',
    label: '总览与怎么配',
    blocks: [
      { type: 'title', text: '元数据维护' },
      {
        type: 'p',
        text: '统一字典表 lmn_sys_metadata（类别 category + 条目 code）。床卡等级、风险标、文书分类、任务扫码方案、体温单指标等都从这里出。业务页下拉一般走只读接口 /api/lookups/metadata?category=…。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 数据维护 → 元数据维护'],
          ['路径', 'nursys-plat /maintain/metadata'],
          ['权限', 'plat:access（系统平台）'],
          ['API', 'GET/POST /api/metadata；PUT/PATCH/DELETE /api/metadata/{id}；只读 /api/lookups/metadata'],
        ],
      },
      { type: 'h', text: '界面操作' },
      {
        type: 'ul',
        items: [
          '顶部按「类别」筛选；可新建尚不存在的类别码（tag）。',
          '列表：类别、代码、名称、单位、排序、备注、是否有效。',
          '操作：新增、编辑、启用/停用、删除。',
        ],
      },
      { type: 'h', text: '表单字段含义' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['是否有效', '0/1；停用后 lookup 不再出现，已落库历史值不受影响'],
          ['类别', '英文编码，如 NURSE_LEVEL；须匹配 ^[A-Za-z][A-Za-z0-9_.-]*$'],
          ['代码', '条目编码，同类别内唯一'],
          ['名称', '界面显示名'],
          ['单位', '如 ℃、mmHg（VITAL_METRIC 等）'],
          ['排序', '下拉与列表顺序，越小越靠前'],
          ['保留1 / 保留2', '各类别语义不同，见各子章'],
          ['备注', '说明，或 TASK_EXEC_TYPE 的扫码 JSON'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '按类别筛选，或新建类别码。',
          '新增条目：填 code / name；按类别说明填保留字段与备注。',
          '改显示名：直接编辑；下线不用的选项：优先停用，勿随意硬删常用码。',
          '改任务扫码步骤：编辑 TASK_EXEC_TYPE 的备注 JSON；已生成任务的 exec_json 快照不回溯。',
          '改默认扫码策略：编辑 TASK_EXEC_BIND 的保留1，或让入站报文带 execType。',
        ],
      },
      { type: 'h', text: '类别总览' },
      {
        type: 'table',
        head: ['类别码', '中文', '主要用途'],
        rows: [
          ['NURSE_LEVEL', '护理等级', '床卡 / 就诊护理级别'],
          ['RISK_TAG', '风险标签', '床卡风险短标'],
          ['VISIT_STATUS', '就诊状态', '在院等状态对照'],
          ['ALLERGY_TYPE', '过敏类型', '过敏史类型'],
          ['TASK_EXEC_TYPE', '任务执行类型', '扫码方案'],
          ['TASK_EXEC_BIND', '执行类型绑定', '来源 → 执行类型'],
          ['SHEET_CATEGORY', '文书分类', '文书模板分组'],
          ['SHEET_MAPPING', '文书映射', '字段与业务码'],
          ['EVT_EVENT_TYPE', '域内事件类型', '如文书归档事件'],
          ['VITAL_METRIC', '体温单指标', '身高/体温/血压等'],
          ['TEMP_ROUTE', '测温途径', '口/腋/肛温'],
          ['SLOT_STATUS', '时点状态', '拒测、外出等'],
          ['VITAL_EVENT_BAND', '事件标带', '上/下/图区'],
          ['VITAL_EVENT_CODE', '事件代码', '入院/手术/出院'],
        ],
      },
      {
        type: 'note',
        text: '业务参数（院名、ST 超时、体温单时限）已迁表 lmn_sys_config，维护入口「系统配置」。元数据只保留字典类。已废弃：IO_TYPE / IO_CATEGORY。恢复出厂：server/nursing-server/restore/ 或 restoreConfigBaseline。',
      },
    ],
  }

  const metaClinical = {
    id: 'meta-clinical',
    label: '临床主数据类别',
    blocks: [
      { type: 'title', text: '元数据 · 临床主数据' },
      { type: 'h', text: 'NURSE_LEVEL — 护理等级' },
      {
        type: 'p',
        text: '特级 / Ⅰ / Ⅱ / Ⅲ 等。写入就诊 nurse_level，床卡展示与筛选。按院方等级体系维护 code 与显示名即可。',
      },
      { type: 'h', text: 'RISK_TAG — 风险标签' },
      {
        type: 'p',
        text: '床卡短标：危、重、坠、压、导管、术等。可与 HIS 隔离/手术风险标并存（来源不同）。计划规则 then 里的 riskTag 应使用本类 code。',
      },
      { type: 'h', text: 'VISIT_STATUS — 就诊状态' },
      {
        type: 'p',
        text: 'HIS 就诊流转码与护理语义对照。保留1 多为是否按「在床」处理（1/0）。',
      },
      { type: 'h', text: 'ALLERGY_TYPE — 过敏类型' },
      {
        type: 'p',
        text: '药物 / 食物 / 其它等。过敏史录入与 HIS 过敏同步共用。',
      },
      { type: 'h', text: '系统配置（已迁出元数据）' },
      {
        type: 'ul',
        items: [
          '表 lmn_sys_config；菜单：系统平台 → 数据维护 → 系统配置（plat:access）。',
          'HOSPITAL/HOSPITAL_NAME、HOSPITAL_LOGO；TASK/ST_DUE_MINUTES；VITAL/EDIT_WINDOW_HOURS。',
          '公开接口 /api/public/branding 读 HOSPITAL 组。',
        ],
      },
    ],
  }

  const metaTask = {
    id: 'meta-task',
    label: '任务与执行类别',
    blocks: [
      { type: 'title', text: '元数据 · 任务与执行' },
      { type: 'h', text: 'TASK_EXEC_TYPE — 任务执行类型' },
      {
        type: 'p',
        text: '定义「这类任务完成前要扫什么」。备注 = JSON 扫码方案。任务落库时写入 exec_type + exec_json（方案快照）。',
      },
      {
        type: 'pre',
        text:
          '{\n' +
          '  "beforeComplete": [\n' +
          '    {"op":"scan","label":"腕带","expect":"pat.cureNo","scope":"patient"},\n' +
          '    {"op":"scan","label":"管码","expect":"plan.barcode","scope":"task"}\n' +
          '  ]\n' +
          '}',
      },
      {
        type: 'ul',
        items: [
          'scope=patient：同病人批量只扫一次（如腕带）。',
          'scope=task：每个任务各自扫（如管码 / 药码）。',
          '未写 scope：pat.* → patient，plan.* → task。',
        ],
      },
      {
        type: 'table',
        caption: '内置类型',
        head: ['code', '含义'],
        rows: [
          ['MED_ADMIN', '床号 → 腕带 → 药品条码'],
          ['SPECIMEN', '床号 → 腕带 → 标本条码'],
          ['PATIENT_ID', '床号 → 腕带'],
          ['DIRECT', '无扫码'],
        ],
      },
      { type: 'h', text: 'TASK_EXEC_BIND — 执行类型绑定' },
      {
        type: 'p',
        text: '不是任务「展示类别」，而是生成任务时的默认映射：入站没写 execType 时，按来源（及医嘱类）选哪套 TYPE。',
      },
      {
        type: 'table',
        head: ['字段', '含义'],
        rows: [
          ['code', '绑定键：sourceType 或 sourceType.orderClass，如 HIS_EXEC.LAB、DISPENSE'],
          ['保留1', '落到的 TASK_EXEC_TYPE.code，如 SPECIMEN、MED_ADMIN'],
        ],
      },
      {
        type: 'ul',
        items: [
          '解析优先级：报文 execType → BIND(source+orderClass) → BIND(source) → DIRECT。',
          'TYPE = 执行时怎么扫；BIND = 没指定时默认选哪套 TYPE。',
          '也可在桥接 JSONata 层直接写出 execType；BIND 作护理侧兜底。',
        ],
      },
      {
        type: 'note',
        text: '改 TYPE 的 JSON 不影响已生成任务快照；改 BIND 只影响之后新入库的任务。接真 HIS 后用真实报文核对 orderClass / 条码，再调 BIND 粒度或让桥带 execType。',
      },
    ],
  }

  const metaSheet = {
    id: 'meta-sheet',
    label: '文书相关类别',
    blocks: [
      { type: 'title', text: '元数据 · 文书相关' },
      { type: 'h', text: 'SHEET_CATEGORY — 文书分类' },
      {
        type: 'p',
        text: '文书模板分组（风险、事件发生 EVENT/AE_* 上报、导管、呼吸机、护理级别、综合评估、护理记录 RECORD、宣教、隐藏类等）。EVENT 归档后规则生成质控不良事件。文书维护筛选、床旁评估列表按此类展示。新建文书前应先有分类条目。',
      },
      { type: 'h', text: 'SHEET_MAPPING — 文书映射' },
      {
        type: 'p',
        text: '文书项与业务语义码对照（如 vital_temp → 体温、skin_result → 皮试结果），挂在模板项 mappingCode，保存时快照到明细。业务抽数按映射码，不绑字段编码。码用下划线不用点号。不是护士日常下拉。',
      },
      { type: 'h', text: 'EVT_EVENT_TYPE — 域内事件类型' },
      {
        type: 'p',
        text: '护理内部事件码，如 SHEET_ARCHIVED（文书归档后发布）。与 HIS 入站 eventCode 不是同一套。',
      },
    ],
  }

  const metaVital = {
    id: 'meta-vital',
    label: '体温单相关类别',
    blocks: [
      { type: 'title', text: '元数据 · 体温单相关' },
      {
        type: 'p',
        text: '下列类别在基线 SQL / restore 中维护；实施时可按院方调整名称、单位、范围。',
      },
      { type: 'h', text: 'VITAL_METRIC — 体温单指标' },
      {
        type: 'p',
        text: '可录入指标清单。单位写 unit；保留1/保留2 可为数值上下限。布局里的列应与指标 code 对应。',
      },
      { type: 'h', text: 'TEMP_ROUTE — 测温途径' },
      { type: 'p', text: '口温 / 腋温 / 肛温等。' },
      { type: 'h', text: 'SLOT_STATUS — 时点状态' },
      { type: 'p', text: '正常、拒测、不升、测不出、外出等。' },
      { type: 'h', text: 'VITAL_EVENT_BAND / VITAL_EVENT_CODE' },
      {
        type: 'p',
        text: '事件标注位置（上标/下标/图区）与事件种类（入院/手术/出院等）。',
      },
    ],
  }

  /* ---------- 账号权限 ---------- */

  const users = {
    id: 'users',
    label: '账号维护',
    blocks: [
      { type: 'title', text: '账号维护' },
      {
        type: 'p',
        text: '维护本地登录账号、病区数据范围、角色绑定。业务最小数据单元是病区（WARD），不是科室。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '护理 PC · 病区维护 → 护理人员；平台账号见 nursys-plat'],
          ['路径', '护理 /maintain/users；平台 /maintain/users'],
          ['权限', 'clinical:user:manage（护理人员）/ plat:access（平台账号）'],
        ],
      },
      { type: 'h', text: '界面' },
      {
        type: 'ul',
        items: [
          '筛选：科室/病区树、姓名/工号。',
          '列表：工号、姓名、角色、关联病区、默认病区、状态、最近登录等。',
          '操作：新增账号、维护账户信息、权限设置、启用/停用。',
        ],
      },
      { type: 'h', text: '新增账号' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['工号', '登录名，唯一'],
          ['姓名', '必填'],
          ['初始密码', '≥6 位（后端 6–64）'],
          ['默认科室', '可选，树选科室或病区'],
          ['角色', '多选；ADMIN 不可在此绑定'],
        ],
      },
      { type: 'h', text: '维护账户信息' },
      {
        type: 'ul',
        items: [
          '工号只读；姓名可改。',
          '关联范围：仅勾选病区（科室节点不可勾）。',
          '默认病区：必须属于已勾选病区。',
        ],
      },
      { type: 'h', text: '权限设置' },
      {
        type: 'ul',
        items: [
          '勾选角色；权限点只读展示（跟随角色）。',
          '非超管只能分配「权限 ⊆ 本人权限」的角色。',
          '不能改本人角色。',
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '先建好科室/病区与角色。',
          '新增账号 → 设密码与角色。',
          '维护账户信息 → 勾选可操作病区 → 设默认病区。',
          '功能变更时改角色即可；JWT 下次请求会重载权限。',
        ],
      },
      { type: 'h', text: '规则与坑' },
      {
        type: 'ul',
        items: [
          '内置超管（reserved）：不可改资料、不可改角色、不可停用。',
          '非超管只能管本人数据范围内的账号。',
          '创建时若设默认科室，会自动写入 scope。',
          '未配病区范围的账号不能加入医疗组。',
          'HIS 同步账号可能带 HIS 标签。',
        ],
      },
    ],
  }

  const roles = {
    id: 'roles',
    label: '角色维护',
    blocks: [
      { type: 'title', text: '角色维护' },
      {
        type: 'p',
        text: '定义岗位角色，并把权限树上的菜单/按钮绑定到角色。账号通过角色获得功能权限。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 角色维护'],
          ['路径', 'nursys-plat /maintain/roles'],
          ['权限', 'plat:access'],
        ],
      },
      { type: 'h', text: '界面与表单' },
      {
        type: 'table',
        head: ['字段/操作', '说明'],
        rows: [
          ['角色编码', '新建可填，编辑不可改（如 HEAD_NURSE）'],
          ['名称 / 排序 / 备注', '常规'],
          ['权限设置', '树形勾选：菜单(type=1) → 按钮(type=2)'],
          ['启用/停用', '停用后账号不再获得该角色权限'],
          ['删除', '有绑定账号时不可删'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '确认权限维护里已有需要的菜单/按钮码。',
          '新增角色 → 填编码与名称。',
          '权限设置：先勾菜单再勾其下按钮。',
          '到账号维护把角色分给用户。',
        ],
      },
      { type: 'h', text: '规则与坑' },
      {
        type: 'ul',
        items: [
          '内置角色（ADMIN 等 reserved）：不可编辑/改权限/停用/删除。',
          '非超管：只能勾本人已有权限；本人没有的保留原绑定且不可改。',
          '权限树与侧栏相关，但前端菜单仍以 menus.ts 为准；新增菜单权限后通常还要改前端路由/菜单。',
        ],
      },
    ],
  }

  const permissions = {
    id: 'permissions',
    label: '权限维护',
    blocks: [
      { type: 'title', text: '权限维护' },
      {
        type: 'p',
        text: '维护 sys_permission 树：菜单权限（含路由）与按钮权限码。改完后到角色维护勾选，再分配给账号。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 权限维护'],
          ['路径', 'nursys-plat /maintain/permissions'],
          ['权限', 'plat:access'],
        ],
      },
      { type: 'h', text: '表单字段' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['权限类型', '1=菜单，2=按钮（创建后不可改）'],
          ['权限编码', '如 beds:view（创建后不可改）'],
          ['名称', '显示名'],
          ['上级菜单', '按钮可选父菜单'],
          ['路由 / 图标', '仅菜单；路由对齐前端；图标见 menuIcons'],
          ['排序', '树内顺序'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '先建菜单权限（含 path）。',
          '在其下建按钮权限。',
          '角色维护勾选 → 账号绑定角色。',
          '若是新功能菜单：同步改 web/nursing/src/data/menus.ts 与路由。',
        ],
      },
      {
        type: 'table',
        caption: '常见内置权限码',
        head: ['码', '用途'],
        rows: [
          ['beds:view', '床位卡'],
          ['clinical:assess / records / tasks / bedside / vitals / orders…', '临床叶子；侧栏与病人页同码'],
          ['handover:view / handover:config', '交班查看 / 班次配置'],
          ['plat:access', '系统平台：文书/布局/元数据/配置/角色权限/计划等写口'],
          ['med-team:manage', '医疗组（护理病区维护）'],
          ['clinical:user:manage / qc:user:manage', '护理人员 / 质控人员'],
          ['edu:manage', '宣教资源'],
          ['qc:access / qc:*:view', '质控端入口与各模块'],
        ],
      },
      {
        type: 'note',
        text: '已废 clinical:operate、sheet|layout|config|meta:manage、care:manage 等旧码。内置功能码不可停用/删除；有子节点或被角色引用不可删。停用菜单会导致侧栏整片消失，操作前确认影响范围。完整码表见知识库 01-配置规范。',
      },
    ],
  }

  /* ---------- 组织 ---------- */

  const depts = {
    id: 'depts',
    label: '科室维护',
    blocks: [
      { type: 'title', text: '科室维护' },
      {
        type: 'p',
        text: '维护科室（DEPT）与病区（WARD）组织树，以及 HIS 对接编码。账号范围、医疗组、交班覆盖、布局等都依赖病区。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 数据维护 → 科室维护'],
          ['路径', 'nursys-plat /maintain/depts'],
          ['权限', 'plat:access（系统平台）'],
        ],
      },
      { type: 'h', text: '表单字段' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['类型', 'DEPT 科室 / WARD 病区（创建后不可改）'],
          ['编码', '唯一，如 NK / NK1W（创建后不可改）'],
          ['名称', '必填'],
          ['HIS 编码', '可选，对接 HIS，唯一'],
          ['上级科室', '病区必选；科室不可选上级'],
          ['排序 / 备注', '常规'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '新增科室（顶级）。',
          '在科室行点「新增病区」，填编码与名称。',
          '填 HIS 编码，供入站/同步对照。',
          '到账号维护为护士勾选病区范围。',
        ],
      },
      { type: 'h', text: '规则与坑' },
      {
        type: 'ul',
        items: [
          '删除前须无下级、无默认账号、无 scope、无业务引用（就诊/交班/医疗组等）。',
          '停用不等于删除；有引用时删不掉。',
          'HIS 来源条目可能显示 HIS 标签。',
        ],
      },
    ],
  }

  const medTeams = {
    id: 'med-teams',
    label: '医疗组',
    blocks: [
      { type: 'title', text: '医疗组' },
      {
        type: 'p',
        text: '按病区维护医疗组及成员，供床卡/交班等按组划分使用。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '护理 PC · 病区维护 → 医疗组'],
          ['路径', '/maintain/med-teams'],
          ['权限', 'med-team:manage'],
        ],
      },
      { type: 'h', text: '界面' },
      {
        type: 'ul',
        items: [
          '顶栏病区选择器（与顶栏工作范围解耦，sessionStorage 共享）。',
          '列表：编码、名称、病区、成员、状态开关。',
          '操作：新建、编辑、编辑成员、删除。',
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '选择病区（未选无法操作）。',
          '新建医疗组：编码（全局唯一，创建后不可改）、名称、备注。',
          '编辑成员：穿梭框勾选账号并保存。',
        ],
      },
      {
        type: 'note',
        text: '仅可加入「数据范围覆盖本病区」的启用账号。账号未配病区 scope 时无法入组。组上存储的病区码优先用 HIS 编码（有则）。',
      },
    ],
  }

  const shifts = {
    id: 'handover-shifts',
    label: '交班班次',
    blocks: [
      { type: 'title', text: '交班班次' },
      {
        type: 'p',
        text: '配置护理交班用的班次模板：全院默认 + 病区覆盖。病区一旦有启用覆盖，则整套替换全院默认（不混拼）。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '护理 PC · 病区维护 → 交班班次'],
          ['路径', '/maintain/handover-shifts'],
          ['权限', 'handover:config'],
        ],
      },
      { type: 'h', text: '表单字段' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['编码', '如 DAY / NIGHT，自动大写，创建后不可改'],
          ['名称', '如「白班」'],
          ['开始/结束', 'HH:mm，可跨日'],
          ['排序 / 状态', '列表顺序与启用'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '先配全院默认（通常已有白班/小夜/大夜种子）。',
          '某病区需差异化：选病区 → 新增该病区的覆盖班次（需配齐该病区要用的全部班次）。',
          '要回退全院：点「清除覆盖」。',
        ],
      },
      {
        type: 'table',
        caption: '默认种子（无全院启用模板时自动补）',
        head: ['编码', '名称', '时段'],
        rows: [
          ['DAY', '白班', '08:00–16:00'],
          ['EVENING', '小夜', '16:00–22:00'],
          ['NIGHT', '大夜', '22:00–08:00'],
        ],
      },
      {
        type: 'note',
        text: '无班次配置时交班开单会报错。同一病区同日同班次不可重复开单。时段主要用于判断「当前班」建议，以院方实际排班为准。',
      },
    ],
  }

  /* ---------- 文书与计划 ---------- */

  const sheets = {
    id: 'sheets',
    label: '文书维护',
    blocks: [
      { type: 'title', text: '文书维护' },
      {
        type: 'p',
        text: '维护评估/记录类文书模板：头信息、文书项、静态选项、预览。床旁评估与计划规则都依赖此处的文书编码。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 文书维护'],
          ['路径', 'nursys-plat /maintain/sheets'],
          ['权限', 'plat:access（系统平台）'],
        ],
      },
      { type: 'h', text: '文书头信息' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['编码', '唯一，如 RISK_FALL（创建后不可改）'],
          ['名称', '必填'],
          ['分类', '来自元数据 SHEET_CATEGORY'],
          ['排序 / 标签', '可选'],
          ['标签布局', 'top / left'],
          ['纸质可编辑', '打印相关扩展属性'],
        ],
      },
      { type: 'h', text: '文书项要点' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['编码 / 标题 / 控件类型', '必填；项编码创建后不可改'],
          ['分组 / 映射码', '映射来自 SHEET_MAPPING'],
          ['占宽 / 换行 / 只读 / 隐藏 / 必填', '写入扩展属性'],
          ['optionSourceScript', '动态选项（优先内部 SQL）'],
          ['preloadScript / dataExpr / uiExpr / triggerFields', '引擎脚本'],
          ['静态选项', 'Select/Radio/Checkbox 等的 value/text/分数'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '元数据维护好 SHEET_CATEGORY（及需要的 SHEET_MAPPING）。',
          '新建文书 → 填 code / name / 分类 → 启用。',
          '管理文书项 → 设计字段、选项与脚本。',
          '预览（注入 mock 病人 $Param）确认。',
          '计划规则里的 source_code 填本页「文书编码」，不是项编码。',
        ],
      },
      { type: 'h', text: '从任务打开文书（SHEET）' },
      {
        type: 'ul',
        items: [
          '流程规则 createSheetTasks 会为 sheets 中每张文书各建一条 sourceType=SHEET 的任务。',
          '任务列表点「填写」：PC 右侧抽屉 / 移动端文书页，直接打开该 sheetCode（不弹选表）。',
          '归档时 submit 带 nurseTaskId，任务自动完成。',
        ],
      },
      { type: 'h', text: '规则与坑' },
      {
        type: 'ul',
        items: [
          '新建固定 version=1；界面始终操作最新版。',
          '有填写记录的版本不可删。',
          '改控件类型若不再支持静态选项，会清掉选项。',
          '宿主挂载文书必须注入 externalParams（CureNo、PatientName、AgeYears 等），见工程规则 sheet-patient-params。',
          '更细的文书设计见 docs/程序/sheet/ 下配置/实现指南。',
        ],
      },
    ],
  }

  const careRules = {
    id: 'care-rules',
    label: '计划规则',
    blocks: [
      { type: 'title', text: '计划规则' },
      {
        type: 'p',
        text: '文书归档或任务完成后，按规则自动开停计划、打风险标、生成文书任务、回写 HIS 等。规则失败不回滚主业务。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 计划规则'],
          ['路径', 'nursys-plat /care/rules'],
          ['权限', 'plat:access（系统平台）'],
          ['种子', 'gradlew createSheetTables / restoreConfigBaseline / seedNhcNursingSheets'],
          ['验证', '真实文书归档或任务完成'],
        ],
      },
      { type: 'h', text: '0. 先记住三句话' },
      {
        type: 'table',
        head: ['概念', '干什么', '不干什么'],
        rows: [
          ['触发源', '决定何时加载哪些规则，以及 when/then 能读到哪些变量', '不限制 then 能调用哪些业务'],
          ['when', '匹配判定：JSONata → 必须是 true/false', '不做开计划、出站等副作用'],
          ['then', '执行业务：动作数组（或计划对象糖衣）', '不做条件判断（判断写在 when）'],
        ],
      },
      {
        type: 'note',
        text: '程序内置了哪些动作，任意触发源的规则 then 都可以调用；缺上下文字段时该动作会失败并记日志，而不是「这个触发源不能用」。',
      },

      { type: 'h', text: '1. 怎么配一条规则' },
      {
        type: 'ol',
        items: [
          '打开「计划规则」→ 新增规则。',
          '填规则编码（唯一，保存后不可改）、名称、启用。',
          '选触发源：SHEET=某文书归档后；TASK=任务完成后（事件填 TASK_COMPLETED）；HIS=入站落库后（源编码=事件码）；HIS_OUT=出站成功（源编码=intent）。',
          '写 when（判定脚本）。调试可先写 true（恒命中）。',
          '写 then（动作脚本）。推荐动作数组。',
          '需要互斥时：相关规则填相同互斥组，用优先级决定谁先占名额。',
          '启用后用真实归档/完成任务验证。',
        ],
      },
      {
        type: 'table',
        caption: '表单字段',
        head: ['字段', '必填', '说明'],
        rows: [
          ['启用', '是', '1 才加载；0 等于不存在'],
          ['规则编码', '是', '唯一，创建后不可改'],
          ['名称', '是', '显示名'],
          ['触发源', '是', 'SHEET / TASK / HIS / HIS_OUT'],
          ['文书或事件', '是', 'SHEET→文书码；TASK→TASK_COMPLETED；HIS→入站事件码；HIS_OUT→出站 intent'],
          ['优先级', '否', '整数，越大越先算，默认 100'],
          ['互斥组', '否', '同组本事件内只执行第一条命中的'],
          ['病区范围', '否', '可配，当前引擎不读'],
          ['when', '是', 'JSONata 布尔'],
          ['then', '是', 'JSONata/JSON 动作'],
        ],
      },

      { type: 'h', text: '2. 触发时机' },
      {
        type: 'table',
        head: ['时机', '触发源配置', '引擎如何选规则', '与主业务关系'],
        rows: [
          [
            '文书归档成功',
            'source_type=SHEET，source_code=文书码',
            '只加载该文书码、已启用规则',
            '归档事务 commit 之后跑；失败不回滚归档',
          ],
          [
            '任务完成',
            'source_type=TASK，source_code=TASK_COMPLETED',
            '加载全部 TASK/TASK_COMPLETED 启用规则',
            '完成事务 commit 之后跑；失败不回滚完成',
          ],
          [
            'HIS 入站落库成功',
            'source_type=HIS，source_code=事件码（如 SURGERY_UPSERT）',
            '只加载该事件码、已启用规则',
            '入站事实已落库；规则只做衍生（打标/开模板），不改写 HIS 镜像',
          ],
          [
            'HIS 出站成功',
            'source_type=HIS_OUT，source_code=intent（如 SKIN_TEST）',
            '只加载该 intent、已启用规则',
            '出站 SUCCESS 之后；缺 cureNo/patientId 则跳过发布',
          ],
        ],
      },
      {
        type: 'p',
        text: '同一次事件内顺序：按 priority 降序 → 算 when → 过互斥组 → 执行 then。',
      },

      { type: 'h', text: '3. 求值上下文（入参变量）' },
      {
        type: 'p',
        text: 'when 与 then 共用同一套上下文。下列为运行时注入的变量名（JSONata 里直接写）。',
      },
      { type: 'h3', text: '3.1 公共变量（各触发源都有）' },
      {
        type: 'table',
        head: ['变量名', '含义'],
        rows: [
          ['eventType', 'SHEET_ARCHIVED / TASK_COMPLETED / HIS_INBOUND / HIS_OUTBOUND'],
          ['eventId', '事件 id（归档多为 recordId；任务多为 taskId；HIS 多为入站 eventId）'],
          ['patientId', '病人 id'],
          ['visitId', '就诊 id（可能为空）'],
          ['cureNo', '诊疗号'],
          ['payload', '任务或 HIS 事件附加字段（如 hasOpenSurgery、isolationFlag）'],
          ['hisEventCode', 'HIS 入站事件码'],
          ['hisIntent', 'HIS 出站 intent'],
          ['operatorEmpNo', '操作人工号'],
          ['operatorName', '操作人姓名'],
          ['now', '当前时间（应用时区格式化），常用于 then 组包'],
        ],
      },
      { type: 'h3', text: '3.2 文书归档（SHEET）额外变量' },
      {
        type: 'table',
        head: ['变量名', '含义'],
        rows: [
          ['sheetCode', '本次归档文书码'],
          ['recordId', '文书记录 id（出站 requestId 常用它）'],
          ['Score', '本次归档总分（对齐文书 $Score）'],
          ['Item', '项码 → { Value, Text, Score, AdditionalText }，同 @Item.项码.Value'],
          ['ItemMap', 'SHEET_MAPPING 码 → 同一套格子；risk_level 的 Value 归一为 L/M/H'],
        ],
      },
      {
        type: 'pre',
        text:
          'ItemMap.risk_level.Value\n' +
          'ItemMap.skin_result.Value\n' +
          'Item.LEVEL.Value\n' +
          '$number(Score) >= 45\n' +
          "Item.'017'.Text   // 项码以数字开头：必须用单引号字段名",
      },
      {
        type: 'note',
        text: '不要写 Item["017"]（会被当成数组下标）。JSONata 不能写 @Item（@ 是当前上下文）。任务相关字段在 SHEET 时机一般为空。文书 @Sheet.字段 是跨文书，不是本单。',
      },
      { type: 'h3', text: '3.3 任务完成（TASK）额外变量' },
      {
        type: 'table',
        head: ['变量名', '含义'],
        rows: [
          ['taskId', '完成的任务主键'],
          ['taskSourceType', '如 HIS_EXEC、SHEET'],
          ['taskSourceRefId', '来源业务号（如执行计划 id）'],
          ['taskType', '任务类型'],
          ['taskTitle', '任务标题'],
          ['payload', '任务 payload JSON 解析后的对象'],
        ],
      },
      {
        type: 'pre',
        text:
          'taskSourceType = "HIS_EXEC" and payload.skinTestRequired = true\n' +
          'payload.hisOrderId\n' +
          'taskId',
      },
      { type: 'h3', text: '3.4 写什么业务该看哪组变量' },
      {
        type: 'table',
        head: ['业务意图', '触发源', '优先用的变量'],
        rows: [
          ['风险评估等级、总分、文书项', 'SHEET + 文书码', 'ItemMap.risk_level.Value、Score、Item.项码.Value'],
          ['皮试结果（规则判定）', 'SHEET + SKIN_TEST', 'ItemMap.skin_result.Value；出站不经规则'],
          ['HIS 执行完成是否出皮试单任务', 'TASK + TASK_COMPLETED', 'taskSourceType、payload.skinTestRequired'],
          ['开/停计划、打床卡风险标', '多为 SHEET', 'cureNo、visitId + then 动作'],
          ['生成填写某某文书任务', '多为 TASK', 'taskSourceRefId / taskId / recordId'],
        ],
      },

      { type: 'h', text: '4. when：返回格式（只有一种）' },
      {
        type: 'table',
        head: ['项目', '要求'],
        rows: [
          ['脚本方言', 'JSONata（也可写字面量 true）'],
          ['必须求出', '严格 boolean'],
          ['空串 / true', '视为恒真'],
          ['对象、数组、字符串、数字', '非法（保存失败；运行时不命中）'],
        ],
      },
      {
        type: 'pre',
        text:
          'true\n' +
          'ItemMap.risk_level.Value in ["M", "H"]\n' +
          '$exists(ItemMap.risk_level.Value) and $not(ItemMap.risk_level.Value in ["M", "H"])\n' +
          '$number(Score) >= 45\n' +
          "Item.'017'.Text = \"高危\"\n" +
          '$exists(ItemMap.skin_result.Value)\n' +
          'taskSourceType = "HIS_EXEC" and payload.skinTestRequired = true',
      },
      {
        type: 'note',
        text: '旧「条件数组」[{"field":"LEVEL",...}] 已淘汰，不可再用。',
      },

      { type: 'h', text: '5. then：返回格式（两种）' },
      {
        type: 'p',
        text: '运行时有业务上下文时一律按 JSONata 求值（可写 recordId、三元表达式等）。引擎最终归一成「动作列表」再分发。',
      },
      { type: 'h3', text: '格式 A（推荐）：动作数组' },
      {
        type: 'p',
        text: '求值结果必须是 JSON 数组，每项带 type，且 type 在白名单内。',
      },
      {
        type: 'pre',
        text:
          '[\n' +
          '  {"type":"stopTpl","tpl":"FALL_CARE"},\n' +
          '  {"type":"addTpl","tpl":"FALL_CARE","items":"*","reason":"跌倒中高危"},\n' +
          '  {"type":"riskTag","code":"FALL","name":"跌","action":"set"},\n' +
          '  {"type":"createSheetTasks","sheets":["SKIN_TEST"],"copyPayload":true},\n' +
          '  {\n' +
          '    "type":"hisOutbound",\n' +
          '    "channel":"SKIN_TEST",\n' +
          '    "path":"/api/his/callbacks/skin-test",\n' +
          '    "requestId": recordId,\n' +
          '    "body": {\n' +
          '      "callbackType":"SKIN_TEST",\n' +
          '      "requestId": recordId,\n' +
          '      "orderId": ItemMap.skin_his_order_id.Value,\n' +
          '      "result": ItemMap.skin_result.Value = "NEG" ? "NEGATIVE" : "POSITIVE"\n' +
          '    }\n' +
          '  }\n' +
          ']',
      },
      { type: 'h3', text: '格式 B：计划对象（无 type）' },
      {
        type: 'p',
        text: '无 type 的对象，出现 addTpl / stopTpl / riskTag 任一键即展开为动作。顺序固定：先 stopTpl → 再 addTpl → 再 riskTag。推荐新规则直接写格式 A。',
      },
      {
        type: 'pre',
        text:
          '{\n' +
          '  "stopTpl": "FALL_CARE",\n' +
          '  "addTpl": "FALL_CARE",\n' +
          '  "items": "*",\n' +
          '  "riskTag": {"code":"FALL","name":"跌","action":"set"},\n' +
          '  "reason": "跌倒中高危"\n' +
          '}',
      },
      {
        type: 'table',
        caption: '非法 then',
        head: ['结果', '后果'],
        rows: [
          ['既不是数组，也不是计划糖衣', '保存失败 / 运行记错'],
          ['数组元素无 type 或 type 不在白名单', '保存失败 / 该动作被忽略'],
          ['未知 type', '忽略该动作并打日志'],
        ],
      },
      {
        type: 'p',
        text: '白名单 type：addTpl · stopTpl · riskTag · createSheetTasks · hisOutbound',
      },

      { type: 'h', text: '6. 内置动作字段与副作用' },
      { type: 'h3', text: '6.1 stopTpl — 停护理计划' },
      {
        type: 'table',
        head: ['字段', '必填', '说明'],
        rows: [
          ['type', '是', '"stopTpl"'],
          ['tpl 或 stopTpl', '是', 'care_tpl.code，如 FALL_CARE'],
        ],
      },
      {
        type: 'p',
        text: '副作用：该病人该模板生效计划→停止；下属措施停止；未完成待办取消。无生效计划则空操作。',
      },
      { type: 'h3', text: '6.2 addTpl — 开护理计划' },
      {
        type: 'table',
        head: ['字段', '必填', '说明'],
        rows: [
          ['type', '是', '"addTpl"'],
          ['tpl 或 addTpl', '是', '模板码'],
          ['items', '否', '"*" 或措施码数组；默认全部启用措施'],
          ['reason', '否', '写入计划来源原因'],
        ],
      },
      {
        type: 'p',
        text: '副作用：无生效计划则建 care_plan + care_item + 按频次建 nurse_task；已有则刷新原因并补缺措施。频次：ST 单次；QD/BID/TID 等国标命名码；q2h/q30m/… 间隔滚动。',
      },
      { type: 'h3', text: '6.3 riskTag — 就诊风险标' },
      {
        type: 'table',
        head: ['字段', '必填', '说明'],
        rows: [
          ['type', '是', '"riskTag"'],
          ['code', '是', '风险标编码（元数据 RISK_TAG）'],
          ['name', '否', '床卡显示字，如「跌」'],
          ['action', '否', 'set（默认）或 clear'],
        ],
      },
      {
        type: 'p',
        text: 'set：写/更新 pat_visit_risk。clear：删来源为文书、同 code 的标。缺 visitId 时无法落标。',
      },
      { type: 'h3', text: '6.4 createSheetTasks — 生成文书填写任务' },
      {
        type: 'table',
        head: ['字段', '必填', '说明'],
        rows: [
          ['type', '是', '"createSheetTasks"'],
          ['sheets', '是', '文书码数组；也可用单个 sheetCode'],
          ['copyPayload', '否', '默认 true，拷贝当前任务 payload'],
        ],
      },
      {
        type: 'p',
        text: '副作用：按「父引用:文书码」幂等 upsert nurse_task（source_type=SHEET）。父引用顺序：taskSourceRefId → taskId → recordId → eventId；全空则动作失败。',
      },
      { type: 'h3', text: '6.5 hisOutbound — 通用 HIS 出站' },
      {
        type: 'p',
        text: '经 lijian-bridge 统一回写（见出口文档 §4）：护理只打 POST {base-url}/out/{hospital}/{app}，头 X-Bridge-Token，信封 { channel, path?, requestId, body }。HIS path 在桥 outbound_rule 按 channel 配；护理一般不传 path，也不在 properties 里声明多路 path。',
      },
      {
        type: 'table',
        head: ['字段', '必填', '说明'],
        rows: [
          ['type', '是', '"hisOutbound"'],
          ['channel', '是', '渠道名，如 SKIN_TEST / ORDER_EXEC（桥 outbound_rule 匹配）'],
          ['body', '是', '对象：业务体（进信封 body）；字段映射完全写在规则里'],
          ['path', '否', '覆盖桥 his_path；经桥时通常省略'],
          ['requestId', '否', '幂等键；不写则取 body.requestId，再不行用 recordId/eventId'],
        ],
      },
      {
        type: 'p',
        text: '配置：base-url=8092、token、hospital-code、app-code。token 非空走桥（成功 code===1）；token 清空可直连 his_mock（此时须有 path）。流水 lmn_his_outbound_log；enabled=false 记 SKIP。引擎不解析 body——NEG→NEGATIVE 等写在 then 的 JSONata 里。',
      },
      {
        type: 'table',
        caption: '桥 DEMO his_path（维护在桥，不在护理 properties）',
        head: ['channel', '桥 his_path'],
        rows: [
          ['SKIN_TEST', '/api/his/callbacks/skin-test'],
          ['ORDER_EXEC', '/api/his/callbacks/order-exec'],
          ['CRITICAL_ACK', '/api/his/callbacks/critical-ack'],
        ],
      },

      { type: 'h', text: '7. 优先级与互斥组' },
      {
        type: 'ol',
        items: [
          'when 未命中：跳过，不占互斥名额。',
          'when 命中且互斥组名为空：执行 then。',
          'when 命中且组名尚未占用：执行 then，并占用该组名。',
          '同组后续再命中：不执行，流水记「互斥跳过」。',
        ],
      },
      {
        type: 'note',
        text: '互斥只在本次事件已加载的规则之间比。模板 care_tpl.mutex_group 不是这套机制；要停计划必须 then 写 stopTpl。',
      },

      { type: 'h', text: '8. 种子样例（createSheetTables / restore 后）' },
      { type: 'h3', text: '8.1 跌倒中高危（SHEET / RISK_FALL）' },
      {
        type: 'pre',
        text:
          'when: ItemMap.risk_level.Value in ["M", "H"]\n' +
          'then（糖衣）:\n' +
          '{\n' +
          '  "addTpl": "FALL_CARE",\n' +
          '  "items": "*",\n' +
          '  "riskTag": {"code":"FALL","name":"跌","action":"set"},\n' +
          '  "reason": "跌倒中高危"\n' +
          '}\n' +
          '// 低危：when 用 $exists(ItemMap.risk_level.Value) and $not(ItemMap.risk_level.Value in ["M","H"])，then 停计划 + riskTag.clear',
      },
      { type: 'h3', text: '8.2 皮试执行完成 → 出文书任务（TASK）' },
      {
        type: 'pre',
        text:
          '编码: FLOW_SKIN_TEST_SHEETS\n' +
          'when: taskSourceType = "HIS_EXEC" and payload.skinTestRequired = true\n' +
          'then: [{"type":"createSheetTasks","sheets":["SKIN_TEST"],"copyPayload":true}]',
      },
      { type: 'h3', text: '8.3 皮试单归档 → 回写 HIS（SHEET / SKIN_TEST）' },
      {
        type: 'pre',
        text:
          '编码: FLOW_SKIN_TEST_OUTBOUND\n' +
          'when: $exists(ItemMap.skin_result.Value)\n' +
          'then: HIS 出站不经本规则（HisOutboundGateway）\n' +
          '// 用药/抽血另建规则，换 channel/path/body 即可',
      },

      { type: 'h', text: '9. 表关系与排障' },
      {
        type: 'pre',
        text:
          'care_tpl 1──* care_tpl_item\n' +
          '     ▲  then 的 tpl = care_tpl.code\n' +
          'care_rule → care_plan → care_item → nurse_task\n' +
          '风险标: pat_visit_risk · 出站流水: lmn_his_outbound_log',
      },
      {
        type: 'table',
        caption: '排障',
        head: ['现象', '先查'],
        rows: [
          ['归档/完成了但规则不跑', '启用否？source_type/source_code 是否对上？是否已 commit？'],
          ['when 总不命中', '是否写 ItemMap.risk_level.Value？项上是否挂映射？数字项码是否用 Item.\'017\'.Value？'],
          ['then 不生效', '是否为数组或计划糖衣？type 是否在白名单？'],
          ['同组两条都想跑', '互斥组字符串必须完全一致；空组不互斥'],
          ['出站没到 HIS', 'enabled / base-url(桥:8092) / token / 院别·app；桥回写规则；流水状态；then 是否缺 channel/body'],
          ['如何验证', '真实归档或完成任务；查计划/任务与 lmn_his_outbound_log'],
        ],
      },
    ],
  }

  const careTpls = {
    id: 'care-tpls',
    label: '计划模板',
    blocks: [
      { type: 'title', text: '计划模板' },
      {
        type: 'p',
        text: '定义计划包模板及措施（频次、执行类型）。计划规则 then 里的 addTpl / stopTpl 引用模板编码。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 计划模板'],
          ['路径', 'nursys-plat /care/tpls'],
          ['权限', 'plat:access（系统平台）'],
        ],
      },
      { type: 'h', text: '模板' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['编码', '如 FALL_CARE，唯一'],
          ['名称', '必填'],
          ['备注', '可选'],
          ['互斥组', '只抄到 care_plan，不参与规则互斥'],
          ['排序 / 状态', '列表与启用'],
        ],
      },
      { type: 'h', text: '措施' },
      {
        type: 'table',
        head: ['字段', '说明'],
        rows: [
          ['措施编码 / 名称', '模板内编码唯一'],
          ['频次', '见下表'],
          ['执行类型', '来自 TASK_EXEC_TYPE，默认 DIRECT'],
        ],
      },
      {
        type: 'table',
        caption: '频次',
        head: ['值', '行为'],
        rows: [
          ['ST', '单次待办，不滚动'],
          ['QD / BID / TID / QID / HS / QN / QOD / QW / BIW', '国标命名码（及临床常用 TID/QN），按等分间隔滚动'],
          ['q2h / q12h / q24h / q30m / q1h 等', '固定间隔执行并滚动'],
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '新建模板（编码与规则 then 对齐，如 FALL_CARE）。',
          '管理措施 → 设频次与 execType。',
          '到计划规则引用 addTpl / stopTpl 与 items。',
          '有在跑计划时删模板会失败 → 应停用而非硬删。',
        ],
      },
      {
        type: 'note',
        text: '护理侧频次对齐 CV06.00.228（值含义）+ TID/QN；间隔可用 qNh/qNm 或分钟数。HIS 侧可有自己的频次写法，入站归一后再生成任务。',
      },
    ],
  }

  /* ---------- 布局 ---------- */

  const bedCard = {
    id: 'bed-card-layout',
    label: '床位卡布局',
    blocks: [
      { type: 'title', text: '床位卡布局' },
      {
        type: 'p',
        text: '按病区可视化配置床位卡组件、尺寸、悬浮菜单。未单独配置的病区回退全院或程序内置模板。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 床位卡布局'],
          ['路径', 'nursys-plat 布局 · 床位卡'],
          ['权限', 'plat:access（系统平台）'],
          ['存储', 'lmn_ui_layout（layoutType=BED_CARD）'],
        ],
      },
      { type: 'h', text: '界面' },
      {
        type: 'ul',
        items: [
          '病区选择器 + 来源提示（库内 / 程序内置）。',
          '左：添加组件；中：画布拖拽；右：属性 + Mock JSON。',
          '顶栏：恢复内置、保存到病区。',
        ],
      },
      { type: 'h', text: '可配置内容' },
      {
        type: 'ul',
        items: [
          '组件：床号、姓名、年龄性别、护理等级、诊疗号、诊断、入院日期、皮试提醒、风险小标、自定义文本等。',
          '卡片：宽/高/圆角；悬浮菜单从能力池勾选排序（导管/任务/P.I.O/评估/体温单）。',
          '组件属性：位置、宽高、绑定字段、字号字重颜色背景。',
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '选病区（无配置则显示内置模板）。',
          '添加/拖拽组件，右侧调属性；用 Mock JSON 预览。',
          '「保存到病区」写入 scope=WARD。',
          '「恢复内置」仅还原编辑器内容，需再保存才覆盖库内配置。',
        ],
      },
      {
        type: 'note',
        text: '运行时优先病区配置 → 全院 GLOBAL → 程序内置。bind 键名须与床卡数据字段一致。须先有启用病区。',
      },
    ],
  }

  const tempSheet = {
    id: 'temp-sheet-layout',
    label: '体温单布局',
    blocks: [
      { type: 'title', text: '体温单布局' },
      {
        type: 'p',
        text: '配置体温单纸面布局（LayoutStructureNode 积木树）。支持全院默认与病区专属；可导出/导入 JSON。引擎为 @lijian/temp-chart。',
      },
      {
        type: 'kv',
        rows: [
          ['菜单', '系统平台 → 体温单布局'],
          ['路径', 'nursys-plat 布局 · 体温单'],
          ['权限', 'plat:access（系统平台）'],
          ['存储', 'lmn_ui_layout（layoutType=TEMP_CHART，JSON=LayoutStructureNode）'],
        ],
      },
      { type: 'h', text: '界面' },
      {
        type: 'ul',
        items: [
          '配置目标：全院默认 / 已配置病区。',
          '左：预览；右：布局编辑器。',
          '操作：新增病区配置、删除当前、导出/导入、保存。',
        ],
      },
      { type: 'h', text: '配置步骤' },
      {
        type: 'ol',
        items: [
          '编辑「默认布局（全院）」或选已有病区配置。',
          '右侧改布局 → 必须先点「应用」，再「保存」。',
          '新病区：点「新增病区配置」→ 以默认或内置为底稿 → 编辑 → 应用 → 保存。',
          '跨环境：导出 JSON → 目标环境导入 → 应用 → 保存。',
        ],
      },
      { type: 'h', text: '规则与坑' },
      {
        type: 'ul',
        items: [
          '有未应用修改时不可保存/导出/删除（dirtyDraft）。',
          '下拉只列出已落库的病区配置；新建用「新增病区配置」。',
          '删全院默认后，无专属病区回退程序内置；删病区专属后回退全院默认。',
          '指标定义在元数据 VITAL_METRIC；布局列应与之对应。',
        ],
      },
    ],
  }

  /* ---------- 组节点 ---------- */

  window.DOC = {
    nodes: [
      overview,
      rollout,
      {
        id: 'meta',
        label: '元数据维护',
        open: true,
        blocks: [
          { type: 'title', text: '元数据维护' },
          {
            type: 'p',
            text: '统一维护系统字典。请展开左侧子章节：总览与怎么配、临床主数据、任务与执行、文书相关、体温单相关。',
          },
          {
            type: 'ul',
            items: [
              '菜单：系统平台 → 元数据维护（nursys-plat /maintain/metadata）',
              '权限：plat:access',
              '表：lmn_sys_metadata',
            ],
          },
        ],
        children: [metaOverview, metaClinical, metaTask, metaSheet, metaVital],
      },
      {
        id: 'rbac',
        label: '账号与权限',
        open: true,
        blocks: [
          { type: 'title', text: '账号与权限' },
          {
            type: 'p',
            text: '顺序建议：权限维护 → 角色维护 → 账号维护。功能权限走角色；数据范围走账号上的病区勾选。',
          },
        ],
        children: [permissions, roles, users],
      },
      {
        id: 'org',
        label: '组织与交班',
        open: true,
        blocks: [
          { type: 'title', text: '组织与交班' },
          {
            type: 'p',
            text: '科室/病区是组织基础；医疗组与交班班次都挂在病区之上。',
          },
        ],
        children: [depts, medTeams, shifts],
      },
      {
        id: 'care-cfg',
        label: '文书与计划',
        open: true,
        blocks: [
          { type: 'title', text: '文书与计划' },
          {
            type: 'p',
            text: '文书编码被计划规则引用；计划模板提供措施与频次。规则 when 只做匹配、then 执行内置业务（开停计划 / 风险标 / 文书任务 / HIS 出站）。详解见「计划规则」章节。',
          },
          {
            type: 'pre',
            text:
              '文书归档或任务完成 → care_rule(when 判定 → then 执行)\n' +
              '  → addTpl / stopTpl / riskTag / createSheetTasks / hisOutbound\n' +
              '  → care_plan / care_item / nurse_task / 出站流水…',
          },
        ],
        children: [sheets, careTpls, careRules],
      },
      {
        id: 'layout',
        label: '布局维护',
        open: true,
        blocks: [
          { type: 'title', text: '布局维护' },
          {
            type: 'p',
            text: '床位卡与体温单布局均存 lmn_ui_layout，按 layoutType 区分；运行时优先病区 → 全院 → 内置。',
          },
        ],
        children: [bedCard, tempSheet],
      },
    ],
  }
})()
