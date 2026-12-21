import type { AuthSession, CurrentUserVo } from './types'

/**
 * PC 会话只在内存：Token 走 HttpOnly 会话 Cookie，关浏览器后失效。
 * 多标签通过 Cookie + BroadcastChannel 共享/同步登出。
 */
const AUTH_CHANNEL = 'nursing-auth'

type SessionGoneHandler = (meta: { remote: boolean }) => void
type SessionChangeHandler = () => void

let session: AuthSession | null = null
let goneHandler: SessionGoneHandler | null = null
const changeHandlers = new Set<SessionChangeHandler>()
let authChannel: BroadcastChannel | null = null
/** 主动退出中：忽略并发 401 触发的「登录已过期」跳转 */
let intentionalLogout = false

function emitChange() {
	for (const fn of changeHandlers) {
		try {
			fn()
		} catch {
			// ignore
		}
	}
}

function bindAuthChannel() {
	if (typeof window === 'undefined' || typeof BroadcastChannel === 'undefined') return
	if (authChannel) return
	authChannel = new BroadcastChannel(AUTH_CHANNEL)
	authChannel.addEventListener('message', (e: MessageEvent) => {
		if (e.data !== 'logout') return
		if (!session) return
		session = null
		emitChange()
		goneHandler?.({ remote: true })
	})
}

bindAuthChannel()

export function onSessionChange(handler: SessionChangeHandler): () => void {
	changeHandlers.add(handler)
	return () => {
		changeHandlers.delete(handler)
	}
}

export function getSession(): AuthSession | null {
	return session
}

export function hasSession(): boolean {
	return session !== null && !!session.user
}

export function saveSession(next: AuthSession): void {
	session = {
		...next,
		accessToken: '',
		refreshToken: '',
	}
	emitChange()
}

export function clearSession(): void {
	session = null
	emitChange()
}

export function beginIntentionalLogout(): void {
	intentionalLogout = true
}

export function endIntentionalLogout(): void {
	intentionalLogout = false
}

export function broadcastLogout() {
	try {
		authChannel?.postMessage('logout')
	} catch {
		// ignore
	}
}

export function setSessionExpiredHandler(handler: SessionGoneHandler | null): void {
	goneHandler = handler
}

export function notifySessionExpired(): void {
	if (intentionalLogout) {
		clearSession()
		return
	}
	clearSession()
	broadcastLogout()
	goneHandler?.({ remote: false })
}

export function mergeSessionUser(user: CurrentUserVo): AuthSession | null {
	if (!session) return null
	const next = { ...session, user: { ...user }, accessToken: '', refreshToken: '' }
	session = next
	emitChange()
	return next
}
