/**
 * 模板配置传输类型（JSON 线格式，与实体 API 对齐：驼峰、无 sheet_/field_ 冗余前缀）
 *
 * 控件类型：CE 可绑类型（含 Date/DateTime/Time → CE date + dateFormat）+ DataSource（引擎节点）。
 */

/** 库表 / JSON 开关：0=否，1=是（UI 与扩展属性布尔统一口径） */
export type Flag = 0 | 1

/** 控件类型 */
export type ControlType =
  | 'Text'
  /** 数字（体温/呼吸等）；录入与校验均只允许有限数字 */
  | 'Number'
  | 'Memo'
  /** 仅日期 → CE date，dateFormat=yyyy-MM-dd */
  | 'Date'
  /** 日期时间 → CE date，dateFormat=yyyy-MM-dd HH:mm:ss */
  | 'DateTime'
  /** 仅时分秒 → CE date，dateFormat=HH:mm:ss */
  | 'Time'
  /** 勾选：value '1'/'0' */
  | 'Bool'
  /** 下拉单选 */
  | 'Select'
  /**
   * 可搜索组合框：主值为自由文本（value=text）；选项仅快捷填入。
   * 选择填入模式见 ext.ComboboxPickMode（replace | append）。
   * 非 choice：不进选项编码剪枝 / CE select；CE 映为 text。
   */
  | 'Combobox'
  /** 下拉多选（value 逗号拼接编码） */
  | 'MultiSelect'
  /** 平铺单选 */
  | 'Radio'
  /** 平铺多选 */
  | 'Checkbox'
  /**
   * 数据源：不进 DOM、不落库。
   * dataExpr 结果写入 $Data.&lt;本项 code&gt;；经 $DATA / $DATA.源.属性[/value|text|score] 触发下游（无 $DATA.源）。
   */
  | 'DataSource'
  /**
   * 隐藏存储项：不进界面 / 不进 CE，但与普通字段一样跑脚本、可触发与被触发，并落库到 details。
   * 与 DataSource 区别：写的是字段 value/text/score，不是 $Data 袋。
   */
  | 'Hidden'
  /**
   * 子文书表格：父单容器项，CE 轨插入表格（设计态仅表头）。
   * 不跑脚本、不进 CE 一对一控件绑定；子文书 code 见 ext.childSheetCode。
   * 父项 value 存子记录 id 列表（逗号分隔）；完整子单见 RecordData.subSheets。
   */
  | 'TableSheet'
  /**
   * 图片上传（DOM SheetForm；不进 CE 一对一绑定）。
   * value = url（多选用 `|` 拼接）；text = 文件名（同样 `|`）；空为 null。
   * ext.Multi=1 允许多图；ext.MaxCount 上限（缺省多图 9 / 单图 1）。
   */
  | 'Image'
  /**
   * 视频上传（DOM SheetForm；不进 CE）。
   * 存储与 Multi/MaxCount 同 Image。
   */
  | 'Video'
  /**
   * 文件上传（DOM SheetForm；不进 CE 一对一绑定）。
   * 存储同 Image；ext.AcceptSuffixes 后缀白名单（缺省常见办公文档）；
   * ext.Multi / MaxCount 同 Image。
   */
  | 'File'

/** 文书扩展属性（Sheet.extProperties） */
export interface SheetExtPropertiesData {
  /**
   * 纸质 Word：有则生成文件可编辑；无则只读保护。
   * （打印业务使用，非 CE 版式）
   */
  PrintEditable?: Flag | null
  /**
   * 预览态是否隐藏控件下划线。缺省 true（隐藏）。
   * 填 0/false 则预览保留版式下划线。
   */
  HideUnderlineInPreview?: Flag | null
  [key: string]: unknown
}

/** 字段选项（Static 选项内嵌于 item.options） */
export interface SheetItemOptionData {
  /** 选项存储值（编码，统计用） */
  value: string
  /** 选项显示文本 */
  text: string
  sortOrder?: number | null
  /** 是否默认选中 */
  isDefault?: Flag | null
  /** 加权分值（评分用） */
  weightedScore?: number | null
  /** 是否允许附加备注（「99 其他」模式） */
  allowAdditional?: Flag | null
  /** 选项树父节点 value（仅字典层级；无独立树控件） */
  parent?: string | null
}

/** 字段扩展属性（SheetItem.extProperties） */
export interface ItemExtPropertiesData {
  ReadOnly?: Flag | null
  Hide?: Flag | null
  Required?: Flag | null
  /**
   * 空值提示。CE 轨：本项有值则推到控件 placeholder；为空则保留 CE 版式上的 placeholder。
   */
  Placeholder?: string | null
  /**
   * 输入框后缀单位（如 cm、kg），仅展示不进 details。
   * CE 轨：有值则推到控件 postText；为空则保留 CE 版式 postText。
   */
  Unit?: string | null
  /**
   * 输入格式正则（值非空才测）。非法正则在校验时忽略。
   */
  CustomRegex?: string | null
  /** 格式校验失败提示；缺省「格式不正确」 */
  CustomRegexMessage?: string | null
  /**
   * 隐藏时是否清空并跳过 dataExpr。
   * 仅 HideClear=1：隐藏则清空 value/text/additionalText，且不执行 dataExpr。
   * 未配置或 0：隐藏仍保留数据并执行 dataExpr。
   * 草稿/归档回显（importJSON）：即使 HideClear=1 也不清空；与整单一致**不**重跑 dataExpr（避免盖掉已存值）。
   * CE 轨 sanitize 会剥离本键。
   */
  HideClear?: Flag | null
  /**
   * TableSheet：子文书模板业务编码（启用版由宿主/打开时解析）。
   * 仅 TableSheet 使用；其它控件忽略。
   */
  childSheetCode?: string | null
  /**
   * TableSheet：表格总宽（px）。空 / 未配 / ≤0 = 铺满表单内容区（列均分）。
   * 仅 TableSheet 使用；其它控件忽略。
   */
  tableWidth?: number | null
  /**
   * Combobox：从选项快捷填入时写主文本的方式。
   * - `replace`（缺省）：整段替换为选项显示文案
   * - `append`：追加到现有文本末尾（中文逗号分隔）
   * 仅 Combobox 使用；其它控件忽略。
   */
  ComboboxPickMode?: 'replace' | 'append' | null
  /**
   * Image / Video / File：是否允许多选上传。1=多文件；0/缺省=单文件。
   */
  Multi?: Flag | null
  /**
   * Image / Video / File：最多上传个数。缺省：Multi=1 时 9，否则 1。
   */
  MaxCount?: number | null
  /**
   * File：允许的后缀（逗号/分号/空格分隔，带或不带点均可）。
   * 缺省：pdf/doc/docx/xls/xlsx/ppt/pptx/txt/csv/zip/rar/7z。
   * Image / Video 忽略本键（固定 MIME）。
   */
  AcceptSuffixes?: string | null
  [key: string]: unknown
}

/** 模板字段定义（对应 SheetItem 表） */
export interface SheetItemData {
  /** 字段编码（同模板下唯一） */
  code: string
  /** 显示标题 */
  caption: string
  controlType: ControlType
  sortOrder?: number | null
  groupName?: string | null
  /**
   * 可选业务映射码（列保留）。保存时快照到明细；业务抽数走 EXTRACT / Item.<项码>。
   */
  mappingCode?: string | null
  /** 选项脚本（前缀区分：JS:/SELECT/SerSQL:；无脚本时使用内嵌静态 options）。
   *  options 的更新只由本脚本控制：初始化加载 + triggerFields 变化时重载 */
  optionSourceScript?: string | null
  preloadScript?: string | null
  /** 依赖字段码，逗号分隔；保留字 $PARAM / $PARAM.key / $SCORE / $SHEET / $DATA / $DATA.源.属性 */
  triggerFields?: string | null
  uiExpr?: string | null
  /** 字段数据脚本（唯一）：可修改自身 value/text/options/score */
  dataExpr?: string | null
  /**
   * 注意：模板项上**没有**静态 score。
   * 计分看 options[].weightedScore；运行时分项在引擎 item.data.score，总分在 record.score。
   * 宿主勿用 items[].score 判断「是否显示总分」（请用 configHasWeightedScores）。
   */
  extProperties?: ItemExtPropertiesData | null
  options?: SheetItemOptionData[]
}

/** 文书模板定义（对应 Sheet 表；宿主传入 loadConfig 的 JSON 格式） */
export interface SheetConfigData {
  /** 业务唯一编码 */
  code: string
  /** 文书显示名称 */
  name: string
  category?: string | null
  /** 模板是否启用：0 停用 / 1 启用。填写生命周期用 record.status，不要放这里。 */
  enabled?: Flag | null
  sortOrder?: number | null
  extProperties?: SheetExtPropertiesData | null
  tags?: string | null
  items: SheetItemData[]
}
