/** 所有面板共用的配置（标题、数据来源等） */
export interface BasePanelConfig {
  title: string
  showHeader: boolean
  /** 数据来源：存储过程名（可选，不需要则空串） */
  dataSource: string
  /** 存过入参，逗号分隔，如 @WardCode */
  dataArgs: string
  /**
   * 自动滚动间隔（秒）。>0 覆盖全局；空/≤0 用全局。
   * 仅床位卡、数据列表生效。
   */
  autoScrollIntervalSec?: number
  /**
   * 自动刷新间隔（秒）。>0 覆盖全局；空/≤0 用全局。
   * 仅床位卡、数据列表生效。
   */
  autoRefreshIntervalSec?: number
}

function normalizeIntervalSec(raw: unknown, fallback: number): number {
  const n = typeof raw === 'number' ? raw : Number(raw)
  if (!Number.isFinite(n)) return fallback
  return Math.max(0, Math.min(3600, Math.round(n)))
}

export function createBasePanelConfig(
  partial: Partial<BasePanelConfig> & Pick<BasePanelConfig, 'title'> ,
): BasePanelConfig {
  return {
    title: partial.title,
    showHeader: partial.showHeader !== false,
    dataSource: typeof partial.dataSource === 'string' ? partial.dataSource : '',
    dataArgs:
      typeof partial.dataArgs === 'string' && partial.dataArgs.trim()
        ? partial.dataArgs.trim()
        : '@WardCode',
    autoScrollIntervalSec: normalizeIntervalSec(partial.autoScrollIntervalSec, 0),
    autoRefreshIntervalSec: normalizeIntervalSec(partial.autoRefreshIntervalSec, 0),
  }
}

/** 从持久化碎片归一化基础字段（缺省用 fallback） */
export function normalizeBasePanelConfig(
  incoming: Partial<BasePanelConfig> | null | undefined,
  fallback: BasePanelConfig,
): BasePanelConfig {
  const src = incoming ?? {}
  return {
    title:
      typeof src.title === 'string' && src.title.trim() ? src.title.trim() : fallback.title,
    showHeader: src.showHeader !== false,
    dataSource: typeof src.dataSource === 'string' ? src.dataSource : fallback.dataSource,
    dataArgs:
      typeof src.dataArgs === 'string' && src.dataArgs.trim()
        ? src.dataArgs.trim()
        : fallback.dataArgs,
    autoScrollIntervalSec: normalizeIntervalSec(
      src.autoScrollIntervalSec,
      fallback.autoScrollIntervalSec ?? 0,
    ),
    autoRefreshIntervalSec: normalizeIntervalSec(
      src.autoRefreshIntervalSec,
      fallback.autoRefreshIntervalSec ?? 0,
    ),
  }
}
