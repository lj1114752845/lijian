/**
 * 生成护理大屏默认布局种子（与 web/nur_dash/src/model/demoLayout.ts 对齐）。
 * 用法：node tool/_gen_dash_app_layout.mjs
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const root = path.resolve(__dirname, '..')
const dashRoot = path.resolve(root, '../../web/nur_dash')

const PARSE_DASH_NAMED_COUNT_PIE = `{
  "color": ["#18a8e8","#e03131","#e89a1a","#12b886","#845ef7","#94a3b8"],
  "tooltip": { "trigger": "item", "formatter": "{b}: {c}（{d}%）" },
  "series": [{
    "type": "pie",
    "radius": ["36%", "62%"],
    "center": ["50%", "52%"],
    "avoidLabelOverlap": true,
    "label": { "formatter": "{b}" & $decodeUrl("%0A") & "{c}", "fontSize": 11 },
    "labelLine": { "show": true, "length": 10, "length2": 6 },
    "data": $count(rows) > 0
      ? [rows.{"name": $exists(DimName) ? DimName : RiskName, "value": $number(Cnt)}]
      : [{"name": "暂无", "value": 0}]
  }]
}`

function takeExport(src, name) {
  const m = src.match(new RegExp(`export const ${name} = \`([\\s\\S]*?)\``))
  if (!m) throw new Error(`${name} not found`)
  return m[1]
}

const tableSamplesSrc = fs.readFileSync(
  path.join(dashRoot, 'src/panels/dataPanel/tableSamples.ts'),
  'utf8',
)
const PARSE_FAKE_DASH_TODAY_SURGERY = takeExport(tableSamplesSrc, 'PARSE_FAKE_DASH_TODAY_SURGERY')
const PARSE_FAKE_DASH_TODO = takeExport(tableSamplesSrc, 'PARSE_FAKE_DASH_TODO')

const STYLE_FAKE_DASH_TODAY_SURGERY = {
  columns: { Status: { color: '#e89a1a', fontWeight: 600 } },
}
const STYLE_FAKE_DASH_TODO = {
  columns: { Cnt: { color: '#18a8e8', fontWeight: 700 } },
}

function loadDefaultBedCardLayout() {
  const tsPath = path.join(dashRoot, 'src/panels/bedCard/layout/defaultLayout.ts')
  const src = fs.readFileSync(tsPath, 'utf8')
  const m = src.match(
    /export const defaultBedCardLayout[^=]*=\s*(\{[\s\S]*?\n\})\s*\n\s*export const defaultPreviewRow/,
  )
  if (!m) throw new Error('无法从 defaultLayout.ts 解析 defaultBedCardLayout')
  // eslint-disable-next-line no-new-func
  return new Function(`return (${m[1]})`)()
}

function basePanel(partial) {
  return {
    title: partial.title,
    showHeader: true,
    dataSource: partial.dataSource ?? '',
    dataArgs: partial.dataArgs ?? '@WardCode',
    autoScrollIntervalSec: 0,
    autoRefreshIntervalSec: 0,
  }
}

function chartPanel(partial) {
  return {
    id: partial.id,
    type: 'chart',
    x: partial.x,
    y: partial.y,
    w: partial.w,
    h: partial.h,
    config: {
      ...basePanel({ title: partial.title, dataSource: partial.procedure }),
      parse: partial.parse,
    },
  }
}

function tablePanel(partial) {
  return {
    id: partial.id,
    type: 'table',
    x: partial.x,
    y: partial.y,
    w: partial.w,
    h: partial.h,
    config: {
      ...basePanel({ title: partial.title, dataSource: partial.procedure }),
      parse: partial.parse,
      ...(partial.style ? { style: partial.style } : {}),
    },
  }
}

const pageBedId = 'page_demo_bed'
const cardLayout = loadDefaultBedCardLayout()

const layout = {
  version: 1,
  common: {
    title: '护理大屏',
    cols: 120,
    rows: 68,
    margin: [4, 4],
    theme: 'ocean',
    activePageId: pageBedId,
    header: {
      visible: true,
      showHospital: true,
      showClock: true,
      showWard: true,
      hospital: { fontSize: 18, color: '' },
      clock: { fontSize: 14, color: '' },
      ward: { fontSize: 14, color: '' },
      showLogout: true,
    },
    footer: {
      visible: true,
      marqueeText: '护理大屏 · 床位卡 / 今日手术 / 护理待办 / 床旁待办 / 风险统计',
      marqueeFontSize: 14,
      marqueeColor: '',
      marqueeSpeedSec: 28,
      showMarquee: true,
      showPageSwitch: false,
    },
    autoScrollIntervalSec: 8,
    autoRefreshIntervalSec: 60,
  },
  pages: [
    {
      id: pageBedId,
      name: '病区总览',
      panels: [
        {
          id: 'panel_demo_bed',
          type: 'bedCard',
          x: 0,
          y: 0,
          w: 72,
          h: 68,
          config: {
            ...basePanel({
              title: '床位一览',
              dataSource: 'usp_bed_board_list',
            }),
            cardLayout,
            columns: 0,
            cardScale: 1,
            occupiedOnly: false,
          },
        },
        tablePanel({
          id: 'panel_demo_today_surgery',
          title: '今日手术',
          procedure: 'usp_fake_dash_today_surgery',
          parse: PARSE_FAKE_DASH_TODAY_SURGERY,
          style: STYLE_FAKE_DASH_TODAY_SURGERY,
          x: 72,
          y: 0,
          w: 48,
          h: 20,
        }),
        tablePanel({
          id: 'panel_demo_nurse_todo',
          title: '护理待办',
          procedure: 'usp_fake_dash_nurse_todo',
          parse: PARSE_FAKE_DASH_TODO,
          style: STYLE_FAKE_DASH_TODO,
          x: 72,
          y: 20,
          w: 24,
          h: 20,
        }),
        tablePanel({
          id: 'panel_demo_bedside_todo',
          title: '床旁待办',
          procedure: 'usp_fake_dash_bedside_todo',
          parse: PARSE_FAKE_DASH_TODO,
          style: STYLE_FAKE_DASH_TODO,
          x: 96,
          y: 20,
          w: 24,
          h: 20,
        }),
        chartPanel({
          id: 'panel_demo_risk_stats',
          title: '风险病人数统计',
          procedure: 'usp_fake_dash_risk_stats',
          parse: PARSE_DASH_NAMED_COUNT_PIE,
          x: 72,
          y: 40,
          w: 48,
          h: 28,
        }),
      ],
    },
  ],
}

const json = JSON.stringify(layout)
const outDir = path.join(root, 'src/seed/resources/db')
fs.writeFileSync(path.join(outDir, '_dash_app_layout_builtin.json'), json, 'utf8')

const sqlLit = json.replace(/\\/g, '\\\\').replace(/'/g, "''")
const sql = `-- 护理大屏默认：床位卡（真实）+ 今日手术/护理待办/床旁待办/风险统计（假数据）
INSERT INTO lmn_ui_layout (
	id, layout_type, code, scope, ward_code, name, is_default, layout_json, version,
	create_time, create_by, create_name
) VALUES (
	'dddddddddddddddddddddddddddddddd',
	'DASH_APP',
	'DEFAULT',
	'GLOBAL',
	'',
	'护理大屏默认',
	1,
	'${sqlLit}',
	1,
	CURRENT_TIMESTAMP,
	'SYSTEM',
	'系统初始化'
);
`
fs.writeFileSync(path.join(outDir, '_dash_app_layout_insert.sql'), sql, 'utf8')
console.log(
  'ok pages=',
  layout.pages.length,
  'panels=',
  layout.pages.reduce((n, p) => n + p.panels.length, 0),
  'bytes=',
  json.length,
)
