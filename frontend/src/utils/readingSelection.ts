import type {ReadingLookupMode} from '../types/reading.ts'

export interface SelectionRectLike {
  left: number
  top: number
  right: number
  bottom: number
  width: number
  height: number
}

export interface ViewportSize {
  width: number
  height: number
}

export interface FloatingBoxSize {
  width: number
  height: number
}

export interface FloatingPosition {
  left: number
  top: number
  placement: 'top' | 'bottom'
  maxHeight: number
}

const SINGLE_WORD_PATTERN = /^[A-Za-z]+(?:['’-][A-Za-z]+)*$/
const ABBREVIATIONS = new Set([
  'mr.',
  'mrs.',
  'ms.',
  'dr.',
  'prof.',
  'sr.',
  'jr.',
  'st.',
  'vs.',
  'etc.',
  'e.g.',
  'i.e.',
  'u.s.',
  'u.k.',
])

export function cleanSelectedText(rawText: string): string {
  if (!rawText) {
    return ''
  }
  const collapsed = rawText.replace(/\s+/g, ' ').trim()
  if (!collapsed) {
    return ''
  }
  // 单字词或短语首尾去掉常见标点，但保留句子结尾标点（若含空格则是多词）
  if (!/\s/.test(collapsed)) {
    return collapsed.replace(/^[^A-Za-z0-9]+|[^A-Za-z0-9]+$/g, '')
  }
  return collapsed.replace(/^[\s"'“‘(\[]+|[\s"'”’)\]]+$/g, '')
}

/**
 * 选区分类：1 个英文单词走 word，≥2 个词（含短语和整句）统一归入 sentence。
 */
export function classifySelectionMode(rawText: string, maxChars = 800): ReadingLookupMode | null {
  const cleaned = cleanSelectedText(rawText)
  if (!cleaned || cleaned.length > maxChars) {
    return null
  }
  if (!/[A-Za-z]/.test(cleaned)) {
    return null
  }
  if (!/\s/.test(cleaned) && SINGLE_WORD_PATTERN.test(cleaned)) {
    return 'word'
  }
  return 'sentence'
}

function isSentenceBoundary(text: string, punctuationIndex: number): boolean {
  const ch = text[punctuationIndex]
  if (ch === '!' || ch === '?') {
    return true
  }
  if (ch !== '.') {
    return false
  }
  // 省略号或小数点不截断
  if (text[punctuationIndex + 1] === '.' || /\d/.test(text[punctuationIndex + 1] ?? '')) {
    return false
  }
  const sliceBefore = text.slice(Math.max(0, punctuationIndex - 10), punctuationIndex + 1).toLowerCase()
  const lastWordMatch = sliceBefore.match(/([a-z.]+)$/)
  if (lastWordMatch && ABBREVIATIONS.has(lastWordMatch[1])) {
    return false
  }
  const nextChar = text[punctuationIndex + 1]
  return !nextChar || /[\s"'”’)\]]/.test(nextChar)
}

/**
 * 从段落纯文本中提取包含选中词句的完整上下文英文句子。
 */
export function extractContextSentence(
  blockText: string,
  selectedText: string,
  approxOffset?: number,
): string {
  const normalizedBlock = (blockText || '').replace(/\s+/g, ' ').trim()
  const cleanedSelection = cleanSelectedText(selectedText)
  if (!normalizedBlock) {
    return cleanedSelection
  }
  if (!cleanedSelection) {
    return normalizedBlock
  }

  let matchIndex = -1
  if (typeof approxOffset === 'number' && approxOffset >= 0) {
    const windowStart = Math.max(0, approxOffset - 40)
    const idx = normalizedBlock.toLowerCase().indexOf(cleanedSelection.toLowerCase(), windowStart)
    if (idx >= 0) {
      matchIndex = idx
    }
  }
  if (matchIndex < 0) {
    matchIndex = normalizedBlock.toLowerCase().indexOf(cleanedSelection.toLowerCase())
  }
  if (matchIndex < 0) {
    return normalizedBlock.length > 500 ? normalizedBlock.slice(0, 500) : normalizedBlock
  }

  let start = 0
  for (let i = matchIndex - 1; i >= 0; i--) {
    if (isSentenceBoundary(normalizedBlock, i)) {
      start = i + 1
      break
    }
  }

  const endSearchFrom = matchIndex + cleanedSelection.length - 1
  let end = normalizedBlock.length
  for (let i = Math.max(0, endSearchFrom); i < normalizedBlock.length; i++) {
    if (isSentenceBoundary(normalizedBlock, i)) {
      end = i + 1
      // 包含紧随句号的右引号
      while (end < normalizedBlock.length && /["'”’)\]]/.test(normalizedBlock[end])) {
        end++
      }
      break
    }
  }

  const extracted = normalizedBlock.slice(start, end).trim()
  return extracted || normalizedBlock
}

export function computePopoverPosition(
  anchorRect: SelectionRectLike,
  box: FloatingBoxSize,
  viewport: ViewportSize,
  gap = 12,
  margin = 16,
): FloatingPosition {
  const maxAllowedHeight = Math.max(200, Math.min(540, viewport.height - margin * 2))
  const effectiveHeight = Math.min(box.height, maxAllowedHeight)

  const centerX = anchorRect.left + anchorRect.width / 2
  const maxLeft = Math.max(margin, viewport.width - box.width - margin)
  const left = Math.min(maxLeft, Math.max(margin, centerX - box.width / 2))

  const spaceAbove = anchorRect.top - margin
  const spaceBelow = viewport.height - anchorRect.bottom - margin

  let placement: 'top' | 'bottom' = 'top'
  if (spaceAbove >= effectiveHeight + gap) {
    placement = 'top'
  } else if (spaceBelow >= effectiveHeight + gap) {
    placement = 'bottom'
  } else {
    placement = spaceAbove > spaceBelow ? 'top' : 'bottom'
  }

  let top =
    placement === 'top'
      ? anchorRect.top - effectiveHeight - gap
      : anchorRect.bottom + gap
  const maxTop = Math.max(margin, viewport.height - effectiveHeight - margin)
  top = Math.min(maxTop, Math.max(margin, top))

  const maxHeight = Math.max(200, Math.min(maxAllowedHeight, viewport.height - top - margin))

  return {
    left: Math.round(left),
    top: Math.round(top),
    placement,
    maxHeight: Math.round(maxHeight),
  }
}

export function normalizeCardFront(text: string): string {
  const cleaned = cleanSelectedText(text)
  if (!cleaned) {
    return ''
  }
  return cleaned.toLowerCase().replace(/\s+/g, ' ')
}

function escapeRegExp(str: string): string {
  return str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/**
 * 对已安全净化的 HTML 文本片段包裹已收藏词句的暖金标记，仅替换标签外的文本段，绝不破坏 HTML 标签与属性。
 */
export function applyCollectedMarksToHtml(sanitizedHtml: string, collectedFronts: string[]): string {
  if (!sanitizedHtml || !collectedFronts.length) {
    return sanitizedHtml
  }
  const uniqueTargets = Array.from(
    new Set(
      collectedFronts
        .map((item) => cleanSelectedText(item))
        .filter((item) => item.length >= 2),
    ),
  ).sort((a, b) => b.length - a.length)

  if (!uniqueTargets.length) {
    return sanitizedHtml
  }

  const patternParts = uniqueTargets.map((target) => {
    const escaped = escapeRegExp(target).replace(/\s+/g, '\\s+')
    return SINGLE_WORD_PATTERN.test(target) ? `\\b${escaped}\\b` : escaped
  })
  const regex = new RegExp(`(${patternParts.join('|')})`, 'gi')

  // 分离 HTML 标签与纯文本节点，避免误伤标签或实体
  const segments = sanitizedHtml.split(/(<[^>]+>)/g)
  return segments
    .map((segment) => {
      if (!segment || segment.startsWith('<')) {
        return segment
      }
      return segment.replace(regex, '<mark class="kk-read-mark">$1</mark>')
    })
    .join('')
}
