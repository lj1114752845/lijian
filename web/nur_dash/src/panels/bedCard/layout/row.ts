import type { BedCardRow } from './types'

export function rowValue(row: BedCardRow, key: string | undefined): string {
  if (!key) return ''
  const v = row[key]
  if (v == null) return ''
  return String(v).trim()
}

export function isRowEmpty(value: string): boolean {
  return !value
}
