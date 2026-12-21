import { ASSETS } from './assets'
import { DEFAULT_CLICK_MESSAGES } from './clickMessages'
import { playSound, SOUND, warmSounds } from './lib/audio'
import { artCenterAt, clamp, SNAP_DEFAULTS, snapBounds, snapZones } from './lib/snap'
import {
  DEFAULT_BUBBLE_DURATION_MS,
  BUBBLE_MIN_SCALE_LEVEL,
  SCALE_LEVEL_DEFAULT,
  SCALE_LEVEL_MAX,
  SCALE_LEVEL_MIN,
  VOLUME_LEVEL_DEFAULT,
  VOLUME_LEVEL_MAX,
  VOLUME_LEVEL_MIN,
  sizePxFromLevel,
  volumeFromLevel,
  type BubblePage,
  type MountWhaleOptions,
  type OpenBubbleOptions,
  type WhaleEventHandlers,
  type WhaleHandle,
  type WhaleSettings,
} from './types'

const FRAME_CLASSIC_BIG_D =
  'M 827 248 A 373 232 0 1 0 81 246 A 373 232 0 0 0 301 465 A 57 32 10 0 0 413 484 A 373 232 0 0 0 827 248 Z'
const FRAME_CLASSIC_MARKUP =
  '<svg viewBox="0 0 1026 700" preserveAspectRatio="xMidYMid meet" xmlns="http://www.w3.org/2000/svg">' +
  `<path class="bshape" fill="#FFFFFF" stroke="#203170" stroke-width="18" stroke-linejoin="round" stroke-linecap="round" d="${FRAME_CLASSIC_BIG_D}"/>` +
  '<ellipse class="b1" cx="352" cy="561" rx="37.5" ry="26" fill="#FFFFFF" stroke="#203170" stroke-width="18"/>' +
  '<ellipse class="b2" cx="442" cy="646" rx="24.5" ry="18" fill="#FFFFFF" stroke="#203170" stroke-width="18"/>' +
  '</svg>'

type WidgetState = {
  left: number
  top: number
  h: WhaleSettings['h']
  v: WhaleSettings['v']
  hOff: number
  vOff: number
  flip: boolean
}

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

function clampLevel(n: number): number {
  return Math.min(SCALE_LEVEL_MAX, Math.max(SCALE_LEVEL_MIN, Math.round(n)))
}

function clampVolumeLevel(n: number): number {
  return Math.min(VOLUME_LEVEL_MAX, Math.max(VOLUME_LEVEL_MIN, Math.round(n)))
}

export class WhaleWidget implements WhaleHandle {
  private host: HTMLElement
  private settings: WhaleSettings
  private pages: BubblePage[]
  private clickMessages: string[]
  private clickMsgIndex = 0
  private bubbleDurationMs: number
  private handlers: WhaleEventHandlers
  private state: WidgetState
  private root!: HTMLElement
  private img!: HTMLImageElement
  private pop!: HTMLElement
  private textEl!: HTMLElement
  private menuBtn!: HTMLButtonElement
  private menu!: HTMLElement
  private scaleInput!: HTMLInputElement
  private volumeInput!: HTMLInputElement
  private bubbleOnInput!: HTMLInputElement
  private hiddenInput!: HTMLInputElement
  private bubbleOpen = false
  private bubbleIndex = 0
  private bubbleTimer: number | null = null
  private activeDurationMs: number
  private dragging = false
  private dragMoved = false
  private startX = 0
  private startY = 0
  private originLeft = 0
  private originTop = 0
  private dragW = 0
  private dragH = 0
  private dragVp = { w: 0, h: 0 }
  private menuOpen = false
  private destroyed = false
  private readonly onResize = () => this.settle()
  private readonly onDocPointer = (e: PointerEvent) => this.onDocPointerDown(e)

  constructor(host: HTMLElement, options: MountWhaleOptions = {}) {
    this.host = host
    this.pages = options.pages?.length ? [...options.pages] : []
    this.clickMessages =
      options.clickMessages?.length ? [...options.clickMessages] : [...DEFAULT_CLICK_MESSAGES]
    this.bubbleDurationMs =
      options.bubbleDurationMs != null ? Math.max(0, options.bubbleDurationMs) : DEFAULT_BUBBLE_DURATION_MS
    this.activeDurationMs = this.bubbleDurationMs
    this.handlers = { ...options.on }
    this.settings = {
      scaleLevel: clampLevel(options.scaleLevel ?? SCALE_LEVEL_DEFAULT),
      volumeLevel: clampVolumeLevel(options.volumeLevel ?? VOLUME_LEVEL_DEFAULT),
      pressSoundOn: options.pressSoundOn ?? true,
      bubbleOn: options.bubbleOn ?? true,
      hidden: options.hidden ?? false,
      hideMenuBtn: options.hideMenuBtn ?? false,
      left: options.left ?? null,
      top: options.top ?? null,
      h: options.h !== undefined ? options.h : 'right',
      v: options.v !== undefined ? options.v : 'bottom',
      hOff: 0,
      vOff: 0,
      flip: options.flip ?? false,
    }
    this.state = {
      left: this.settings.left ?? 0,
      top: this.settings.top ?? 0,
      h: this.settings.h,
      v: this.settings.v,
      hOff: this.settings.hOff,
      vOff: this.settings.vOff,
      flip: this.settings.flip,
    }
    this.mountDom()
    void warmSounds()
    window.addEventListener('resize', this.onResize)
    document.addEventListener('pointerdown', this.onDocPointer)
  }

  setPages(pages: BubblePage[]): void {
    this.pages = [...pages]
    if (this.bubbleOpen) this.renderBubble(this.bubbleIndex)
  }

  setClickMessages(messages: string[]): void {
    this.clickMessages = messages.length ? [...messages] : [...DEFAULT_CLICK_MESSAGES]
    this.clickMsgIndex = 0
  }

  openBubble(opts: OpenBubbleOptions = {}): void {
    if (this.destroyed) return
    if (this.settings.hidden && !opts.force) return
    if (!this.settings.bubbleOn && !opts.force) return
    if (opts.pageIndex != null) {
      this.bubbleIndex = this.clampPage(opts.pageIndex)
    } else if (!this.bubbleOpen) {
      this.bubbleIndex = 0
    }
    this.activeDurationMs =
      opts.durationMs != null ? Math.max(0, opts.durationMs) : this.bubbleDurationMs
    this.bubbleOpen = true
    this.pop.classList.add('is-open')
    this.renderBubble(this.bubbleIndex)
    this.armBubbleTtl()
    this.emit('bubbleOpen', { pageIndex: this.bubbleIndex })
  }

  closeBubble(): void {
    if (!this.bubbleOpen) return
    this.bubbleOpen = false
    this.pop.classList.remove('is-open')
    if (this.bubbleTimer != null) {
      window.clearTimeout(this.bubbleTimer)
      this.bubbleTimer = null
    }
    this.emit('bubbleClose', {})
  }

  goToPage(index: number): void {
    this.bubbleIndex = this.clampPage(index)
    if (this.bubbleOpen) {
      this.renderBubble(this.bubbleIndex)
      this.armBubbleTtl()
      const page = this.currentPage()
      if (page) this.emit('pageChange', { pageIndex: this.bubbleIndex, page })
    }
  }

  setSettings(patch: Partial<WhaleSettings>): void {
    Object.assign(this.settings, patch)
    if (patch.scaleLevel != null) {
      this.settings.scaleLevel = clampLevel(patch.scaleLevel)
      this.scaleInput.value = String(this.settings.scaleLevel)
      const scaleVal = this.host.querySelector('.scale-val')
      if (scaleVal) scaleVal.textContent = String(this.settings.scaleLevel)
      this.applyScale()
    }
    if (patch.volumeLevel != null) {
      this.settings.volumeLevel = clampVolumeLevel(patch.volumeLevel)
      this.volumeInput.value = String(this.settings.volumeLevel)
      const volumeVal = this.host.querySelector('.volume-val')
      if (volumeVal) volumeVal.textContent = String(this.settings.volumeLevel)
    }
    if (patch.bubbleOn != null) this.bubbleOnInput.checked = patch.bubbleOn
    if (patch.hidden != null) {
      this.hiddenInput.checked = patch.hidden
      this.applyHidden()
    }
    if (patch.hideMenuBtn != null) this.applyMenuBtnVisibility()
    if (patch.h !== undefined) this.state.h = patch.h
    if (patch.v !== undefined) this.state.v = patch.v
    if (patch.hOff != null) this.state.hOff = patch.hOff
    if (patch.vOff != null) this.state.vOff = patch.vOff
    if (patch.flip != null) this.state.flip = patch.flip
    if (patch.left != null) this.state.left = patch.left
    if (patch.top != null) this.state.top = patch.top
    if (patch.bubbleOn === false) this.closeBubble()
    this.settle()
    this.emit('settingsChange', {
      ...patch,
      scaleLevel: this.settings.scaleLevel,
      volumeLevel: this.settings.volumeLevel,
      hidden: this.settings.hidden,
    })
  }

  destroy(): void {
    if (this.destroyed) return
    this.destroyed = true
    this.closeBubble()
    window.removeEventListener('resize', this.onResize)
    document.removeEventListener('pointerdown', this.onDocPointer)
    this.host.innerHTML = ''
  }

  private emit<K extends keyof WhaleEventHandlers>(
    type: K,
    payload: Parameters<NonNullable<WhaleEventHandlers[K]>>[0],
  ): ReturnType<NonNullable<WhaleEventHandlers[K]>> | undefined {
    const fn = this.handlers[type]
    if (!fn) return undefined
    return (fn as (p: typeof payload) => ReturnType<NonNullable<WhaleEventHandlers[K]>>)(payload)
  }

  private clampPage(i: number): number {
    if (this.pages.length === 0) return 0
    return Math.max(0, Math.min(this.pages.length - 1, Math.floor(i)))
  }

  private currentPage(): BubblePage | null {
    if (this.pages.length === 0) return null
    return this.pages[this.clampPage(this.bubbleIndex)] ?? null
  }

  private mountDom(): void {
    this.host.innerHTML = `
      <div class="whale-root" aria-live="polite">
        <div class="whale-pop">
          <div class="whale-shapewrap">${FRAME_CLASSIC_MARKUP}</div>
          <div class="whale-text"></div>
        </div>
        <div class="whale-body">
          <img class="whale-img" alt="挂件角色" draggable="false" />
        </div>
        <button type="button" class="whale-menu-btn" title="设置" aria-label="设置">
          <span></span><span></span><span></span>
        </button>
      </div>
      <div class="whale-menu" role="dialog" aria-label="挂件设置">
        <h3>挂件设置</h3>
        <div class="row"><label>大小</label><input type="range" class="scale" min="1" max="9" step="1" /><span class="scale-val">6</span></div>
        <div class="row"><label>音量</label><input type="range" class="volume" min="1" max="10" step="1" /><span class="volume-val">2</span></div>
        <label class="toggle"><input type="checkbox" class="bubble-on" /> 气泡开关</label>
        <label class="toggle"><input type="checkbox" class="hidden-on" /> 隐藏精灵</label>
        <div class="menu-foot">@lijian/pixie</div>
      </div>
    `

    this.root = this.host.querySelector('.whale-root')!
    this.img = this.host.querySelector('.whale-img')!
    this.pop = this.host.querySelector('.whale-pop')!
    this.textEl = this.host.querySelector('.whale-text')!
    this.menuBtn = this.host.querySelector('.whale-menu-btn')!
    this.menu = this.host.querySelector('.whale-menu')!
    this.scaleInput = this.host.querySelector('.scale')!
    this.volumeInput = this.host.querySelector('.volume')!
    this.bubbleOnInput = this.host.querySelector('.bubble-on')!
    this.hiddenInput = this.host.querySelector('.hidden-on')!
    const scaleVal = this.host.querySelector('.scale-val')!
    const volumeVal = this.host.querySelector('.volume-val')!

    this.img.src = ASSETS.whale

    this.scaleInput.value = String(this.settings.scaleLevel)
    scaleVal.textContent = String(this.settings.scaleLevel)
    this.volumeInput.value = String(this.settings.volumeLevel)
    volumeVal.textContent = String(this.settings.volumeLevel)
    this.bubbleOnInput.checked = this.settings.bubbleOn
    this.hiddenInput.checked = this.settings.hidden

    this.applyScale()
    this.applyHidden()
    this.applyMenuBtnVisibility()
    requestAnimationFrame(() => this.settle())

    this.img.addEventListener('pointerdown', (e) => this.onPointerDown(e))
    this.img.addEventListener('pointermove', (e) => this.onPointerMove(e))
    this.img.addEventListener('pointerup', (e) => this.onPointerUp(e))
    this.img.addEventListener('pointercancel', (e) => this.onPointerUp(e, true))
    this.img.addEventListener('contextmenu', (e) => {
      e.preventDefault()
      this.toggleMenu(true)
    })

    this.pop.addEventListener('click', (e) => {
      e.stopPropagation()
      this.bubbleNext()
    })

    this.menuBtn.addEventListener('click', (e) => {
      e.stopPropagation()
      this.toggleMenu()
    })
    this.menuBtn.addEventListener('pointerenter', () => this.menuBtn.classList.add('is-visible'))
    this.menuBtn.addEventListener('pointerleave', () => {
      if (!this.menuOpen) this.menuBtn.classList.remove('is-visible')
    })

    this.scaleInput.addEventListener('input', () => {
      this.settings.scaleLevel = clampLevel(Number(this.scaleInput.value))
      scaleVal.textContent = String(this.settings.scaleLevel)
      this.applyScale()
      this.settle()
      this.emit('settingsChange', { scaleLevel: this.settings.scaleLevel })
    })
    this.volumeInput.addEventListener('input', () => {
      this.settings.volumeLevel = clampVolumeLevel(Number(this.volumeInput.value))
      volumeVal.textContent = String(this.settings.volumeLevel)
      this.emit('settingsChange', { volumeLevel: this.settings.volumeLevel })
    })
    this.bubbleOnInput.addEventListener('change', () => {
      this.settings.bubbleOn = this.bubbleOnInput.checked
      if (!this.settings.bubbleOn) this.closeBubble()
      this.emit('settingsChange', { bubbleOn: this.settings.bubbleOn })
    })
    this.hiddenInput.addEventListener('change', () => {
      this.settings.hidden = this.hiddenInput.checked
      this.applyHidden()
      this.emit('settingsChange', { hidden: this.settings.hidden })
    })
  }

  private viewport() {
    return { w: window.innerWidth, h: window.innerHeight }
  }

  private applyScale(): void {
    this.root.style.setProperty('--base', `${sizePxFromLevel(this.settings.scaleLevel)}px`)
    this.root.style.setProperty('--bubble-min', `${sizePxFromLevel(BUBBLE_MIN_SCALE_LEVEL)}px`)
  }

  private applyHidden(): void {
    this.root.classList.toggle('is-hidden', this.settings.hidden)
    if (this.settings.hidden) {
      this.closeBubble()
      if (this.menuOpen) this.toggleMenu(false)
      return
    }
    requestAnimationFrame(() => this.settle())
  }

  private applyMenuBtnVisibility(): void {
    this.menuBtn.classList.toggle('is-hidden', this.settings.hideMenuBtn)
  }

  private express(): void {
    this.root.style.left = `${this.state.left}px`
    this.root.style.top = `${this.state.top}px`
    this.root.style.right = 'auto'
    this.root.style.bottom = 'auto'
    this.root.classList.toggle('is-left', !!this.state.flip)
    this.positionMenu()
  }

  private settle(): void {
    if (this.destroyed || this.settings.hidden) return
    const vp = this.viewport()
    const w = this.root.offsetWidth || this.root.getBoundingClientRect().width || 0
    const h = this.root.offsetHeight || this.root.getBoundingClientRect().height || 0
    const maxL = Math.max(0, vp.w - w)
    const maxT = Math.max(0, vp.h - h)

    if (this.state.h === 'right') this.state.left = clamp(vp.w - w - this.state.hOff, 0, maxL)
    else if (this.state.h === 'left') this.state.left = clamp(this.state.hOff, 0, maxL)
    else this.state.left = clamp(this.state.left, 0, maxL)

    if (this.state.v === 'bottom') this.state.top = clamp(vp.h - h - this.state.vOff, 0, maxT)
    else if (this.state.v === 'top') this.state.top = clamp(this.state.vOff, 0, maxT)
    else this.state.top = clamp(this.state.top, 0, maxT)

    this.refreshFlip()
  }

  private refreshFlip(): void {
    if (this.state.h === 'left') this.state.flip = true
    else if (this.state.h === 'right') this.state.flip = false
    else {
      const w = this.root.offsetWidth || 0
      const h = this.root.offsetHeight || 0
      const ac = artCenterAt(this.state.left, this.state.top, w, h, !!this.state.flip)
      this.state.flip = ac.cx < snapBounds(this.viewport()).F
    }
    this.express()
  }

  private onPointerDown(e: PointerEvent): void {
    if (e.button !== 0) return
    this.img.setPointerCapture(e.pointerId)
    this.dragging = true
    this.dragMoved = false
    this.startX = e.clientX
    this.startY = e.clientY
    const rect = this.root.getBoundingClientRect()
    this.originLeft = rect.left
    this.originTop = rect.top
    this.dragW = rect.width
    this.dragH = rect.height
    this.dragVp = this.viewport()
    this.root.classList.add('is-dragging', 'is-pressed')
    // 按下不播音：拖拽无音效，仅短按点击时播
  }

  private onPointerMove(e: PointerEvent): void {
    if (!this.dragging) return
    const dx = e.clientX - this.startX
    const dy = e.clientY - this.startY
    if (Math.hypot(dx, dy) > 3) this.dragMoved = true
    this.state.left = clamp(this.originLeft + dx, 0, Math.max(0, this.dragVp.w - this.dragW))
    this.state.top = clamp(this.originTop + dy, 0, Math.max(0, this.dragVp.h - this.dragH))
    this.express()
  }

  private onPointerUp(e: PointerEvent, cancelled = false): void {
    if (!this.dragging) return
    this.dragging = false
    this.root.classList.remove('is-dragging', 'is-pressed')

    try {
      this.img.releasePointerCapture(e.pointerId)
    } catch {
      /* already released */
    }

    if (cancelled) {
      this.state.left = this.originLeft
      this.state.top = this.originTop
      this.settle()
      return
    }

    if (!this.dragMoved) {
      // 点击才播按压/松开；拖拽静音
      if (this.settings.pressSoundOn) {
        const vol = volumeFromLevel(this.settings.volumeLevel)
        void playSound(SOUND.press, vol)
        window.setTimeout(() => void playSound(SOUND.release, vol), 70)
      }
      this.onWhaleClick()
      return
    }

    const dx = e.clientX - this.startX
    const dy = e.clientY - this.startY
    const left = clamp(this.originLeft + dx, 0, Math.max(0, this.dragVp.w - this.dragW))
    const top = clamp(this.originTop + dy, 0, Math.max(0, this.dragVp.h - this.dragH))
    const ac = artCenterAt(left, top, this.dragW, this.dragH, !!this.state.flip)
    const z = snapZones(ac.cx, top + this.dragH / 2, ac.cy, this.dragVp, SNAP_DEFAULTS)

    if (z.zH === 'left') {
      this.state.h = 'left'
      this.state.hOff = 0
    } else if (z.zH === 'right') {
      this.state.h = 'right'
      this.state.hOff = 0
    } else {
      this.state.h = null
      this.state.hOff = left
    }

    if (z.zV === 'top') {
      this.state.v = 'top'
      this.state.vOff = 0
    } else if (z.zV === 'bottom') {
      this.state.v = 'bottom'
      this.state.vOff = 0
    } else {
      this.state.v = null
      this.state.vOff = top
    }

    this.state.flip = z.zH === 'left' ? true : z.zH === 'right' ? false : z.flip
    this.state.left = left
    this.state.top = top
    this.settle()
    this.emit('dragEnd', { left: this.state.left, top: this.state.top, flip: this.state.flip })
    this.emit('settingsChange', {
      left: this.state.left,
      top: this.state.top,
      h: this.state.h,
      v: this.state.v,
      hOff: this.state.hOff,
      vOff: this.state.vOff,
      flip: this.state.flip,
    })
  }

  private onWhaleClick(): void {
    const wasOpen = this.bubbleOpen
    const handled = this.emit('characterClick', {
      pageIndex: this.bubbleIndex,
      bubbleOpen: wasOpen,
    })
    // true：宿主已处理；false / void：走内置安慰语
    if (handled === true) return
    this.showBuiltinClickBubble()
  }

  /** 单气泡；多次点击只更新文案，不叠多个 */
  private showBuiltinClickBubble(): void {
    if (!this.settings.bubbleOn) return
    const list = this.clickMessages.length ? this.clickMessages : DEFAULT_CLICK_MESSAGES
    const text = list[this.clickMsgIndex % list.length] ?? ''
    this.clickMsgIndex = (this.clickMsgIndex + 1) % list.length
    this.pages = [
      {
        id: 'click-comfort',
        label: '叮～',
        body: text,
      },
    ]
    this.bubbleIndex = 0
    this.openBubble({ pageIndex: 0 })
  }

  private bubbleNext(): void {
    if (!this.bubbleOpen) return
    const page = this.currentPage()
    if (page) this.emit('bubbleClick', { pageIndex: this.bubbleIndex, page })
    this.bubbleIndex += 1
    if (this.pages.length === 0 || this.bubbleIndex >= this.pages.length) {
      this.closeBubble()
      this.bubbleIndex = 0
      return
    }
    this.renderBubble(this.bubbleIndex)
    this.armBubbleTtl()
    const next = this.currentPage()
    if (next) this.emit('pageChange', { pageIndex: this.bubbleIndex, page: next })
  }

  private armBubbleTtl(): void {
    if (this.bubbleTimer != null) window.clearTimeout(this.bubbleTimer)
    this.bubbleTimer = null
    if (this.activeDurationMs <= 0) return
    this.bubbleTimer = window.setTimeout(() => this.closeBubble(), this.activeDurationMs)
  }

  private renderBubble(index: number): void {
    const page = this.pages[this.clampPage(index)]
    if (!page) {
      this.textEl.innerHTML = ''
      return
    }
    if (page.html != null && page.html !== '') {
      this.textEl.innerHTML = page.html
      return
    }
    const label = page.label ? `<div class="whale-label">${escapeHtml(page.label)}</div>` : ''
    const bodyClass =
      (page.body?.length ?? 0) > 8 || page.id === 'click-comfort' ? 'whale-period' : 'whale-amount'
    const body = page.body ? `<div class="${bodyClass}">${escapeHtml(page.body)}</div>` : ''
    // 副文案请写进 body / html
    this.textEl.innerHTML = `${label}${body}`
  }

  private toggleMenu(force?: boolean): void {
    this.menuOpen = force ?? !this.menuOpen
    this.menu.classList.toggle('is-open', this.menuOpen)
    this.menuBtn.classList.toggle('is-visible', this.menuOpen || !this.settings.hideMenuBtn)
    if (this.menuOpen) this.positionMenu()
  }

  private positionMenu(): void {
    if (!this.menuOpen) return
    // 相对角色图定位（根节点含气泡空白区，不能用整框中心）
    const art = this.img.getBoundingClientRect()
    const mw = this.menu.offsetWidth || 220
    const mh = this.menu.offsetHeight || 160
    const gap = 8
    // 贴底 / 偏下 → 菜单在头顶；贴顶 / 偏上 → 菜单在下方
    const placeAbove =
      this.state.v === 'bottom' ||
      (this.state.v !== 'top' && art.top + art.height / 2 > window.innerHeight / 2)
    let left = art.left + (art.width - mw) / 2
    let top = placeAbove ? art.top - mh - gap : art.bottom + gap
    left = clamp(left, 8, window.innerWidth - mw - 8)
    top = clamp(top, 8, window.innerHeight - mh - 8)
    this.menu.style.left = `${left}px`
    this.menu.style.top = `${top}px`
    this.menu.style.transformOrigin = placeAbove ? 'bottom center' : 'top center'
  }

  private onDocPointerDown(e: PointerEvent): void {
    if (!this.menuOpen) return
    const t = e.target as Node
    if (this.menu.contains(t) || this.menuBtn.contains(t)) return
    this.toggleMenu(false)
  }
}
