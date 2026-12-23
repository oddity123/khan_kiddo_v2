import {ElMessage} from 'element-plus'
import {computed, onBeforeUnmount, onMounted, ref, type Ref} from 'vue'

import {collectReadingGrowthCard, lookupReadingSelection} from '@/api/reading'
import type {
  ReadingCollectedCard,
  ReadingLookupMode,
  ReadingLookupResponse,
  ReadingSentenceLookup,
  ReadingWordLookup,
} from '@/types/reading'
import {getErrorMessage} from '@/utils/error'
import {
  classifySelectionMode,
  cleanSelectedText,
  computePopoverPosition,
  extractContextSentence,
  normalizeCardFront,
  type FloatingPosition,
  type SelectionRectLike,
} from '@/utils/readingSelection'

export interface ActiveSelectionState {
  mode: ReadingLookupMode
  text: string
  contextSentence: string
  anchorRect: SelectionRectLike
}

function findBlockContainer(node: Node | null, root: HTMLElement): HTMLElement | null {
  let current: Node | null = node
  while (current && current !== root) {
    if (current.nodeType === Node.ELEMENT_NODE) {
      const el = current as HTMLElement
      const tag = el.tagName.toLowerCase()
      if (['p', 'blockquote', 'li', 'h2', 'h3', 'div'].includes(tag)) {
        return el
      }
    }
    current = current.parentNode
  }
  return root
}

function formatCollectedBackAndReason(lookup: ReadingLookupResponse): {back: string; reason: string} {
  if (lookup.mode === 'word' && lookup.wordResult) {
    const w: ReadingWordLookup = lookup.wordResult
    const senses = (w.senses ?? [])
      .slice(0, 2)
      .map((s) => `${s.partOfSpeech ? s.partOfSpeech + ' ' : ''}${s.meaning}`)
      .join('；')
    const back = senses || w.contextMeaning || w.word
    const parts: string[] = []
    if (w.contextMeaning) {
      parts.push(`语境：${w.contextMeaning}`)
    }
    if (w.collocations?.length) {
      const col = w.collocations
        .slice(0, 3)
        .map((c) => `${c.phrase}（${c.meaning}）`)
        .join('；')
      parts.push(`搭配：${col}`)
    }
    return {back, reason: parts.join('\n')}
  }
  if (lookup.mode === 'sentence' && lookup.sentenceResult) {
    const s: ReadingSentenceLookup = lookup.sentenceResult
    const back = s.translation || ''
    const parts: string[] = []
    if (s.phrases?.length) {
      parts.push(
        `短语：${s.phrases
          .slice(0, 3)
          .map((p) => `${p.phrase}：${p.meaning}`)
          .join('；')}`,
      )
    }
    if (s.insight) {
      parts.push(`解读：${s.insight}`)
    }
    return {back, reason: parts.join('\n')}
  }
  return {back: '', reason: ''}
}

export function useReadingSelection(options: {
  articleRef: Ref<HTMLElement | null>
  bookId: Ref<string>
  chapterTitle: Ref<string>
  collectedCards: Ref<ReadingCollectedCard[]>
}) {
  const activeSelection = ref<ActiveSelectionState | null>(null)
  const barVisible = ref(false)
  const popoverOpen = ref(false)
  const lookupLoading = ref(false)
  const lookupError = ref<string | null>(null)
  const lookupResult = ref<ReadingLookupResponse | null>(null)
  const pendingFronts = ref<Set<string>>(new Set())
  let isUnmounted = false
  const viewport = ref({
    width: typeof window !== 'undefined' ? window.innerWidth : 1280,
    height: typeof window !== 'undefined' ? window.innerHeight : 800,
  })

  let selectionTimer: number | null = null

  const barPosition = computed<FloatingPosition>(() => {
    if (!activeSelection.value) {
      return {left: 16, top: 16, placement: 'top', maxHeight: 42}
    }
    return computePopoverPosition(
      activeSelection.value.anchorRect,
      {width: 176, height: 42},
      viewport.value,
      10,
      12,
    )
  })

  const popoverPosition = computed<FloatingPosition>(() => {
    if (!activeSelection.value) {
      return {left: 16, top: 80, placement: 'bottom', maxHeight: 540}
    }
    return computePopoverPosition(
      activeSelection.value.anchorRect,
      {width: Math.min(410, viewport.value.width - 24), height: 340},
      viewport.value,
      12,
      12,
    )
  })

  const collectedFrontSet = computed(() => {
    const set = new Set<string>()
    for (const card of options.collectedCards.value) {
      const normalized = normalizeCardFront(card.front)
      if (normalized) {
        set.add(normalized)
      }
    }
    return set
  })

  const isCurrentCollected = computed(() => {
    const sel = activeSelection.value
    if (!sel) {
      return false
    }
    return collectedFrontSet.value.has(normalizeCardFront(sel.text))
  })

  const collecting = computed(() => {
    const sel = activeSelection.value
    if (!sel) {
      return false
    }
    return pendingFronts.value.has(normalizeCardFront(sel.text))
  })

  function clearAll() {
    barVisible.value = false
    popoverOpen.value = false
    lookupLoading.value = false
    lookupError.value = null
    lookupResult.value = null
    activeSelection.value = null
  }

  function closePopoverOnly() {
    popoverOpen.value = false
    lookupLoading.value = false
    lookupError.value = null
  }

  function inspectDomSelection() {
    const root = options.articleRef.value
    if (!root || typeof window === 'undefined') {
      return
    }
    const sel = window.getSelection()
    if (!sel || sel.rangeCount === 0 || sel.isCollapsed) {
      if (!popoverOpen.value) {
        barVisible.value = false
        activeSelection.value = null
      }
      return
    }

    const range = sel.getRangeAt(0)
    if (!root.contains(range.commonAncestorContainer)) {
      return
    }

    const rawText = sel.toString()
    const mode = classifySelectionMode(rawText)
    const cleaned = cleanSelectedText(rawText)
    if (!mode || !cleaned) {
      if (!popoverOpen.value) {
        barVisible.value = false
        activeSelection.value = null
      }
      return
    }

    const rect = range.getBoundingClientRect()
    if (rect.width === 0 && rect.height === 0) {
      return
    }

    const blockEl = findBlockContainer(range.startContainer, root)
    const blockText = blockEl?.textContent || cleaned
    const contextSentence =
      mode === 'word'
        ? extractContextSentence(blockText, cleaned)
        : extractContextSentence(blockText, cleaned)

    const sameSelection =
      activeSelection.value &&
      normalizeCardFront(activeSelection.value.text) === normalizeCardFront(cleaned) &&
      activeSelection.value.mode === mode

    activeSelection.value = {
      mode,
      text: cleaned,
      contextSentence,
      anchorRect: {
        left: rect.left,
        top: rect.top,
        right: rect.right,
        bottom: rect.bottom,
        width: rect.width,
        height: rect.height,
      },
    }

    if (!sameSelection) {
      popoverOpen.value = false
      lookupResult.value = null
      lookupError.value = null
    }
    barVisible.value = true
  }

  function scheduleInspectSelection() {
    if (selectionTimer !== null) {
      window.clearTimeout(selectionTimer)
    }
    selectionTimer = window.setTimeout(() => {
      inspectDomSelection()
    }, 45)
  }

  async function triggerLookup() {
    const sel = activeSelection.value
    if (!sel) {
      return
    }
    popoverOpen.value = true
    barVisible.value = false
    if (
      lookupResult.value &&
      lookupResult.value.mode === sel.mode &&
      normalizeCardFront(lookupResult.value.text) === normalizeCardFront(sel.text)
    ) {
      return
    }

    lookupLoading.value = true
    lookupError.value = null
    try {
      const {data} = await lookupReadingSelection({
        mode: sel.mode,
        text: sel.text,
        contextSentence: sel.contextSentence,
        bookId: options.bookId.value,
      })
      lookupResult.value = data
    } catch (error) {
      lookupError.value = getErrorMessage(error, '暂时无法获取解读，请稍后重试')
    } finally {
      lookupLoading.value = false
    }
  }

  function triggerCollect(source: 'bar' | 'popover' = 'popover') {
    const sel = activeSelection.value
    if (!sel) {
      return
    }
    const normalizedFront = normalizeCardFront(sel.text)
    if (!normalizedFront) {
      return
    }
    if (collectedFrontSet.value.has(normalizedFront) || pendingFronts.value.has(normalizedFront)) {
      ElMessage.info('该词句已在成长卡中')
      return
    }

    const matchedLookup =
      lookupResult.value &&
      lookupResult.value.mode === sel.mode &&
      normalizeCardFront(lookupResult.value.text) === normalizedFront
        ? lookupResult.value
        : null
    const formatted = matchedLookup ? formatCollectedBackAndReason(matchedLookup) : null

    const tempCardId = `pending:${Date.now()}:${normalizedFront}`
    const optimisticCard: ReadingCollectedCard = {
      cardId: tempCardId,
      type: sel.mode === 'word' ? 'vocab' : 'expression',
      front: sel.text,
      back: formatted?.back || '',
      reason: formatted?.reason || null,
      sourceRef: tempCardId,
    }

    options.collectedCards.value = [...options.collectedCards.value, optimisticCard]
    const nextPending = new Set(pendingFronts.value)
    nextPending.add(normalizedFront)
    pendingFronts.value = nextPending

    ElMessage.success(sel.mode === 'word' ? '已收入词汇成长卡' : '已收入表达成长卡')

    if (source === 'bar') {
      barVisible.value = false
      window.getSelection()?.removeAllRanges()
    }

    const requestPayload = {
      bookId: options.bookId.value,
      mode: sel.mode,
      front: sel.text,
      back: formatted?.back || undefined,
      reason: formatted?.reason || undefined,
      contextSentence: sel.contextSentence,
      chapterTitle: options.chapterTitle.value,
    }

    void collectReadingGrowthCard(requestPayload)
      .then(({data}) => {
        if (isUnmounted) {
          return
        }
        const withoutTemp = options.collectedCards.value.filter(
          (card) => card.cardId !== tempCardId && card.cardId !== data.cardId,
        )
        options.collectedCards.value = [...withoutTemp, data]
      })
      .catch((error) => {
        if (isUnmounted) {
          return
        }
        options.collectedCards.value = options.collectedCards.value.filter(
          (card) => card.cardId !== tempCardId,
        )
        ElMessage.error(getErrorMessage(error, '收藏失败，已撤销，请稍后重试'))
      })
      .finally(() => {
        if (isUnmounted) {
          return
        }
        const cleanedPending = new Set(pendingFronts.value)
        cleanedPending.delete(normalizedFront)
        pendingFronts.value = cleanedPending
      })
  }

  function onResize() {
    viewport.value = {
      width: window.innerWidth,
      height: window.innerHeight,
    }
  }

  function onKeydown(event: KeyboardEvent) {
    if (event.key === 'Escape') {
      clearAll()
    }
  }

  onMounted(() => {
    window.addEventListener('resize', onResize)
    window.addEventListener('keydown', onKeydown)
  })

  onBeforeUnmount(() => {
    isUnmounted = true
    if (selectionTimer !== null) {
      window.clearTimeout(selectionTimer)
    }
    window.removeEventListener('resize', onResize)
    window.removeEventListener('keydown', onKeydown)
  })

  return {
    activeSelection,
    barVisible,
    barPosition,
    popoverOpen,
    popoverPosition,
    lookupLoading,
    lookupError,
    lookupResult,
    collecting,
    isCurrentCollected,
    scheduleInspectSelection,
    triggerLookup,
    triggerCollect,
    closePopoverOnly,
    clearAll,
  }
}
