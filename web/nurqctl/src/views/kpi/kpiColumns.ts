/**
 * KPI 各 Tab / 详情表列定义（含操作回调）。
 */
import { h, type Ref } from 'vue'
import { NButton, NTag, type DataTableColumns } from 'naive-ui'
import type { QcKpiIndicator, QcKpiPeriod, QcKpiTarget, QcKpiValue } from '../../api/kpi'

export function formatKpiRate(v: QcKpiValue): string {
  if (v.rate == null) return '—'
  const n = Number(v.rate)
  if (v.unit === 'COUNT') return `${n}`
  return `${n.toFixed(3)}${v.unitLabel}`
}

export function buildPeriodColumns(opts: {
  openDetail: (id: number) => void
}): DataTableColumns<QcKpiPeriod> {
  return [
    {
      title: '粒度',
      key: 'periodTypeLabel',
      width: 72,
      render: (r) => r.periodTypeLabel || r.periodType,
    },
    { title: '周期', key: 'periodKey', width: 110 },
    {
      title: '病区',
      key: 'wardName',
      width: 140,
      render: (r) => r.wardName || r.wardCode,
    },
    {
      title: '指标数',
      key: 'valueCount',
      width: 72,
      render: (r) => String(r.valueCount ?? r.values?.length ?? 0),
    },
    {
      title: '状态',
      key: 'status',
      width: 90,
      render: (r) =>
        h(
          NTag,
          { size: 'small', type: r.status === 'CONFIRMED' ? 'success' : 'warning', bordered: false },
          () => r.statusLabel,
        ),
    },
    {
      title: '超标项',
      key: 'alertCount',
      width: 80,
      render: (r) =>
        r.alertCount > 0
          ? h(NTag, { size: 'small', type: 'error', bordered: false }, () => String(r.alertCount))
          : '0',
    },
    {
      title: '确认人',
      key: 'confirmedName',
      width: 100,
      render: (r) => r.confirmedName || '—',
    },
    {
      title: '操作',
      key: 'actions',
      width: 100,
      render: (r) =>
        h(
          NButton,
          {
            size: 'small',
            quaternary: true,
            type: 'primary',
            onClick: () => void opts.openDetail(r.id),
          },
          () => '详情',
        ),
    },
  ]
}

export function buildValueColumns(opts: {
  detail: Ref<QcKpiPeriod | null>
  openAdjust: (v: QcKpiValue) => void
}): DataTableColumns<QcKpiValue> {
  return [
    { title: '指标', key: 'indicatorName', width: 120 },
    { title: '分子', key: 'numerator', width: 80 },
    { title: '分母', key: 'denominator', width: 80 },
    {
      title: '率值',
      key: 'rate',
      width: 110,
      render: (r) => formatKpiRate(r),
    },
    {
      title: '目标',
      key: 'targetValue',
      width: 90,
      render: (r) => (r.targetValue == null ? '—' : String(r.targetValue)),
    },
    {
      title: '超标',
      key: 'alert',
      width: 70,
      render: (r) =>
        r.alert
          ? h(NTag, { size: 'small', type: 'error', bordered: false }, () => '是')
          : h(NTag, { size: 'small', type: 'success', bordered: false }, () => '否'),
    },
    {
      title: '来源',
      key: 'sourceLabel',
      width: 90,
    },
    {
      title: '操作',
      key: 'op',
      width: 80,
      render: (r) =>
        opts.detail.value?.status === 'DRAFT'
          ? h(
              NButton,
              { size: 'tiny', quaternary: true, onClick: () => opts.openAdjust(r) },
              () => '调整',
            )
          : '—',
    },
  ]
}

export function buildTargetColumns(opts: {
  openTarget: (row: QcKpiTarget) => void
}): DataTableColumns<QcKpiTarget> {
  return [
    {
      title: '指标',
      key: 'indicatorName',
      width: 120,
      render: (r) => r.indicatorName || r.indicatorCode,
    },
    {
      title: '范围',
      key: 'wardCode',
      width: 140,
      render: (r) => r.wardCode || '全院默认',
    },
    { title: '目标值', key: 'targetValue', width: 100 },
    { title: '说明', key: 'remark', minWidth: 160, ellipsis: { tooltip: true } },
    {
      title: '操作',
      key: 'op',
      width: 80,
      render: (r) =>
        h(NButton, { size: 'small', quaternary: true, onClick: () => opts.openTarget(r) }, () => '编辑'),
    },
  ]
}

export function buildFormulaColumns(): DataTableColumns<QcKpiIndicator> {
  return [
    { title: '码', key: 'code', width: 110 },
    { title: '名称', key: 'label', width: 140, ellipsis: { tooltip: true } },
    {
      title: '启用',
      key: 'enabled',
      width: 64,
      render: (r) =>
        h(
          NTag,
          { size: 'small', type: r.enabled === false ? 'default' : 'success', bordered: false },
          () => (r.enabled === false ? '否' : '是'),
        ),
    },
    {
      title: '核算过程',
      key: 'calcProc',
      minWidth: 160,
      ellipsis: { tooltip: true },
      render: (r) => r.calcProc || 'usp_qc_kpi_calc',
    },
    { title: '单位', key: 'unitLabel', width: 56 },
    { title: '倍率', key: 'multiplier', width: 72 },
    {
      title: '方向',
      key: 'direction',
      width: 100,
      render: (r) => (r.direction === 'UP' ? '越高越好' : '越低越好'),
    },
    { title: 'rev', key: 'formulaRev', width: 56 },
    {
      title: '口径说明',
      key: 'formulaNote',
      minWidth: 200,
      ellipsis: { tooltip: true },
    },
  ]
}
