import { mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import { SheetEngine } from '../../core/src/index'
import type { SheetConfigData } from '../../core/src/index'
import SheetTable from '../src/components/SheetTable.vue'

/**
 * dom-gui 同步层·SheetTable 测试。
 * 覆盖：validateAll 对宿主暴露 boolean（必填未填=false）、填值后=true、
 * 归档行禁删（10-H2）、exportRows changedOnly 增量。
 * 直接关联此前「保存归档被前端校验拦截」的宿主契约面。
 */

const cfg: SheetConfigData = {
  code: 'TBL_SYNC',
  name: '表格同步',
  items: [
    { code: 'A', caption: '必填A', controlType: 'Text', sortOrder: 1, extProperties: { Required: 1 } },
    { code: 'B', caption: '选填B', controlType: 'Text', sortOrder: 2 },
  ],
}

async function mountTable(rows?: unknown[]) {
  const w = mount(SheetTable, {
    props: { config: cfg, rows: rows ?? null, patientId: 'P1', visitId: 'V1' } as never,
  })
  // 等待 rebuildTable + addRows 完成
  await new Promise((r) => setTimeout(r, 50))
  await w.vm.$nextTick()
  return w
}

describe('SheetTable validateAll 宿主契约', () => {
  it('必填未填 → validateAll=false', async () => {
    const w = await mountTable()
    const vm = w.vm as unknown as { addRow: () => Promise<unknown>; validateAll: () => Promise<boolean> }
    await vm.addRow()
    const ok = await vm.validateAll()
    expect(ok).toBe(false)
  })

  it('填值后 → validateAll=true', async () => {
    const w = await mountTable()
    const vm = w.vm as unknown as {
      addRow: () => Promise<unknown>
      validateAll: () => Promise<boolean>
      tableRows: { key: string; engine: SheetEngine }[]
    }
    await vm.addRow()
    const tr = vm.tableRows[0]!
    await tr.engine.setFieldValue('A', 'x', 'x')
    const ok = await vm.validateAll()
    expect(ok).toBe(true)
  })
})

describe('SheetTable 行锁与导出', () => {
  it('归档行 removeRow 不删除（10-H2）', async () => {
    const w = await mountTable()
    const vm = w.vm as unknown as {
      addRow: () => Promise<{ key: string }>
      removeRow: (k: string) => void
      tableRows: { key: string; engine: SheetEngine }[]
    }
    await vm.addRow()
    const tr = vm.tableRows[0]!
    tr.engine.submit()
    const before = vm.tableRows.length
    vm.removeRow(tr.key)
    expect(vm.tableRows.length).toBe(before)
  })

  it('Tab 焦点进入单元格 → scrollIntoView 跟随（nearest）', async () => {
    const w = await mountTable()
    const vm = w.vm as unknown as { addRow: () => Promise<unknown> }
    await vm.addRow()
    const input = w.find('td input')
    expect(input.exists()).toBe(true)
    const spy = vi.spyOn(Element.prototype, 'scrollIntoView')
    input.element.dispatchEvent(new FocusEvent('focusin', { bubbles: true }))
    expect(spy).toHaveBeenCalledWith({ block: 'nearest', inline: 'nearest' })
    spy.mockRestore()
  })

  it('聚焦字段时给粘性表头/操作列预留滚动内边距', async () => {
    const w = mount(SheetTable, {
      props: { config: cfg, rows: null, patientId: 'P1', visitId: 'V1' },
      slots: { append: '<button class="act">删</button>', 'append-header': '操作' },
    } as never)
    await new Promise((r) => setTimeout(r, 50))
    await w.vm.$nextTick()
    const vm = w.vm as unknown as { addRow: () => Promise<unknown> }
    await vm.addRow()
    const rect = vi
      .spyOn(HTMLElement.prototype, 'getBoundingClientRect')
      .mockReturnValue({ width: 120, height: 30 } as DOMRect)
    const input = w.find('tbody td.col-field input')
    expect(input.exists()).toBe(true)
    input.element.dispatchEvent(new FocusEvent('focusin', { bubbles: true }))
    const container = w.find('.n-scrollbar-container').element as HTMLElement
    expect(container.style.scrollPaddingTop).toBe('30px')
    expect(container.style.scrollPaddingRight).toBe('120px')
    rect.mockRestore()
  })

  it('操作列单元格聚焦不触发跟随滚动', async () => {
    const w = mount(SheetTable, {
      props: { config: cfg, rows: null, patientId: 'P1', visitId: 'V1' },
      slots: { append: '<button class="act">删</button>', 'append-header': '操作' },
    } as never)
    await new Promise((r) => setTimeout(r, 50))
    await w.vm.$nextTick()
    const vm = w.vm as unknown as { addRow: () => Promise<unknown> }
    await vm.addRow()
    const act = w.find('tbody td.col-append .act')
    expect(act.exists()).toBe(true)
    const spy = vi.spyOn(Element.prototype, 'scrollIntoView')
    act.element.dispatchEvent(new FocusEvent('focusin', { bubbles: true }))
    expect(spy).not.toHaveBeenCalled()
    spy.mockRestore()
  })

  it('exportRows changedOnly 仅含改过字段', async () => {
    const w = await mountTable()
    const vm = w.vm as unknown as {
      addRow: () => Promise<{ key: string }>
      exportRows: (o?: { changedOnly?: boolean }) => { details: Record<string, unknown> }[]
      tableRows: { key: string; engine: SheetEngine }[]
    }
    await vm.addRow()
    const tr = vm.tableRows[0]!
    await tr.engine.setFieldValue('A', 'x', 'x')
    tr.engine.saveDraft()
    // 有 id 回显才允许 changedOnly 增量；模拟宿主落库后回显
    const exported = tr.engine.exportJSON()
    exported.record.id = '9001'
    await tr.engine.importJSON(exported)
    tr.engine.clearChanged()
    await tr.engine.setFieldValue('B', 'y', 'y')
    const out = vm.exportRows({ changedOnly: true })
    expect(Object.keys(out[0]!.details)).toEqual(['B'])
  })
})
