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

  /** 块：title / h / p / ul / ol / pre / note / table / kv */
  function renderBlock(block) {
    switch (block.type) {
      case 'title':
        return el('h1', null, block.text)
      case 'h':
        return el('h2', null, block.text)
      case 'h3':
        return el('h3', null, block.text)
      case 'p':
        return el('p', null, block.text)
      case 'ul': {
        const ul = el('ul')
        block.items.forEach((item) => ul.appendChild(el('li', null, item)))
        return ul
      }
      case 'ol': {
        const ol = el('ol')
        block.items.forEach((item) => ol.appendChild(el('li', null, item)))
        return ol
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
      case 'kv':
        return renderKv(block.caption, block.rows)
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
        const td = el('td', i === 0 && blockMono(klass) ? 'mono' : '')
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

  function blockMono(klass) {
    return !klass || klass.indexOf('no-mono') < 0
  }

  function renderKv(caption, rows) {
    const wrap = el('div')
    if (caption) wrap.appendChild(el('h3', null, caption))
    const table = el('table', 'kv-table')
    const tbody = el('tbody')
    rows.forEach((row) => {
      const r = el('tr')
      r.appendChild(el('td', null, row[0]))
      const td = el('td', null, row[1])
      r.appendChild(td)
      tbody.appendChild(r)
    })
    table.appendChild(tbody)
    wrap.appendChild(table)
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
