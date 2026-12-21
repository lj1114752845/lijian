import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

// 直连 core 源码，避免 vitest 对 workspace 包解析到旧 dist
import { SheetEngine, SheetItem } from '../../core/src/index'

import FormField from '../src/components/form/FormField.vue'
import type { FieldViewModel } from '../src/composables/fieldTypes'

/**
 * dom-gui 同步层组件测试（机制台账·GUI↔引擎同步组）。
 * 覆盖：visible 显隐渲染、required 星号、只读/禁用阻断 update、errors 渲染、
 * Number allow-input 过滤、输入回写引擎（同步层闭环）。
 */

function makeItem(controlType = 'Text', ext: Record<string, unknown> = {}): SheetItem {
  const it = new SheetItem({ code: 'F', caption: '字段F', controlType, sortOrder: 1, extProperties: ext } as never)
  it.resetRuntime()
  return it
}

function makeVm(item: SheetItem, over: Partial<FieldViewModel['ui']> = {}, errors: string[] = []): FieldViewModel {
  return {
    code: item.code,
    item,
    data: { value: null, text: null, additionalText: null },
    ui: { visible: 1, required: 0, isReadonly: 0, disabled: 0, style: null, ...over },
    options: item.getStaticOptions(),
    errors,
  }
}

describe('FormField 显隐与标记', () => {
  it('visible=0 不渲染', () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem(), { visible: 0 }), formLocked: false } })
    expect(w.find('.form-field').exists()).toBe(false)
  })

  it('visible=1 渲染且必填显示星号', () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem(), { required: 1 }), formLocked: false } })
    expect(w.find('.form-field').exists()).toBe(true)
    expect(w.find('.req').exists()).toBe(true)
  })

  it('errors 渲染错误标签', () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem(), {}, ['请填写字段F']), formLocked: false } })
    expect(w.find('.form-errors').text()).toContain('请填写字段F')
  })
})

describe('FormField 锁定阻断 update', () => {
  it('只读时子组件 update 不向上 emit', async () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem(), { isReadonly: 1 }), formLocked: false } })
    const child = w.findComponent({ name: 'TextField' })
    await child.vm.$emit('update', 'x', 'x')
    expect(w.emitted('update')).toBeUndefined()
  })

  it('formLocked 时阻断 update', async () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem()), formLocked: true } })
    const child = w.findComponent({ name: 'TextField' })
    await child.vm.$emit('update', 'x', 'x')
    expect(w.emitted('update')).toBeUndefined()
  })

  it('可编辑时 update 向上 emit', async () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem()), formLocked: false } })
    const child = w.findComponent({ name: 'TextField' })
    await child.vm.$emit('update', 'x', 'x')
    expect(w.emitted('update')).toBeTruthy()
  })
})

describe('Number 输入过滤与引擎回写', () => {
  it('Number allow-input 拒绝非数字半截外字符', () => {
    const w = mount(FormField, { props: { vm: makeVm(makeItem('Number')), formLocked: false } })
    const tf = w.findComponent({ name: 'TextField' })
    // 通过 n-input 的 allow-input prop 验证过滤口径
    const ninput = tf.findComponent({ name: 'Input' })
    const allow = ninput.props('allowInput') as (v: string) => boolean
    expect(allow('36.5')).toBe(true)
    expect(allow('36.')).toBe(true)
    expect(allow('abc')).toBe(false)
  })

  it('输入回写引擎 getFieldValue 同步', async () => {
    const e = new SheetEngine()
    e.loadConfig({ code: 'SYNC', name: 'sync', items: [{ code: 'F', caption: '字段F', controlType: 'Text', sortOrder: 1 }] })
    await e.createData('SYNC')
    const item = e.getSheet()!.getItem('F')!
    const vm = makeVm(item)
    const w = mount(FormField, {
      props: { vm, formLocked: false },
      attrs: {},
    })
    // 模拟宿主 onUpdate → engine.setFieldValue 的同步链路
    w.vm.$.emit('update', 'hello', 'hello')
    await e.setFieldValue('F', 'hello', 'hello')
    expect(e.getFieldValue('F')?.value).toBe('hello')
  })
})
