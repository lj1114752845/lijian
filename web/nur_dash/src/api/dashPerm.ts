import { getSession } from './sessionStore'

/** 与后端 PermissionCodes.DASH_VIEW 一致 */
export const DASH_VIEW = 'dash:view'

export function hasDashView(): boolean {
  const user = getSession()?.user
  if (!user) return false
  if (user.reserved) return true
  return (user.permissions ?? []).includes(DASH_VIEW)
}
