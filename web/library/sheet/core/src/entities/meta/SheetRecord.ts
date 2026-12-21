import type { RecordStatus, SheetRecordData } from '../../types/record'
import { localNowIso } from '../../utils/localNow'

/**
 * 填写记录运行时状态（对应 SheetRecord 表）。
 * 挂在 Sheet.record 上，与模板配置（Sheet.enabled / extProperties）分离。
 */
export class SheetRecord {
  /** 32 位 hex 字符串或历史 number */
  id: string | number | null = null
  patientId: string | null = null
  visitId: string | null = null
  recordTime: string | null = null
  submitTime: string | null = null
  /**
   * 本次文书总得分：
   * - 自动维护：Σ 各字段 item.data.score
   * - 脚本 score 操作可显式覆盖分项后再累积
   */
  score = 0
  /** 记录状态：0/空=未保存，1=暂存，2=已保存（归档） */
  status: RecordStatus = 0
  signerId: string | null = null
  signerName: string | null = null
  signTime: string | null = null
  extProperties: Record<string, unknown> | null = null
  createTime: string | null = null
  createBy: string | null = null
  createName: string | null = null
  updateTime: string | null = null
  updateBy: string | null = null
  updateName: string | null = null

  get isDraft(): boolean {
    return this.status === 1
  }

  get isArchived(): boolean {
    return this.status === 2
  }

  /** 新建记录（status=0） */
  reset(patientId?: string | null, visitId?: string | null): void {
    this.id = null
    this.patientId = patientId ?? null
    this.visitId = visitId ?? null
    this.recordTime = localNowIso()
    this.submitTime = null
    this.score = 0
    this.status = 0
    this.signerId = null
    this.signerName = null
    this.signTime = null
    this.extProperties = null
    this.createTime = null
    this.createBy = null
    this.createName = null
    this.updateTime = null
    this.updateBy = null
    this.updateName = null
  }

  importFrom(r: SheetRecordData): void {
    this.id = r.id ?? null
    this.patientId = r.patientId ?? null
    this.visitId = r.visitId ?? null
    this.recordTime = r.recordTime ?? null
    this.submitTime = r.submitTime ?? null
    this.score = r.score ?? 0
    this.status = r.status ?? 0
    this.signerId = r.signerId ?? null
    this.signerName = r.signerName ?? null
    this.signTime = r.signTime ?? null
    this.extProperties = r.extProperties ?? null
    this.createTime = r.createTime ?? null
    this.createBy = r.createBy ?? null
    this.createName = r.createName ?? null
    this.updateTime = r.updateTime ?? null
    this.updateBy = r.updateBy ?? null
    this.updateName = r.updateName ?? null
  }

  markDraft(): void {
    this.status = 1
    this.updateTime = localNowIso()
  }

  markSubmitted(signerId?: string | null, signerName?: string | null): void {
    const now = localNowIso()
    this.status = 2
    this.submitTime = now
    this.signerId = signerId ?? null
    this.signerName = signerName ?? null
    this.signTime = now
  }

  toData(sheetCode: string): SheetRecordData {
    return {
      id: this.id,
      sheetCode,
      patientId: this.patientId,
      visitId: this.visitId,
      recordTime: this.recordTime,
      submitTime: this.submitTime,
      score: this.score,
      status: this.status,
      signerId: this.signerId,
      signerName: this.signerName,
      signTime: this.signTime,
      extProperties: this.extProperties,
      createTime: this.createTime,
      createBy: this.createBy,
      createName: this.createName,
      updateTime: this.updateTime,
      updateBy: this.updateBy,
      updateName: this.updateName,
    }
  }
}
