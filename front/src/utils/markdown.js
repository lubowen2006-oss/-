/**
 * 轻量 Markdown 渲染器（无第三方依赖）。
 *
 * 支持 AI 回复中常见的语法：标题、表格、有序/无序列表、代码块、行内代码、
 * 粗体/斜体/删除线、链接、引用、分隔线、软换行。
 *
 * 安全约定：先对原始文本做 HTML 转义，再做行内标记替换，因此不会执行
 * AI 输出中的任意标签；链接仅允许 http(s)、站内绝对路径和锚点。
 */

const HTML_ESCAPES = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;'
}

function escapeHtml (value) {
  return String(value ?? '').replace(/[&<>"']/g, ch => HTML_ESCAPES[ch])
}

function renderInline (raw) {
  let text = escapeHtml(raw)

  const codeSpans = []
  text = text.replace(/`([^`]+)`/g, (match, code) => {
    codeSpans.push(`<code>${code}</code>`)
    return `\u0000${codeSpans.length - 1}\u0000`
  })

  text = text.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
  text = text.replace(/__([^_]+)__/g, '<strong>$1</strong>')
  text = text.replace(/~~([^~]+)~~/g, '<del>$1</del>')
  text = text.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>')

  text = text.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (match, label, url) => {
    const safeUrl = /^(https?:\/\/|\/|#)/i.test(url) ? url : '#'
    return `<a href="${safeUrl}" target="_blank" rel="noopener noreferrer">${label}</a>`
  })

  return text.replace(/\u0000(\d+)\u0000/g, (match, index) => codeSpans[Number(index)] || '')
}

function splitTableRow (line) {
  return line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map(cell => cell.trim())
}

function isTableSeparator (line) {
  if (!line || !line.includes('|')) return false
  const cells = splitTableRow(line)
  return cells.length > 0 && cells.every(cell => /^:?-{3,}:?$/.test(cell))
}

function isBlockStart (line, nextLine) {
  return /^(#{1,6}\s|```|>\s?)/.test(line) ||
    /^\s*(?:[-*+]|\d+\.)\s+/.test(line) ||
    /^\s*([-*_])\1{2,}\s*$/.test(line) ||
    (line.includes('|') && isTableSeparator(nextLine || ''))
}

/**
 * 把 Markdown 文本渲染为安全 HTML 字符串。
 * @param {string} source 原始 Markdown
 * @returns {string} 可直接用于 v-html 的 HTML
 */
export function renderMarkdown (source) {
  const lines = String(source ?? '').replace(/\r\n?/g, '\n').split('\n')
  const blocks = []
  let index = 0

  while (index < lines.length) {
    const line = lines[index]

    // 围栏代码块
    if (/^```/.test(line)) {
      const lang = line.slice(3).trim()
      const buffer = []
      index++
      while (index < lines.length && !/^```/.test(lines[index])) {
        buffer.push(lines[index])
        index++
      }
      index++
      const langClass = lang ? ` class="lang-${escapeHtml(lang)}"` : ''
      blocks.push(`<pre><code${langClass}>${escapeHtml(buffer.join('\n'))}</code></pre>`)
      continue
    }

    if (!line.trim()) {
      index++
      continue
    }

    const heading = line.match(/^(#{1,6})\s+(.*)$/)
    if (heading) {
      const level = heading[1].length
      blocks.push(`<h${level}>${renderInline(heading[2])}</h${level}>`)
      index++
      continue
    }

    if (/^\s*([-*_])\1{2,}\s*$/.test(line)) {
      blocks.push('<hr>')
      index++
      continue
    }

    // 表格
    if (line.includes('|') && isTableSeparator(lines[index + 1] || '')) {
      const header = splitTableRow(line)
      index += 2
      const rows = []
      while (index < lines.length && lines[index].trim() && lines[index].includes('|')) {
        rows.push(splitTableRow(lines[index]))
        index++
      }
      const thead = `<thead><tr>${header.map(cell => `<th>${renderInline(cell)}</th>`).join('')}</tr></thead>`
      const tbody = `<tbody>${rows.map(row =>
        `<tr>${header.map((_, cellIndex) => `<td>${renderInline(row[cellIndex] ?? '')}</td>`).join('')}</tr>`
      ).join('')}</tbody>`
      blocks.push(`<table>${thead}${tbody}</table>`)
      continue
    }

    // 引用
    if (/^>\s?/.test(line)) {
      const buffer = []
      while (index < lines.length && /^>\s?/.test(lines[index])) {
        buffer.push(lines[index].replace(/^>\s?/, ''))
        index++
      }
      blocks.push(`<blockquote>${renderInline(buffer.join(' '))}</blockquote>`)
      continue
    }

    // 列表
    if (/^\s*(?:[-*+]|\d+\.)\s+/.test(line)) {
      const ordered = /^\s*\d+\.\s+/.test(line)
      const items = []
      while (index < lines.length && /^\s*(?:[-*+]|\d+\.)\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\s*(?:[-*+]|\d+\.)\s+/, ''))
        index++
      }
      const tag = ordered ? 'ol' : 'ul'
      blocks.push(`<${tag}>${items.map(item => `<li>${renderInline(item)}</li>`).join('')}</${tag}>`)
      continue
    }

    // 段落：连续非块级行合并，软换行保留为 <br>
    const paragraph = []
    while (
      index < lines.length &&
      lines[index].trim() &&
      !isBlockStart(lines[index], lines[index + 1])
    ) {
      paragraph.push(lines[index])
      index++
    }
    if (!paragraph.length) {
      paragraph.push(lines[index])
      index++
    }
    blocks.push(`<p>${paragraph.map(renderInline).join('<br>')}</p>`)
  }

  return blocks.join('\n')
}
