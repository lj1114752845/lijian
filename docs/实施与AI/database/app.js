/* 树形导航 + 内容渲染（依赖 data.js 的 DOC 全局数据） */
(function () {
  'use strict'

  const treeEl = document.getElementById('tree')
  const contentEl = document.getElementById('content')

  function el(tag, className, text) {
    const node = document.createElement(tag)
    if (className) node.className = className
    if (text !== undefined) node.textContent = text
    return node
  }

  /** 块：h / p / ul / pre / note / table / tableDef */
  function renderBlock(block) {
    switch (block.type) {
      case 'h':
        return el('h2', null, block.text)
      case 'p':
        return el('p', null, block.text)
      case 'ul': {
        const ul = el('ul')
        block.items.forEach((item) => ul.appendChild(el('li', null, item)))
        return ul
      }
      case 'pre': {
        const pre = el('pre', 'diagram')
        pre.textContent = block.text
        return pre
      }
      case 'note': {
        const note = el('div', 'note')
        note.textContent = block.text
        return note
      }
      case 'table':
        return renderTable(block.caption, block.head, block.rows, block.klass)
      case 'tableDef':
        return renderTableDef(block)
      default:
        return el('p', null, '未知内容块: ' + block.type)
    }
  }

  function renderTable(caption, head, rows, klass) {
    const wrap = el('div')
    if (caption) wrap.appendChild(el('h3', null, caption))
    const table = el('table', klass || '')
    const thead = el('thead')
    const tr = el('tr')
    head.forEach((h) => tr.appendChild(el('th', null, h)))
    thead.appendChild(tr)
    table.appendChild(thead)
    const tbody = el('tbody')
    rows.forEach((row) => {
      const r = el('tr')
      row.forEach((cell, i) => {
        const td = el('td', i === 0 ? 'mono' : '')
        if (cell === null || cell === undefined || cell === '') {
          td.textContent = '—'
          td.classList.add('muted')
        } else {
          td.textContent = cell
        }
        r.appendChild(td)
      })
      tbody.appendChild(r)
    })
    table.appendChild(tbody)
    wrap.appendChild(table)
    return wrap
  }

  /** 点表：用途 + 约束摘要 + 字段表格 */
  function renderTableDef(def) {
    const wrap = el('div')
    wrap.appendChild(el('h1', null, def.name))
    wrap.appendChild(el('div', 'meta-line', def.comment || ''))

    if (def.use) {
      wrap.appendChild(el('p', 'lead', def.use))
    }

    const bits = []
    if (def.pk && def.pk.length) bits.push('PK ' + def.pk.join(', '))
    if (def.uk && def.uk.length) bits.push('UK ' + def.uk.join(' · '))
    if (def.fk && def.fk.length) bits.push('FK ' + def.fk.length + ' 项')
    if (def.idx && def.idx.length) bits.push('IDX ' + def.idx.length + ' 项')
    if (bits.length) {
      wrap.appendChild(el('div', 'meta-line', bits.join('  |  ')))
    }

    const table = el('table', 'fields-table')
    const thead = el('thead')
    const tr = el('tr')
    ;['字段', '类型', '可空', '默认', '说明'].forEach((h) => tr.appendChild(el('th', null, h)))
    thead.appendChild(tr)
    table.appendChild(thead)
    const tbody = el('tbody')
    ;(def.fields || []).forEach((f) => {
      const r = el('tr')
      r.appendChild(el('td', 'mono field-name', f.name))
      r.appendChild(el('td', 'mono', f.type))
      r.appendChild(el('td', null, f.nullable ? '是' : '否'))
      r.appendChild(el('td', f.def ? 'mono' : 'muted', f.def || '—'))
      r.appendChild(el('td', null, f.comment || ''))
      tbody.appendChild(r)
    })
    table.appendChild(tbody)
    wrap.appendChild(table)

    if (def.fk && def.fk.length) {
      wrap.appendChild(el('h2', null, '外键'))
      const ul = el('ul')
      def.fk.forEach((x) => ul.appendChild(el('li', 'mono', x)))
      wrap.appendChild(ul)
    }

    if (def.notes && def.notes.length) {
      wrap.appendChild(el('h2', null, '设计要点'))
      const ul = el('ul')
      def.notes.forEach((n) => ul.appendChild(el('li', null, n)))
      wrap.appendChild(ul)
    }
    return wrap
  }

  function renderNode(node) {
    const inner = el('div', 'content-inner')
    if (node.blocks) {
      node.blocks.forEach((block) => inner.appendChild(renderBlock(block)))
    } else {
      inner.appendChild(el('p', null, '暂无内容'))
    }
    contentEl.replaceChildren(inner)
    contentEl.scrollTop = 0
  }

  const rowById = new Map()
  const ulById = new Map()

  function nodeClass(node) {
    if (node.kind === 'table') return 'node table leaf'
    if (node.children) return 'node group'
    return 'node leaf'
  }

  function buildTree(nodes) {
    const ul = el('ul')
    nodes.forEach((node) => {
      const li = el('li')
      const row = el('div', nodeClass(node))
      const hasKids = !!(node.children && node.children.length)
      const caret = el('span', 'caret' + (hasKids ? '' : ' leaf'), hasKids ? '▸' : '·')
      const label = el('span', 'label', node.label)
      row.appendChild(caret)
      row.appendChild(label)
      li.appendChild(row)
      rowById.set(node.id, row)

      if (hasKids) {
        const childUl = buildTree(node.children)
        childUl.classList.add('children')
        li.appendChild(childUl)
        if (node.open) childUl.classList.add('open')
        ulById.set(node.id, childUl)

        caret.addEventListener('click', (e) => {
          e.stopPropagation()
          childUl.classList.toggle('open')
          caret.textContent = childUl.classList.contains('open') ? '▾' : '▸'
        })
        row.addEventListener('click', () => {
          if (!childUl.classList.contains('open')) {
            childUl.classList.add('open')
            caret.textContent = '▾'
          }
          select(node)
        })
      } else {
        row.addEventListener('click', () => select(node))
      }

      ul.appendChild(li)
    })
    return ul
  }

  let activeRow = null

  function select(node) {
    const row = rowById.get(node.id)
    if (!row) return
    if (activeRow) activeRow.classList.remove('active')
    row.classList.add('active')
    activeRow = row
    renderNode(node)
    location.hash = node.id
  }

  function findPath(nodes, id) {
    for (const node of nodes) {
      if (node.id === id) return [node]
      if (node.children) {
        const sub = findPath(node.children, id)
        if (sub) return [node].concat(sub)
      }
    }
    return null
  }

  treeEl.appendChild(buildTree(DOC.nodes))

  const hashId = decodeURIComponent(location.hash.slice(1))
  const path = hashId ? findPath(DOC.nodes, hashId) : null
  if (path) {
    path.slice(0, -1).forEach((node) => {
      const childUl = ulById.get(node.id)
      const caret = rowById.get(node.id)?.querySelector('.caret')
      if (childUl) childUl.classList.add('open')
      if (caret && !caret.classList.contains('leaf')) caret.textContent = '▾'
    })
    select(path[path.length - 1])
  } else {
    select(DOC.nodes[0])
  }
})()
