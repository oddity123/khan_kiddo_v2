<script setup lang="ts">
import {Check, Close, CollectionTag, Refresh} from '@element-plus/icons-vue'
import {computed, nextTick, onBeforeUnmount, onMounted, ref, watch} from 'vue'

import type {ReadingLookupMode, ReadingLookupResponse} from '@/types/reading'
import {
  computePopoverPosition,
  type FloatingPosition,
  type SelectionRectLike,
} from '@/utils/readingSelection'

const props = defineProps<{
  open: boolean
  mode: ReadingLookupMode | null
  selectedText: string
  loading: boolean
  error: string | null
  result: ReadingLookupResponse | null
  anchorRect: SelectionRectLike | null
  position: FloatingPosition
  collected: boolean
  collecting: boolean
}>()

const emit = defineEmits<{
  close: []
  retry: []
  collect: []
}>()

const viewportWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1024)
const viewportHeight = ref(typeof window !== 'undefined' ? window.innerHeight : 768)

const cardRef = ref<HTMLElement | null>(null)
const headRef = ref<HTMLElement | null>(null)
const bodyRef = ref<HTMLElement | null>(null)
const footRef = ref<HTMLElement | null>(null)
const dynamicPosition = ref<FloatingPosition | null>(null)

function onResize() {
  viewportWidth.value = window.innerWidth
  viewportHeight.value = window.innerHeight
}

function measureAndReposition() {
  if (!props.open || !props.anchorRect || isMobile.value) {
    dynamicPosition.value = null
    return
  }
  const cardEl = cardRef.value
  const headEl = headRef.value
  const footEl = footRef.value
  const bodyEl = bodyRef.value
  const width = cardEl?.offsetWidth || Math.min(410, viewportWidth.value - 24)
  const intrinsicHeight =
    headEl && footEl
      ? headEl.offsetHeight + (bodyEl ? bodyEl.scrollHeight : 180) + footEl.offsetHeight + 4
      : cardEl?.offsetHeight || 340

  dynamicPosition.value = computePopoverPosition(
    props.anchorRect,
    {width, height: intrinsicHeight},
    {width: viewportWidth.value, height: viewportHeight.value},
    12,
    16,
  )
}

watch(
  [
    () => props.open,
    () => props.loading,
    () => props.error,
    () => props.result,
    () => props.anchorRect,
    viewportWidth,
    viewportHeight,
  ],
  async () => {
    if (!props.open) {
      dynamicPosition.value = null
      return
    }
    await nextTick()
    measureAndReposition()
  },
  {immediate: true},
)

onMounted(() => window.addEventListener('resize', onResize))
onBeforeUnmount(() => window.removeEventListener('resize', onResize))

const isMobile = computed(() => viewportWidth.value <= 640)

const panelStyle = computed(() => {
  if (isMobile.value) {
    return undefined
  }
  const pos = dynamicPosition.value ?? props.position
  return {
    left: `${pos.left}px`,
    top: `${pos.top}px`,
    maxHeight: `${pos.maxHeight}px`,
  }
})
</script>

<template>
  <Teleport to="body">
    <Transition name="lookup-fade">
      <div
        v-if="open && isMobile"
        class="lookup-mobile-backdrop"
        aria-hidden="true"
        @click="emit('close')"
      />
    </Transition>

    <Transition :name="isMobile ? 'lookup-sheet' : 'lookup-pop'">
      <section
        v-if="open && mode"
        ref="cardRef"
        class="lookup-card kk-glass"
        :class="{'lookup-card--mobile': isMobile}"
        :style="panelStyle"
        role="dialog"
        :aria-label="mode === 'word' ? '单词释义' : '句子解读'"
        @mousedown.stop
        @pointerdown.stop
      >
        <header ref="headRef" class="lookup-head">
          <div class="lookup-head-meta">
            <span class="lookup-badge">{{ mode === 'word' ? '单词' : '句子解读' }}</span>
            <h3 v-if="mode === 'word'" class="lookup-word-title">{{ selectedText }}</h3>
          </div>
          <button type="button" class="lookup-close" aria-label="关闭弹窗" @click="emit('close')">
            <el-icon><Close /></el-icon>
          </button>
        </header>

        <!-- 加载骨架屏 -->
        <div v-if="loading" ref="bodyRef" class="lookup-skeleton">
          <div class="skel-block">
            <div class="skel-line skel-line--short" />
            <div class="skel-line" />
            <div class="skel-line skel-line--med" />
          </div>
          <div class="lookup-split" />
          <div class="skel-block">
            <div class="skel-line skel-line--short" />
            <div class="skel-line" />
            <div class="skel-line" />
          </div>
        </div>

        <!-- 错误态 -->
        <div v-else-if="error" ref="bodyRef" class="lookup-error">
          <p class="lookup-error-text">{{ error }}</p>
          <button type="button" class="retry-btn" @click="emit('retry')">
            <el-icon><Refresh /></el-icon>
            重试
          </button>
        </div>

        <!-- 单词模式：上下两段 -->
        <div v-else-if="mode === 'word' && result?.wordResult" ref="bodyRef" class="lookup-body">
          <section class="lookup-pane lookup-pane--top">
            <div class="word-header">
              <span v-if="result.wordResult.phonetic" class="word-phonetic">
                {{ result.wordResult.phonetic }}
              </span>
              <span
                v-if="
                  result.wordResult.lemma &&
                  result.wordResult.lemma.toLowerCase() !== selectedText.toLowerCase()
                "
                class="word-lemma"
              >
                原型 · {{ result.wordResult.lemma }}
              </span>
            </div>
            <ul class="sense-list">
              <li v-for="(sense, idx) in result.wordResult.senses" :key="idx" class="sense-item">
                <span v-if="sense.partOfSpeech" class="sense-pos">{{ sense.partOfSpeech }}</span>
                <span class="sense-meaning">{{ sense.meaning }}</span>
              </li>
            </ul>
          </section>

          <div class="lookup-split" />

          <section class="lookup-pane lookup-pane--bottom">
            <div class="sub-block">
              <span class="sub-kicker">本句语境释义</span>
              <p class="context-meaning">{{ result.wordResult.contextMeaning }}</p>
            </div>
            <div v-if="result.wordResult.collocations?.length" class="sub-block">
              <span class="sub-kicker">常见搭配</span>
              <ul class="collocation-list">
                <li
                  v-for="(col, idx) in result.wordResult.collocations"
                  :key="idx"
                  class="collocation-item"
                >
                  <span class="col-phrase">{{ col.phrase }}</span>
                  <span class="col-meaning">{{ col.meaning }}</span>
                </li>
              </ul>
            </div>
          </section>
        </div>

        <!-- 句子模式：上下两段 -->
        <div v-else-if="mode === 'sentence' && result?.sentenceResult" ref="bodyRef" class="lookup-body">
          <section class="lookup-pane lookup-pane--top">
            <span class="sub-kicker">参考翻译</span>
            <p class="sentence-translation">{{ result.sentenceResult.translation }}</p>
          </section>

          <div class="lookup-split" />

          <section class="lookup-pane lookup-pane--bottom">
            <div v-if="result.sentenceResult.phrases?.length" class="sub-block">
              <span class="sub-kicker">核心短语拆解</span>
              <ul class="phrase-list">
                <li
                  v-for="(p, idx) in result.sentenceResult.phrases"
                  :key="idx"
                  class="phrase-item"
                >
                  <div class="phrase-top">
                    <span class="phrase-en">{{ p.phrase }}</span>
                    <span class="phrase-zh">{{ p.meaning }}</span>
                  </div>
                  <p v-if="p.note" class="phrase-note">{{ p.note }}</p>
                </li>
              </ul>
            </div>
            <div v-if="result.sentenceResult.insight" class="sub-block">
              <span class="sub-kicker">语境解读</span>
              <p class="sentence-insight">{{ result.sentenceResult.insight }}</p>
            </div>
          </section>
        </div>

        <footer ref="footRef" class="lookup-foot">
          <span class="foot-hint">
            {{ mode === 'word' ? '将收入词汇成长卡' : '将收入表达成长卡' }}
          </span>
          <button
            type="button"
            class="collect-btn"
            :class="{'collect-btn--done': collected}"
            @click="emit('collect')"
          >
            <el-icon>
              <Check v-if="collected" />
              <CollectionTag v-else />
            </el-icon>
            <span>{{ collected ? '已收入成长卡' : '收入成长卡' }}</span>
          </button>
        </footer>
      </section>
    </Transition>
  </Teleport>
</template>

<style scoped>
.lookup-mobile-backdrop {
  position: fixed;
  inset: 0;
  z-index: 245;
  background: rgba(20, 24, 36, 0.25);
}

.lookup-card {
  position: fixed;
  z-index: 250;
  width: min(410px, calc(100vw - 24px));
  max-height: min(74vh, 540px);
  display: flex;
  flex-direction: column;
  border-radius: var(--kk-radius-lg);
  background: var(--kk-color-surface-solid);
  border: 1px solid var(--kk-color-border);
  box-shadow: var(--kk-shadow-soft);
  overflow: hidden;
  transition: top 0.18s var(--kk-ease-out);
}

.lookup-card--mobile {
  left: 0;
  right: 0;
  bottom: 0;
  width: 100%;
  max-height: 78vh;
  border-radius: var(--kk-radius-lg) var(--kk-radius-lg) 0 0;
}

.lookup-head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
  padding: 0.75rem 0.95rem 0.65rem;
  border-bottom: 1px solid var(--kk-color-border-subtle);
  background: var(--kk-color-surface-muted);
}

.lookup-head-meta {
  display: flex;
  align-items: baseline;
  gap: 0.5rem;
  min-width: 0;
}

.lookup-badge {
  display: inline-flex;
  align-items: center;
  padding: 0.12rem 0.5rem;
  border-radius: var(--kk-radius-pill);
  background: color-mix(in srgb, var(--kk-color-primary) 10%, white);
  color: var(--kk-color-primary);
  font-size: 0.7rem;
  font-weight: 700;
  flex-shrink: 0;
}

.lookup-word-title {
  margin: 0;
  font-family: var(--kk-font-display);
  font-size: 1.15rem;
  font-weight: 800;
  color: var(--kk-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lookup-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 1.8rem;
  height: 1.8rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-text-muted);
  cursor: pointer;
  flex-shrink: 0;
  transition: transform 0.18s ease, color 0.18s ease;
}

.lookup-close:hover {
  color: var(--kk-color-primary);
  transform: rotate(90deg);
}

.lookup-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
}

.lookup-pane {
  padding: 0.85rem 0.95rem;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.lookup-pane--top {
  animation: pane-rise 0.24s var(--kk-ease-out) both;
}

.lookup-pane--bottom {
  background: color-mix(in srgb, var(--kk-color-surface-muted) 65%, white);
  animation: pane-rise 0.3s var(--kk-ease-out) 0.05s both;
}

.lookup-split {
  height: 1px;
  background: var(--kk-color-border);
  flex-shrink: 0;
}

.word-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.word-phonetic {
  font-family: var(--kk-font-mono);
  font-size: 0.82rem;
  color: var(--kk-color-text-muted);
}

.word-lemma {
  padding: 0.06rem 0.42rem;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-text-secondary);
  font-size: 0.72rem;
  font-weight: 600;
}

.sense-list,
.collocation-list,
.phrase-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 0.38rem;
}

.sense-item {
  display: flex;
  align-items: baseline;
  gap: 0.45rem;
  font-size: 0.9rem;
  line-height: 1.5;
  color: var(--kk-color-text);
}

.sense-pos {
  font-family: var(--kk-font-mono);
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--kk-color-primary);
  flex-shrink: 0;
}

.sub-block {
  display: flex;
  flex-direction: column;
  gap: 0.28rem;
}

.sub-kicker {
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--kk-color-accent-text);
}

.context-meaning,
.sentence-translation,
.sentence-insight {
  margin: 0;
  font-size: 0.9rem;
  line-height: 1.62;
  color: var(--kk-color-text);
}

.sentence-translation {
  font-weight: 500;
}

.collocation-item {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.32rem 0.5rem;
  border-radius: var(--kk-radius-sm);
  background: var(--kk-color-surface-solid);
  border: 1px solid var(--kk-color-border-subtle);
  font-size: 0.83rem;
}

.col-phrase {
  font-family: var(--kk-font-mono);
  font-weight: 500;
  color: var(--kk-color-primary);
}

.col-meaning {
  color: var(--kk-color-text-secondary);
  text-align: right;
}

.phrase-item {
  padding: 0.45rem 0.58rem;
  border-radius: var(--kk-radius-sm);
  background: var(--kk-color-surface-solid);
  border: 1px solid var(--kk-color-border-subtle);
}

.phrase-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.phrase-en {
  font-family: var(--kk-font-mono);
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--kk-color-primary);
}

.phrase-zh {
  font-size: 0.82rem;
  font-weight: 600;
  color: var(--kk-color-text);
}

.phrase-note {
  margin: 0.2rem 0 0;
  font-size: 0.78rem;
  line-height: 1.48;
  color: var(--kk-color-text-muted);
}

.lookup-skeleton {
  display: flex;
  flex-direction: column;
}

.skel-block {
  padding: 0.9rem 0.95rem;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.skel-line {
  height: 0.78rem;
  border-radius: var(--kk-radius-pill);
  background: linear-gradient(90deg, var(--kk-color-bg-base) 25%, var(--kk-color-surface-muted) 50%, var(--kk-color-bg-base) 75%);
  background-size: 200% 100%;
  animation: skel-shimmer 1.2s infinite;
}

.skel-line--short {
  width: 36%;
}

.skel-line--med {
  width: 72%;
}

.lookup-error {
  padding: 1.25rem 1rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.65rem;
  text-align: center;
}

.lookup-error-text {
  margin: 0;
  font-size: 0.86rem;
  color: var(--kk-color-danger);
}

.retry-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.36rem 0.8rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-primary);
  font-family: var(--kk-font-body);
  font-size: 0.82rem;
  font-weight: 600;
  cursor: pointer;
}

.lookup-foot {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.6rem 0.95rem;
  border-top: 1px solid var(--kk-color-border-subtle);
  background: var(--kk-color-surface-solid);
}

.foot-hint {
  font-size: 0.74rem;
  color: var(--kk-color-text-subtle);
}

.collect-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  padding: 0.38rem 0.85rem;
  border-radius: var(--kk-radius-pill);
  border: none;
  background: linear-gradient(135deg, var(--kk-color-primary), var(--kk-color-primary-soft));
  color: #fff;
  font-family: var(--kk-font-body);
  font-size: 0.8rem;
  font-weight: 700;
  cursor: pointer;
  transition: transform 0.18s var(--kk-ease-out), opacity 0.18s ease;
}

.collect-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.collect-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.collect-btn--done {
  background: var(--kk-color-accent-bg);
  color: var(--kk-color-accent-text);
  border: 1px solid color-mix(in srgb, var(--kk-color-accent) 35%, transparent);
}

@keyframes pane-rise {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes skel-shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}

.lookup-fade-enter-active,
.lookup-fade-leave-active {
  transition: opacity 0.2s ease;
}
.lookup-fade-enter-from,
.lookup-fade-leave-to {
  opacity: 0;
}

.lookup-pop-enter-active,
.lookup-pop-leave-active {
  transition: opacity 0.2s var(--kk-ease-out), transform 0.22s var(--kk-ease-out);
}
.lookup-pop-enter-from,
.lookup-pop-leave-to {
  opacity: 0;
  transform: translateY(6px) scale(0.97);
}

.lookup-sheet-enter-active,
.lookup-sheet-leave-active {
  transition: transform 0.26s var(--kk-ease-out);
}
.lookup-sheet-enter-from,
.lookup-sheet-leave-to {
  transform: translateY(100%);
}

@media (prefers-reduced-motion: reduce) {
  .lookup-pane--top,
  .lookup-pane--bottom,
  .skel-line {
    animation: none;
  }
  .lookup-card,
  .lookup-pop-enter-active,
  .lookup-pop-leave-active,
  .lookup-sheet-enter-active,
  .lookup-sheet-leave-active,
  .lookup-close,
  .collect-btn {
    transition: none;
  }
}
</style>
