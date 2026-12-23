<script setup lang="ts">
import {Delete, MagicStick, Reading, Upload} from '@element-plus/icons-vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import {onMounted, ref} from 'vue'
import {useRouter} from 'vue-router'

import {
  deleteReadingBook,
  fetchReadingBooks,
  fetchReadingConfig,
  importSampleReadingBook,
} from '@/api/reading'
import ReadingImportDialog from '@/components/reading/ReadingImportDialog.vue'
import type {ReadingBookSummary, ReadingConfig} from '@/types/reading'
import {getErrorMessage} from '@/utils/error'

const router = useRouter()
const loading = ref(false)
const importingSample = ref(false)
const importOpen = ref(false)
const books = ref<ReadingBookSummary[]>([])
const config = ref<ReadingConfig>({
  allowedExtensions: ['epub'],
  maxFileSizeBytes: 20 * 1024 * 1024,
})

async function loadAll() {
  loading.value = true
  try {
    const [booksRes, cfgRes] = await Promise.all([
      fetchReadingBooks(),
      fetchReadingConfig().catch(() => ({data: config.value})),
    ])
    books.value = booksRes.data ?? []
    if (cfgRes.data) {
      config.value = cfgRes.data
    }
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '加载书架失败'))
  } finally {
    loading.value = false
  }
}

function overallProgressPercent(book: ReadingBookSummary): number {
  const total = Math.max(1, book.totalChapters)
  const ratio = (book.currentChapterIndex + (book.scrollProgress || 0)) / total
  return Math.min(100, Math.max(0, Math.round(ratio * 100)))
}

function openBook(bookId: string) {
  router.push(`/reading/${encodeURIComponent(bookId)}`)
}

function onBookImported(book: ReadingBookSummary) {
  books.value = [book, ...books.value.filter((b) => b.bookId !== book.bookId)]
  openBook(book.bookId)
}

async function onImportSample() {
  if (importingSample.value) {
    return
  }
  importingSample.value = true
  try {
    const {data} = await importSampleReadingBook()
    ElMessage.success('已加入精选试读文章')
    books.value = [data, ...books.value.filter((b) => b.bookId !== data.bookId)]
    openBook(data.bookId)
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '创建试读示例失败'))
  } finally {
    importingSample.value = false
  }
}

async function onDeleteBook(book: ReadingBookSummary, event: Event) {
  event.stopPropagation()
  try {
    await ElMessageBox.confirm(`确定从书架移除《${book.title}》？已收藏的成长卡会保留。`, '删除书籍', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteReadingBook(book.bookId)
    books.value = books.value.filter((b) => b.bookId !== book.bookId)
    ElMessage.success('已移除书籍')
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '删除失败'))
  }
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div class="library-page" v-loading="loading">
    <header class="library-head">
      <div class="head-copy">
        <p class="page-eyebrow">Editorial Reader</p>
        <h1 class="page-title">英文阅读</h1>
        <p class="page-desc">
          导入英文 EPUB 沉浸阅读；划词查释义、划句拆短语，并一键收入成长卡复习。
        </p>
      </div>
      <div class="head-actions">
        <button
          type="button"
          class="action-btn action-btn--ghost"
          :disabled="importingSample"
          @click="onImportSample"
        >
          <el-icon><MagicStick /></el-icon>
          {{ importingSample ? '准备中...' : '试读示例书' }}
        </button>
        <button type="button" class="action-btn action-btn--primary" @click="importOpen = true">
          <el-icon><Upload /></el-icon>
          导入 EPUB
        </button>
      </div>
    </header>

    <section v-if="books.length" class="shelf-grid">
      <article
        v-for="book in books"
        :key="book.bookId"
        class="book-card kk-glass kk-glass--panel"
        role="button"
        tabindex="0"
        @click="openBook(book.bookId)"
        @keydown.enter.prevent="openBook(book.bookId)"
      >
        <div class="book-cover" :class="`book-cover--${book.coverTheme || 'navy'}`">
          <span class="book-format">{{ (book.format || 'epub').toUpperCase() }}</span>
          <h2 class="book-cover-title">{{ book.title }}</h2>
          <p v-if="book.author" class="book-cover-author">{{ book.author }}</p>
        </div>

        <div class="book-meta">
          <div class="book-stats">
            <span>{{ book.totalChapters }} 章 · {{ book.totalWords.toLocaleString() }} 词</span>
            <span class="book-pct">{{ overallProgressPercent(book) }}%</span>
          </div>
          <div class="book-progress-track">
            <div
              class="book-progress-fill"
              :style="{width: `${Math.max(4, overallProgressPercent(book))}%`}"
            />
          </div>
          <div class="book-foot">
            <span class="book-chapter-hint">
              读至第 {{ Math.min(book.totalChapters, book.currentChapterIndex + 1) }} 章
            </span>
            <button
              type="button"
              class="book-del-btn"
              aria-label="删除书籍"
              @click="onDeleteBook(book, $event)"
            >
              <el-icon><Delete /></el-icon>
            </button>
          </div>
        </div>
      </article>
    </section>

    <section v-else-if="!loading" class="empty-shelf kk-glass kk-glass--panel">
      <div class="empty-icon">
        <el-icon :size="30"><Reading /></el-icon>
      </div>
      <h2 class="empty-title">书架还是空的</h2>
      <p class="empty-desc">
        上传一本英文 <code>.epub</code> 电子书，或先加载内置精选短篇体验划词查词与成长卡收藏。
      </p>
      <div class="empty-actions">
        <button
          type="button"
          class="action-btn action-btn--ghost"
          :disabled="importingSample"
          @click="onImportSample"
        >
          <el-icon><MagicStick /></el-icon>
          试读示例书
        </button>
        <button type="button" class="action-btn action-btn--primary" @click="importOpen = true">
          <el-icon><Upload /></el-icon>
          导入 EPUB
        </button>
      </div>
    </section>

    <ReadingImportDialog v-model="importOpen" :config="config" @imported="onBookImported" />
  </div>
</template>

<style scoped>
.library-page {
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
  font-family: var(--kk-font-body);
  color: var(--kk-color-text);
  padding-bottom: 1.5rem;
}

.library-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.head-copy {
  min-width: 0;
  flex: 1 1 18rem;
}

.page-eyebrow {
  margin: 0 0 0.2rem;
  font-family: var(--kk-font-mono);
  font-size: 0.72rem;
  letter-spacing: 0.12em;
  text-transform: uppercase;
  color: var(--kk-color-text-subtle);
}

.page-title {
  margin: 0 0 0.25rem;
  font-family: var(--kk-font-display);
  font-size: clamp(1.4rem, 2.6vw, 1.9rem);
  font-weight: 800;
  color: var(--kk-color-primary);
  line-height: 1.2;
}

.page-desc {
  margin: 0;
  max-width: 38rem;
  font-size: 0.9rem;
  color: var(--kk-color-text-muted);
  line-height: 1.55;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex-wrap: wrap;
}

.action-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.36rem;
  min-height: 2.45rem;
  padding: 0.45rem 1rem;
  border-radius: var(--kk-radius-md);
  font-family: var(--kk-font-body);
  font-size: 0.88rem;
  font-weight: 700;
  cursor: pointer;
  transition:
    transform var(--kk-duration-normal) var(--kk-ease-out),
    box-shadow var(--kk-duration-normal) var(--kk-ease-out),
    opacity var(--kk-duration-normal) ease;
}

.action-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.action-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.action-btn--primary {
  border: none;
  background: linear-gradient(135deg, var(--kk-color-primary), var(--kk-color-primary-soft));
  color: #fff;
  box-shadow: var(--kk-shadow-btn);
}

.action-btn--ghost {
  border: 1px solid var(--kk-color-border);
  background: var(--kk-glass-inner-bg);
  color: var(--kk-color-primary);
}

.shelf-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(235px, 1fr));
  gap: 1.1rem;
}

.book-card {
  display: flex;
  flex-direction: column;
  padding: 0.85rem;
  border-radius: var(--kk-radius-lg);
  cursor: pointer;
  transition:
    transform 0.25s var(--kk-ease-out),
    box-shadow 0.25s var(--kk-ease-out);
}

.book-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--kk-shadow-card-hover);
}

.book-cover {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  min-height: 9.8rem;
  padding: 1rem 0.95rem;
  border-radius: var(--kk-radius-md);
  overflow: hidden;
  color: #fff;
}

.book-cover--navy {
  background: linear-gradient(155deg, #16247a 0%, #0b1a7d 55%, #07104a 100%);
}

.book-cover--gold {
  background: linear-gradient(155deg, #7c6014 0%, #5c4a00 58%, #3c3000 100%);
}

.book-cover--sage {
  background: linear-gradient(155deg, #2d6a4f 0%, #1f4f3a 58%, #133526 100%);
}

.book-cover--slate {
  background: linear-gradient(155deg, #3d4460 0%, #242a3d 58%, #141824 100%);
}

.book-format {
  position: absolute;
  top: 0.7rem;
  right: 0.7rem;
  padding: 0.12rem 0.45rem;
  border-radius: var(--kk-radius-pill);
  background: rgba(255, 255, 255, 0.18);
  font-family: var(--kk-font-mono);
  font-size: 0.66rem;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.book-cover-title {
  margin: 0;
  font-family: var(--kk-font-display);
  font-size: 1.12rem;
  font-weight: 700;
  line-height: 1.32;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.book-cover-author {
  margin: 0.32rem 0 0;
  font-size: 0.76rem;
  opacity: 0.82;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.book-meta {
  display: flex;
  flex-direction: column;
  gap: 0.48rem;
  padding-top: 0.75rem;
}

.book-stats {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 0.76rem;
  color: var(--kk-color-text-muted);
}

.book-pct {
  font-family: var(--kk-font-mono);
  font-weight: 600;
  color: var(--kk-color-primary);
}

.book-progress-track {
  height: 4px;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-color-border);
  overflow: hidden;
}

.book-progress-fill {
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--kk-color-primary), var(--kk-color-accent));
}

.book-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.book-chapter-hint {
  font-size: 0.74rem;
  color: var(--kk-color-text-subtle);
}

.book-del-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 1.75rem;
  height: 1.75rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid transparent;
  background: transparent;
  color: var(--kk-color-text-subtle);
  cursor: pointer;
  transition: color 0.18s ease, background 0.18s ease;
}

.book-del-btn:hover {
  color: var(--kk-color-danger);
  background: var(--kk-color-danger-bg);
}

.empty-shelf {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  gap: 0.65rem;
  padding: 3.2rem 1.5rem;
}

.empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 3.8rem;
  height: 3.8rem;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-color-accent-bg);
  color: var(--kk-color-accent-text);
}

.empty-title {
  margin: 0.25rem 0 0;
  font-family: var(--kk-font-display);
  font-size: 1.25rem;
  font-weight: 700;
  color: var(--kk-color-primary);
}

.empty-desc {
  margin: 0;
  max-width: 28rem;
  font-size: 0.9rem;
  line-height: 1.6;
  color: var(--kk-color-text-muted);
}

.empty-actions {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  margin-top: 0.5rem;
  flex-wrap: wrap;
  justify-content: center;
}

@media (prefers-reduced-motion: reduce) {
  .book-card,
  .action-btn {
    transition: none;
  }
}
</style>
