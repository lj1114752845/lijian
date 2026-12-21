import { mountWhale, type BubblePage } from '@lijian/pixie'
import '@lijian/pixie/style.css'

const logEl = document.querySelector('#log')!
function log(msg: string): void {
  const line = `[${new Date().toLocaleTimeString()}] ${msg}`
  logEl.textContent = `${line}\n${logEl.textContent ?? ''}`
}

const pagesA: BubblePage[] = [
  { id: 'hi', label: '你好呀', body: '点气泡翻页', hint: '宿主文案 A' },
  { id: 'bal', label: '总余额', body: '¥42.18', hint: '演示数据' },
  { id: 'today', label: '今日已用', body: '¥0.36', hint: '本地模拟' },
  { id: 'rua', rua: true },
]

const pagesB: BubblePage[] = [
  { id: 'tip', label: '提醒', body: '该交班了', hint: '宿主推送' },
  { id: 'ok', label: '完成', body: '3 项待办', hint: '点气泡继续' },
]

let useA = true

const pixie = mountWhale(document.querySelector('#pixie-host')!, {
  pages: pagesA,
  bubbleDurationMs: 3000,
  noticeOn: true,
  on: {
    characterClick: (e) => log(`characterClick page=${e.pageIndex} open=${e.bubbleOpen}`),
    bubbleClick: (e) => log(`bubbleClick page=${e.pageIndex} id=${e.page.id ?? '-'}`),
    pageChange: (e) => log(`pageChange → ${e.pageIndex} (${e.page.id ?? e.page.label ?? ''})`),
    bubbleOpen: (e) => log(`bubbleOpen page=${e.pageIndex}`),
    bubbleClose: () => log('bubbleClose'),
    dragEnd: (e) => log(`dragEnd left=${Math.round(e.left)} top=${Math.round(e.top)} flip=${e.flip}`),
    settingsChange: (e) => log(`settingsChange ${JSON.stringify(e)}`),
  },
})

document.querySelector('#open-default')!.addEventListener('click', () => {
  pixie.openBubble()
})
document.querySelector('#open-5s')!.addEventListener('click', () => {
  pixie.openBubble({ durationMs: 5000, pageIndex: 0 })
})
document.querySelector('#open-sticky')!.addEventListener('click', () => {
  pixie.openBubble({ durationMs: 0 })
})
document.querySelector('#close')!.addEventListener('click', () => {
  pixie.closeBubble()
})
document.querySelector('#swap-pages')!.addEventListener('click', () => {
  useA = !useA
  pixie.setPages(useA ? pagesA : pagesB)
  log(`setPages → ${useA ? 'A' : 'B'}`)
  pixie.openBubble({ durationMs: 4000 })
})
