import { describe, expect, it, vi } from 'vitest'
import { createCanvasEditorHandle, type CanvasEditorInstance } from '../src/adapter/createCanvasEditorHandle'

function mockEditor(): CanvasEditorInstance {
  const listener: CanvasEditorInstance['listener'] = {
    controlContentChange: null,
    controlChange: null,
    contentChange: null,
  }
  const controls: Array<{ control: { id: string; conceptId: string; type: string } }> = [
    { control: { id: 'c1', conceptId: 'FIELD_A', type: 'text' } },
    { control: { id: 'c2', conceptId: 'FIELD_B', type: 'text' } },
    { control: { id: 'c3', conceptId: 'ts_row1_COL', type: 'text' } },
    { control: { id: 'c4', conceptId: 'ts_dir', type: 'select' } },
    { control: { id: 'c5', conceptId: 'ts_project', type: 'select' } },
  ]
  return {
    command: {
      getControlList: () => controls,
      getControlValue: () => null,
      executeSetControlValue: vi.fn(),
      executeSetControlValueList: vi.fn(),
      executeSetControlProperties: vi.fn(),
      executeSetControlPropertiesList: vi.fn(),
      executeInsertControl: vi.fn(),
      executeLocationControl: vi.fn(),
      getRange: vi.fn(() => ({
        startIndex: 3,
        endIndex: 3,
        tableId: 'tbl',
        startTdIndex: 1,
        endTdIndex: 1,
        startTrIndex: 0,
        endTrIndex: 0,
      })),
      executeSetRange: vi.fn(),
      executeSetPositionContext: vi.fn(),
      getValue: () => ({ data: { main: [] } }),
      executeSetValue: vi.fn(),
    },
    listener,
    destroy: vi.fn(),
  }
}

describe('createCanvasEditorHandle listeners', () => {
  it('多播：父桥 + 子桥同时订阅，解绑其一不影响另一', () => {
    const ed = mockEditor()
    const handle = createCanvasEditorHandle(ed)
    const parent = vi.fn()
    const child = vi.fn()
    const offParent = handle.onControlContentChange(parent)
    const offChild = handle.onControlContentChange(child)

    ed.listener.controlContentChange?.({
      control: { conceptId: 'FIELD_A', type: 'text', value: '1' },
    })
    expect(parent).toHaveBeenCalledTimes(1)
    expect(child).toHaveBeenCalledTimes(1)

    offChild()
    ed.listener.controlContentChange?.({
      control: { conceptId: 'FIELD_A', type: 'text', value: '2' },
    })
    expect(parent).toHaveBeenCalledTimes(2)
    expect(child).toHaveBeenCalledTimes(1)

    offParent()
    ed.listener.controlContentChange?.({
      control: { conceptId: 'FIELD_A', type: 'text', value: '3' },
    })
    expect(parent).toHaveBeenCalledTimes(2)
  })

  it('text 录入中写值：即时落 CE，并还原表内 positionContext + 选区', () => {
    const ed = mockEditor()
    const handle = createCanvasEditorHandle(ed)
    handle.noteControlEditing?.('FIELD_A')
    handle.setControlValues([{ conceptId: 'FIELD_B', value: 'x' }])
    expect(ed.command.executeSetControlValueList).toHaveBeenCalledWith([
      { conceptId: 'FIELD_B', value: 'x' },
    ])
    expect(ed.command.executeSetPositionContext).toHaveBeenCalledWith({
      isTable: true,
      tableId: 'tbl',
      startTrIndex: 0,
      startTdIndex: 1,
    })
    expect(ed.command.executeSetRange).toHaveBeenCalledWith(3, 3, 'tbl', 1, 1, 0, 0)
    expect(ed.command.executeLocationControl).not.toHaveBeenCalled()
  })

  it('text 录入中写属性：同样还原光标（CE setProps 也会 isSetCursor:false）', () => {
    const ed = mockEditor()
    const handle = createCanvasEditorHandle(ed)
    handle.noteControlEditing?.('FIELD_A')
    handle.setControlProperties([
      {
        conceptId: 'ts_project',
        properties: { valueSets: [{ code: '1', value: '一' }] },
      },
    ])
    expect(ed.command.executeSetControlPropertiesList).toHaveBeenCalled()
    expect(ed.command.executeSetPositionContext).toHaveBeenCalled()
    expect(ed.command.executeSetRange).toHaveBeenCalled()
  })

  it('select 录入中写其它控件：即时落 CE，不还原选区', () => {
    const ed = mockEditor()
    const handle = createCanvasEditorHandle(ed)
    handle.noteControlEditing?.('ts_dir')
    handle.setControlValues([{ conceptId: 'ts_project', value: null }])
    expect(ed.command.executeSetControlValueList).toHaveBeenCalledWith([
      { conceptId: 'ts_project', value: null },
    ])
    expect(ed.command.executeSetRange).not.toHaveBeenCalled()
    expect(ed.command.executeSetPositionContext).not.toHaveBeenCalled()
  })

  it('clearControlEditingIf：清除后不再还原选区', () => {
    const ed = mockEditor()
    const handle = createCanvasEditorHandle(ed)
    handle.noteControlEditing?.('ts_row1_COL')
    handle.clearControlEditingIf?.('ts_row1_COL')
    handle.setControlValues([{ conceptId: 'FIELD_B', value: 'y' }])
    expect(ed.command.executeSetRange).not.toHaveBeenCalled()
  })

  it('切区后补一次 setRange 落在该区末元素（否则 range 为 -1，键盘输入被丢）', () => {
    const ed = mockEditor()
    const cmd = ed.command as unknown as Record<string, unknown>
    cmd.executeSetZone = vi.fn()
    cmd.getValue = () => ({ data: { header: [{ value: '页眉' }, { value: '\n' }], main: [] } })
    const handle = createCanvasEditorHandle(ed)

    handle.setZone?.('header')
    expect(cmd.executeSetZone).toHaveBeenCalledWith('header')
    expect(ed.command.executeSetRange).toHaveBeenCalledWith(1, 1)

    vi.mocked(ed.command.executeSetRange).mockClear()
    handle.setZone?.('main')
    // main 为空时退化为 0，仍要给出合法 range
    expect(ed.command.executeSetRange).toHaveBeenCalledWith(0, 0)
  })
})
