<script setup lang="ts">
import {Close} from '@element-plus/icons-vue'

import type {ReadingChapterToc} from '@/types/reading'

const open = defineModel<boolean>({default: false})

defineProps<{
  bookTitle: string
  chapters: ReadingChapterToc[]
  currentChapterIndex: number
}>()

const emit = defineEmits<{
  select: [chapterIndex: number]
}>()

function onSelect(index: number) {
  emit('select', index)
  open.value = false
}
</script>

<template>
  <Teleport to="body">
    <Transition name="toc-fade">
      <div
        v-if="open"
        class="toc-backdrop"
        aria-hidden="true"
        @click="open = false"
      />
    </Transition>
    <Transition name="toc-slide">
      <aside
        v-if="open"
        class="toc-drawer kk-glass kk-glass--panel"
        role="dialog"
        aria-label="书籍目录"
      >
        <header class="toc-head">
          <div class="toc-head-text">
            <p class="toc-eyebrow">Contents</p>
            <h2 class="toc-title">{{ bookTitle }}</h2>
          </div>
          <button type="button" class="toc-close" aria-label="关闭目录" @click="open = false">
            <el-icon><Close /></el-icon>
          </button>
        </header>

        <div class="toc-list">
          <button
            v-for="ch in chapters"
            :key="ch.chapterIndex"
            type="button"
            class="toc-item"
            :class="{'toc-item--active': ch.chapterIndex === currentChapterIndex}"
            @click="onSelect(ch.chapterIndex)"
          >
            <span class="toc-item-idx">{{ String(ch.chapterIndex + 1).padStart(2, '0') }}</span>
            <span class="toc-item-title">{{ ch.title }}</span>
            <span class="toc-item-words">{{ ch.wordCount }}w</span>
          </button>
        </div>
      </aside>
    </Transition>
  </Teleport>
</template>

<style scoped>
.toc-backdrop {
  position: fixed;
  inset: 0;
  z-index: 210;
  background: rgba(20, 24, 36, 0.24);
}

.toc-drawer {
  position: fixed;
  top: 0.85rem;
  bottom: 0.85rem;
  left: 0.85rem;
  z-index: 220;
  width: min(340px, calc(100vw - 1.7rem));
  display: flex;
  flex-direction: column;
  padding: 1rem;
  border-radius: var(--kk-radius-lg);
}

.toc-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
  padding-bottom: 0.75rem;
  border-bottom: 1px solid var(--kk-color-border);
}

.toc-head-text {
  min-width: 0;
}

.toc-eyebrow {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.68rem;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: var(--kk-color-text-subtle);
}

.toc-title {
  margin: 0.18rem 0 0;
  font-family: var(--kk-font-display);
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--kk-color-primary);
  line-height: 1.3;
}

.toc-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 2rem;
  height: 2rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid var(--kk-glass-inner-border);
  background: var(--kk-glass-inner-bg);
  color: var(--kk-color-text-muted);
  cursor: pointer;
  flex-shrink: 0;
  transition: transform 0.2s ease, color 0.2s ease;
}

.toc-close:hover {
  color: var(--kk-color-primary);
  transform: rotate(90deg);
}

.toc-list {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  padding-top: 0.75rem;
}

.toc-item {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: 100%;
  padding: 0.58rem 0.65rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid transparent;
  background: transparent;
  color: var(--kk-color-text-secondary);
  font-family: var(--kk-font-body);
  font-size: 0.88rem;
  text-align: left;
  cursor: pointer;
  transition:
    background var(--kk-duration-normal) ease,
    color var(--kk-duration-normal) ease,
    border-color var(--kk-duration-normal) ease;
}

.toc-item:hover {
  background: var(--kk-glass-hover-bg);
  color: var(--kk-color-primary);
}

.toc-item--active {
  background: color-mix(in srgb, var(--kk-color-accent-bg) 72%, white);
  border-color: color-mix(in srgb, var(--kk-color-accent) 42%, transparent);
  color: var(--kk-color-primary);
  font-weight: 700;
}

.toc-item-idx {
  font-family: var(--kk-font-mono);
  font-size: 0.72rem;
  color: var(--kk-color-text-subtle);
  flex-shrink: 0;
}

.toc-item-title {
  flex: 1 1 0;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.toc-item-words {
  font-family: var(--kk-font-mono);
  font-size: 0.7rem;
  color: var(--kk-color-text-subtle);
  flex-shrink: 0;
}

.toc-fade-enter-active,
.toc-fade-leave-active {
  transition: opacity 0.24s var(--kk-ease-out);
}
.toc-fade-enter-from,
.toc-fade-leave-to {
  opacity: 0;
}

.toc-slide-enter-active,
.toc-slide-leave-active {
  transition: transform 0.28s var(--kk-ease-out), opacity 0.24s var(--kk-ease-out);
}
.toc-slide-enter-from,
.toc-slide-leave-to {
  transform: translateX(-20px);
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .toc-fade-enter-active,
  .toc-fade-leave-active,
  .toc-slide-enter-active,
  .toc-slide-leave-active,
  .toc-close,
  .toc-item {
    transition: none;
  }
}
</style>
