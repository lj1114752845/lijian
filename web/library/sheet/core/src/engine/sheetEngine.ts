import { Sheet } from '../entities/meta/Sheet'
import type { SheetItem } from '../entities/meta/SheetItem'
import { SheetItemOption } from '../entities/meta/SheetItemOption'
import { Emitter } from '../events/emitter'
import { ScriptRunner } from '../script'
import type { ScriptRunnerDeps } from '../script'
import {
  composeChoice,
  parseCodes,
} from '../choice/selection'
import type {
  ApiExecutor,
  ConfirmHandler,
  CrossSheetData,
  ServerSqlExecutor,
  TableSheetDataSource,
} from '../types/adapters'
import type { Flag, SheetConfigData } from '../types/config'
import type { SheetListener } from '../types/events'
import type { RecordData } from '../types/record'
import type { SelfChange, ValidatePayload } from '../types/selfChange'
import { logger } from '../utils/logger'
import { localNowIso } from '../utils/localNow'
import { toFlag, isFlagOn } from '../utils/extBool'
import { validateItem } from './validate'
import {
  PARAM_TRIGGER,
  SCORE_TRIGGER,
  SHEET_TRIGGER,
  isReservedTriggerCollision,
  isScoreTriggerToken,
  normalizeTriggerToken,
  paramChangeTokens,
} from './triggerTokens'
import {
  applyDataSourceWrite,
  cloneDataBagForScript,
  normalizeDataSourcePayload,
  type DataBagDiff,
  type DataSourceBag,
} from '../runtime/dataBag'
import { isTableSheetControlType } from '../tableSheet'

const CHOICE_CONTROLS = new Set([
  'Radio',
  'Checkbox',
  'Select',
  'MultiSelect',
])

/**
 * SheetEngine：文档 6.1 API + 联动引擎（纯库模式）。
 *
 * 分层：元数据层实体（Sheet/SheetItem/SheetItemOption，自带配置 + 运行时状态），
 *       引擎层（本类）：联动传播、脚本调度、自写变更执行、变化检测与事件发布、校验。
 * 实体不依赖事件发射器——运行时属性的变化检测与事件发布全部在引擎完成。
 *
 * 统一脚本契约：脚本只修改所属字段自身（{key:value} / SQL Key-Value 行），
 * 跨字段一律经 triggerFields + 目标字段自己的脚本联动。
 *
 * 宿主用法：
 *   engine.loadConfig(configJson) → createData / importJSON → setFieldValue /
 *   validateAll → exportJSON 取数据（宿主自行持久化）。
 * - 联动：triggerFields 反向索引 + 脏队列合并（同 code 只保留一次）+ 执行栈防环 + 深度熔断
 * - dataExpr：仅被触发时执行；自身改值不覆盖 value/text；DataSource 写入 $Data
 * - 回显：静默灌袋 + 选项/uiExpr，不重跑普通 dataExpr / 不脉冲 $SHEET
 * - $Param：init 前写入；就绪后 setExternalParams / registerParams 按 diff 传播
 * - 脚本执行严格串行（sql.js 运行时状态先 set 后 run）
 * - SQL 选项脚本直接对内部 sql.js 实例执行（宿主经 getSqlDb() 初始化表数据）
 * - 跨文书引用从宿主传入的 crossSheetData 读取
 */

export interface SheetEngineOptions {
	/** 用户确认回调（脚本 utils.confirm 调用；缺省恒 false） */
	confirm?: ConfirmHandler
	/** 跨文书数据（脚本 @Sheet.字段 引用来源） */
	crossSheetData?: CrossSheetData
	/** API 执行器（脚本 utils.api.get/post 的实际实现；缺省时 API 脚本优雅降级） */
	api?: ApiExecutor
	/** 服务器 SQL 执行器（SerSQL 选项/preload 的实际实现；缺省时优雅降级） */
	serverSql?: ServerSqlExecutor
	/**
	 * TableSheet 子文书数据源（配置/行记录按需拉取；与 SerSQL 同级由宿主注入）。
	 * 父 Engine 可携带，供 GUI 挂 TableSheet 时读取；子行 Engine 通常不需要再调 load。
	 */
	tableSheet?: TableSheetDataSource
	/** 当前操作人（createBy/createName、updateBy/updateName；submit 未传签名人时回退） */
	operator?: { code?: string | null; name?: string | null }
	/**
	 * 整张文书交互模式（宿主控制）。
	 * - edit：可填
	 * - readonly / disabled：强制不可改（项级 isReadonly=0 不能放开）
	 */
	interactionMode?: SheetInteractionMode
}

/** 宿主控制的整张文书交互；readonly / disabled 均禁止写入且控件呈禁用灰态 */
export type SheetInteractionMode = 'edit' | 'readonly' | 'disabled'

/** 字段视图快照（getFieldState）：data / ui 与实体对齐；options、errors 独立 */
export interface FieldViewSnapshot {
	data: {
		value: string | null
		text: string | null
		additionalText: string | null
		score: number
	}
	ui: {
		visible: Flag
		required: Flag
		isReadonly: Flag
		/** 整张锁或项级只读时为 1；与 isReadonly 同观感（灰禁） */
		disabled: Flag
		style: Record<string, unknown> | null
	}
	options: SheetItemOption[]
	errors: string[]
}

const MAX_PROPAGATION_DEPTH = 20

/** DateTime 值 → 显示文本（"2026-09-10T10:00:00" → "2026-09-10 10:00"） */
function displayDateTime(value: string): string {
  return value.replace('T', ' ').slice(0, 16)
}

function displayDate(value: string): string {
  return value.replace('T', ' ').slice(0, 10)
}

function displayTime(value: string): string {
  const s = value.includes('T') ? value.split('T')[1]! : value
  return s.slice(0, 5)
}

export class SheetEngine {
  private readonly emitter = new Emitter()
  private opts: SheetEngineOptions

  private sheet: Sheet | null = null
  private items = new Map<string, SheetItem>()
  private sortedItems: SheetItem[] = []
  private triggerIndex = new Map<string, Set<string>>()
  private externalParams: Record<string, unknown> = {}
  private runner: ScriptRunner | null = null

  /** 传播上下文（非 null 表示正在传播中）；depth 为级联层级（初始项为 0） */
  private queue: Array<{ code: string; depth: number }> | null = null
  /** 本轮入口触发源（防回跳覆盖用户刚写入的值） */
  private origin: Set<string> | null = null
  /** 当前执行栈（防环） */
  private runningStack: string[] = []
  /** 当前正在执行脚本的字段码与级联深度 */
  private currentCode: string | null = null
  private currentDepth = 0
  /** 初始化流水线中允许脚本写值（归档记录导入仍需跑 uiExpr） */
  private initializing = false
  /** 正在 importJSON（相对 createData）；HideClear 回显不清空，不依赖 status 推断 */
  private importing = false
  /**
   * 为 false：新建会话尚未 clearChanged，`exportJSON({ changedOnly })` 仍出全量，
   * 避免 init 回填（changed=0）漏提交。有持久化 record.id 的 importJSON 后为 true。
   * 无 id 的 import（如表格克隆）仍视为新建，changedOnly 必须带全量 details。
   */
  private allowChangedOnlyExport = true
  /** 本次初始化是否执行 dataExpr 脉冲（create / 草稿缺省 true、归档缺省 false） */
  private applyDataExpr = true
  /** 本次初始化是否执行 preload + DataSource：仅 createData */
  private applyPreload = false
  /** 整张文书交互锁（宿主） */
  private interactionMode: SheetInteractionMode = 'edit'
  private suppressDataExprReentry = false
  /** $Data 缓存：源码 → 属性袋 */
  private dataBag: Record<string, DataSourceBag | null> = {}
  /** DataSource 在队列未启动时产生的 $DATA 触发，待 drain 合并 */
  private pendingDataTokens: string[] = []
  /**
   * init 前半段（DataSource / defaults / preload / 分值）只收集、不 drain：
   * 字段码脏依赖与后面的新建脉冲合并。
   */
  private deferPropagate = false
  private deferredCodes: string[] = []
  /** 回显时静默灌袋：跑 DataSource 但不发 $DATA 触发 */
  private silentDataSource = false
  /** 脚本同时写 score 时，禁止 setFieldValue 里的选项加权盖掉脚本分 */
  private keepScriptScore = false
  /** 初始化流水线已完成；此后 registerParams/setExternalParams 才传播 $PARAM 依赖 */
  private runtimeReady = false
  /** 传播进行中或 init 中收到的下一份 $Param（ready 后或本轮结束后再应用） */
  private pendingExternalParams: Record<string, unknown> | null = null
  private operatorCode: string | null = null
  private operatorName: string | null = null

  constructor(options: SheetEngineOptions = {}) {
    this.opts = { ...options }
    this.operatorCode = options.operator?.code ?? null
    this.operatorName = options.operator?.name ?? null
    this.interactionMode = options.interactionMode ?? 'edit'
  }

  /** 运行时更新宿主能力（GUI 组件 host prop 变化时调用） */
  setHost(host: SheetEngineOptions): void {
    this.opts = { ...this.opts, ...host }
    if (host.operator) this.setOperator(host.operator.code, host.operator.name)
    if (this.runner) {
      this.runner = this.buildRunner()
    }
  }

  /** 当前操作人：新建写入 createBy/createName，草稿/提交写入 updateBy/updateName */
  setOperator(code?: string | null, name?: string | null): void {
    this.operatorCode = code ?? null
    this.operatorName = name ?? null
  }

  /** 宿主控制整张文书交互 */
  setInteractionMode(mode: SheetInteractionMode): void {
    this.interactionMode = mode
    this.opts = { ...this.opts, interactionMode: mode }
  }

  getInteractionMode(): SheetInteractionMode {
    return this.interactionMode
  }

  /** 整张是否被锁住（readonly/disabled） */
  private isSheetForceLocked(): boolean {
    if (this.interactionMode === 'edit') return false
    return true
  }

  // ───────────────────────── 文档 6.1 API ─────────────────────────

  /** 加载模板配置。只装字段定义，不跑 preload / uiExpr / dataExpr。
   * 换模板时清空上一份表单运行时态（$Data / 挂起队列等）；**保留** $Param，由宿主决定是否 clearExternalParams。
   */
  loadConfig(config: SheetConfigData): Sheet {
    this.runtimeReady = false
    this.resetRuntimeState()
    this.sheet = new Sheet(config)
    this.items = new Map(this.sheet.items.map((i) => [i.code, i]))
    this.sortedItems = this.sheet.getSortedItems()
    this.buildTriggerIndex()
    this.runner = this.buildRunner()
    for (const item of this.sortedItems) {
      const hit = isReservedTriggerCollision(item.code)
      if (hit) {
        logger.warn(
          `[engine] field code "${item.code}" collides with triggerFields reserved word ${hit}`,
        )
      }
      if (this.dependsOnScore(item)) {
        // 被总分触发的项不得再计入总分，否则 $SCORE → 改分 → 再触发 形成递归
        if (item.data.score !== 0) item.data.score = 0
        const scoredOpts = item.getStaticOptions().filter((o) => Number(o.weightedScore) !== 0)
        if (scoredOpts.length > 0) {
          logger.warn(
            `[engine] field ${item.code} depends on $SCORE: option weightedScore is ignored for total`,
          )
        }
      }
    }
    return this.sheet
  }

  /**
   * 清空 $Param（替换为空对象）。
   * - 未就绪：只写不播
   * - 已就绪：按 diff 传播（等价于 registerParams({})）
   */
  async clearExternalParams(): Promise<void> {
    await this.setExternalParams({})
  }

  /** 换模板 / 重载前：丢掉上份文书的表单会话态；**不**清 $Param（见 clearExternalParams） */
  private resetRuntimeState(): void {
    this.pendingExternalParams = null
    this.dataBag = {}
    this.pendingDataTokens = []
    this.deferredCodes = []
    this.deferPropagate = false
    this.silentDataSource = false
    this.queue = null
    this.origin = null
    this.runningStack = []
    this.currentCode = null
    this.currentDepth = 0
    this.suppressDataExprReentry = false
    this.keepScriptScore = false
    this.allowChangedOnlyExport = true
  }

  /**
   * 传入外部参数（脚本 $Param.* 来源）。替换语义：全量覆盖，不残留旧 key。
   * - 未就绪：仅写入（供 props 在 init 前注入），不传播
   * - 初始化中：记入 pending，等 ready 后再应用
   * - 已就绪：按 diff 传播 $PARAM / $PARAM.key
   * 宿主 GUI 应优先用 ready 回调里的 registerParams，避免 init 窗口误调。
   */
  async setExternalParams(params: Record<string, unknown>): Promise<void> {
    if (this.initializing) {
      this.pendingExternalParams = { ...params }
      return
    }
    if (!this.runtimeReady) {
      this.writeExternalParams(params)
      return
    }
    if (this.queue) {
      this.pendingExternalParams = { ...params }
      return
    }
    const prev = { ...this.externalParams }
    this.writeExternalParams(params)
    if (!this.sheet) return
    const tokens = paramChangeTokens(prev, this.externalParams)
    if (tokens.length === 0) return
    const origin = this.normalizeTokenSet(tokens)
    const depSet = new Set<string>()
    for (const t of origin) {
      for (const d of this.dependentsOf(t)) depSet.add(d)
    }
    if (depSet.size > 0) {
      await this.propagate([...depSet], origin)
    }
  }

  private writeExternalParams(params: Record<string, unknown>): void {
    for (const key of Object.keys(this.externalParams)) {
      delete this.externalParams[key]
    }
    Object.assign(this.externalParams, params)
  }

  /** 创建新实例并初始化表单（sheetCode 与 loadConfig 的配置一致，此处仅校验用） */
  async createData(
    _sheetCode: string,
    patientId?: string | null,
    visitId?: string | null,
  ): Promise<RecordData> {
    if (!this.sheet) {
      throw new Error('[engine] createData before loadConfig')
    }
    this.sheet.initRecord(patientId, visitId)
    this.stampOperator('create')
    await this.runInitPipeline({ runPreload: true })
    // 新建：库中尚无底稿，在 clearChanged 前 changedOnly 强制全量
    this.allowChangedOnlyExport = false
    this.emitter.emit('onRecordChange', this.getFormData())
    return this.getFormData()
  }

  /** 设置字段值（用户输入 / 脚本 value 操作统一入口），触发联动传播 */
  async setFieldValue(
    fieldCode: string,
    value: string | null,
    text?: string | null,
    additionalText?: string | null,
  ): Promise<void> {
    if (this.isWriteLocked()) {
      logger.warn(`[engine] setFieldValue blocked: write locked (${fieldCode})`)
      return
    }
    const item = this.items.get(fieldCode)
    if (!item) {
      logger.warn(`[engine] setFieldValue on unknown field ${fieldCode}`)
      return
    }
    const nextText = text === undefined ? value : text
    const nextAdditional =
      additionalText === undefined ? item.data.additionalText : additionalText
    if (
      item.data.value === value &&
      item.data.text === nextText &&
      item.data.additionalText === nextAdditional
    ) {
      return
    }

    item.data.value = value
    item.data.text = nextText
    item.data.additionalText = nextAdditional
    this.noteChanged(item)
    this.emitter.emit(
      'onFieldChange',
      fieldCode,
      item.data.value,
      item.data.text,
      item.data.additionalText,
    )
    // 分值累积链：选中项分值 / dataExpr 表达式 → item.data.score → sheet.record.score
    await this.recomputeItemScore(item)
    await this.emitScore()
    await this.recomputeValidation()

    if (this.deferPropagate) {
      this.markDeferredDependents(fieldCode)
    } else if (this.queue) {
      this.enqueueDependents(fieldCode, this.currentDepth)
    } else {
      await this.propagate(this.dependentsOf(fieldCode), new Set([fieldCode]))
    }
  }

  /** 获取字段当前值（含分项分值） */
  getFieldValue(fieldCode: string): {
    value: string | null
    text: string | null
    additionalText: string | null
    score: number
  } | null {
    const item = this.items.get(fieldCode)
    return item
      ? {
          value: item.data.value,
          text: item.data.text,
          additionalText: item.data.additionalText,
          score: item.data.score,
        }
      : null
  }

  /** 获取整个表单数据（始终全量，不受「只导出变化」影响） */
  getFormData(): RecordData {
    return this.sheet!.toData()
  }

  /**
   * 导出为 JSON（记录数据，宿主自行持久化）。
   * 默认全量。`changedOnly`：只含本次会话改过的字段（含清空）；不携带 changed 标记，也不清除标记。
   * **新建**在首次 `clearChanged` 之前：即使传 `changedOnly` 也仍导出全量（init 回填均为 changed=0）。
   * **有 id 的回显**（importJSON）：`changedOnly` 立即按标记过滤。
   * **无 id 的 import**（克隆）：仍按新建，changedOnly 出全量。
   */
  exportJSON(options?: { changedOnly?: boolean }): RecordData {
    if (options?.changedOnly === true && !this.allowChangedOnlyExport) {
      logger.warn(
        '[engine] 首次导出 changedOnly 无效：新建尚未 clearChanged，仍导出全量 details',
      )
    }
    const changedOnly =
      options?.changedOnly === true && this.allowChangedOnlyExport
    return this.sheet!.toData(changedOnly ? { changedOnly: true } : undefined)
  }

  /** 保存成功后由宿主调用：把全部项目的变化标记清回 0，并允许后续 changedOnly 增量导出 */
  clearChanged(): void {
    for (const item of this.items.values()) item.data.changed = 0
    this.allowChangedOnlyExport = true
  }

  /** 就绪后的真实写入才标 1；初始化期间回填保持 0 */
  private noteChanged(item: SheetItem): void {
    if (this.initializing) return
    item.data.changed = 1
  }

  private writeScore(item: SheetItem, next: number): void {
    if (item.data.score === next) return
    item.data.score = next
    this.noteChanged(item)
  }

  /**
   * 从 JSON 导入（记录数据），整体刷新。
   * 回显：静默重跑 DataSource 只填 `$Data`（不发触发）、再跑选项/uiExpr；
   * **不**重跑普通项 dataExpr（含 HideClear 隐藏项）、**不**脉冲 `$SHEET`（保持已保存字段）。
   * HideClear 回显仅保证「不清空」；不在此路径重跑 dataExpr（否则会盖掉草稿已存值）。
   */
  async importJSON(json: RecordData): Promise<void> {
    if (!this.sheet) {
      throw new Error('[engine] importJSON before loadConfig')
    }
    const recCode = json.record?.sheetCode
    if (recCode && recCode !== this.sheet.code) {
      throw new Error(
        `[engine] importJSON sheetCode mismatch: record=${recCode} template=${this.sheet.code}`,
      )
    }
    this.importing = true
    try {
      this.sheet.importData(json)
      await this.runInitPipeline({ runDataExpr: false, runPreload: false })
      const persistedId = json.record?.id
      this.allowChangedOnlyExport =
        persistedId != null && String(persistedId).trim() !== ''
      this.emitter.emit('onRecordChange', this.getFormData())
    } finally {
      this.importing = false
    }
  }

  /** 校验全部字段，返回汇总 */
  async validateAll(): Promise<{ valid: boolean; errors: Record<string, string[]> }> {
    await this.recomputeValidation()
    const errors: Record<string, string[]> = {}
    for (const item of this.sortedItems) {
      if (item.errors.length > 0) errors[item.code] = item.errors
    }
    const valid = Object.values(errors).every((list) => list.length === 0)
    return { valid, errors }
  }

  /** 保存草稿（内存态 status=1；持久化由宿主经 exportJSON 完成） */
  saveDraft(): void {
    // 10-H4：归档后只读为既定语义，禁止 2→1 降级回草稿
    if (this.sheet?.record.isArchived) return
    this.sheet?.markDraft()
    this.stampOperator('update')
    this.emitter.emit('onRecordChange', this.getFormData())
  }

  /** 提交归档（内存态 status=2；持久化由宿主经 exportJSON 完成）。不自动校验。 */
  submit(signerId?: string | null, signerName?: string | null): void {
    // 10-H4：已归档不得重复提交篡改签名/提交时间
    if (this.sheet?.record.isArchived) return
    this.sheet?.markSubmitted(signerId ?? this.operatorCode, signerName ?? this.operatorName)
    this.stampOperator('update')
    this.emitter.emit('onRecordChange', this.getFormData())
  }

  /** 订阅数据变化（返回退订函数） */
  subscribe(listener: SheetListener): () => void {
    return this.emitter.subscribe(listener)
  }

  // ───────────────────────── 查询辅助（GUI 初始渲染用） ─────────────────────────

  getSheet(): Sheet | null {
    return this.sheet
  }

  getItems(): SheetItem[] {
    return this.sortedItems
  }

  getItem(fieldCode: string): SheetItem | null {
    return this.items.get(fieldCode) ?? null
  }

  /** 宿主注入的 TableSheet 数据源（若有） */
  getTableSheetDataSource(): TableSheetDataSource | undefined {
    return this.opts.tableSheet
  }

  /** 只读快照：$Data 袋（含 TableSheet 列投影数组） */
  getDataBag(): Record<string, DataSourceBag | null | undefined> {
    return cloneDataBagForScript(this.dataBag)
  }

  /**
   * 写入 `$Data.<sourceCode>.*`（整包替换该源）。
   * 用于 TableSheet 列投影等；变更则发 onDataChange + `$DATA…` 触发下游。
   */
  async writeDataBagSource(
    sourceCode: string,
    payload: DataSourceBag | null,
  ): Promise<void> {
    const code = sourceCode.trim()
    if (!code) return
    const diff = applyDataSourceWrite(this.dataBag, code, payload)
    if (!diff.changed) return
    this.emitDataBagDiff(code, diff)
    if (this.silentDataSource) return
    if (this.deferPropagate) {
      this.enqueueTriggerTokens(diff.tokens, 0)
      return
    }
    if (this.queue) {
      this.enqueueTriggerTokens(diff.tokens, this.currentDepth)
      return
    }
    const deps: string[] = []
    for (const t of diff.tokens) {
      const key = normalizeTriggerToken(t)
      if (key == null) continue
      for (const dep of this.dependentsOf(key)) deps.push(dep)
    }
    if (deps.length > 0) await this.propagate(deps, new Set())
  }

  getFieldErrors(fieldCode: string): string[] {
    return this.items.get(fieldCode)?.errors ?? []
  }

  getFieldState(fieldCode: string): FieldViewSnapshot {
    const item = this.items.get(fieldCode)
    const archived = this.sheet?.record.isArchived === true
    if (!item) {
      return {
        data: { value: null, text: null, additionalText: null, score: 0 },
        ui: {
          visible: 1,
          required: 0,
          isReadonly: toFlag(archived || this.interactionMode !== 'edit'),
          disabled: toFlag(this.interactionMode !== 'edit'),
          style: null,
        },
        options: [],
        errors: [],
      }
    }
    const sheetForce = this.isSheetForceLocked()
    // 整张强制锁优先：项级 isReadonly=0 不能放开
    const forceReadonly = archived || sheetForce
    const effectiveReadonly = forceReadonly || item.ui.isReadonly === 1
    return {
      data: {
        value: item.data.value,
        text: item.data.text,
        additionalText: item.data.additionalText,
        score: item.data.score,
      },
      ui: {
        visible: item.ui.visible,
        required: item.ui.required,
        isReadonly: toFlag(effectiveReadonly),
        // 只读与禁用统一灰禁：项级 ReadOnly / 整表锁均置 disabled
        disabled: toFlag(effectiveReadonly),
        style: item.ui.style,
      },
      options: item.options,
      errors: item.errors,
    }
  }

  // ───────────────────────── 内部：联动引擎 ─────────────────────────

  private buildTriggerIndex(): void {
    this.triggerIndex.clear()
    for (const item of this.items.values()) {
      for (const t of item.getTriggerFields()) {
        const key = normalizeTriggerToken(t)
        if (key == null) continue
        const set = this.triggerIndex.get(key) ?? new Set<string>()
        set.add(item.code)
        this.triggerIndex.set(key, set)
      }
    }
  }

  /** 依赖 $SCORE 的项：不计分项分，也不接受脚本写 score */
  private dependsOnScore(item: SheetItem): boolean {
    return item.getTriggerFields().some(isScoreTriggerToken)
  }

  private normalizeTokenSet(tokens: string[]): Set<string> {
    const out = new Set<string>()
    for (const t of tokens) {
      const key = normalizeTriggerToken(t)
      if (key != null) out.add(key)
    }
    return out
  }

  private dependentsOf(code: string): string[] {
    const key = normalizeTriggerToken(code)
    if (key == null) return []
    return [...(this.triggerIndex.get(key) ?? [])]
  }

  /** init 前半段：只收集脏依赖，不立刻 drain */
  private markDeferredDependents(code: string): void {
    for (const dep of this.dependentsOf(code)) {
      if (!this.deferredCodes.includes(dep)) this.deferredCodes.push(dep)
    }
  }

  /** 脏队列：已在队则移到队尾（多次标记只执行最后一次调度） */
  private enqueueCode(code: string, depth: number): void {
    if (!this.queue || !this.origin) return
    if (code === this.currentCode) return
    if (this.origin.has(code)) {
      logger.warn(`[engine] circular dependency detected on field ${code}, truncated`)
      return
    }
    if (this.runningStack.includes(code)) {
      logger.warn(`[engine] circular dependency (stack) on field ${code}, truncated`)
      return
    }
    if (depth >= MAX_PROPAGATION_DEPTH) {
      logger.warn(`[engine] propagation depth limit (${MAX_PROPAGATION_DEPTH}) reached on ${code}, truncated`)
      return
    }
    const idx = this.queue.findIndex((e) => e.code === code)
    if (idx >= 0) this.queue.splice(idx, 1)
    this.queue.push({ code, depth })
  }

  private enqueueDependents(code: string, depth: number): void {
    if (!this.queue) return
    for (const dep of this.dependentsOf(code)) {
      this.enqueueCode(dep, depth + 1)
    }
  }

  private enqueueTriggerTokens(tokens: string[], depth = 0): void {
    for (const t of tokens) {
      const key = normalizeTriggerToken(t)
      if (key == null) continue
      if (this.queue) {
        for (const dep of this.dependentsOf(key)) {
          this.enqueueCode(dep, depth)
        }
      } else {
        this.pendingDataTokens.push(key)
      }
    }
  }

  /**
   * 传播：脏队列合并 + 执行栈防环 + 深度熔断。
   * 每项先 uiExpr 后 dataExpr（DataSource 走 $Data 写入）。
   */
  private async propagate(initial: string[], processing: Set<string>): Promise<void> {
    if (this.queue) {
      // 嵌套传播：把 initial 合并进当前队列
      for (const code of initial) this.enqueueCode(code, this.currentDepth + 1)
      return
    }
    this.queue = []
    this.origin = new Set(processing)
    this.runningStack = []
    for (const code of initial) {
      this.enqueueCode(code, 0)
    }
    try {
      while (this.queue.length > 0) {
        const entry = this.queue.shift() as { code: string; depth: number }
        const { code, depth } = entry
        if (depth >= MAX_PROPAGATION_DEPTH) {
          logger.warn(`[engine] propagation depth limit (${MAX_PROPAGATION_DEPTH}) reached on ${code}, truncated`)
          continue
        }
        const item = this.items.get(code)
        if (!item || !this.runner) continue
        this.currentCode = code
        this.currentDepth = depth
        this.runningStack.push(code)
        try {
          if (item.controlType === 'DataSource') {
            if (this.applyDataExpr) {
              await this.executeDataSource(item)
            }
            continue
          }
          // TableSheet：容器项，不跑 uiExpr / dataExpr / optionSource
          if (isTableSheetControlType(item.controlType)) {
            continue
          }
          const uiResult = await this.runner.run(item, 'uiExpr')
          await this.applySelfChanges(item, uiResult.changes)
          // Hidden：禁止 uiExpr 改成可见；若 uiExpr 曾 emit 可见须再通知隐藏
          if (item.controlType === 'Hidden' && item.ui.visible !== 0) {
            item.ui.visible = 0
            this.emitter.emit('onVisibilityChange', item.code, 0)
          }
          // HideClear 隐藏：非回显则清空且跳过 dataExpr；回显仅不清空（import 整单 applyDataExpr=false，不重跑 dataExpr）
          if (this.skipsDataWhenHidden(item)) {
            if (this.initializing && this.importing) {
              // 回显：保留已存值，不重跑 dataExpr（与 features 草稿回显约定一致）
            } else if (!this.sheet?.isArchived && item.data.shouldPersist) {
              // 纯分值 / 仅 additionalText：isEmpty 仍为 true，须一并清并打标
              await this.setFieldValue(item.code, null, null, null)
              this.writeScore(item, 0)
              await this.emitScore()
            }
          } else if (this.applyDataExpr && item.dataExpr) {
            this.suppressDataExprReentry = true
            try {
              const dataResult = await this.runner.run(item, 'dataExpr')
              await this.applySelfChanges(item, dataResult.changes)
            } finally {
              this.suppressDataExprReentry = false
            }
          }
          if (item.optionSourceScript && item.getTriggerFields().length > 0) {
            const options = await this.loadOptions(item, true)
            if (options) await this.applyLoadedOptions(item, options)
          }
        } finally {
          this.runningStack.pop()
          this.currentCode = null
          this.currentDepth = 0
        }
      }
    } finally {
      this.queue = null
      this.origin = null
      this.runningStack = []
      // init 未完成时不 flush 换参（避免只写不播）；等 runInitPipeline finally
      if (this.runtimeReady && !this.initializing) {
        const pending = this.pendingExternalParams
        if (pending) {
          this.pendingExternalParams = null
          await this.setExternalParams(pending)
        }
      }
    }
  }

  /** DataSource：跑 dataExpr → 写入 $Data → 按 diff 广播 $DATA…（不传播自身字段码） */
  private async executeDataSource(item: SheetItem): Promise<void> {
    if (!this.runner || !item.dataExpr) return
    const result = await this.runner.run(item, 'dataExpr')
    const payload = normalizeDataSourcePayload(result.rawResult)
    const diff = applyDataSourceWrite(this.dataBag, item.code, payload)
    if (!diff.changed) return
    if (!this.silentDataSource) {
      this.emitDataBagDiff(item.code, diff)
      this.enqueueTriggerTokens(diff.tokens, this.currentDepth)
    }
  }

  /** 按 diff 发 onDataChange（每个变更属性一次） */
  private emitDataBagDiff(sourceCode: string, diff: DataBagDiff): void {
    const bag = this.dataBag[sourceCode]
    for (const t of diff.tokens) {
      if (t === '$DATA') continue
      const dot = t.indexOf('.', 6) // after "$DATA."
      if (!t.startsWith('$DATA.') || dot < 0) continue
      const prop = t.slice(dot + 1)
      if (!prop || prop.includes('.')) continue
      const value =
        bag && typeof bag === 'object' && !Array.isArray(bag) && prop in bag
          ? (bag as DataSourceBag)[prop]
          : null
      this.emitter.emit('onDataChange', sourceCode, prop, value ?? null)
    }
  }

  // ───────────────────────── 内部：初始化流水线 ─────────────────────────

  private async initPipeline(): Promise<void> {
    if (!this.sheet || !this.runner) return

    this.dataBag = {}
    this.pendingDataTokens = []
    this.deferredCodes = []
    this.deferPropagate = true

    // 1. DataSource：新建发触发挂起；回显静默灌袋
    const runDataSources = this.applyPreload || this.importing
    if (runDataSources) {
      this.silentDataSource = this.importing
      try {
        for (const item of this.sortedItems) {
          if (item.controlType !== 'DataSource') continue
          await this.executeDataSource(item)
        }
      } finally {
        this.silentDataSource = false
      }
    }

    // 2. 选项加载（须在 DataSource 之后）
    for (const item of this.sortedItems) {
      if (item.controlType === 'DataSource' || isTableSheetControlType(item.controlType)) continue
      const options = await this.loadOptions(item, true)
      if (options) await this.applyLoadedOptions(item, options)
    }

    // 3. isDefault 默认值（空字段；回显已有值则跳过）
    for (const item of this.sortedItems) {
      if (item.controlType === 'DataSource' || isTableSheetControlType(item.controlType)) continue
      if (!item.data.isEmpty) continue
      const def = item.getDefaultOption()
      if (def) {
        item.data.value = def.value
        item.data.text = def.text
        this.markDeferredDependents(item.code)
      }
    }

    // 4. preload（仅新建）：改值只收集依赖
    if (this.applyPreload) {
      for (const item of this.sortedItems) {
        if (item.controlType === 'DataSource' || isTableSheetControlType(item.controlType)) continue
        if (!item.preloadScript) continue
        const result = await this.runner.run(item, 'preload')
        await this.applySelfChanges(item, result.changes)
      }
    }

    // 5. 分项分值初始化（无 dataExpr）；$SCORE 依赖只收集
    await this.recomputeScores()

    this.deferPropagate = false

    // 6. 全量 uiExpr（不跑 dataExpr）
    const prevApply = this.applyDataExpr
    this.applyDataExpr = false
    await this.propagate(
      this.sortedItems
        .filter((i) => i.controlType !== 'DataSource' && !isTableSheetControlType(i.controlType))
        .map((i) => i.code),
      new Set(),
    )
    this.applyDataExpr = prevApply

    // 7. 新建 dataExpr 脉冲：合并挂起的 $DATA… + preload/defaults 收集的脏码
    if (this.applyDataExpr && this.applyPreload) {
      const tokens: string[] = [SHEET_TRIGGER, PARAM_TRIGGER, SCORE_TRIGGER, ...this.pendingDataTokens]
      for (const key of Object.keys(this.externalParams)) {
        tokens.push(`${PARAM_TRIGGER}.${key}`)
      }
      this.pendingDataTokens = []
      const origin = this.normalizeTokenSet(tokens)
      const depSet = new Set<string>(this.deferredCodes)
      this.deferredCodes = []
      for (const t of origin) {
        for (const d of this.dependentsOf(t)) depSet.add(d)
      }
      if (depSet.size > 0) {
        await this.propagate([...depSet], origin)
      }
    } else {
      // 回显：静默灌袋后只跑了选项/uiExpr，不重跑普通 dataExpr、不脉冲 $SHEET
      this.pendingDataTokens = []
      this.deferredCodes = []
    }

    // 8. 静默校验
    await this.recomputeValidation()
  }

  /** HideClear 且当前隐藏：不跑 dataExpr，清空后也不允许分值脚本写回 */
  private skipsDataWhenHidden(item: SheetItem): boolean {
    // Hidden 是专用存储项：始终跑 dataExpr，不受 HideClear 清空
    if (item.controlType === 'Hidden') return false
    return item.ui.visible === 0 && item.hideClear === 1
  }

  /** 单字段分值重算：无 dataExpr 按选项加权；有 dataExpr 时仅允许脚本写 score（不改自身 value/text） */
  private async recomputeItemScore(item: SheetItem): Promise<void> {
    if (this.dependsOnScore(item)) {
      this.writeScore(item, 0)
      return
    }
    if (this.skipsDataWhenHidden(item)) {
      this.writeScore(item, 0)
      return
    }
    if (item.dataExpr && this.runner) {
      if (!this.applyDataExpr || this.suppressDataExprReentry) return
      this.suppressDataExprReentry = true
      try {
        const dataResult = await this.runner.run(item, 'dataExpr')
        const scoreOnly = dataResult.changes.filter((c) => c.key === 'score')
        if (scoreOnly.length > 0) await this.applySelfChanges(item, scoreOnly)
      } finally {
        this.suppressDataExprReentry = false
      }
      return
    }
    if (this.keepScriptScore) return
    if (item.data.isEmpty) {
      this.writeScore(item, 0)
      return
    }
    this.writeScore(item, item.data.calcSelectedScore(item.options))
  }

  /**
   * 全量重算选项加权分。value/text 皆空则不动（保留脚本/导入的纯分值）。
   * 有 dataExpr 的格子由脚本维护分值。
   */
  private async recomputeScores(): Promise<void> {
    if (!this.sheet) return
    for (const item of this.sortedItems) {
      if (this.dependsOnScore(item)) {
        this.writeScore(item, 0)
        continue
      }
      if (item.dataExpr) continue
      if (item.data.isEmpty) continue
      this.writeScore(item, item.data.calcSelectedScore(item.options))
    }
    await this.emitScore()
  }

  /**
   * 重算总分并通知宿主 onScoreChange。
   * 总分未变也发事件（草稿回显时 record.score 已与 Σ 一致，否则顶部总分不刷新）。
   * 仅当总分变化时才传播 triggerFields 含 $SCORE 的字段。
   */
  private async emitScore(): Promise<void> {
    if (!this.sheet) return
    const changed = this.sheet.updateAccumulatedScore()
    this.emitter.emit('onScoreChange', this.sheet.record.score)
    if (!changed) return
    if (this.deferPropagate) {
      this.markDeferredDependents(SCORE_TRIGGER)
      return
    }
    if (this.queue) {
      this.enqueueDependents(SCORE_TRIGGER, this.currentDepth)
      return
    }
    await this.propagate(this.dependentsOf(SCORE_TRIGGER), new Set([SCORE_TRIGGER]))
  }

  /** 选项行只认现行驼峰键（value/text/sortOrder/…）；SQL 须 AS 别名到这些列名 */
  private coerceOptions(raw: unknown): SheetItemOption[] | null {
    if (!Array.isArray(raw)) return null
    const out: SheetItemOption[] = []
    let emptyKeyed = 0
    for (const row of raw) {
      if (row instanceof SheetItemOption) {
        out.push(row)
        continue
      }
      if (!row || typeof row !== 'object') continue
      const r = row as Record<string, unknown>
      const value = String(r.value ?? '')
      const text = String(r.text ?? '')
      if (!value && !text) emptyKeyed += 1
      out.push(
        new SheetItemOption({
          value,
          text,
          sortOrder: Number(r.sortOrder ?? 0) || 0,
          isDefault: toFlag(r.isDefault),
          allowAdditional: toFlag(r.allowAdditional),
          weightedScore: Number(r.weightedScore ?? 0) || 0,
          parent: (r.parent ?? null) as string | null,
        }),
      )
    }
    if (out.length > 0 && emptyKeyed === out.length) {
      logger.warn(
        '[engine] coerceOptions: 全部选项 value/text 皆空；请确认 optionSource/SerSQL 已 AS 为 value、text（不再认 code/name 别名）',
      )
    }
    return out
  }

  private async applyLoadedOptions(item: SheetItem, options: SheetItemOption[]): Promise<void> {
    item.options = options
    this.emitter.emit('onOptionsChange', item.code, options)
    // 初始化阶段不做破坏性 prune：字典变更时靠 ensureSnapshotOptions 保留已选码
    // 运行时选项刷新（联动）仍 prune；归档永不 prune
    if (!this.initializing && !this.sheet?.isArchived) {
      await this.pruneStaleSelection(item)
    }
    this.ensureSnapshotOptions(item)
    if (this.dependsOnScore(item)) {
      this.writeScore(item, 0)
      return
    }
    if (item.dataExpr || item.data.isEmpty) return
    const next = item.data.calcSelectedScore(item.options)
    if (item.data.score !== next) {
      this.writeScore(item, next)
      await this.emitScore()
    }
  }

  /** 已选编码不在列表中时补一条快照项，供归档/字典变更后回显 */
  private ensureSnapshotOptions(item: SheetItem): void {
    if (!CHOICE_CONTROLS.has(item.controlType)) return
    const codes = parseCodes(item.data.value)
    if (codes.length === 0) return
    const have = new Set(item.options.map((o) => o.value))
    const labels = (item.data.text ?? '')
      .split(/[,，]/)
      .map((s) => s.trim())
    let changed = false
    codes.forEach((code, i) => {
      if (have.has(code)) return
      item.options.push(
        new SheetItemOption({
          value: code,
          text: labels[i] || code,
          sortOrder: 10_000 + i,
        }),
      )
      have.add(code)
      changed = true
    })
    if (changed) this.emitter.emit('onOptionsChange', item.code, item.options)
  }

  /** 选项列表更新后丢掉已不存在的编码；additionalText 在仍含可补充项时保留 */
  private async pruneStaleSelection(item: SheetItem): Promise<void> {
    if (!CHOICE_CONTROLS.has(item.controlType)) return
    const codes = parseCodes(item.data.value)
    if (codes.length === 0) return
    const valid = new Set(item.options.map((o) => o.value))
    const kept = codes.filter((c) => valid.has(c))
    if (kept.length === codes.length) {
      if (!item.data.text) {
        const snap = composeChoice(item.options, kept, item.data.additionalText)
        if (snap.text && snap.text !== item.data.text) {
          item.data.text = snap.text
          this.noteChanged(item)
        }
      }
      return
    }
    if (kept.length === 0) {
      await this.setFieldValue(item.code, null, null, null)
      return
    }
    const stillAdditional = kept.some((c) => {
      const o = item.options.find((x) => x.value === c)
      return o ? isFlagOn(o.allowAdditional) : false
    })
    const snap = composeChoice(
      item.options,
      kept,
      stillAdditional ? item.data.additionalText : null,
    )
    await this.setFieldValue(item.code, snap.value, snap.text, snap.additionalText)
  }

  /** 选项加载：失败返回 null（保留旧列表）；成功可返回空数组 */
  private async loadOptions(item: SheetItem, dynamicOptionsEnabled: boolean): Promise<SheetItemOption[] | null> {
    if (!item.optionSourceScript) {
      const statics = item.getStaticOptions()
      return statics.length > 0 ? statics : null
    }
    if (!dynamicOptionsEnabled || !this.runner) return null
    const result = await this.runner.run(item, 'optionSource')
    if (result.rawResult === null || result.rawResult === undefined) {
      logger.warn(`[engine] optionSource of ${item.code} failed, keep previous options`)
      return null
    }
    const coerced = this.coerceOptions(result.rawResult)
    if (!coerced) {
      logger.warn(`[engine] optionSource of ${item.code} returned invalid payload, keep previous options`)
      return null
    }
    return coerced
  }

  // ───────────────────────── 内部：自写变更执行器（变化检测 + 事件） ─────────────────────────

  /**
   * 应用脚本的自写变更集（统一契约：脚本只修改所属字段自身）。
   * value/text 为独立 key，合并为一次 setFieldValue；其余 key 各自变化检测 + 事件。
   */
  private async applySelfChanges(
    item: SheetItem,
    changes: SelfChange[],
    opts?: { skipNonEmpty?: boolean },
  ): Promise<void> {
    const valueChange = changes.find((c) => c.key === 'value')
    const textChange = changes.find((c) => c.key === 'text')
    const additionalChange = changes.find((c) => c.key === 'additionalText')
    const scoreChange = changes.find((c) => c.key === 'score')
    const prevKeepScore = this.keepScriptScore
    if (scoreChange && this.dependsOnScore(item)) {
      logger.warn(
        `[engine] field ${item.code} depends on $SCORE: script score write ignored (prevents recursion)`,
      )
    }
    if (scoreChange && !this.dependsOnScore(item)) this.keepScriptScore = true

    try {
    for (const c of changes) {
      if (c.key === 'score') continue
      switch (c.key) {
        case 'value': {
          if (opts?.skipNonEmpty && !item.data.isEmpty) continue
          let value: string | null
          value = c.value === undefined || c.value === null ? null : String(c.value)
          let text: string | null
          if (!textChange) {
            text = value
          } else {
            const tv = textChange.value
            text = tv === undefined || tv === null ? null : String(tv)
          }
          // 日期类字段：text 用显示格式
          if (item.controlType === 'DateTime' && value) {
            text = displayDateTime(value)
          } else if (item.controlType === 'Date' && value) {
            text = displayDate(value)
          } else if (item.controlType === 'Time' && value) {
            text = displayTime(value)
          }
          const additional =
            additionalChange === undefined || additionalChange.value === undefined
              ? undefined
              : additionalChange.value === null
                ? null
                : String(additionalChange.value)
          await this.setFieldValue(item.code, value, text, additional)
          continue
        }
        case 'text': {
          // 无 value 时单独改 text（有 value 时已随 value 合并处理）
          if (valueChange) continue
          const tv = c.value === undefined || c.value === null ? null : String(c.value)
          await this.setFieldValue(item.code, item.data.value, tv, undefined)
          continue
        }
        case 'additionalText': {
          if (valueChange) continue
          const at = c.value === undefined || c.value === null ? null : String(c.value)
          await this.setFieldValue(item.code, item.data.value, item.data.text, at)
          continue
        }
        case 'visible': {
          const v = toFlag(c.value)
          if (item.ui.visible !== v) {
            item.ui.visible = v
            this.emitter.emit('onVisibilityChange', item.code, v)
            await this.recomputeValidation()
          }
          continue
        }
        case 'required': {
          const v = toFlag(c.value)
          if (item.ui.required !== v) {
            item.ui.required = v
            this.emitter.emit('onRequiredChange', item.code, v)
            await this.recomputeValidation()
          }
          continue
        }
        case 'readonly': {
          const v = toFlag(c.value)
          if (item.ui.isReadonly !== v) {
            item.ui.isReadonly = v
            this.emitter.emit('onReadonlyChange', item.code, v)
          }
          continue
        }
        case 'style': {
          const style = (c.value as Record<string, unknown> | null) ?? null
          if (JSON.stringify(item.ui.style) !== JSON.stringify(style)) {
            item.ui.style = style
            this.emitter.emit('onStyleChange', item.code, style)
          }
          continue
        }
        case 'validate': {
          const p = c.value as ValidatePayload | null
          const isValid = Boolean(p?.isValid)
          const message = p?.message ? String(p.message) : ''
          this.emitter.emit('onMessage', isValid ? 'success' : 'error', message || (isValid ? '通过' : '不通过'))
          continue
        }
        case 'message': {
          const message = c.value === undefined || c.value === null ? '' : String(c.value)
          if (message) {
            this.emitter.emit('onMessage', 'success', message)
          }
          continue
        }
        default:
          logger.warn(`[engine] unknown change key "${(c as SelfChange).key}"`)
      }
    }
    if (scoreChange && !this.dependsOnScore(item)) {
      const n = Number(scoreChange.value)
      const next = Number.isFinite(n) ? n : 0
      if (item.data.score !== next) {
        this.writeScore(item, next)
        await this.emitScore()
      }
    }
    } finally {
      this.keepScriptScore = prevKeepScore
    }
  }

  // ───────────────────────── 内部：校验 ─────────────────────────

  private async recomputeValidation(): Promise<void> {
    for (const item of this.sortedItems) {
      const errors =
        item.controlType === 'DataSource'
          ? []
          : validateItem(item) // TableSheet：必填=至少一行 id
      const prev = item.errors
      const changed =
        prev.length !== errors.length || prev.some((e, i) => e !== errors[i])
      if (changed) {
        item.errors = errors
        this.emitter.emit('onValidationChange', item.code, errors.length === 0, errors)
      }
    }
  }

  // ───────────────────────── 内部：装配 ─────────────────────────

  private buildRunner(): ScriptRunner {
    const deps: ScriptRunnerDeps = {
      getFieldValue: (code) => {
        const item = this.items.get(code)
        return item
          ? {
              value: item.data.value,
              text: item.data.text,
              additionalText: item.data.additionalText,
              score: item.data.score,
            }
          : { value: null, text: null, additionalText: null, score: 0 }
      },
      getFieldsSnapshot: () =>
        Object.fromEntries(
          [...this.items].map(([code, item]) => [
            code,
            {
              value: item.data.value,
              text: item.data.text,
              additionalText: item.data.additionalText,
              score: item.data.score,
            },
          ]),
        ),
      param: this.externalParams,
      getDataBag: () => cloneDataBagForScript(this.dataBag),
      // 惰性求值：脚本执行时刻读取记录上下文（loadConfig 时记录尚未创建）
      getContext: () => ({
        sheetCode: this.sheet?.code ?? '',
        recordId: this.sheet?.record.id?.toString() ?? null,
        patientId: this.sheet?.record.patientId ?? null,
        visitId: this.sheet?.record.visitId ?? null,
        recordTime: this.sheet?.record.recordTime ?? null,
        status: this.sheet?.record.status ?? 0,
        score: this.sheet?.record.score ?? 0,
      }),
      crossSheetData: this.opts.crossSheetData ?? {},
      confirm: this.opts.confirm,
      api: this.opts.api,
      serverSql: this.opts.serverSql,
    }
    return new ScriptRunner(deps)
  }

  private isWriteLocked(): boolean {
    if (this.initializing) return false
    if (this.sheet?.record.isArchived) return true
    return this.interactionMode !== 'edit'
  }

  private stampOperator(kind: 'create' | 'update'): void {
    const rec = this.sheet?.record
    if (!rec) return
    // 10-H1：操作人时间戳统一本地时区口径，与 SheetRecord/localNow 一致（避免 UTC 差 8 小时）
    const now = localNowIso()
    if (kind === 'create') {
      rec.createBy = this.operatorCode
      rec.createName = this.operatorName
      rec.createTime = rec.createTime ?? now
      return
    }
    rec.updateBy = this.operatorCode
    rec.updateName = this.operatorName
    rec.updateTime = now
  }

  private async runInitPipeline(opts: { runDataExpr?: boolean; runPreload?: boolean } = {}): Promise<void> {
    this.emitter.emit('onLoading', true)
    this.initializing = true
    this.runtimeReady = false
    this.applyDataExpr = opts.runDataExpr ?? true
    this.applyPreload = opts.runPreload ?? false
    try {
      await this.initPipeline()
    } finally {
      this.initializing = false
      this.applyDataExpr = true
      this.applyPreload = false
      this.deferPropagate = false
      this.silentDataSource = false
      this.runtimeReady = true
      this.emitter.emit('onLoading', false)
      const pending = this.pendingExternalParams
      if (pending) {
        this.pendingExternalParams = null
        await this.setExternalParams(pending)
      }
    }
  }
}
