/**
 * 从 nurqctl qcHomeChartSamples 抽出 parse，生成质控首页默认布局种子。
 * 用法：node tool/_gen_qc_home_layout.mjs
 */
import fs from 'fs'

const samples = fs.readFileSync(
  new URL('../../../web/nurqctl/src/components/home/qcHomeChartSamples.ts', import.meta.url),
  'utf8',
)

function take(name) {
  const m = samples.match(new RegExp(`export const ${name} = \`([\\s\\S]*?)\``))
  if (!m) throw new Error(`${name} not found`)
  return m[1]
}

const PARSE_ADVERSE_TREND = take('PARSE_ADVERSE_TREND')
const PARSE_PIE_NAMED_COUNT = take('PARSE_PIE_NAMED_COUNT')
const PARSE_KPI_BAR = take('PARSE_KPI_BAR')
const PARSE_CHECK_PASS_RATE = take('PARSE_CHECK_PASS_RATE')
const PARSE_QC_SUMMARY_TABLE = take('PARSE_QC_SUMMARY_TABLE')

const wardSelect = {
  key: 'wardCode',
  type: 'select',
  default: '',
  optionsFrom: {
    api: '/lookups/depts',
    parse: '[data[type="WARD"].{"label": name, "value": code}]',
    emptyLabel: '全部病区',
    emptyValue: '',
  },
}
const periodWardToolbar = [
  { key: 'period', type: 'dateRange', defaultDays: 7 },
  wardSelect,
]
const wardToolbar = [wardSelect]

const tableStyle = {
  header: { background: '#f0f5ff', color: '#1d39c4', fontWeight: 700, fontSize: 12 },
  columns: {
    adverse_cnt: { align: 'right', color: '#595959' },
    adverse_open_cnt: { align: 'right' },
    check_cnt: { align: 'right', color: '#595959' },
    check_open_cnt: { align: 'right' },
    risk_active_cnt: { align: 'right', color: '#595959' },
    kpi_alert_cnt: { align: 'right', color: '#595959' },
  },
  rowRules: [
    {
      when: '$number(row.kpi_alert_cnt) > 0 or $number(row.adverse_cnt) > 0',
      style: { background: '#fff1f0' },
    },
  ],
  cellRules: [
    {
      column: 'kpi_alert_cnt',
      when: '$number(value) >= 2',
      style: { color: '#cf1322', fontWeight: 700, fontSize: 14 },
    },
    {
      column: 'kpi_alert_cnt',
      when: '$number(value) = 1',
      style: { color: '#d46b08', fontWeight: 600 },
    },
    {
      column: 'adverse_cnt',
      when: '$number(value) > 0',
      style: { color: '#d46b08', fontWeight: 600 },
    },
  ],
}

const layout = {
  version: 1,
  widgets: [
    {
      i: 'adverse-trend',
      x: 0,
      y: 0,
      w: 8,
      h: 7,
      type: 'chart',
      title: '不良事件趋势',
      config: {
        dataSource: 'usp_qc_home_adverse_trend',
        dataArgs: '@periodStart,@periodEnd,@wardCode',
        parse: PARSE_ADVERSE_TREND,
        toolbar: periodWardToolbar,
      },
    },
    {
      i: 'check-progress',
      x: 8,
      y: 0,
      w: 4,
      h: 7,
      type: 'chart',
      title: '检查进度',
      config: {
        dataSource: 'usp_qc_home_check_progress',
        dataArgs: '@wardCode',
        parse: PARSE_PIE_NAMED_COUNT,
        toolbar: wardToolbar,
      },
    },
    {
      i: 'risk-watch',
      x: 0,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: '在监高危',
      config: {
        dataSource: 'usp_qc_home_risk_watch',
        dataArgs: '@wardCode',
        parse: PARSE_PIE_NAMED_COUNT,
        toolbar: wardToolbar,
      },
    },
    {
      i: 'kpi-alert',
      x: 4,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: 'KPI 超标',
      config: {
        dataSource: 'usp_qc_home_kpi_alert',
        dataArgs: '@wardCode',
        parse: PARSE_KPI_BAR,
        toolbar: wardToolbar,
      },
    },
    {
      i: 'check-pass',
      x: 8,
      y: 7,
      w: 4,
      h: 6,
      type: 'chart',
      title: '检查合格率',
      config: {
        dataSource: 'usp_qc_home_check_pass_rate',
        dataArgs: '@wardCode',
        parse: PARSE_CHECK_PASS_RATE,
        toolbar: wardToolbar,
      },
    },
    {
      i: 'qc-summary',
      x: 0,
      y: 13,
      w: 12,
      h: 7,
      type: 'table',
      title: '质控汇总',
      config: {
        dataSource: 'usp_qc_home_summary',
        dataArgs: '@periodStart,@periodEnd,@wardCode',
        parse: PARSE_QC_SUMMARY_TABLE,
        toolbar: periodWardToolbar,
        style: tableStyle,
      },
    },
  ],
}

const json = JSON.stringify(layout)
fs.writeFileSync(
  new URL('../src/seed/resources/db/_qc_home_layout_builtin.json', import.meta.url),
  json,
  'utf8',
)

const sqlLit = json.replace(/\\/g, '\\\\').replace(/'/g, "''")
const sql = `-- 质控首页默认：日常一屏（趋势/检查/高危/KPI/合格率/汇总）
INSERT INTO lmn_ui_layout (
	id, layout_type, code, scope, ward_code, name, is_default, layout_json, version,
	create_time, create_by, create_name
) VALUES (
	'cccccccccccccccccccccccccccccccc',
	'QC_HOME',
	'DEFAULT',
	'GLOBAL',
	'',
	'质控首页默认',
	1,
	'${sqlLit}',
	1,
	CURRENT_TIMESTAMP,
	'SYSTEM',
	'系统初始化'
);
`
fs.writeFileSync(
  new URL('../src/seed/resources/db/_qc_home_layout_insert.sql', import.meta.url),
  sql,
  'utf8',
)
console.log('ok widgets=', layout.widgets.length, 'bytes=', json.length)
