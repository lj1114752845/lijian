/** 规范化头像：/uploads/... 路径，或本地预览用的 data URL */
export function avatarPath(avatar: string | null | undefined): string | null {
  if (!avatar) return null
  const value = avatar.trim()
  if (!value) return null
  if (value.startsWith('data:')) return value
  return value.split('?')[0] || null
}

/** 展示用 src；路径型可加版本戳破缓存，data URL 不加查询串 */
export function avatarSrc(avatar: string | null | undefined, version?: number | string): string | undefined {
  const value = avatarPath(avatar)
  if (!value) return undefined
  if (value.startsWith('data:')) return value
  const v = version ?? Date.now()
  return `${value}?v=${v}`
}
