import { describe, expect, it } from 'vitest'
import { Box } from '../src/layout/Box'
import {
  cloneStructure,
  createDefaultLayoutStructure,
  createEmptyChild,
  editableFieldsForType,
  insertStructureChild,
} from '../src/structure'
import {
  layoutStructureBoxes,
  measureLayoutStructure,
} from '../src/measureTree'
import { resolvePageInsets } from '../src/geometry'
import { titleContentHeight } from '../src/blockMargin'

describe('tree = truth', () => {
  it('default tree has positive height', () => {
    const tree = createDefaultLayoutStructure()
    expect(measureLayoutStructure(tree)).toBeGreaterThan(400)
  })

  it('duplicate titles increase height by title row each', () => {
    const base = createDefaultLayoutStructure()
    const withDup = cloneStructure(base)
    const header = withDup.children!.find((c) => c.id === 'pageHeader')!
    insertStructureChild(header, createEmptyChild('title'))
    const rowH = titleContentHeight({ fontSize: 16 })
    expect(measureLayoutStructure(withDup) - measureLayoutStructure(base)).toBe(
      rowH,
    )
  })

  it('layout walks tree order: second title sits below first', () => {
    const tree = createDefaultLayoutStructure()
    const header = tree.children!.find((c) => c.id === 'pageHeader')!
    const titleIdx = header.children!.findIndex((c) => c.id === 'title')
    header.children!.splice(titleIdx + 1, 0, {
      id: 'title_2',
      name: '标题2',
      type: 'title',
      props: { text: '第二标题' },
    })
    const boxes = layoutStructureBoxes(tree)
    const t1 = boxes.get('title')!
    const t2 = boxes.get('title_2')!
    expect(t2.y).toBe(t1.y + t1.height)
  })

  it('reordering day meta table after vitalSection changes layout Y', () => {
    const tree = createDefaultLayoutStructure()
    const kids = tree.children!
    const dayMeta = kids.find((c) => c.id === 'dayMetaHeader')!
    const vital = kids.find((c) => c.type === 'vitalSection')!
    tree.children = kids.filter((c) => c !== dayMeta)
    const vi = tree.children!.indexOf(vital)
    tree.children!.splice(vi + 1, 0, dayMeta)

    const boxes = layoutStructureBoxes(tree)
    const dayBox = boxes.get(dayMeta.id)!
    const vitalBox = boxes.get(vital.id)!
    expect(dayBox.y).toBeGreaterThanOrEqual(vitalBox.y + vitalBox.height - 0.5)
  })

  it('allowedChildTypes does not block duplicate titles', () => {
    const header = createDefaultLayoutStructure().children!.find(
      (c) => c.id === 'pageHeader',
    )!
    insertStructureChild(header, createEmptyChild('title'))
    insertStructureChild(header, createEmptyChild('title'))
    expect(header.children!.filter((c) => c.type === 'title').length).toBe(3)
  })

  it('nested vstack height equals children sum (no double advance)', () => {
    const tree = createDefaultLayoutStructure()
    const boxes = layoutStructureBoxes(tree)
    const page = boxes.get('page')!
    const header = boxes.get('pageHeader')!
    const day = boxes.get('dayMetaHeader')!
    const vital = boxes.get('vitalSection')!
    const bottom = boxes.get('bottomTable')!
    const gap = typeof tree.props?.gap === 'number' ? tree.props.gap : 0
    const insets = resolvePageInsets(tree.props)
    const contentH =
      header.height + gap + day.height + gap + vital.height + gap + bottom.height
    expect(page.height).toBe(insets.top + contentH + insets.bottom)
    expect(day.y).toBe(header.y + header.height + gap)
    expect(bottom.y).toBe(vital.y + vital.height + gap)
  })

  it('editable fields expose gap/padding/title text', () => {
    expect(editableFieldsForType('page').map((f) => f.key)).toEqual(
      expect.arrayContaining([
        'name',
        'gap',
        'paddingY',
        'paddingX',
        'fontFamily',
      ]),
    )
    expect(editableFieldsForType('title').map((f) => f.key)).toEqual(
      expect.arrayContaining([
        'text',
        'fontSize',
        'color',
        'bold',
        'marginTop',
        'marginRight',
        'marginBottom',
        'marginLeft',
      ]),
    )
    expect(editableFieldsForType('title').map((f) => f.key)).not.toContain(
      'fontFamily',
    )
    expect(editableFieldsForType('title').map((f) => f.key)).not.toContain(
      'height',
    )
    expect(editableFieldsForType('vstack').map((f) => f.key)).toEqual(
      expect.arrayContaining([
        'name',
        'gap',
        'marginTop',
        'marginRight',
        'marginBottom',
        'marginLeft',
      ]),
    )
    expect(editableFieldsForType('vstack').map((f) => f.key)).not.toContain(
      'height',
    )
    expect(editableFieldsForType('hstack').map((f) => f.key)).not.toContain(
      'height',
    )
    expect(editableFieldsForType('labelText').map((f) => f.key)).toEqual(
      expect.arrayContaining([
        'fontSize',
        'color',
        'labelColor',
        'textColor',
        'boldLabel',
      ]),
    )
    expect(editableFieldsForType('labelText').map((f) => f.key)).not.toContain(
      'fontFamily',
    )
  })
})

describe('selection boxes shape', () => {
  it('Map holds pageHeader box', () => {
    const boxes = new Map<string, Box>()
    boxes.set('pageHeader', new Box(16, 16, 100, 70))
    expect(boxes.get('pageHeader')!.height).toBe(70)
  })
})
