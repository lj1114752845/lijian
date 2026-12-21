/**
 * 布局结构树：配置真相。默认树仅为示例，不限制组合与重复。
 */

import {
  DEFAULT_CHART_FIELD_BIND,
} from './dataBind'
import {
  TABLE_ROW_ROLE_OPTIONS,
} from './sheetTable'
import { resolvePageInsets } from './pageInsets'

export type LayoutStructureType =
  | 'page'
  | 'vstack'
  | 'hstack'
  | 'title'
  | 'labelText'
  | 'table'
  | 'tableRow'
  | 'vitalSection'
  | 'timeAxis'
  | 'chart'
  | 'respiration'
  | 'pain'

export interface LayoutStructureNode {
  id: string
  name: string
  type: LayoutStructureType | string
  note?: string
  props?: Record<string, string | number | boolean>
  children?: LayoutStructureNode[]
}

/** 积木显示名（编辑器用） */
export const LAYOUT_TYPE_LABEL: Record<string, string> = {
  page: '页面',
  vstack: '垂直容器',
  hstack: '水平容器',
  title: '标题',
  labelText: '标签文本',
  table: '表格',
  tableRow: '表格行',
  vitalSection: '测温主区',
  timeAxis: '时间轴',
  chart: '体温脉搏曲线',
  respiration: '呼吸',
  pain: '疼痛评分',
}

/** 所有可放置积木（容器可挂；tableRow 仅 table 下可挂） */
export const ALL_BLOCK_TYPES: LayoutStructureType[] = [
  'vstack',
  'hstack',
  'title',
  'labelText',
  'table',
  'vitalSection',
  'timeAxis',
  'chart',
  'respiration',
  'pain',
]

/**
 * 父节点下可新增的子类型：容器类开放全部积木；叶子不可再挂子。
 * 不拦截重复组合。
 */
export function allowedChildTypes(parentType: string): LayoutStructureType[] {
  switch (parentType) {
    case 'page':
    case 'vstack':
    case 'vitalSection':
      return [...ALL_BLOCK_TYPES]
    case 'hstack':
      // 横向病人栏仅支持 labelText；其它类型 paint/measure 会静默丢弃
      return ['labelText']
    case 'table':
      return ['tableRow']
    default:
      return []
  }
}

export function cloneStructure(node: LayoutStructureNode): LayoutStructureNode {
  return JSON.parse(JSON.stringify(node)) as LayoutStructureNode
}

export function findStructureNode(
  root: LayoutStructureNode,
  id: string,
): LayoutStructureNode | null {
  if (root.id === id) return root
  for (const c of root.children ?? []) {
    const hit = findStructureNode(c, id)
    if (hit) return hit
  }
  return null
}

export function findStructureParent(
  root: LayoutStructureNode,
  id: string,
): LayoutStructureNode | null {
  if (root.id === id) return null
  for (const c of root.children ?? []) {
    if (c.id === id) return root
    const hit = findStructureParent(c, id)
    if (hit) return hit
  }
  return null
}

/** 深度优先查找首个指定类型节点 */
export function findFirstStructureByType(
  root: LayoutStructureNode,
  type: LayoutStructureType,
): LayoutStructureNode | null {
  if (root.type === type) return root
  for (const c of root.children ?? []) {
    const hit = findFirstStructureByType(c, type)
    if (hit) return hit
  }
  return null
}

/**
 * 布局编辑默认选中：优先首个 title，否则根的第一个子节点，否则根。
 * 不依赖固定 id（如 pageHeader）。
 */
export function preferDefaultSelectionKey(root: LayoutStructureNode): string {
  const title = findFirstStructureByType(root, 'title')
  if (title) return title.id
  const first = root.children?.[0]
  return first?.id ?? root.id
}

let _seq = 0
export function newNodeId(prefix: string): string {
  _seq += 1
  return `${prefix}_${Date.now().toString(36)}_${_seq}`
}

function tableRowNode(
  id: string,
  name: string,
  props: Record<string, string | number | boolean>,
): LayoutStructureNode {
  return { id, type: 'tableRow', name, props }
}

/** 默认日眉三行 */
export function createDefaultDayMetaRows(): LayoutStructureNode[] {
  return [
    tableRowNode('meta.date', '日期', {
      label: '日期',
      role: 'date',
      bind: 'admissionDate',
      heightMul: 1,
    }),
    tableRowNode('meta.hospitalDay', '住院日数', {
      label: '住院日数',
      role: 'hospitalDay',
      bind: 'admissionDate',
      heightMul: 1,
    }),
    tableRowNode('meta.surgeryDay', '手术日数', {
      label: '手术日数',
      role: 'surgeryDay',
      bind: 'surgeryDate',
      heightMul: 1,
    }),
  ]
}

/** 默认底栏行（过敏行 2 倍高示意） */
export function createDefaultBottomRows(): LayoutStructureNode[] {
  const defs: Array<{
    id: string
    name: string
    label: string
    bind: string
    heightMul?: number
  }> = [
    { id: 'bottom.stool', name: '大便', label: '大便(次/日)', bind: 'stool' },
    {
      id: 'bottom.bloodPressure',
      name: '血压',
      label: '血压(mmHg)',
      bind: 'bloodPressure',
    },
    { id: 'bottom.height', name: '身高', label: '身高(cm)', bind: 'height' },
    { id: 'bottom.weight', name: '体重', label: '体重(kg)', bind: 'weight' },
    { id: 'bottom.intake', name: '总入量', label: '总入量(ml)', bind: 'intake' },
    { id: 'bottom.output', name: '总出量', label: '总出量(ml)', bind: 'output' },
    { id: 'bottom.urine', name: '尿量', label: '尿量(ml)', bind: 'urine' },
    {
      id: 'bottom.drainage',
      name: '引流量',
      label: '引流量(ml)',
      bind: 'drainage',
    },
    {
      id: 'bottom.allergy',
      name: '过敏药物',
      label: '过敏药物',
      bind: 'allergy',
      heightMul: 2,
    },
  ]
  return defs.map((d) =>
    tableRowNode(d.id, d.name, {
      label: d.label,
      role: 'value',
      bind: d.bind,
      heightMul: d.heightMul ?? 1,
    }),
  )
}

export function createEmptyChild(type: LayoutStructureType): LayoutStructureNode {
  const id = newNodeId(type)
  const name = LAYOUT_TYPE_LABEL[type] || type
  switch (type) {
    case 'vstack':
      return { id, type, name: '垂直容器', props: { gap: 0 }, children: [] }
    case 'hstack':
      return {
        id,
        type,
        name: '水平容器',
        props: { mainAlign: 'space-between', gap: 0 },
        children: [],
      }
    case 'title':
      return {
        id,
        type,
        name,
        props: {
          text: '体温单',
          field: '',
          fontSize: 16,
          color: '#1f2328',
          bold: true,
          spaced: true,
        },
      }
    case 'labelText':
      return {
        id,
        type,
        name,
        props: {
          label: '标签：',
          field: '',
          text: '',
          fontSize: 12,
          color: '#1f2328',
          boldLabel: true,
          boldText: false,
        },
      }
    case 'table':
      return {
        id,
        type,
        name: '表格',
        note: '子节点 tableRow：有几行配几行；一律展示，不因无数据隐藏',
        props: { rowHeight: 22 },
        children: [],
      }
    case 'tableRow':
      return {
        id,
        type,
        name: '表格行',
        props: {
          label: '项目',
          role: 'value',
          bind: 'stool',
          heightMul: 1,
        },
      }
    case 'vitalSection':
      return {
        id,
        type,
        name,
        note: '容器：子节点按序绘制',
        props: { gap: 0 },
        children: [],
      }
    case 'timeAxis':
      return {
        id,
        type,
        name,
        props: { slotColorMode: 'day-night', redHours: '2,18,22' },
      }
    case 'chart':
      return {
        id,
        type,
        name,
        props: {
          bind: DEFAULT_CHART_FIELD_BIND.bind,
          tempField: DEFAULT_CHART_FIELD_BIND.tempField,
          pulseField: DEFAULT_CHART_FIELD_BIND.pulseField,
          heartRateField: DEFAULT_CHART_FIELD_BIND.heartRateField,
          tempColor: '#1d4ed8',
          pulseColor: '#dc2626',
          heartRateColor: '#dc2626',
          coolingColor: '#dc2626',
          breakOnStatus: true,
        },
      }
    case 'respiration':
      return {
        id,
        type,
        name,
        props: {
          bind: 'vitals',
          slotField: 'respiration',
          markField: 'respirationMark',
        },
      }
    case 'pain':
      return {
        id,
        type,
        name,
        props: { bind: 'vitals', slotField: 'pain' },
      }
    default:
      return { id, type, name, children: [] }
  }
}

export function removeStructureNode(root: LayoutStructureNode, id: string): boolean {
  if (root.id === id) return false
  const parent = findStructureParent(root, id)
  if (!parent?.children) return false
  const i = parent.children.findIndex((c) => c.id === id)
  if (i < 0) return false
  parent.children.splice(i, 1)
  return true
}

export function insertStructureChild(
  parent: LayoutStructureNode,
  child: LayoutStructureNode,
): void {
  if (!parent.children) parent.children = []
  parent.children.push(child)
}

export function moveStructureNode(
  root: LayoutStructureNode,
  id: string,
  direction: 'up' | 'down',
): boolean {
  if (root.id === id) return false
  const parent = findStructureParent(root, id)
  if (!parent?.children) return false
  const list = parent.children
  const i = list.findIndex((c) => c.id === id)
  if (i < 0) return false
  const j = direction === 'up' ? i - 1 : i + 1
  if (j < 0 || j >= list.length) return false
  const tmp = list[i]!
  list[i] = list[j]!
  list[j] = tmp
  return true
}

/** 侧栏可编辑字段 */
export type PropFieldKind = 'string' | 'number' | 'select' | 'color' | 'boolean'

export interface PropFieldSpec {
  /** name → 节点 name；其余写入 props[key] */
  key: string
  label: string
  kind: PropFieldKind
  target: 'name' | 'props'
  options?: Array<{ label: string; value: string }>
  min?: number
  max?: number
  step?: number
  placeholder?: string
}

const MAIN_ALIGN_OPTIONS = [
  { label: '左对齐', value: 'start' },
  { label: '居中', value: 'center' },
  { label: '右对齐', value: 'end' },
  { label: '两端对齐', value: 'space-between' },
]

const FONT_FAMILY_OPTIONS = [
  { label: '默认（系统文书字体）', value: '' },
  { label: '宋体', value: 'SimSun, Songti SC, serif' },
  { label: '黑体', value: 'SimHei, Heiti SC, sans-serif' },
  { label: '微软雅黑', value: 'Microsoft YaHei, sans-serif' },
  { label: '楷体', value: 'KaiTi, Kaiti SC, serif' },
]

/**
 * 按积木类型返回基础可配置属性（先开放常用项）。
 */
export function editableFieldsForType(
  type: string,
  options?: { isRoot?: boolean },
): PropFieldSpec[] {
  const nameField: PropFieldSpec = {
    key: 'name',
    label: '名称',
    kind: 'string',
    target: 'name',
  }
  const gapField: PropFieldSpec = {
    key: 'gap',
    label: '子项间距',
    kind: 'number',
    target: 'props',
    min: 0,
    max: 64,
    step: 1,
  }
  const pageInsetFields: PropFieldSpec[] = [
    {
      key: 'paddingY',
      label: '上下边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
    {
      key: 'paddingX',
      label: '左右边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
  ]
  const marginFields: PropFieldSpec[] = [
    {
      key: 'marginTop',
      label: '上外边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
    {
      key: 'marginRight',
      label: '右外边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
    {
      key: 'marginBottom',
      label: '下外边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
    {
      key: 'marginLeft',
      label: '左外边距',
      kind: 'number',
      target: 'props',
      min: 0,
      max: 80,
      step: 1,
    },
  ]
  const fontSizeField: PropFieldSpec = {
    key: 'fontSize',
    label: '字号',
    kind: 'number',
    target: 'props',
    min: 8,
    max: 48,
    step: 1,
  }
  const colorField: PropFieldSpec = {
    key: 'color',
    label: '颜色',
    kind: 'color',
    target: 'props',
    placeholder: '#1f2328',
  }
  const fontFamilyField: PropFieldSpec = {
    key: 'fontFamily',
    label: '字体',
    kind: 'select',
    target: 'props',
    options: FONT_FAMILY_OPTIONS,
  }

  const withMargins = (fields: PropFieldSpec[]) => [...fields, ...marginFields]

  switch (type) {
    case 'page':
      return [nameField, gapField, ...pageInsetFields, fontFamilyField]
    case 'vstack':
    case 'vitalSection': {
      const fields = [nameField, gapField]
      if (options?.isRoot) {
        fields.push(...pageInsetFields)
      }
      return withMargins(fields)
    }
    case 'hstack':
      return withMargins([
        nameField,
        gapField,
        {
          key: 'mainAlign',
          label: '主轴对齐',
          kind: 'select',
          target: 'props',
          options: MAIN_ALIGN_OPTIONS,
        },
      ])
    case 'title':
      return withMargins([
        nameField,
        {
          key: 'field',
          label: '绑定字段',
          kind: 'string',
          target: 'props',
          placeholder: '如 name / admissionDate，空=用下方固定文案',
        },
        {
          key: 'text',
          label: '标题文字',
          kind: 'string',
          target: 'props',
          placeholder: '无绑定时显示',
        },
        fontSizeField,
        colorField,
        {
          key: 'bold',
          label: '加粗',
          kind: 'boolean',
          target: 'props',
        },
        {
          key: 'spaced',
          label: '字间空格',
          kind: 'boolean',
          target: 'props',
        },
      ])
    case 'labelText':
      return withMargins([
        nameField,
        {
          key: 'label',
          label: '标签',
          kind: 'string',
          target: 'props',
          placeholder: '姓名：',
        },
        {
          key: 'field',
          label: '绑定字段',
          kind: 'string',
          target: 'props',
          placeholder: '如 name / gender / bed，空=用固定文案',
        },
        {
          key: 'text',
          label: '固定文案',
          kind: 'string',
          target: 'props',
          placeholder: '无绑定字段时显示',
        },
        fontSizeField,
        colorField,
        {
          key: 'labelColor',
          label: '标签色',
          kind: 'color',
          target: 'props',
          placeholder: '空=跟随颜色',
        },
        {
          key: 'textColor',
          label: '文案色',
          kind: 'color',
          target: 'props',
          placeholder: '空=跟随颜色',
        },
        {
          key: 'boldLabel',
          label: '标签加粗',
          kind: 'boolean',
          target: 'props',
        },
        {
          key: 'boldText',
          label: '文案加粗',
          kind: 'boolean',
          target: 'props',
        },
      ])
    case 'table':
      return withMargins([
        nameField,
        {
          key: 'rowHeight',
          label: '基准行高',
          kind: 'number',
          target: 'props',
          min: 12,
          max: 64,
          step: 1,
        },
      ])
    case 'tableRow':
      return withMargins([
        nameField,
        {
          key: 'label',
          label: '行标题',
          kind: 'string',
          target: 'props',
          placeholder: '大便(次/日)',
        },
        {
          key: 'role',
          label: '行角色',
          kind: 'select',
          target: 'props',
          options: TABLE_ROW_ROLE_OPTIONS,
        },
        {
          key: 'bind',
          label: '绑定字段',
          kind: 'string',
          target: 'props',
          placeholder: '如 admissionDate / surgeryDate / stool',
        },
        {
          key: 'heightMul',
          label: '行高倍数',
          kind: 'number',
          target: 'props',
          min: 1,
          max: 4,
          step: 1,
        },
      ])
    case 'timeAxis':
      return withMargins([
        nameField,
        {
          key: 'slotColorMode',
          label: '时刻配色',
          kind: 'select',
          target: 'props',
          options: [
            { label: '昼夜分色', value: 'day-night' },
            { label: '全部红色', value: 'all-red' },
          ],
        },
        {
          key: 'redHours',
          label: '红色时刻',
          kind: 'string',
          target: 'props',
          placeholder: '2,18,22',
        },
      ])
    case 'chart':
      return withMargins([
        nameField,
        {
          key: 'bind',
          label: '数据来源',
          kind: 'string',
          target: 'props',
          placeholder: 'vitals',
        },
        {
          key: 'tempField',
          label: '体温字段',
          kind: 'string',
          target: 'props',
          placeholder: 'temperature',
        },
        {
          key: 'pulseField',
          label: '脉搏字段',
          kind: 'string',
          target: 'props',
          placeholder: 'pulse',
        },
        {
          key: 'heartRateField',
          label: '心率字段',
          kind: 'string',
          target: 'props',
          placeholder: 'heartRate',
        },
        {
          key: 'tempColor',
          label: '体温色',
          kind: 'color',
          target: 'props',
          placeholder: '#1d4ed8',
        },
        {
          key: 'pulseColor',
          label: '脉搏色',
          kind: 'color',
          target: 'props',
          placeholder: '#dc2626',
        },
        {
          key: 'heartRateColor',
          label: '心率色',
          kind: 'color',
          target: 'props',
          placeholder: '#dc2626',
        },
        {
          key: 'coolingColor',
          label: '降温色',
          kind: 'color',
          target: 'props',
          placeholder: '#dc2626',
        },
        {
          key: 'breakOnStatus',
          label: '状态断连',
          kind: 'boolean',
          target: 'props',
        },
      ])
    case 'respiration':
      return withMargins([
        nameField,
        {
          key: 'bind',
          label: '数据来源',
          kind: 'string',
          target: 'props',
          placeholder: 'vitals',
        },
        {
          key: 'slotField',
          label: '次数字段',
          kind: 'string',
          target: 'props',
          placeholder: 'respiration',
        },
        {
          key: 'markField',
          label: '标记字段',
          kind: 'string',
          target: 'props',
          placeholder: 'respirationMark（如呼吸机 R）',
        },
      ])
    case 'pain':
      return withMargins([
        nameField,
        {
          key: 'bind',
          label: '数据来源',
          kind: 'string',
          target: 'props',
          placeholder: 'vitals',
        },
        {
          key: 'slotField',
          label: '绑定字段',
          kind: 'string',
          target: 'props',
          placeholder: 'pain',
        },
      ])
    default:
      return withMargins([nameField])
  }
}

/** 读取可编辑字段当前值 */
export function readEditableValue(
  node: LayoutStructureNode,
  field: PropFieldSpec,
): string | number | boolean | null {
  if (field.target === 'name') return node.name
  if (field.key === 'paddingY' || field.key === 'paddingX') {
    const insets = resolvePageInsets(node.props)
    return field.key === 'paddingY' ? insets.top : insets.left
  }
  if (
    field.key === 'marginTop' ||
    field.key === 'marginRight' ||
    field.key === 'marginBottom' ||
    field.key === 'marginLeft'
  ) {
    const rawM = node.props?.[field.key]
    return typeof rawM === 'number' && Number.isFinite(rawM) ? rawM : 0
  }
  const raw = node.props?.[field.key]
  if (raw == null) {
    if (field.kind === 'number') {
      if (field.key === 'heightMul') return 1
      if (field.key === 'rowHeight') return 22
      return null
    }
    if (field.kind === 'boolean') {
      // 未设置时给常用默认，便于开关展示
      if (field.key === 'bold' || field.key === 'boldLabel' || field.key === 'spaced') {
        return true
      }
      if (field.key === 'breakOnStatus') return true
      if (field.key === 'boldText') return false
      return false
    }
    if (field.kind === 'color') {
      return '#1f2328'
    }
    return ''
  }
  if (field.kind === 'number') return typeof raw === 'number' ? raw : Number(raw)
  if (field.kind === 'boolean') return Boolean(raw)
  return String(raw)
}

/** 写入可编辑字段 */
export function writeEditableValue(
  node: LayoutStructureNode,
  field: PropFieldSpec,
  value: string | number | boolean | null,
): void {
  if (field.target === 'name') {
    node.name = String(value ?? '')
    return
  }
  if (!node.props) node.props = {}
  if (field.kind === 'number') {
    if (value == null || value === '') {
      delete node.props[field.key]
      return
    }
    const n = typeof value === 'number' ? value : Number(value)
    if (Number.isFinite(n)) {
      node.props[field.key] = n
    }
    return
  }
  if (field.kind === 'boolean') {
    if (value === false || value === 'false' || value === 0 || value === '0') {
      node.props[field.key] = false
    } else if (value === true || value === 'true' || value === 1 || value === '1') {
      node.props[field.key] = true
    } else {
      node.props[field.key] = Boolean(value)
    }
    return
  }
  const s = String(value ?? '')
  if (
    s === '' &&
    (field.key === 'field' ||
      field.key === 'bind' ||
      field.key === 'slotField' ||
      field.key === 'markField' ||
      field.key === 'tempField' ||
      field.key === 'pulseField' ||
      field.key === 'heartRateField' ||
      field.key === 'fontFamily' ||
      field.key === 'labelColor' ||
      field.key === 'textColor')
  ) {
    delete node.props[field.key]
    return
  }
  node.props[field.key] = s
}

/** 默认示例树（非唯一合法结构） */
export function createDefaultLayoutStructure(): LayoutStructureNode {
  return {
    id: 'page',
    name: '体温单页面',
    type: 'page',
    note: '示例默认树；可任意增删改序',
    props: {
      gap: 0,
      paddingY: 16,
      paddingX: 16,
      fontFamily: '',
    },
    children: [
      {
        id: 'pageHeader',
        name: '页眉',
        type: 'vstack',
        props: { gap: 0 },
        children: [
          {
            id: 'title',
            name: '标题',
            type: 'title',
            props: {
              text: '体温单',
              field: 'hospitalName',
              fontSize: 16,
              color: '#1f2328',
              bold: true,
              spaced: true,
            },
          },
          {
            id: 'patientBar',
            name: '病人信息',
            type: 'hstack',
            props: { mainAlign: 'space-between', gap: 0 },
            children: [
              {
                id: 'patient.name',
                name: '姓名',
                type: 'labelText',
                props: {
                  label: '姓名：',
                  field: 'name',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.gender',
                name: '性别',
                type: 'labelText',
                props: {
                  label: '性别：',
                  field: 'gender',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.age',
                name: '年龄',
                type: 'labelText',
                props: {
                  label: '年龄：',
                  field: 'age',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.admissionDate',
                name: '入院日期',
                type: 'labelText',
                props: {
                  label: '入院日期：',
                  field: 'admissionDate',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.hospitalNumber',
                name: '病案号',
                type: 'labelText',
                props: {
                  label: '病案号：',
                  field: 'hospitalNumber',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.department',
                name: '科室',
                type: 'labelText',
                props: {
                  label: '科室：',
                  field: 'department',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
              {
                id: 'patient.bed',
                name: '床号',
                type: 'labelText',
                props: {
                  label: '床号：',
                  field: 'bed',
                  fontSize: 12,
                  color: '#1f2328',
                  boldLabel: true,
                },
              },
            ],
          },
        ],
      },
      {
        id: 'dayMetaHeader',
        name: '日眉栏',
        type: 'table',
        note: '表格：子行为一行配置；一律按布局展示',
        props: { rowHeight: 20 },
        children: createDefaultDayMetaRows(),
      },
      {
        id: 'vitalSection',
        name: '测温主区',
        type: 'vitalSection',
        props: { gap: 0 },
        children: [
          {
            id: 'timeAxis',
            name: '时间行',
            type: 'timeAxis',
            props: { slotColorMode: 'day-night', redHours: '2,18,22' },
          },
          {
            id: 'tempPulseChart',
            name: '体温·脉搏·心率',
            type: 'chart',
            props: {
              bind: 'vitals',
              tempField: 'temperature',
              pulseField: 'pulse',
              heartRateField: 'heartRate',
              tempColor: '#1d4ed8',
              pulseColor: '#dc2626',
              heartRateColor: '#dc2626',
              coolingColor: '#dc2626',
              breakOnStatus: true,
            },
          },
          {
            id: 'respiration',
            name: '呼吸',
            type: 'respiration',
            props: {
              bind: 'vitals',
              slotField: 'respiration',
              markField: 'respirationMark',
            },
          },
          {
            id: 'pain',
            name: '疼痛评分',
            type: 'pain',
            props: { bind: 'vitals', slotField: 'pain' },
          },
        ],
      },
      {
        id: 'bottomTable',
        name: '底部表格',
        type: 'table',
        note: '表格：子行为一行配置；过敏行 heightMul=2',
        props: { rowHeight: 22 },
        children: createDefaultBottomRows(),
      },
    ],
  }
}
