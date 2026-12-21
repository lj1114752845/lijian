const el = {
  hospital: document.getElementById('cfg-hospital'),
  domain: document.getElementById('cfg-domain'),
  format: document.getElementById('cfg-format'),
  headerRequired: document.getElementById('header-required'),
  webhookUrl: document.getElementById('webhook-url'),
  webhookToken: document.getElementById('webhook-token'),
  pushFormat: document.getElementById('push-format'),
  pushes: document.getElementById('pushes'),
  callbacks: document.getElementById('callbacks'),
  out: document.getElementById('out'),
  patientChip: document.getElementById('patient-chip'),
  patientSearch: document.getElementById('patient-search'),
  wardFilter: document.getElementById('ward-filter'),
  admitFilter: document.getElementById('admit-filter'),
  patientCountHint: document.getElementById('patient-count-hint'),
  clinicalGate: document.getElementById('clinical-gate'),
  bloodCycleBtn: document.getElementById('btn-blood-cycle'),
  openOrdersBtn: document.getElementById('btn-open-orders'),
  openExecBtn: document.getElementById('btn-open-exec'),
}

const PAGES = ['prep', 'visit', 'clinical', 'io']
const HASH_ALIAS = {
  bind: 'prep',
  org: 'prep',
  order: 'clinical',
  lab: 'clinical',
  other: 'clinical',
}
const TAB_ALIAS = { order: 'order', blood: 'blood', lab: 'lab', other: 'allergy', allergy: 'allergy' }
const SEL_KEY = 'neusoft-selected-inpatient'
const PREP_ORG_KEY = 'neusoft-org-pushed'
const PREP_SAVED_KEY = 'neusoft-webhook-saved'

let busy = false
let actionCache = []
let catalog = { patients: [], orders: [], bloodProducts: [], criticals: [], allergies: [] }
let visitRows = []
let toastInst = null
let outCollapse = null

function esc(s) {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function showToast(msg, type = 'ok') {
  const toastEl = document.getElementById('live-toast')
  const body = document.getElementById('live-toast-body')
  if (!toastEl || !body) return
  body.textContent = msg
  toastEl.classList.remove('toast-ok', 'toast-err')
  toastEl.classList.add(type === 'err' ? 'toast-err' : 'toast-ok')
  if (!toastInst) toastInst = bootstrap.Toast.getOrCreateInstance(toastEl, { delay: type === 'err' ? 8000 : 3200 })
  toastInst.show()
}

function expandOut(force) {
  const collapseEl = document.getElementById('out-collapse')
  if (!collapseEl) return
  if (!outCollapse) outCollapse = bootstrap.Collapse.getOrCreateInstance(collapseEl, { toggle: false })
  if (force) outCollapse.show()
}

function showOut(data, { fail = false } = {}) {
  el.out.textContent = JSON.stringify(data, null, 2)
  if (fail) expandOut(true)
}

async function api(path, init) {
  const res = await fetch(path, {
    headers: { 'Content-Type': 'application/json', ...(init?.headers || {}) },
    ...init,
  })
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw new Error(data.message || `HTTP ${res.status}`)
  return data
}

function parseHash() {
  const raw = (location.hash || '#prep').replace(/^#/, '').trim()
  const [pathPart, query = ''] = raw.split('?')
  const base = HASH_ALIAS[pathPart] || pathPart
  const page = PAGES.includes(base) ? base : 'prep'
  const params = new URLSearchParams(query)
  let tab = params.get('tab')
  if (!tab && (pathPart === 'lab' || pathPart === 'other' || pathPart === 'order')) {
    tab = TAB_ALIAS[pathPart]
  }
  tab = TAB_ALIAS[tab] || 'order'
  return { page, tab }
}

function currentPage() {
  return parseHash().page
}

function showPage(page) {
  document.querySelectorAll('.view').forEach((v) => {
    v.hidden = v.getAttribute('data-view') !== page
  })
  document.querySelectorAll('#mod-nav a').forEach((a) => {
    const p = a.getAttribute('data-page')
    a.classList.toggle('on', p === page)
  })
  paintStepDone()
}

function selectedInpatient() {
  return (localStorage.getItem(SEL_KEY) || '').trim()
}

function setSelectedInpatient(no) {
  if (no) localStorage.setItem(SEL_KEY, no)
  else localStorage.removeItem(SEL_KEY)
}

function selectedVisit() {
  const no = selectedInpatient()
  return visitRows.find((v) => String(v.inpatient_no) === no) || null
}

function paintPatientChip() {
  const v = selectedVisit()
  const chip = el.patientChip
  const quickBtn = document.getElementById('btn-quick-op')
  if (quickBtn) quickBtn.disabled = !v
  if (!chip) return
  if (!v) {
    chip.classList.remove('has')
    chip.innerHTML = `<span class="text-secondary">未选病人</span>
      <a href="#visit" class="btn btn-sm btn-outline-info ms-1">去选人</a>`
    return
  }
  chip.classList.add('has')
  chip.innerHTML = `<i class="bi bi-person-badge"></i>
    <strong>${esc(v.patient_name || v.patient_id)}</strong>
    <span class="text-secondary">${esc(v.inpatient_no)} · ${esc(v.bed_no || '—')}床</span>
    <a href="#visit" class="btn btn-sm btn-outline-light ms-1">更换</a>`
}

function paintStepDone() {
  const saved = localStorage.getItem(PREP_SAVED_KEY) === '1'
  const org = localStorage.getItem(PREP_ORG_KEY) === '1'
  const hasVisit = visitRows.length > 0
  const hasSel = !!selectedVisit()
  const flags = { prep: saved || org, visit: hasVisit || hasSel, clinical: hasSel, io: false }
  document.querySelectorAll('#mod-nav a').forEach((a) => {
    const p = a.getAttribute('data-page')
    a.classList.toggle('done', !!flags[p] && !a.classList.contains('on'))
  })
}

function paintClinicalGate() {
  const has = !!selectedVisit()
  if (el.clinicalGate) el.clinicalGate.classList.toggle('d-none', has)
  if (el.bloodCycleBtn) el.bloodCycleBtn.disabled = !has
  if (el.openOrdersBtn) el.openOrdersBtn.disabled = !has
  if (el.openExecBtn) el.openExecBtn.disabled = !has
}

function activateClinicalTab(tab) {
  const id =
    tab === 'blood' ? 'tab-blood' : tab === 'lab' ? 'tab-lab' : tab === 'allergy' ? 'tab-allergy' : 'tab-order'
  const btn = document.getElementById(id)
  if (btn && typeof bootstrap !== 'undefined') {
    bootstrap.Tab.getOrCreateInstance(btn).show()
  }
}

/* ---------- scan / barcode (unchanged logic) ---------- */

let scanPaintToken = 0

async function paintScanCards() {
  const panel = document.getElementById('scan-cards-panel')
  const host = document.getElementById('scan-cards')
  if (!panel || !host) return
  if (currentPage() !== 'clinical') {
    panel.hidden = true
    return
  }
  const v = selectedVisit()
  if (!v) {
    panel.hidden = true
    host.innerHTML = ''
    return
  }
  panel.hidden = false
  const token = ++scanPaintToken
  try {
    const data = await api(`/api/console/his/scan-cards?inpatientNo=${encodeURIComponent(v.inpatient_no)}`)
    if (token !== scanPaintToken) return
    host.innerHTML = scanCardsHtml(data)
    mountScanGraphics(host)
  } catch (e) {
    if (token !== scanPaintToken) return
    host.innerHTML = `<p class="text-secondary">扫码卡片加载失败：${esc(e.message || e)}</p>`
  }
}

function scanCardsHtml(data) {
  if (!data?.found) return '<p class="text-secondary">账本里还没有这个病人。</p>'
  const bed = String(data.bedNo || '').trim()
  const wrist = String(data.inpatientNo || '').trim()
  const ident = []
  if (bed) ident.push(scanCardHtml('床头卡 · 床号', bed, '护理扫码「床号」= 床号', true, true))
  if (wrist) ident.push(scanCardHtml('腕带 · 住院号', wrist, '护理扫码「腕带」= 住院号 / 诊疗号', true, true))
  const bags = Array.isArray(data.bloodBags) ? data.bloodBags : []
  for (const b of bags) {
    const bagNo = String(b?.bagNo || '').trim()
    if (!bagNo) continue
    const exec = String(b?.execStatus || '').toUpperCase()
    if (exec === 'DONE' || exec === 'ENDED') continue
    const product = String(b?.productName || '血袋').trim()
    const type = [b?.bloodType, b?.rh].filter(Boolean).join('')
    const vol = String(b?.volumeText || '').trim()
    const phase = exec === 'STARTED' ? '输注中' : '待开始'
    const meta = [type, vol, phase].filter(Boolean).join(' · ')
    const hint = meta
      ? `护理扫码「血袋」= bagNo；${product}（${meta}）`
      : `护理扫码「血袋」= bagNo；${product}`
    ident.push(scanCardHtml(`血袋 · ${product}`, bagNo, hint, true, true))
  }
  return `<div class="scan-grid">${ident.join('')}</div>`
}

function scanCardHtml(title, value, hint, qr, barcode) {
  return `<article class="scan-card">
    <h3>${esc(title)}</h3>
    ${qr ? `<div class="qr" data-qr="${esc(value)}"></div>` : ''}
    ${barcode ? `<div class="bars"><svg data-barcode="${esc(value)}"></svg></div>` : ''}
    <code>${esc(value)}</code>
    <small>${esc(hint)}</small>
  </article>`
}

function mountScanGraphics(root) {
  root.querySelectorAll('[data-qr]').forEach((box) => {
    box.innerHTML = qrSvg(box.getAttribute('data-qr') || '')
  })
  root.querySelectorAll('svg[data-barcode]').forEach((svg) => {
    fillCode128(svg, svg.getAttribute('data-barcode') || '')
  })
}

function qrSvg(text) {
  if (!text || typeof qrcode !== 'function') return ''
  try {
    const qr = qrcode(0, 'M')
    qr.addData(text)
    qr.make()
    if (typeof qr.createSvgTag !== 'function') return qr.createImgTag(4, 1)
    try {
      return qr.createSvgTag({ scalable: true, margin: 1 })
    } catch {
      return qr.createSvgTag(4, 1)
    }
  } catch {
    return ''
  }
}

const C128_W = [
  '212222','222122','222221','121223','121322','131222','122213','122312','132212','221213',
  '221312','231212','112232','122132','122231','113222','123122','123221','223211','221132',
  '221231','213212','223112','312131','311222','321122','321221','312212','322112','322211',
  '212123','212321','232121','111323','131123','131321','112313','132113','132311','211313',
  '231113','231311','112133','112331','132131','113123','113321','133121','313121','211331',
  '231131','213113','213311','213131','311123','311321','331121','312113','312311','332111',
  '314111','221411','431111','111224','111422','121124','121421','141122','141221','112214',
  '112412','122114','122411','142112','142211','241211','221114','413111','241112','134111',
  '111242','121142','121241','114212','124112','124211','411212','421112','421211','212141',
  '214121','412121','111143','111341','131141','114113','114311','411113','411311','113141',
  '114131','311141','411131','211412','211214','211232','2331112',
]

function fillCode128(svg, text) {
  const codes = encodeCode128B(text)
  if (!codes) {
    svg.replaceWith(Object.assign(document.createElement('p'), { className: 'text-secondary', textContent: '该值无法画成 Code128' }))
    return
  }
  const module = 1.6
  const quiet = 10
  const widths = []
  for (const c of codes) {
    const pat = C128_W[c]
    if (!pat) return
    for (const d of pat) widths.push(Number(d))
  }
  const total = widths.reduce((a, b) => a + b, 0) + quiet * 2
  const h = 56
  svg.setAttribute('viewBox', `0 0 ${total * module} ${h}`)
  svg.setAttribute('preserveAspectRatio', 'xMidYMid meet')
  let x = quiet * module
  let bar = true
  let html = `<rect width="${total * module}" height="${h}" fill="#fff"/>`
  for (const w of widths) {
    const ww = w * module
    if (bar) html += `<rect x="${x}" y="4" width="${ww}" height="${h - 8}" fill="#111"/>`
    x += ww
    bar = !bar
  }
  svg.innerHTML = html
}

function encodeCode128B(text) {
  const out = [104]
  let sum = 104
  for (let i = 0; i < text.length; i++) {
    const v = text.charCodeAt(i) - 32
    if (v < 0 || v > 95) return null
    out.push(v)
    sum += v * (i + 1)
  }
  out.push(sum % 103)
  out.push(106)
  return out
}

/* ---------- actions ---------- */

const SHORT_LABEL = {
  createOrder: '新开医嘱',
  createMedicalVisit: '入院登记',
  createAdmissions: '接诊',
  updateOrder: '修改',
  cancleOrder: '作废',
  stopOrder: '停止',
  createOrderExecuteForm: '开执行单',
  cancleOrderExecuteForm: '作废执行单',
  regIpSendMedicineRecords: '发药核对',
  deleteIpSendMedicineRecords: '退药核对',
  updateMedicalVisit: '更新',
  createTransferBed: '换床',
  createTransferDoctor: '换医护',
  createTransferDeptOut: '转出',
  createTransferDeptIn: '转入',
  deleteTransferDeptOut: '取消转科',
  createDischargedInfo: '出院',
  deleteDischargedInfo: '取消出院',
  createNoFeeDischargedInfo: '无费退院',
  createInpatientVisitEvent: '就诊事件',
  createBloodIssue: '发血',
  createOperationPlan: '手术安排',
  createNurseTask: 'HIS 任务',
  createRehabNotice: '康复通知',
  cancleOperationPlan: '取消手术',
}

function shortLabel(a) {
  return SHORT_LABEL[a.action] || a.label || a.action
}

function actionButton(a) {
  return `<button type="button" class="btn btn-primary" data-action="${esc(a.action)}" title="${esc(a.label)} · ${esc(a.serviceCode)}">
          ${esc(shortLabel(a))}
          <small>${esc(a.serviceCode)}</small>
        </button>`
}

function rowActionClass(action) {
  if (action === 'cancleOrder' || action === 'cancleOrderExecuteForm' || action === 'deleteIpSendMedicineRecords') {
    return 'btn-outline-danger'
  }
  if (action === 'stopOrder') return 'btn-outline-warning'
  if (action === 'createBloodIssue') return 'btn-outline-danger'
  return 'btn-outline-secondary'
}

function rowActionsHtml(placement, refs, opts = {}) {
  let actions = actionCache.filter((x) => (x.placement || 'toolbar') === placement)
  if (placement === 'order-row' && !opts.reviewApproved) {
    actions = actions.filter(
      (x) =>
        x.action !== 'createOrderExecuteForm' &&
        x.action !== 'regIpSendMedicineRecords' &&
        x.action !== 'deleteIpSendMedicineRecords',
    )
  }
  if (placement === 'order-row' && !opts.hasSend) {
    actions = actions.filter((x) => x.action !== 'deleteIpSendMedicineRecords')
  }
  const extras = []
  if (placement === 'order-row' && opts.solvent) {
    actions = actions.filter((x) => x.action !== 'createOrderExecuteForm')
  }
  if (placement === 'order-row' && refs.orderId) {
    extras.push(
      `<button type="button" class="btn btn-outline-info" data-action="createOrder" title="用原医嘱号再推一次">重发开立</button>`,
    )
  }
  if (placement === 'exec-row' && refs.execPlanId) {
    extras.push(
      `<button type="button" class="btn btn-outline-info" data-action="createOrderExecuteForm" title="用原执行单号再推一次">重发执行单</button>`,
    )
  }
  if (!actions.length && !extras.length) return '<span class="text-secondary">—</span>'
  const refAttr = Object.entries(refs || {})
    .map(([k, v]) => `data-ref-${k}="${esc(v)}"`)
    .join(' ')
  return `<div class="row-actions" ${refAttr}>${extras.join('')}${actions
    .map((a) => {
      const needExec =
        a.action === 'regIpSendMedicineRecords' && !opts.hasOpenExec && !opts.solvent
      const title = needExec
        ? '本行还没有开放执行单：先点「开执行单」，再发药核对（条码=执行单）'
        : opts.solvent && a.action === 'createOrderExecuteForm'
          ? '溶媒行不开执行单'
          : a.label
      const dis = needExec ? ' disabled' : ''
      return `<button type="button" class="btn ${rowActionClass(a.action)}" data-action="${esc(a.action)}" title="${esc(title)}"${dis}>${esc(shortLabel(a))}</button>`
    })
    .join('')}</div>`
}

/** 控制台时间入参：datetime-local 值（可空）；后端按无时区转本机时区。 */
function timeInputValue(id) {
  const el = document.getElementById(id)
  const v = el && el.value ? String(el.value).trim() : ''
  return v || undefined
}

/** 按业务动作补时间入参：开执行单→plannedExecTime，手术安排→scheduledTime。 */
function withActionTime(action, refs) {
  if (action === 'createOrderExecuteForm') {
    const t = timeInputValue('exec-time')
    if (t) refs.plannedExecTime = t
  }
  if (action === 'createOperationPlan') {
    const t = timeInputValue('surgery-time')
    if (t) refs.scheduledTime = t
  }
  return refs
}

function bindRowActions(root) {
  root?.querySelectorAll('.row-actions button[data-action]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (btn.disabled) return
      const wrap = btn.closest('.row-actions')
      const refs = {}
      ;['orderId', 'execPlanId', 'inpatientNo', 'criticalId', 'barcode', 'surgeryId'].forEach((k) => {
        const v = wrap?.getAttribute(`data-ref-${k}`)
        if (v) refs[k] = v
      })
      const action = btn.getAttribute('data-action')
      fire(action, withActionTime(action, refs))
    })
  })
}

function renderFireSlots(items) {
  actionCache = items || []
  document.querySelectorAll('.fire-slot').forEach((slot) => {
    const gid = slot.getAttribute('data-group')
    const actions = actionCache.filter(
      (x) => (x.group || 'other') === gid && (x.placement || 'toolbar') === 'toolbar',
    )
    const extra =
      gid === 'org'
        ? `<button type="button" class="btn btn-success big" data-org-bootstrap="1"><i class="bi bi-lightning-charge-fill"></i> 一键推：科室病区 + 人员</button>`
        : ''
    if (!actions.length && !extra) {
      slot.innerHTML = `<p class="text-secondary small">这一步没有「新建」类操作；后续在列表行上点。</p>`
      return
    }
    slot.innerHTML = `<div class="btns">${extra}${actions.map(actionButton).join('')}</div>`
    slot.querySelectorAll('button[data-action]').forEach((btn) => {
      btn.addEventListener('click', () => fire(btn.getAttribute('data-action')))
    })
    slot.querySelectorAll('button[data-org-bootstrap]').forEach((btn) => {
      btn.addEventListener('click', () => fireOrg())
    })
  })
}

function cell(key, v) {
  if (v == null || v === '') return '—'
  const s = String(v)
  const zh = statusZh(key, s)
  const shown = zh ? `${zh}(${s})` : s.length > 80 ? `${s.slice(0, 80)}…` : s
  return shown
}

function statusZh(key, raw) {
  const u = String(raw).trim().toUpperCase()
  if (key === 'success') {
    if (u === '1' || u === 'TRUE') return '成功'
    if (u === '0' || u === 'FALSE') return '失败'
    return null
  }
  const byCol = {
    review_status: { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已退回' },
    order_status: { NEW: '新开', VERIFIED: '已校对', STOPPED: '停止', CANCELLED: '作废', PENDING: '待处理' },
    exec_status: { PENDING: '待执行', DONE: '已完成', CANCELLED: '已作废', STARTED: '已开始', REJECTED: '已拒药' },
    skin_result: { NEG: '阴性', POS: '阳性', WEAK_POS: '弱阳性' },
    nursing_sync: { PUSHED: '已推到护理', PUSH_FAIL: '推护理失败' },
    deal_status: { OPEN: '待处理', DEALT: '已处理' },
    status: { IN: '在院', OUT: '出院', NEW: '新开' },
    direction: { IN: '护理写回来', OUT: 'HIS发出去' },
    staff_type: { NURSE: '护士', DOCTOR: '医生', HEAD_NURSE: '护士长' },
    order_class: { DRUG: '药品', CARE: '护理', LAB: '检验', EXAM: '检查' },
    kind: { LAB: '检验', EXAM: '检查' },
  }
  return byCol[key]?.[u] ?? null
}

function tableHtml(title, cols, rows, emptyHint, rowActionFn) {
  if (!rows?.length) {
    return `<div class="his-table-title">${esc(title)}</div><p class="text-secondary small">${esc(emptyHint || '还没有数据')}</p>`
  }
  const withAct = typeof rowActionFn === 'function'
  const head = cols.map((c) => `<th>${esc(c[1])}</th>`).join('') + (withAct ? '<th>操作</th>' : '')
  const body = rows
    .map((r) => {
      const cells = cols.map((c) => `<td title="${esc(r[c[0]])}">${esc(cell(c[0], r[c[0]]))}</td>`).join('')
      const act = withAct ? `<td>${rowActionFn(r)}</td>` : ''
      return `<tr>${cells}${act}</tr>`
    })
    .join('')
  return `<div class="his-table-title">${esc(title)} <small class="text-secondary">${rows.length} 条</small></div>
    <div class="table-wrap"><table class="his-table table table-sm table-hover"><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table></div>`
}

function bindList(ul, items, empty, mapFn) {
  if (!ul) return
  if (!items?.length) {
    ul.innerHTML = `<li class="list-group-item text-secondary">${empty}</li>`
    return
  }
  ul.innerHTML = items.map(mapFn).join('')
  ul.querySelectorAll('li[data-json]').forEach((li) => {
    li.addEventListener('click', () => {
      try {
        showOut(JSON.parse(li.getAttribute('data-json')))
        expandOut(true)
      } catch {
        /* ignore */
      }
    })
  })
}

function renderPushes(items) {
  bindList(
    el.pushes,
    items,
    '还没有发出去过。',
    (p) => {
      const fmt = p.envelope?.format || '-'
      const cat = p.category || ''
      const act = p.actionCode || ''
      const badge = cat
        ? `<span class="badge text-bg-info me-1">${esc(cat)}</span>` +
          (act ? `<span class="badge text-bg-secondary">${esc(act)}</span>` : '')
        : ''
      return `<li class="list-group-item" data-json='${esc(JSON.stringify(p))}'>
        <strong class="${p.success ? 'ok' : 'fail'}">${esc(p.label || p.action)}</strong> ${badge}
        <div class="small text-secondary">${esc(p.createdAt)} · ${esc(fmt)} · HTTP ${esc(p.httpStatus)}</div>
      </li>`
    },
  )
}

function renderCallbacks(items) {
  bindList(
    el.callbacks,
    items,
    '护理还没写回来。',
    (c) => `<li class="list-group-item" data-json='${esc(JSON.stringify(c))}'>
        <strong class="ok">${esc(c.action)}</strong>
        <div class="small text-secondary">${esc(c.receivedAt)} · ${esc(c.path)}</div>
      </li>`,
  )
}

/** 动作字典：内置种子 + 配置新增项，验证「从配置加动作」是否真的生效。 */
function renderIntentDict(data) {
  const host = document.getElementById('intent-dict')
  if (!host) return
  const rows = (data?.items || []).map((a) => ({
    code: a.code,
    category: a.category,
    directions: (a.directions || []).join(' / '),
    requiredFields: (a.requiredFields || []).join(',') || '-',
    source: a.builtIn ? '内置' : '配置',
  }))
  host.innerHTML = tableHtml(
    `动作字典（内置 ${data?.builtIn ?? 0} · 配置 ${data?.fromConfig ?? 0}）`,
    [
      ['code', '动作'],
      ['category', '分类'],
      ['directions', '方向'],
      ['requiredFields', '必填字段'],
      ['source', '来源'],
    ],
    rows,
    '还没有注册动作',
  )
}

function inSet() {
  return new Set(visitRows.map((v) => String(v.inpatient_no)))
}

function fillWardFilter() {
  if (!el.wardFilter) return
  const cur = el.wardFilter.value
  const wards = new Map()
  for (const p of catalog.patients || []) {
    if (p.wardCode) wards.set(p.wardCode, p.wardName || p.wardCode)
  }
  el.wardFilter.innerHTML =
    '<option value="">全部病区</option>' +
    [...wards.entries()].map(([code, name]) => `<option value="${esc(code)}">${esc(name)} (${esc(code)})</option>`).join('')
  if ([...wards.keys()].includes(cur)) el.wardFilter.value = cur
}

function renderPatientCatalog() {
  const host = document.getElementById('patient-catalog')
  if (!host) return
  const admitted = inSet()
  const q = (el.patientSearch?.value || '').trim().toLowerCase()
  const ward = el.wardFilter?.value || ''
  const admitMode = el.admitFilter?.value || 'all'
  let list = catalog.patients || []
  if (ward) list = list.filter((p) => String(p.wardCode) === ward)
  if (q) {
    list = list.filter((p) => {
      const blob = `${p.patientName || ''} ${p.inpatientNo || ''} ${p.diagnosis || ''} ${p.bedNo || ''}`.toLowerCase()
      return blob.includes(q)
    })
  }
  if (admitMode === 'in') list = list.filter((p) => admitted.has(String(p.inpatientNo)))
  if (admitMode === 'out') list = list.filter((p) => !admitted.has(String(p.inpatientNo)))

  if (el.patientCountHint) {
    el.patientCountHint.textContent = `目录 ${catalog.patients?.length || 0} 人 · 显示 ${list.length} · 在院 ${admitted.size}`
  }

  if (!list.length) {
    host.innerHTML = '<p class="text-secondary small">没有匹配的演示病人。</p>'
    return
  }

  host.innerHTML = list
    .map((p) => {
      const done = admitted.has(String(p.inpatientNo))
      const allergy = p.allergyText ? `过敏：${p.allergyText}` : '无过敏史'
      const danger = p.dangerLevel && p.dangerLevel !== '普通' ? ` · ${p.dangerLevel}` : ''
      return `<button type="button" class="cat-card ${done ? 'in' : ''}" data-admit="${esc(p.id)}">
        <strong>${esc(p.patientName)}</strong>
        <small>${esc(p.genderName)} ${esc(p.ageText)} · ${esc(p.bedNo)}床 · 护理${esc(p.nurseLevel)}${esc(danger)}</small>
        <small>${esc(p.wardName || p.wardCode || '')} · ${esc(p.diagnosis)}</small>
        <small>${esc(allergy)} · ${esc(p.dietName || '')}</small>
        <small>${done ? '再推一次（模拟 HIS 重发）' : '点击办理入院'}</small>
      </button>`
    })
    .join('')
  host.querySelectorAll('button[data-admit]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      await fire('createMedicalVisit', { patientTemplateId: btn.getAttribute('data-admit') })
      const p = catalog.patients.find((x) => x.id === btn.getAttribute('data-admit'))
      if (p?.inpatientNo) setSelectedInpatient(p.inpatientNo)
    })
  })
}

function orderCatalogCard(o, inp, { inOneClick }) {
  const lines = Array.isArray(o.lines) ? o.lines : []
  const lineNames = lines
    .map((l) => (l && l.itemName ? String(l.itemName) : ''))
    .filter(Boolean)
  const titleLine = lineNames.length
    ? lineNames.join(' + ')
    : `${o.itemName || ''}${o.routeCode ? ` · ${o.routeCode}` : ''}${o.priorityCode ? ` · ${o.priorityCode}` : ''}`
  const solventN = lines.filter((l) => l && (l.solvent === true || l.solvent === 1)).length
  const hint = !inp
    ? '请先选病人'
    : lineNames.length
      ? `成组 ${lineNames.length} 行（含溶媒 ${solventN}）· 执行单不含溶媒 · 点选仅开立`
      : inOneClick
        ? '一键包内 · 点选仅开立'
        : '不在一键包 · 点选仅开立'
  return `<button type="button" class="cat-card" data-otpl="${esc(o.id)}" ${inp ? '' : 'disabled'}>
    <strong>${esc(o.label)}</strong>
    <small>${esc(titleLine)}</small>
    <small>${hint}</small>
  </button>`
}

function renderOrderCatalog() {
  const host = document.getElementById('order-catalog')
  if (!host) return
  const inp = selectedInpatient()
  const oneClickIds = new Set(
    (catalog.bedsideDrugTemplateIds || ['oral', 'oral_st', 'im', 'im2', 'iv', 'iv2', 'skin']).map(String),
  )
  const all = (catalog.orders || []).filter((o) => String(o.orderClass || '').toUpperCase() !== 'BLOOD')
  const pack = all.filter((o) => oneClickIds.has(String(o.id)))
  const other = all.filter((o) => !oneClickIds.has(String(o.id)))
  host.innerHTML = `
    <div class="his-table-title mb-2">一键开医嘱包含（点选也可单开）</div>
    <div class="catalog-grid mb-3">${pack.map((o) => orderCatalogCard(o, inp, { inOneClick: true })).join('')}</div>
    ${
      other.length
        ? `<div class="his-table-title mb-2">其他医嘱（不在一键内，仅点选开立）</div>
           <div class="catalog-grid">${other.map((o) => orderCatalogCard(o, inp, { inOneClick: false })).join('')}</div>`
        : ''
    }`
  host.querySelectorAll('button[data-otpl]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      await fire('createOrder', { inpatientNo: inp, orderTemplateId: btn.getAttribute('data-otpl') })
    })
  })
}

function bloodStatusLabel(st) {
  const u = String(st || '').toUpperCase()
  return (
    {
      APPLIED: '已申请',
      APPROVED: '已核准',
      CROSSMATCHED: '已配血',
      ISSUED: '已发血',
      STARTED: '输注中',
      DONE: '已结束',
      ENDED: '已结束',
    }[u] || u || '—'
  )
}

function bloodExecLabel(st) {
  const u = String(st || '').toUpperCase()
  return (
    {
      ISSUED: '已发血 · 待开始',
      STARTED: '输注中',
      DONE: '已结束',
      ENDED: '已结束',
      REACTION: '输血反应',
    }[u] || bloodStatusLabel(u)
  )
}

function renderBloodCatalog() {
  const host = document.getElementById('blood-catalog')
  if (!host) return
  const inp = selectedInpatient()
  host.innerHTML = (catalog.bloodProducts || [])
    .map(
      (p) => `<button type="button" class="cat-card" data-bpid="${esc(p.id)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(p.label || p.productName)}</strong>
        <small>${esc([p.bloodType, p.rh, p.volumeText].filter(Boolean).join(' · '))}</small>
        <small>${inp ? '开用血申请' : '请先选病人'}</small>
      </button>`,
    )
    .join('')
  host.querySelectorAll('button[data-bpid]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      if (busy) return
      busy = true
      try {
        const data = await api('/api/console/blood/apply', {
          method: 'POST',
          body: JSON.stringify({ inpatientNo: inp, productId: btn.getAttribute('data-bpid') }),
        })
        const ok = data.code === 'SUCCESS'
        showOut(data, { fail: !ok })
        showToast(
          ok ? `用血申请已开（${data.applyNo}），请核准→配血→发血。` : data.message || '开申请失败',
          ok ? 'ok' : 'err',
        )
        await refresh()
      } catch (e) {
        showToast(e.message || String(e), 'err')
      } finally {
        busy = false
      }
    })
  })
}

function bloodAppliesHtml(applies) {
  if (!applies?.length) {
    return '<div class="his-table-title">用血申请</div><p class="text-secondary small">点上方成分开申请；或用「一键用血闭环」演示全流程。</p>'
  }
  const head =
    '<th>申请号</th><th>成分</th><th>血型</th><th>血量</th><th>状态</th><th>医嘱号</th><th>操作</th>'
  const rows = applies.map((a) => {
    const st = String(a.status || '').toUpperCase()
    const applyNo = String(a.apply_no || '')
    const acts = []
    if (st === 'APPLIED') {
      acts.push(`<button type="button" class="btn btn-outline-info" data-bstep="approve" data-apply="${esc(applyNo)}">核准</button>`)
    }
    if (st === 'APPROVED') {
      acts.push(`<button type="button" class="btn btn-outline-warning" data-bstep="crossmatch" data-apply="${esc(applyNo)}">配血</button>`)
    }
    if (st === 'CROSSMATCHED') {
      acts.push(`<button type="button" class="btn btn-outline-danger" data-bstep="issue" data-apply="${esc(applyNo)}">发血</button>`)
    }
    if (st === 'ISSUED') {
      acts.push(`<button type="button" class="btn btn-outline-danger" data-bstep="issue" data-apply="${esc(applyNo)}">再发一袋</button>`)
    }
    const type = [a.blood_type, a.rh].filter(Boolean).join('')
    return `<tr>
      <td>${esc(applyNo)}</td>
      <td>${esc(a.product_name || '—')}</td>
      <td>${esc(type || '—')}</td>
      <td>${esc(a.volume_text || '—')}</td>
      <td>${esc(bloodStatusLabel(st))}</td>
      <td>${esc(a.order_id || '—')}</td>
      <td><div class="row-actions">${acts.join('')}</div></td>
    </tr>`
  })
  return `<div class="his-table-title">用血申请 <small class="text-secondary">${applies.length} 条</small></div>
    <div class="table-wrap"><table class="his-table table table-sm table-hover"><thead><tr>${head}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`
}

function bloodTaskLabel(st) {
  return (
    {
      WAIT_RECEIVE: '等待发血核对',
      WAIT_DISPATCH: '待下发任务',
      DISPATCHED: '已下发任务',
    }[String(st || '').toUpperCase()] || '等待发血核对'
  )
}

function bloodIssuesHtml(issues) {
  if (!issues?.length) {
    return '<div class="his-table-title mt-3">发血 / 输注回写</div><p class="text-secondary small">发血后出现血袋；护理 PDA 核收后这里变为「待下发任务」，再点下发。</p>'
  }
  const head =
    '<th>血袋号</th><th>成分</th><th>血型</th><th>血量</th><th>执行状态</th><th>任务状态</th><th>发血单号</th><th>操作</th>'
  const rows = issues.map((a) => {
    const type = [a.blood_type, a.rh].filter(Boolean).join('')
    const st = String(a.exec_status || '').toUpperCase()
    const ts = String(a.task_status || 'WAIT_RECEIVE').toUpperCase()
    const bagNo = String(a.bag_no || '')
    const acts = []
    if (ts === 'WAIT_DISPATCH') {
      acts.push(`<button type="button" class="btn btn-outline-success" data-btask="approve" data-bag="${esc(bagNo)}">核准并下发</button>`)
    }
    if (ts !== 'DISPATCHED') {
      acts.push(`<button type="button" class="btn btn-outline-secondary" data-btask="force" data-bag="${esc(bagNo)}">直接下发</button>`)
    }
    return `<tr>
      <td><code>${esc(a.bag_no || '—')}</code></td>
      <td>${esc(a.product_name || '—')}</td>
      <td>${esc(type || '—')}</td>
      <td>${esc(a.volume_text || '—')}</td>
      <td><strong class="${st === 'DONE' || st === 'ENDED' ? 'text-secondary' : st === 'STARTED' ? 'text-success' : ''}">${esc(bloodExecLabel(st))}</strong></td>
      <td>${esc(bloodTaskLabel(ts))}</td>
      <td>${esc(a.his_issue_id || '—')}</td>
      <td><div class="row-actions">${acts.join('')}</div></td>
    </tr>`
  })
  return `<div class="his-table-title mt-3">发血 / 输注回写 <small class="text-secondary">${issues.length} 袋</small></div>
    <div class="table-wrap"><table class="his-table table table-sm table-hover"><thead><tr>${head}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`
}

async function runBloodDispatch(bagNo, force) {
  if (busy || !bagNo) return
  const input = window.prompt(
    force ? '直接下发：计划输血时间（ISO 或 yyyy-MM-dd HH:mm，留空=现在）' : '核准并下发：计划输血时间（ISO 或 yyyy-MM-dd HH:mm，留空=现在）',
    new Date().toISOString(),
  )
  if (input === null) return
  busy = true
  try {
    const body = { bagNo, transfusionTime: input.trim() }
    if (force) body.force = 'true'
    const data = await api('/api/console/blood/task', {
      method: 'POST',
      body: JSON.stringify(body),
    })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    showToast(ok ? '输血任务已下发护理，PDA 可开始输注。' : data.message || '下发失败', ok ? 'ok' : 'err')
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
}

async function runBloodStep(step, applyNo) {
  if (busy) return
  busy = true
  try {
    let data
    if (step === 'approve') {
      data = await api('/api/console/blood/approve', {
        method: 'POST',
        body: JSON.stringify({ applyNo }),
      })
    } else if (step === 'crossmatch') {
      data = await api('/api/console/blood/crossmatch', {
        method: 'POST',
        body: JSON.stringify({ applyNo }),
      })
    } else if (step === 'issue') {
      data = await api('/api/console/fire-blood', {
        method: 'POST',
        body: JSON.stringify({ applyNo, inpatientNo: selectedInpatient() }),
      })
    } else {
      return
    }
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    const tip =
      step === 'approve'
        ? ok
          ? '已核准，可配血。'
          : data.message || '核准失败'
        : step === 'crossmatch'
          ? ok
            ? '配血完成，可发血。'
            : data.message || '配血失败'
          : ok
            ? '发血已推护理；上方扫码卡有血袋码，PDA 双核扫它。'
            : data.message || '发血失败'
    showToast(tip, ok ? 'ok' : 'err')
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
}

function flattenLabItems(reports) {
  const rows = []
  for (const r of reports || []) {
    const items = r.items?.length ? r.items : [{}]
    for (const it of items) {
      rows.push({
        report_id: r.report_id,
        apply_no: r.apply_no,
        item_name: it.item_name,
        result_value: it.result_value,
        result_unit: it.result_unit,
        ref_range: it.ref_range,
        abnormal_flag: it.abnormal_flag,
        report_time: r.report_time,
        lab_doctor_name: r.lab_doctor_name,
      })
    }
  }
  return rows
}

function renderLabCatalog() {
  const host = document.getElementById('lab-catalog')
  if (!host) return
  const inp = selectedInpatient()
  const cards = []
  for (const r of catalog.labReports || []) {
    cards.push(`<button type="button" class="cat-card" data-lab="${esc(r.id)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(r.label)}</strong>
        <small>${inp ? '推检验报告' : '请先选病人'}</small>
      </button>`)
  }
  for (const r of catalog.examReports || []) {
    cards.push(`<button type="button" class="cat-card" data-exam="${esc(r.id)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(r.label)}</strong>
        <small>${inp ? '推检查报告' : '请先选病人'}</small>
      </button>`)
  }
  for (const c of catalog.criticals || []) {
    cards.push(`<button type="button" class="cat-card" data-cact="${esc(c.action)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(c.label)}</strong>
        <small>${inp ? '推危急值' : '请先选病人'}</small>
      </button>`)
  }
  host.innerHTML = cards.join('')
  host.querySelectorAll('button[data-lab]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      fire('createCommonLabReport', { inpatientNo: inp, reportTemplateId: btn.getAttribute('data-lab') })
    })
  })
  host.querySelectorAll('button[data-exam]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      fire('createExaminationReport', { inpatientNo: inp, reportTemplateId: btn.getAttribute('data-exam') })
    })
  })
  host.querySelectorAll('button[data-cact]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      fire(btn.getAttribute('data-cact'), { inpatientNo: inp })
    })
  })
}

function renderAllergyCatalog() {
  const host = document.getElementById('allergy-catalog')
  if (!host) return
  const inp = selectedInpatient()
  host.innerHTML = (catalog.allergies || [])
    .map(
      (a) => `<button type="button" class="cat-card" data-alg="${esc(a.id)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(a.label)}</strong>
        <small>${inp ? '登记给当前病人' : '请先选病人'}</small>
      </button>`,
    )
    .join('')
  host.querySelectorAll('button[data-alg]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      fire('createAllergy', { inpatientNo: inp, allergyTemplateId: btn.getAttribute('data-alg') })
    })
  })
}

function renderSurgeryCatalog() {
  const host = document.getElementById('surgery-catalog')
  if (!host) return
  const inp = selectedInpatient()
  host.innerHTML = (catalog.surgeries || [])
    .map(
      (s) => `<button type="button" class="cat-card" data-surg="${esc(s.id)}" ${inp ? '' : 'disabled'}>
        <strong>${esc(s.label)}</strong>
        <small>${inp ? '推手术安排 → 护理术前任务' : '请先选病人'}</small>
      </button>`,
    )
    .join('')
  host.querySelectorAll('button[data-surg]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!inp) return showToast('请先选中一个在院病人', 'err')
      fire('createOperationPlan', {
        inpatientNo: inp,
        surgeryTemplateId: btn.getAttribute('data-surg'),
        scheduledTime: timeInputValue('surgery-time'),
      })
    })
  })
}

function surgeryTableHtml(rows) {
  const cols = [
    ['surgery_id', '手术号'],
    ['surgery_name', '术式'],
    ['status', '状态'],
    ['scheduled_time', '计划时间'],
    ['or_name', '术间'],
    ['surgeon_name', '术者'],
  ]
  if (!rows?.length) {
    return tableHtml('手术安排', cols, [], '还没有手术安排')
  }
  const head = cols.map((c) => `<th>${esc(c[1])}</th>`).join('') + '<th>操作</th>'
  const body = rows
    .map((r) => {
      const st = String(r.status || '').toUpperCase()
      const closed = st === 'CANCELLED' || st === 'CANCEL' || st === 'VOID'
      const act = closed
        ? '<span class="text-secondary">已取消</span>'
        : `<div class="row-actions" data-ref-surgeryId="${esc(r.surgery_id)}" data-ref-inpatientNo="${esc(r.inpatient_no || '')}">
            <button type="button" class="btn btn-outline-danger" data-action="cancleOperationPlan">取消手术</button>
          </div>`
      const cells = cols.map(([k]) => `<td>${esc(cell(k, r[k]))}</td>`).join('')
      return `<tr>${cells}<td>${act}</td></tr>`
    })
    .join('')
  return `<div class="his-table-title mb-2">手术安排</div>
    <div class="table-responsive"><table class="table table-sm align-middle"><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table></div>`
}

/** 按 combo_no 收成组；无组号仍单行。账本多行不变，仅列表展示。 */
function groupOrdersForDisplay(orders) {
  const groups = []
  for (const o of orders) {
    const cn = String(o.combo_no || '').trim()
    const last = groups[groups.length - 1]
    if (cn && last && last.comboNo === cn) {
      last.lines.push(o)
    } else {
      groups.push({ comboNo: cn || null, lines: [o] })
    }
  }
  return groups
}

function orderSendOf(o) {
  return (o.dispenses || []).find((d) => {
    const op = String(d.op || 'SEND').toUpperCase()
    return op !== 'RETURN' && op !== 'RECALL'
  })
}

function orderOpenPlanOf(o) {
  return (o.execPlans || []).find((p) => {
    const st = String(p.exec_status || '').toUpperCase()
    return st !== 'CANCELLED' && st !== 'CANCEL'
  })
}

function isSolventOrder(o) {
  const v = o?.is_solvent ?? o?.solvent
  return v === true || v === 1 || v === '1' || String(v).toUpperCase() === 'TRUE'
}

function orderRowActions(o, { hideDispenseExec } = {}) {
  const closed = ['CANCELLED', 'STOPPED'].includes(String(o.order_status || '').toUpperCase())
  if (closed) return '<span class="text-secondary">已结束</span>'
  const approved = String(o.review_status || '').toUpperCase() === 'APPROVED'
  const solvent = isSolventOrder(o)
  const send = orderSendOf(o)
  const openPlan = orderOpenPlanOf(o)
  const planBc = openPlan && String(openPlan.barcode || '').trim() ? openPlan.barcode : ''
  const showBc = String((send && send.barcode) || planBc || '').trim()
  const orderRefs = { orderId: o.order_id, inpatientNo: o.inpatient_no }
  if (send && send.dispense_no) orderRefs.relatedDispenseNo = String(send.dispense_no)
  if (showBc) orderRefs.barcode = showBc
  let html = rowActionsHtml('order-row', orderRefs, {
    reviewApproved: approved,
    hasSend: !!send,
    hasOpenExec: !!openPlan || solvent,
    solvent,
  })
  // 成组成员行：袋码发药挂组头；溶媒行保留发药核对（无执行单）
  if (hideDispenseExec && html) {
    const wrap = document.createElement('div')
    wrap.innerHTML = html
    wrap.querySelectorAll('button[data-action]').forEach((btn) => {
      const a = btn.getAttribute('data-action')
      if (a === 'createOrderExecuteForm') btn.remove()
      if (!solvent && (a === 'regIpSendMedicineRecords' || a === 'deleteIpSendMedicineRecords')) {
        btn.remove()
      }
    })
    const left = wrap.querySelector('.row-actions')
    if (!left || !left.querySelector('button')) {
      if (!solvent) return '<span class="text-secondary">见成组</span>'
      return approved
        ? '<span class="text-secondary">溶媒·可发药核对（无执行单）</span>'
        : '<span class="text-secondary">溶媒·待审</span>'
    }
    html = wrap.innerHTML
  }
  return html
}

function execPlanRowsHtml(o, { showBarcode }) {
  const out = []
  for (const p of o.execPlans || []) {
    const st = String(p.exec_status || '').toUpperCase()
    const cancelled = st === 'CANCELLED'
    const pClosed = cancelled || st === 'DONE'
    const pAct = pClosed
      ? '<span class="text-secondary">—</span>'
      : rowActionsHtml('exec-row', {
          execPlanId: p.exec_plan_id,
          orderId: p.order_id,
          inpatientNo: p.inpatient_no || o.inpatient_no,
        })
    const bc = String(p.barcode || '').trim()
    const skin = p.skin_result ? ` / ${cell('skin_result', p.skin_result)}` : ''
    const bcCell =
      !showBarcode || cancelled || !bc
        ? '<span class="text-secondary">—</span>'
        : rowBarcodeHtml(bc)
    out.push(`<tr class="child">
      <td>↳ ${esc(p.exec_plan_id)}</td>
      <td>${esc(p.item_name || o.item_name || '执行单')}</td>
      <td>${bcCell}</td>
      <td>执行单</td>
      <td>${esc(cell('exec_status', p.exec_status))}${esc(skin)}</td>
      <td>—</td>
      <td>${esc(p.exec_nurse || '—')}</td>
      <td>${pAct}</td>
    </tr>`)
  }
  return out
}

function orderTreeHtml(orders) {
  if (!orders.length) {
    return '<div class="his-table-title">这个病人的医嘱</div><p class="text-secondary small">还没有医嘱。点上面模板开立。</p>'
  }
  const head =
    '<th></th><th>项目</th><th>条码</th><th>类别</th><th>医嘱/执行态</th><th>审核</th><th>审核人</th><th>操作</th>'
  const rows = []
  const groups = groupOrdersForDisplay(orders)
  for (const g of groups) {
    const combo = g.comboNo && g.lines.length > 1
    if (combo) {
      const names = g.lines.map((l) => l.item_name).filter(Boolean)
      const headLine = g.lines[0]
      const anyApproved = g.lines.some((l) => String(l.review_status || '').toUpperCase() === 'APPROVED')
      const allClosed = g.lines.every((l) =>
        ['CANCELLED', 'STOPPED'].includes(String(l.order_status || '').toUpperCase()),
      )
      // 组头只展示袋码（非溶媒执行单/发药）；溶媒药码在成员行
      const openPlan = g.lines.filter((l) => !isSolventOrder(l)).map(orderOpenPlanOf).find(Boolean)
      const bagSend = g.lines
        .filter((l) => !isSolventOrder(l))
        .map(orderSendOf)
        .find(Boolean)
      const planBc = openPlan && String(openPlan.barcode || '').trim() ? openPlan.barcode : ''
      const showBc = String(planBc || (bagSend && bagSend.barcode) || '').trim()
      const groupAct = allClosed
        ? '<span class="text-secondary">已结束</span>'
        : showBc
          ? `<span class="text-secondary">袋码见左；开执行单/发药用上方一键；溶媒药码见成员行</span>`
          : anyApproved
            ? `<span class="text-secondary">已审 · 请用上方「一键开执行单」；停嘱见成员行</span>`
            : `<span class="text-secondary">待审 · 护理审嘱后一键开执行单；停嘱见成员行</span>`
      rows.push(`<tr class="combo-head">
        <td><span class="badge text-bg-info">成组</span> ${esc(g.comboNo)}</td>
        <td><strong>输液成组 · ${esc(names.join(' + '))}</strong> <small class="text-secondary">${g.lines.length} 行</small></td>
        <td>${showBc ? rowBarcodeHtml(showBc) : '<span class="text-secondary">—</span>'}</td>
        <td>DRUG</td>
        <td>${esc(cell('order_status', headLine.order_status))}</td>
        <td>${esc(cell('review_status', headLine.review_status))}</td>
        <td>${esc(headLine.reviewer || '—')}</td>
        <td>${groupAct}</td>
      </tr>`)
      for (const o of g.lines) {
        const sol = isSolventOrder(o)
        const solSend = sol ? orderSendOf(o) : null
        const solBc = solSend && String(solSend.barcode || '').trim() ? String(solSend.barcode).trim() : ''
        rows.push(`<tr class="child combo-member">
          <td>↳ ${esc(o.order_id)}</td>
          <td>${esc(cell('item_name', o.item_name))}${o.combo_seq != null ? ` <small class="text-secondary">#${esc(o.combo_seq)}</small>` : ''}${sol ? ' <span class="badge text-bg-secondary">溶媒</span>' : ''}</td>
          <td>${solBc ? rowBarcodeHtml(solBc) : '<span class="text-secondary">—</span>'}</td>
          <td>${esc(cell('order_class', o.order_class))}</td>
          <td>${esc(cell('order_status', o.order_status))}${sol ? ' <small class="text-secondary">无执行单</small>' : ''}</td>
          <td>${esc(cell('review_status', o.review_status))}</td>
          <td>${esc(o.reviewer || '—')}</td>
          <td>${orderRowActions(o, { hideDispenseExec: true })}</td>
        </tr>`)
        if (!sol) rows.push(...execPlanRowsHtml(o, { showBarcode: false }))
      }
    } else {
      const o = g.lines[0]
      rows.push(`<tr>
        <td>${esc(o.order_id)}</td>
        <td>${esc(cell('item_name', o.item_name))}</td>
        <td><span class="text-secondary">—</span></td>
        <td>${esc(cell('order_class', o.order_class))}</td>
        <td>${esc(cell('order_status', o.order_status))}</td>
        <td>${esc(cell('review_status', o.review_status))}</td>
        <td>${esc(o.reviewer || '—')}</td>
        <td>${orderRowActions(o)}</td>
      </tr>`)
      rows.push(...execPlanRowsHtml(o, { showBarcode: true }))
    }
  }
  const groupHint =
    groups.filter((x) => x.comboNo && x.lines.length > 1).length > 0
      ? ` · ${groups.length} 组展示（账本 ${orders.length} 行）`
      : ` · ${orders.length} 条`
  return `<div class="his-table-title">这个病人的医嘱 <small class="text-secondary">${groupHint.trim()}</small></div>
    <div class="table-wrap"><table class="his-table table table-sm table-hover"><thead><tr>${head}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`
}

function rowBarcodeHtml(value) {
  return `<div class="row-barcode">
    <div class="row-barcode-codes">
      <div class="qr" data-qr="${esc(value)}" title="二维码"></div>
      <div class="bars"><svg data-barcode="${esc(value)}"></svg></div>
    </div>
    <code>${esc(value)}</code>
  </div>`
}

async function loadHis(page) {
  if (page === 'prep') {
    const d = await api('/api/console/his/org')
    document.getElementById('org-tables').innerHTML =
      tableHtml('科室', [['code', '编码'], ['name', '名称'], ['hospital_code', '医院']], d.depts, '还没有科室') +
      tableHtml('病区', [['code', '编码'], ['name', '名称'], ['dept_code', '科室']], d.wards, '还没有病区') +
      tableHtml(
        '人员',
        [['empl_code', '工号'], ['empl_name', '姓名'], ['staff_type', '类型'], ['dept_code', '科室'], ['ward_code', '病区']],
        d.employees || [],
        '还没有人员',
      )
  }
  if (page === 'visit') {
    fillWardFilter()
    renderPatientCatalog()
    const sel = selectedInpatient()
    const box = document.getElementById('visit-table')
    box.innerHTML = tableHtml(
      '在院病人',
      [
        ['inpatient_no', '住院号'],
        ['patient_name', '姓名'],
        ['bed_no', '床号'],
        ['ward_name', '病区'],
        ['status', '状态'],
        ['diagnosis', '诊断'],
        ['nurse_level', '护理'],
        ['nursing_sync', '推护理'],
      ],
      visitRows,
      '还没有病人。点上面卡片办理入院。',
      (r) => {
        const pick = `<button type="button" class="btn btn-sm btn-primary me-1" data-pick="${esc(r.inpatient_no)}">选用</button>`
        return pick + rowActionsHtml('visit-row', { inpatientNo: r.inpatient_no })
      },
    )
    box.querySelectorAll('tr').forEach((tr) => {
      const inp = tr.querySelector('[data-pick]')?.getAttribute('data-pick')
      if (inp && inp === sel) tr.classList.add('selected')
    })
    box.querySelectorAll('button[data-pick]').forEach((btn) => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation()
        setSelectedInpatient(btn.getAttribute('data-pick'))
        showToast('已选中病人，可去床旁工作台。', 'ok')
        refresh()
      })
    })
    bindRowActions(box)
  }
  if (page === 'clinical') {
    paintClinicalGate()
    renderOrderCatalog()
    renderBloodCatalog()
    renderLabCatalog()
    renderAllergyCatalog()
    renderSurgeryCatalog()
    const hisTaskBtn = document.getElementById('btn-his-task')
    if (hisTaskBtn) hisTaskBtn.disabled = !selectedInpatient()
    const rehabBtn = document.getElementById('btn-rehab-notice')
    if (rehabBtn) rehabBtn.disabled = !selectedInpatient()
    const inp = selectedInpatient()
    const orderBox = document.getElementById('order-tables')
    const bloodBox = document.getElementById('blood-tables')
    if (!inp) {
      orderBox.innerHTML = '<p class="text-secondary small">先选用在院病人。</p>'
      if (bloodBox) bloodBox.innerHTML = ''
      document.getElementById('lab-tables').innerHTML = ''
      document.getElementById('other-tables').innerHTML = ''
    } else {
      const tree = await api(`/api/console/his/tree?inpatientNo=${encodeURIComponent(inp)}`)
      orderBox.innerHTML = orderTreeHtml(tree.orders || [])
      bindRowActions(orderBox)
      mountScanGraphics(orderBox)

      const blood = await api(`/api/console/his/blood?inpatientNo=${encodeURIComponent(inp)}`)
      if (bloodBox) {
        bloodBox.innerHTML =
          bloodAppliesHtml(blood.applies || []) + bloodIssuesHtml(blood.issues || [])
        bloodBox.querySelectorAll('button[data-bstep]').forEach((btn) => {
          btn.addEventListener('click', () =>
            runBloodStep(btn.getAttribute('data-bstep'), btn.getAttribute('data-apply')),
          )
        })
        bloodBox.querySelectorAll('button[data-btask]').forEach((btn) => {
          btn.addEventListener('click', () =>
            runBloodDispatch(btn.getAttribute('data-bag'), btn.getAttribute('data-btask') === 'force'),
          )
        })
      }

      const q = `?inpatientNo=${encodeURIComponent(inp)}`
      const lab = await api(`/api/console/his/lab${q}`)
      document.getElementById('lab-tables').innerHTML =
        tableHtml(
          '检验报告',
          [
            ['report_id', '报告号'],
            ['apply_no', '申请单'],
            ['item_name', '项目'],
            ['result_value', '结果'],
            ['result_unit', '单位'],
            ['ref_range', '参考'],
            ['abnormal_flag', '标志'],
            ['lab_doctor_name', '报告人'],
          ],
          flattenLabItems(lab.labs),
          '还没有检验报告',
        ) +
        tableHtml(
          '检查报告',
          [
            ['report_id', '报告号'],
            ['exam_name', '检查'],
            ['findings', '所见'],
            ['conclusion', '结论'],
            ['report_doctor_name', '报告人'],
          ],
          lab.exams,
          '还没有检查报告',
        ) +
        tableHtml(
          '危急值',
          [
            ['critical_id', '编号'],
            ['kind', '类型'],
            ['item_name', '项目'],
            ['result_value', '结果'],
            ['deal_status', '处理'],
            ['deal_result', '反馈'],
            ['ack_nurse', '护士'],
          ],
          lab.criticals,
          '还没有危急值',
        )

      const other = await api(`/api/console/his/other${q}`)
      const otherBox = document.getElementById('other-tables')
      otherBox.innerHTML =
        tableHtml(
          '过敏',
          [['id', '编号'], ['patient_id', '病人'], ['allergen_name', '过敏原'], ['reaction', '反应']],
          other.allergies,
          '还没有过敏记录',
        ) + surgeryTableHtml(other.surgeries || [])
      bindRowActions(otherBox)
    }
  }
  if (page === 'io') {
    const [d, dict] = await Promise.all([
      api('/api/console/his/io?limit=80'),
      // 动作字典取不到不能连带流水表一起不渲染
      api('/api/console/intents').catch(() => null),
    ])
    document.getElementById('io-table').innerHTML = tableHtml(
      '全部收发流水',
      [
        ['created_at', '时间'],
        ['direction', '方向'],
        ['category', '分类'],
        ['actionCode', '标准动作'],
        ['action', 'HIS 模拟器动作'],
        ['success', '结果'],
        ['http_status', 'HTTP'],
        ['detail', '摘要'],
      ],
      d.items,
      '还没有收发记录',
    )
    renderIntentDict(dict)
  }
  paintPatientChip()
  paintStepDone()
}

async function refresh() {
  const { page, tab } = parseHash()
  showPage(page)
  if (page === 'clinical') activateClinicalTab(tab)

  const jobs = [
    api('/api/console/config'),
    api('/api/console/actions'),
    api('/api/console/catalog'),
    api('/api/console/his/visits'),
  ]
  if (page === 'io') {
    jobs.push(api('/api/console/pushes?limit=40'), api('/api/console/callbacks?limit=50'))
  }
  const [cfg, actions, cat, visits, pushes, callbacks] = await Promise.all(jobs)
  catalog = cat || catalog
  visitRows = visits.items || []
  el.hospital.textContent = `${cfg.hospitalName || '-'} / ${cfg.hospitalCode || '-'}`
  el.domain.textContent = cfg.domain || '-'
  el.format.textContent = cfg.pushFormat || '-'
  el.headerRequired.checked = !!cfg.headerRequired
  el.webhookUrl.value = cfg.nursingWebhookUrl || ''
  el.webhookToken.value = cfg.nursingWebhookToken || ''
  if (cfg.pushFormat) el.pushFormat.value = cfg.pushFormat
  renderFireSlots(actions)
  paintPatientChip()
  paintClinicalGate()
  if (page === 'io') {
    renderPushes(pushes?.items)
    renderCallbacks(callbacks?.items)
  }
  await loadHis(page)
  await paintScanCards()
}

async function saveWebhook() {
  busy = true
  try {
    const body = {
      nursingWebhookUrl: el.webhookUrl.value.trim(),
      headerRequired: el.headerRequired.checked,
      pushFormat: el.pushFormat.value,
    }
    const tokenInput = el.webhookToken.value.trim()
    if (tokenInput) body.nursingWebhookToken = tokenInput
    else body.clearToken = true
    await api('/api/console/config/webhook', { method: 'PUT', body: JSON.stringify(body) })
    localStorage.setItem(PREP_SAVED_KEY, '1')
    showToast('连接已保存。可以推科室人员了。', 'ok')
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
}

function fireToast(action, ok, refs = {}) {
  if (ok && action === 'createOrder' && refs.orderId) return '已按原医嘱号再推一次（模拟 HIS 重发）。'
  if (ok && action === 'createOrderExecuteForm' && refs.execPlanId) return '已按原执行单号再推一次。'
  const tips = {
    createMedicalVisit: ok ? '入院已推给护理。' : '入院没推成功。',
    createOrder: ok ? '新医嘱已开出。' : '开嘱失败了。',
    updateOrder: ok ? '医嘱已改并推护理。' : '改嘱失败了。',
    stopOrder: ok ? '医嘱已停止。' : '停止失败了。',
    cancleOrder: ok ? '医嘱已作废。' : '作废失败了。',
    createOrderExecuteForm: ok ? '已开执行单。' : '开执行单失败（需已审核）。',
    cancleOrderExecuteForm: ok ? '执行单已作废。' : '作废执行单失败。',
    regIpSendMedicineRecords: ok
      ? '已推发药核对（条码=执行单）。'
      : '发药核对失败（须已审嘱且已有执行单）。',
    deleteIpSendMedicineRecords: ok ? '已推退药核对。' : '退药核对失败（须先有发药单）。',
    createLabCrisis: ok ? '危急值已推。' : '危急值推失败。',
    createExaminationCrisis: ok ? '检查危急值已推。' : '检查危急值推失败。',
    createCommonLabReport: ok ? '检验报告已推。' : '检验报告推失败。',
    createExaminationReport: ok ? '检查报告已推。' : '检查报告推失败。',
    createBloodIssue: ok ? '发血已推护理；上方扫码卡有血袋码，PDA 开始输注时扫它。' : '发血推失败（须已配血申请）。',
    createAllergy: ok ? '过敏已登记。' : '过敏登记失败。',
  }
  if (tips[action]) return tips[action]
  return ok ? `「${action}」推成功` : `「${action}」推失败`
}

async function fire(action, refs = {}) {
  if (busy) return
  busy = true
  try {
    const body = { action, ...refs }
    const data = await api('/api/console/fire', {
      method: 'POST',
      body: JSON.stringify(body),
    })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    const tip = ok ? fireToast(action, true, refs) : data.message || fireToast(action, false, refs)
    showToast(tip, ok ? 'ok' : 'err')
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
    expandOut(true)
  } finally {
    busy = false
  }
}

async function fireOrg() {
  if (busy) return
  busy = true
  try {
    const data = await api('/api/console/fire-org', { method: 'POST', body: '{}' })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    if (ok) localStorage.setItem(PREP_ORG_KEY, '1')
    showToast(
      ok ? '科室病区和人员都推过去了。下一步去入院选人。' : '组织信息推失败，检查护理是否开着。',
      ok ? 'ok' : 'err',
    )
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
}

async function fireAdmitAll() {
  if (busy) return
  const n = catalog.patients?.length || 0
  if (!confirm(`一次性把 ${n} 个演示病人全部办理入院并推给护理？`)) return
  busy = true
  try {
    const data = await api('/api/console/fire-admit-all', { method: 'POST', body: '{}' })
    showOut(data, { fail: data.code !== 'SUCCESS' })
    const total = data.total ?? 0
    const ok = data.successCount ?? 0
    const fail = data.failCount ?? 0
    showToast(
      data.code === 'SUCCESS'
        ? `已一键推送 ${ok} 个病人入院。`
        : `入院推送：成功 ${ok}/${total}，失败 ${fail}。`,
      data.code === 'SUCCESS' ? 'ok' : 'err',
    )
    await refresh()
    const first = (catalog.patients || [])[0]
    if (first?.inpatientNo) setSelectedInpatient(first.inpatientNo)
    paintPatientChip()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
}

/** 一键开医嘱：仅药品模板开立。 */
async function fireOpenOrders() {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  if (busy) return
  busy = true
  try {
    const data = await api('/api/console/fire-open-orders', {
      method: 'POST',
      body: JSON.stringify({ inpatientNo: inp }),
    })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    const who = selectedVisit()
    const whoLabel = who ? `${who.patient_name || ''} ${who.bed_no || '—'}床` : inp
    showToast(
      ok
        ? `一键开医嘱完成（${data.successCount || 0} 个模板）· ${whoLabel}。成组会拆成多行；请到护理端审嘱。`
        : data.message || '一键开医嘱失败',
      ok ? 'ok' : 'err',
    )
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
    expandOut(true)
  } finally {
    busy = false
  }
}

/** 一键开执行单：仅已审且无开放执行单的药品。 */
async function fireOpenExecForms() {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  if (busy) return
  busy = true
  try {
    const data = await api('/api/console/fire-open-exec-forms', {
      method: 'POST',
      body: JSON.stringify({ inpatientNo: inp, plannedExecTime: timeInputValue('exec-time') }),
    })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    const who = selectedVisit()
    const whoLabel = who ? `${who.patient_name || ''} ${who.bed_no || '—'}床` : inp
    showToast(
      ok
        ? data.total
          ? `一键开执行单完成（${data.successCount || 0}）· ${whoLabel}。未审医嘱已跳过。`
          : data.message || `没有可开执行单的医嘱（${whoLabel}）`
        : data.message || '一键开执行单失败',
      ok ? 'ok' : 'err',
    )
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
    expandOut(true)
  } finally {
    busy = false
  }
}

document.getElementById('btn-save')?.addEventListener('click', () => saveWebhook())
document.getElementById('btn-admit-all')?.addEventListener('click', () => fireAdmitAll())
document.getElementById('btn-open-orders')?.addEventListener('click', () => fireOpenOrders())
document.getElementById('btn-quick-op')?.addEventListener('click', async () => {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  const sel = document.getElementById('quick-op-select')
  const action = sel?.value
  if (!action) return showToast('请先选择一个快捷操作', 'err')
  const refs = { inpatientNo: inp }
  if (action === 'createNurseTask') {
    refs.taskId = 'NT' + Date.now()
    refs.taskTitle = 'HIS 快捷下发任务'
  }
  if (action === 'createRehabNotice') {
    refs.noticeId = 'RN' + Date.now()
    refs.planName = '术后康复计划'
  }
  sel.value = ''
  await fire(action, refs)
})
document.getElementById('btn-his-task')?.addEventListener('click', async () => {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  const title = document.getElementById('his-task-title')?.value?.trim() || ''
  const content = document.getElementById('his-task-content')?.value?.trim() || ''
  await fire('createNurseTask', {
    inpatientNo: inp,
    taskId: 'NT' + Date.now(),
    taskTitle: title,
    taskContent: content,
  })
})
document.getElementById('btn-rehab-notice')?.addEventListener('click', async () => {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  const planName = document.getElementById('rehab-plan-name')?.value?.trim() || ''
  const content = document.getElementById('rehab-content')?.value?.trim() || ''
  const refs = { inpatientNo: inp, noticeId: 'RN' + Date.now() }
  if (planName) refs.planName = planName
  if (content) refs.content = content
  await fire('createRehabNotice', refs)
})
document.getElementById('btn-open-exec')?.addEventListener('click', () => fireOpenExecForms())
document.getElementById('btn-blood-cycle')?.addEventListener('click', async () => {
  const inp = selectedInpatient()
  if (!inp) return showToast('请先选中一个在院病人', 'err')
  if (busy) return
  busy = true
  try {
    const bagCount = String(document.getElementById('blood-bag-count')?.value || '2')
    const data = await api('/api/console/fire-blood-cycle', {
      method: 'POST',
      body: JSON.stringify({ inpatientNo: inp, productId: 'rbc', bagCount }),
    })
    const ok = data.code === 'SUCCESS'
    showOut(data, { fail: !ok })
    showToast(
      ok
        ? `用血闭环完成（申请→核准→配血→发血，共 ${bagCount} 袋）；扫码卡有各血袋码，PDA 逐袋核收/开始。`
        : data.message || '用血闭环失败',
      ok ? 'ok' : 'err',
    )
    await refresh()
  } catch (e) {
    showToast(e.message || String(e), 'err')
  } finally {
    busy = false
  }
})
document.getElementById('btn-reset-io')?.addEventListener('click', async () => {
  if (!confirm('把发出去、写回来的记录都清掉？病人和医嘱账本还留着。')) return
  const data = await api('/api/console/io/reset', { method: 'POST', body: '{}' })
  showOut(data)
  showToast('收发记录清空了。', 'ok')
  await refresh()
})
document.getElementById('btn-reset-clinical-business')?.addEventListener('click', async () => {
  if (!confirm('把医嘱、执行单、发药、输血、危急值和收发记录都清掉？已推送的病人与科室病区保留。')) return
  const data = await api('/api/console/clinical/business/reset', { method: 'POST', body: '{}' })
  showOut(data)
  showToast('HIS 临床业务清空了，病人与科室病区保留。', 'ok')
  await refresh()
})
document.getElementById('btn-reset-clinical')?.addEventListener('click', async () => {
  if (!confirm('把病人、医嘱、执行单、危急值和收发记录都清掉？科室人员还留着。')) return
  const data = await api('/api/console/clinical/reset', { method: 'POST', body: '{}' })
  showOut(data)
  setSelectedInpatient('')
  localStorage.removeItem(PREP_ORG_KEY)
  showToast('HIS 临床账清空了。', 'ok')
  await refresh()
})

el.headerRequired?.addEventListener('change', () => saveWebhook())
el.pushFormat?.addEventListener('change', () => saveWebhook())

;['input', 'change'].forEach((ev) => {
  el.patientSearch?.addEventListener(ev, () => renderPatientCatalog())
  el.wardFilter?.addEventListener(ev, () => renderPatientCatalog())
  el.admitFilter?.addEventListener(ev, () => renderPatientCatalog())
})

document.querySelectorAll('#clinical-tabs button[data-bs-toggle="tab"]').forEach((btn) => {
  btn.addEventListener('shown.bs.tab', (e) => {
    const target = e.target.getAttribute('data-bs-target')
    let tab = 'order'
    if (target === '#pane-blood') tab = 'blood'
    if (target === '#pane-lab') tab = 'lab'
    if (target === '#pane-allergy') tab = 'allergy'
    const hash = tab === 'order' ? '#clinical' : `#clinical?tab=${tab}`
    if (location.hash !== hash) history.replaceState(null, '', hash)
  })
})

window.addEventListener('hashchange', () => refresh().catch((e) => showToast(e.message || String(e), 'err')))

/** 护理回写 BLOOD_EVENT 后，临床页轻量刷新发血状态与扫码卡。 */
setInterval(() => {
  if (document.hidden || busy) return
  const { page, tab } = parseHash()
  if (page !== 'clinical') return
  if (tab !== 'blood' && tab !== 'order') return
  const inp = selectedInpatient()
  if (!inp) return
  paintScanCards().catch(() => {})
  if (tab !== 'blood') return
  const bloodBox = document.getElementById('blood-tables')
  if (!bloodBox) return
  api(`/api/console/his/blood?inpatientNo=${encodeURIComponent(inp)}`)
    .then((blood) => {
      bloodBox.innerHTML =
        bloodAppliesHtml(blood.applies || []) + bloodIssuesHtml(blood.issues || [])
      bloodBox.querySelectorAll('button[data-bstep]').forEach((btn) => {
        btn.addEventListener('click', () =>
          runBloodStep(btn.getAttribute('data-bstep'), btn.getAttribute('data-apply')),
        )
      })
      bloodBox.querySelectorAll('button[data-btask]').forEach((btn) => {
        btn.addEventListener('click', () =>
          runBloodDispatch(btn.getAttribute('data-bag'), btn.getAttribute('data-btask') === 'force'),
        )
      })
    })
    .catch(() => {})
}, 3000)

function normalizeInitialHash() {
  const raw = (location.hash || '').replace(/^#/, '')
  if (!raw) {
    location.hash = '#prep'
    return
  }
  const { page, tab } = parseHash()
  const desired =
    page === 'clinical' && tab !== 'order' ? `#clinical?tab=${tab}` : `#${page}`
  const current = '#' + raw
  if (HASH_ALIAS[raw.split('?')[0]] && current !== desired) {
    location.replace(desired)
  }
}

normalizeInitialHash()
refresh().catch((e) => showToast(e.message || String(e), 'err'))
