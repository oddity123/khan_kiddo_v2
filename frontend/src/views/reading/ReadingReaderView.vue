<script setup lang="ts">
import {ArrowLeft, ArrowRight} from '@element-plus/icons-vue'
import DOMPurify from 'dompurify'
import {ElMessage} from 'element-plus'
import {computed, nextTick, onBeforeUnmount, onMounted, ref, watch} from 'vue'
import {useRoute, useRouter} from 'vue-router'

import {
  fetchReadingBookDetail,
  fetchReadingChapter,
  updateReadingProgress,
} from '@/api/reading'
import ReadingLookupPopover from '@/components/reading/ReadingLookupPopover.vue'
import ReadingSelectionBar from '@/components/reading/ReadingSelectionBar.vue'
import ReadingSettingsPopover from '@/components/reading/ReadingSettingsPopover.vue'
import ReadingTocDrawer from '@/components/reading/ReadingTocDrawer.vue'
import ReadingToolbar from '@/components/reading/ReadingToolbar.vue'
import {useReadingSelection} from '@/composables/useReadingSelection'
import {useReadingSettings} from '@/composables/useReadingSettings'
import type {
  ReadingBookSummary,
  ReadingChapterContent,
  ReadingChapterToc,
  ReadingCollectedCard,
} from '@/types/reading'
import {getErrorMessage} from '@/utils/error'
import {applyCollectedMarksToHtml} from '@/utils/readingSelection'

const route = useRoute()
const router = useRouter()

const bookId = computed(() => String(route.params.bookId || ''))
const loadingBook = ref(true)
const loadingChapter = ref(false)
const book = ref<ReadingBookSummary | null>(null)
const chapters = ref<ReadingChapterToc[]>([])
const currentChapter = ref<ReadingChapterContent | null>(null)
const collectedCards = ref<ReadingCollectedCard[]>([])

const tocOpen = ref(false)
const settingsOpen = ref(false)
const toolbarHidden = ref(false)
const scrollRatio = ref(0)

const scrollContainerRef = ref<HTMLElement | null>(null)
const articleRef = ref<HTMLElement | null>(null)

const {
  settings,
  contentStyle,
  canDecreaseFont,
  canIncreaseFont,
  setTheme,
  setFontFamily,
  stepFontSize,
  setLineHeight,
  setMaxWidth,
} = useReadingSettings()

const currentChapterTitle = computed(() => currentChapter.value?.title ?? '')

const {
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
} = useReadingSelection({
  articleRef,
  bookId,
  chapterTitle: currentChapterTitle,
  collectedCards,
})

const renderedChapterHtml = computed(() => {
  const raw = currentChapter.value?.contentHtml || ''
  if (!raw) {
    return ''
  }
  const clean = DOMPurify.sanitize(raw, {
    ALLOWED_TAGS: ['h2', 'h3', 'p', 'blockquote', 'ul', 'ol', 'li', 'hr', 'em', 'strong', 'br'],
    ALLOWED_ATTR: [],
  })
  const fronts = collectedCards.value.map((c) => c.front).filter(Boolean)
  return applyCollectedMarksToHtml(clean, fronts)
})

const overallRatio = computed(() => {
  const total = Math.max(1, chapters.value.length || book.value?.totalChapters || 1)
  const idx = currentChapter.value?.chapterIndex ?? book.value?.currentChapterIndex ?? 0
  return (idx + scrollRatio.value) / total
})

const hasPrevChapter = computed(() => (currentChapter.value?.chapterIndex ?? 0) > 0)
const hasNextChapter = computed(() => {
  const idx = currentChapter.value?.chapterIndex ?? 0
  const total = book.value?.totalChapters ?? chapters.value.length
  return idx + 1 < total
})

let lastScrollTop = 0
let progressTimer: number | null = null

async function saveProgressNow() {
  if (!book.value || !currentChapter.value) {
    return
  }
  try {
    await updateReadingProgress(
      book.value.bookId,
      currentChapter.value.chapterIndex,
      Number(scrollRatio.value.toFixed(4)),
    )
  } catch {
    // 静默忽略后台进度保存瞬时失败
  }
}

function scheduleSaveProgress() {
  if (progressTimer !== null) {
    window.clearTimeout(progressTimer)
  }
  progressTimer = window.setTimeout(() => {
    void saveProgressNow()
  }, 900)
}

function onReaderScroll() {
  const el = scrollContainerRef.value
  if (!el) {
    return
  }
  const maxScroll = Math.max(0, el.scrollHeight - el.clientHeight)
  scrollRatio.value = maxScroll > 0 ? Math.min(1, Math.max(0, el.scrollTop / maxScroll)) : 1

  const delta = el.scrollTop - lastScrollTop
  if (el.scrollTop < 60) {
    toolbarHidden.value = false
  } else if (delta > 14 && el.scrollTop > 100 && !settingsOpen.value) {
    toolbarHidden.value = true
  } else if (delta < -10) {
    toolbarHidden.value = false
  }
  lastScrollTop = el.scrollTop

  if (barVisible.value && !popoverOpen.value) {
    barVisible.value = false
  }
  scheduleSaveProgress()
}

async function loadChapter(chapterIndex: number, restoreScroll = 0) {
  if (!bookId.value) {
    return
  }
  loadingChapter.value = true
  clearAll()
  try {
    const {data} = await fetchReadingChapter(bookId.value, chapterIndex)
    currentChapter.value = data
    if (book.value) {
      book.value.currentChapterIndex = chapterIndex
    }
    await nextTick()
    const el = scrollContainerRef.value
    if (el) {
      const maxScroll = Math.max(0, el.scrollHeight - el.clientHeight)
      el.scrollTop = restoreScroll > 0 ? Math.round(maxScroll * restoreScroll) : 0
      lastScrollTop = el.scrollTop
      scrollRatio.value = maxScroll > 0 ? el.scrollTop / maxScroll : 0
    }
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '加载章节失败'))
  } finally {
    loadingChapter.value = false
  }
}

async function selectChapter(chapterIndex: number) {
  if (chapterIndex === currentChapter.value?.chapterIndex) {
    return
  }
  await loadChapter(chapterIndex, 0)
  toolbarHidden.value = false
  void saveProgressNow()
}

async function loadBook() {
  if (!bookId.value) {
    router.replace('/reading')
    return
  }
  loadingBook.value = true
  try {
    const {data} = await fetchReadingBookDetail(bookId.value)
    book.value = data.book
    chapters.value = data.chapters ?? []
    collectedCards.value = data.collectedCards ?? []
    await loadChapter(data.book.currentChapterIndex || 0, data.book.scrollProgress || 0)
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '未找到该书籍'))
    router.replace('/reading')
  } finally {
    loadingBook.value = false
  }
}

function onSurfaceClick() {
  if (settingsOpen.value) {
    settingsOpen.value = false
  }
}

watch(bookId, () => {
  void loadBook()
})

onMounted(() => {
  void loadBook()
})

onBeforeUnmount(() => {
  if (progressTimer !== null) {
    window.clearTimeout(progressTimer)
  }
  void saveProgressNow()
})
</script>

<template>
  <div
    class="reader-shell"
    :data-reader-theme="settings.theme"
    v-loading="loadingBook"
    @click="onSurfaceClick"
  >
    <div class="toolbar-reveal-zone" @mouseenter="toolbarHidden = false" />

    <ReadingToolbar
      :book-title="book?.title || '英文阅读'"
      :chapter-title="currentChapterTitle"
      :progress-ratio="overallRatio"
      :hidden="toolbarHidden"
      :settings-open="settingsOpen"
      :collected-count="collectedCards.length"
      @back="router.push('/reading')"
      @toggle-toc="tocOpen = true"
      @toggle-settings="settingsOpen = !settingsOpen"
    />

    <ReadingSettingsPopover
      :open="settingsOpen"
      :settings="settings"
      :can-decrease-font="canDecreaseFont"
      :can-increase-font="canIncreaseFont"
      @set-theme="setTheme"
      @set-font-family="setFontFamily"
      @step-font-size="stepFontSize"
      @set-line-height="setLineHeight"
      @set-max-width="setMaxWidth"
    />

    <div
      ref="scrollContainerRef"
      class="reader-scroll"
      @scroll.passive="onReaderScroll"
    >
      <Transition name="chapter-fade" mode="out-in">
        <article
          v-if="currentChapter"
          :key="currentChapter.chapterIndex"
          ref="articleRef"
          class="reader-article"
          :style="contentStyle"
          v-loading="loadingChapter"
          @mouseup="scheduleInspectSelection"
          @dblclick="scheduleInspectSelection"
          @touchend="scheduleInspectSelection"
        >
          <header class="chapter-head">
            <span class="chapter-index">
              Chapter {{ currentChapter.chapterIndex + 1 }} / {{ currentChapter.totalChapters }}
            </span>
            <span class="chapter-words">{{ currentChapter.wordCount }} words</span>
          </header>

          <div class="reader-prose" v-html="renderedChapterHtml" />

          <nav class="chapter-nav" aria-label="章节切换">
            <button
              type="button"
              class="chap-nav-btn"
              :disabled="!hasPrevChapter"
              @click="selectChapter(currentChapter.chapterIndex - 1)"
            >
              <el-icon><ArrowLeft /></el-icon>
              上一章
            </button>
            <span class="chap-nav-pct">{{ Math.round(scrollRatio * 100) }}%</span>
            <button
              type="button"
              class="chap-nav-btn chap-nav-btn--next"
              :disabled="!hasNextChapter"
              @click="selectChapter(currentChapter.chapterIndex + 1)"
            >
              下一章
              <el-icon><ArrowRight /></el-icon>
            </button>
          </nav>
        </article>
      </Transition>
    </div>

    <ReadingTocDrawer
      v-model="tocOpen"
      :book-title="book?.title || ''"
      :chapters="chapters"
      :current-chapter-index="currentChapter?.chapterIndex ?? 0"
      @select="selectChapter"
    />

    <ReadingSelectionBar
      :visible="barVisible"
      :mode="activeSelection?.mode ?? null"
      :position="barPosition"
      :collected="isCurrentCollected"
      :collecting="collecting"
      @lookup="triggerLookup"
      @collect="triggerCollect('bar')"
    />

    <ReadingLookupPopover
      :open="popoverOpen"
      :mode="activeSelection?.mode ?? null"
      :selected-text="activeSelection?.text ?? ''"
      :loading="lookupLoading"
      :error="lookupError"
      :result="lookupResult"
      :anchor-rect="activeSelection?.anchorRect ?? null"
      :position="popoverPosition"
      :collected="isCurrentCollected"
      :collecting="collecting"
      @close="closePopoverOnly"
      @retry="triggerLookup"
      @collect="triggerCollect('popover')"
    />
  </div>
</template>

<style scoped>
.reader-shell {
  --reader-bg: #faf9f6;
  --reader-ink: #1e2230;
  --reader-ink-muted: #5a6175;
  --reader-border: rgba(30, 34, 48, 0.1);
  --reader-hover-bg: rgba(30, 34, 48, 0.06);
  --reader-pill-bg: #f3ecd4;
  --reader-pill-ink: #5c4a00;
  --reader-mark-bg: rgba(184, 148, 31, 0.16);
  --reader-mark-border: rgba(184, 148, 31, 0.72);
  --reader-quote-border: rgba(11, 26, 125, 0.28);

  position: fixed;
  inset: 0;
  z-index: 5;
  padding-top: var(--kk-navbar-offset);
  padding-bottom: var(--kk-tabbar-height);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--reader-bg);
  color: var(--reader-ink);
  transition:
    background-color 0.32s var(--kk-ease-out),
    color 0.32s var(--kk-ease-out);
}

.reader-shell[data-reader-theme='parchment'] {
  --reader-bg: #f4ecd8;
  --reader-ink: #3e3224;
  --reader-ink-muted: #766450;
  --reader-border: rgba(62, 50, 36, 0.12);
  --reader-hover-bg: rgba(62, 50, 36, 0.07);
  --reader-pill-bg: rgba(154, 118, 12, 0.16);
  --reader-pill-ink: #5c4308;
  --reader-mark-bg: rgba(184, 148, 31, 0.22);
  --reader-mark-border: rgba(154, 118, 12, 0.78);
  --reader-quote-border: rgba(138, 102, 40, 0.35);
}

.reader-shell[data-reader-theme='sage'] {
  --reader-bg: #eaf1ec;
  --reader-ink: #223029;
  --reader-ink-muted: #556b60;
  --reader-border: rgba(34, 48, 41, 0.11);
  --reader-hover-bg: rgba(34, 48, 41, 0.07);
  --reader-pill-bg: rgba(45, 106, 79, 0.14);
  --reader-pill-ink: #1f4f3a;
  --reader-mark-bg: rgba(184, 148, 31, 0.2);
  --reader-mark-border: rgba(164, 128, 20, 0.75);
  --reader-quote-border: rgba(45, 106, 79, 0.36);
}

.reader-shell[data-reader-theme='midnight'] {
  --reader-bg: #141923;
  --reader-ink: #d6dce8;
  --reader-ink-muted: #8b96ad;
  --reader-border: rgba(214, 220, 232, 0.12);
  --reader-hover-bg: rgba(214, 220, 232, 0.09);
  --reader-pill-bg: rgba(212, 188, 106, 0.18);
  --reader-pill-ink: #e5d28f;
  --reader-mark-bg: rgba(212, 188, 106, 0.2);
  --reader-mark-border: rgba(212, 188, 106, 0.78);
  --reader-quote-border: rgba(212, 188, 106, 0.42);
}

.toolbar-reveal-zone {
  position: absolute;
  top: var(--kk-navbar-offset);
  left: 0;
  right: 0;
  height: 18px;
  z-index: 15;
}

.reader-scroll {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  scroll-behavior: smooth;
  padding: 1.5rem 1.5rem 3.5rem;
}

.reader-article {
  width: 100%;
  max-width: var(--reader-max-width, 68ch);
  margin: 0 auto;
  font-family: var(--reader-font-family, var(--kk-font-display));
  font-size: var(--reader-font-size, 18px);
  line-height: var(--reader-line-height, 1.85);
  color: var(--reader-ink);
  transition:
    max-width 0.25s var(--kk-ease-out),
    font-size 0.2s var(--kk-ease-out),
    line-height 0.2s var(--kk-ease-out);
}

.chapter-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding-bottom: 0.85rem;
  margin-bottom: 1.65rem;
  border-bottom: 1px solid var(--reader-border);
  font-family: var(--kk-font-mono);
  font-size: 0.75rem;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--reader-ink-muted);
}

.reader-prose :deep(h2) {
  margin: 0 0 1.4rem;
  font-family: var(--kk-font-display);
  font-size: 1.55em;
  font-weight: 700;
  line-height: 1.3;
  color: var(--reader-ink);
}

.reader-prose :deep(h3) {
  margin: 1.8rem 0 0.9rem;
  font-family: var(--kk-font-display);
  font-size: 1.22em;
  font-weight: 700;
  line-height: 1.35;
  color: var(--reader-ink);
}

.reader-prose :deep(p) {
  margin: 0 0 1.15em;
  text-align: left;
  overflow-wrap: break-word;
}

.reader-prose :deep(blockquote) {
  margin: 1.5em 0;
  padding: 0.35em 0 0.35em 1.15em;
  border-left: 3px solid var(--reader-quote-border);
  color: var(--reader-ink-muted);
  font-style: italic;
}

.reader-prose :deep(ul),
.reader-prose :deep(ol) {
  margin: 0 0 1.2em;
  padding-left: 1.4em;
}

.reader-prose :deep(li) {
  margin-bottom: 0.45em;
}

.reader-prose :deep(hr) {
  border: none;
  height: 1px;
  margin: 2em auto;
  width: 40%;
  background: var(--reader-border);
}

.reader-prose :deep(mark.kk-read-mark) {
  background: var(--reader-mark-bg);
  color: inherit;
  border-bottom: 1.5px solid var(--reader-mark-border);
  border-radius: 3px;
  padding: 0 2px;
  transition: background-color 0.25s ease;
}

.chapter-nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin-top: 2.8rem;
  padding-top: 1.35rem;
  border-top: 1px solid var(--reader-border);
}

.chap-nav-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.5rem 0.95rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid var(--reader-border);
  background: transparent;
  color: var(--reader-ink);
  font-family: var(--kk-font-body);
  font-size: 0.85rem;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.18s var(--kk-ease-out), opacity 0.18s ease, border-color 0.18s ease;
}

.chap-nav-btn:hover:not(:disabled) {
  transform: translateY(-1px);
  border-color: var(--kk-color-accent);
}

.chap-nav-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.chap-nav-pct {
  font-family: var(--kk-font-mono);
  font-size: 0.78rem;
  color: var(--reader-ink-muted);
}

.chapter-fade-enter-active,
.chapter-fade-leave-active {
  transition: opacity 0.24s var(--kk-ease-out), transform 0.24s var(--kk-ease-out);
}
.chapter-fade-enter-from {
  opacity: 0;
  transform: translateY(10px);
}
.chapter-fade-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

@media (max-width: 720px) {
  .reader-scroll {
    padding: 1.1rem 1rem 2.5rem;
  }
}

@media (prefers-reduced-motion: reduce) {
  .reader-shell,
  .reader-article,
  .chapter-fade-enter-active,
  .chapter-fade-leave-active,
  .chap-nav-btn {
    transition: none;
  }
  .reader-scroll {
    scroll-behavior: auto;
  }
}
</style>
