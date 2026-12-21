/**
 * 质控看板 parse 样例（后端存过 → 前端 parse）。
 * 输入约定：{ rows: 存过结果行[], args: 已解析入参 }；列名与 usp_qc_home_* 一致。
 * 图表产物 = ECharts option；表格产物 = { columns, rows }。
 */

/** 名称+计数饼图（检查进度 / 高危在监 / 病区占比等） */
export const PARSE_PIE_NAMED_COUNT = `{
  "color": ["#e03131","#e89a1a","#18a8e8","#12b886","#845ef7","#7048e8","#94a3b8"],
  "tooltip": { "trigger": "item", "formatter": "{b}: {c}（{d}%）" },
  "series": [{
    "type": "pie",
    "radius": "58%",
    "center": ["50%", "52%"],
    "avoidLabelOverlap": true,
    "label": { "formatter": "{b}" & $decodeUrl("%0A") & "{c}（{d}%）", "fontSize": 11 },
    "labelLine": { "show": true, "length": 12, "length2": 8 },
    "data": $count(rows) > 0
      ? [rows.{"name": item_name, "value": $number(cnt)}]
      : [{"name": "暂无", "value": 0}]
  }]
}`

/** 不良事件趋势：折线新发 + 柱闭环 */
export const PARSE_ADVERSE_TREND = `{
  "color": ["#18a8e8", "#12b886"],
  "tooltip": { "trigger": "axis" },
  "legend": { "data": ["新发", "闭环"], "bottom": 0 },
  "grid": { "left": 36, "right": 12, "top": 28, "bottom": 36 },
  "xAxis": {
    "type": "category",
    "data": $count(rows) > 0 ? rows.($substring(day_key, 5)) : ["—"]
  },
  "yAxis": { "type": "value", "minInterval": 1 },
  "series": [
    {
      "name": "新发",
      "type": "line",
      "smooth": true,
      "label": { "show": true, "position": "top", "fontSize": 11 },
      "data": $count(rows) > 0 ? rows.($number(new_cnt)) : [0]
    },
    {
      "name": "闭环",
      "type": "bar",
      "barMaxWidth": 18,
      "label": { "show": true, "position": "top", "fontSize": 11 },
      "data": $count(rows) > 0 ? rows.($number(closed_cnt)) : [0]
    }
  ]
}`

/** 指标关注柱状图 */
export const PARSE_KPI_BAR = `{
  "color": ["#e03131"],
  "tooltip": { "trigger": "axis" },
  "grid": { "left": 40, "right": 12, "top": 28, "bottom": 48 },
  "xAxis": {
    "type": "category",
    "data": $count(rows) > 0 ? rows.item_name : ["暂无超标"],
    "axisLabel": { "rotate": 20, "fontSize": 10 }
  },
  "yAxis": { "type": "value" },
  "series": [{
    "type": "bar",
    "barMaxWidth": 22,
    "label": { "show": true, "position": "top", "fontSize": 11 },
    "data": $count(rows) > 0 ? rows.($number(metric_value)) : [0]
  }]
}`

/** 检查总合格率（单行 pass_cnt/fail_cnt/pass_rate） */
export const PARSE_CHECK_PASS_RATE = `(
  $r := rows[0];
  $empty := $count(rows) = 0 or ($number($r.pass_cnt) + $number($r.fail_cnt) = 0);
  {
    "color": ["#12b886", "#e03131"],
    "tooltip": { "trigger": "item", "formatter": "{b}: {c}（{d}%）" },
    "series": [{
      "type": "pie",
      "radius": ["42%", "62%"],
      "center": ["50%", "48%"],
      "label": { "formatter": "{b}" & $decodeUrl("%0A") & "{c}（{d}%）", "fontSize": 11 },
      "labelLine": { "show": true, "length": 12, "length2": 8 },
      "data": $empty
        ? [{"name": "暂无计分", "value": 0}]
        : [
            {"name": "合格", "value": $number($r.pass_cnt)},
            {"name": "不合格", "value": $number($r.fail_cnt)}
          ]
    }],
    "graphic": [{
      "type": "text",
      "left": "center",
      "top": "42%",
      "style": {
        "text": $empty ? "—" : ($string($r.pass_rate) & "%"),
        "fill": "#1f2937",
        "fontSize": 20,
        "fontWeight": 700,
        "textAlign": "center"
      }
    }]
  }
)`

/** 质控汇总表（按病区：不良 / 检查 / 高危 / KPI） */
export const PARSE_QC_SUMMARY_TABLE = `{
  "columns": [
    { "key": "ward_name", "title": "病区", "flex": 1.6 },
    { "key": "adverse_cnt", "title": "不良新发", "align": "right", "flex": 1 },
    { "key": "adverse_open_cnt", "title": "未闭环", "align": "right", "flex": 1 },
    { "key": "check_cnt", "title": "检查计划", "align": "right", "flex": 1 },
    { "key": "check_open_cnt", "title": "未完成", "align": "right", "flex": 1 },
    { "key": "risk_active_cnt", "title": "在监高危", "align": "right", "flex": 1 },
    { "key": "kpi_alert_cnt", "title": "KPI超标", "align": "right", "flex": 1 }
  ],
  "rows": $count(rows) = 0 ? [] : $map(rows, function($r) {
    {
      "ward_name": $r.ward_name,
      "adverse_cnt": $number($r.adverse_cnt),
      "adverse_open_cnt": $number($r.adverse_open_cnt),
      "check_cnt": $number($r.check_cnt),
      "check_open_cnt": $number($r.check_open_cnt),
      "risk_active_cnt": $number($r.risk_active_cnt),
      "kpi_alert_cnt": $number($r.kpi_alert_cnt)
    }
  })
}`

/**
 * 质控汇总表示例样式。
 * 表头独立；正文叠层：单元格 > 行 > 列。
 */
export const STYLE_QC_SUMMARY_TABLE = {
  header: {
    background: '#f0f5ff',
    color: '#1d39c4',
    fontWeight: 700,
    fontSize: 12,
  },
  columns: {
    adverse_cnt: { align: 'right' as const, color: '#595959' },
    adverse_open_cnt: { align: 'right' as const },
    check_cnt: { align: 'right' as const, color: '#595959' },
    check_open_cnt: { align: 'right' as const },
    risk_active_cnt: { align: 'right' as const, color: '#595959' },
    kpi_alert_cnt: { align: 'right' as const, color: '#595959' },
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
