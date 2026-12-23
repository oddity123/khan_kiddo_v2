<script setup lang="ts">
import {ArrowLeft, List, Setting} from '@element-plus/icons-vue'

defineProps<{
  bookTitle: string
  chapterTitle: string
  progressRatio: number
  hidden: boolean
  settingsOpen: boolean
  collectedCount: number
}>()

const emit = defineEmits<{
  back: []
  toggleToc: []
  toggleSettings: []
}>()
</script>

<template>
  <header class="reader-toolbar-wrap" :class="{'reader-toolbar-wrap--hidden': hidden}">
    <div class="reader-progress-track" aria-hidden="true">
      <div
        class="reader-progress-fill"
        :style="{transform: `scaleX(${Math.max(0.02, Math.min(1, progressRatio))})`}"
      />
    </div>

    <div class="reader-toolbar">
      <div class="kk-page-shell reader-toolbar-inner">
        <button type="button" class="tool-btn" aria-label="返回书架" @click="emit('back')">
          <el-icon><ArrowLeft /></el-icon>
          <span class="tool-btn-label">书架</span>
        </button>

        <div class="toolbar-meta">
          <span class="toolbar-book">{{ bookTitle }}</span>
          <span class="toolbar-sep" aria-hidden="true">·</span>
          <span class="toolbar-chapter">{{ chapterTitle }}</span>
        </div>

        <div class="toolbar-actions">
          <span v-if="collectedCount > 0" class="collected-pill" title="本书已收藏成长卡数">
            {{ collectedCount }} 卡
          </span>
          <button type="button" class="tool-btn" aria-label="打开目录" @click="emit('toggleToc')">
            <el-icon><List /></el-icon>
            <span class="tool-btn-label">目录</span>
          </button>
          <button
            type="button"
            class="tool-btn"
            :class="{'tool-btn--active': settingsOpen}"
            aria-label="阅读设置"
            @click.stop="emit('toggleSettings')"
          >
            <el-icon><Setting /></el-icon>
            <span class="tool-btn-label">设置</span>
          </button>
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped>
.reader-toolbar-wrap {
  position: relative;
  z-index: 20;
  flex-shrink: 0;
  padding: 0.35rem 0 0;
  transition:
    transform 0.28s var(--kk-ease-out),
    opacity 0.24s var(--kk-ease-out);
}

.reader-toolbar-wrap--hidden {
  transform: translateY(-100%);
  opacity: 0;
  pointer-events: none;
}

.reader-progress-track {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 2px;
  background: var(--reader-border, var(--kk-color-border-subtle));
  overflow: hidden;
}

.reader-progress-fill {
  width: 100%;
  height: 100%;
  transform-origin: left center;
  background: linear-gradient(90deg, var(--kk-color-primary), var(--kk-color-accent));
  transition: transform 0.24s var(--kk-ease-out);
}

.reader-toolbar {
  border-bottom: 1px solid var(--reader-border, var(--kk-color-border-subtle));
  transition: border-color 0.32s var(--kk-ease-out);
}

.reader-toolbar-inner {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  padding: 0.45rem 0.25rem;
}

.toolbar-meta {
  flex: 1 1 0;
  min-width: 0;
  display: flex;
  align-items: baseline;
  justify-content: center;
  gap: 0.45rem;
  font-size: 0.84rem;
}

.toolbar-book {
  font-family: var(--kk-font-display);
  font-weight: 700;
  color: var(--reader-ink, var(--kk-color-primary));
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 14rem;
}

.toolbar-sep {
  color: var(--reader-ink-muted, var(--kk-color-text-subtle));
  flex-shrink: 0;
}

.toolbar-chapter {
  color: var(--reader-ink-muted, var(--kk-color-text-muted));
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 18rem;
}

.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  flex-shrink: 0;
}

.collected-pill {
  padding: 0.14rem 0.5rem;
  border-radius: var(--kk-radius-pill);
  background: var(--reader-pill-bg, var(--kk-color-accent-bg));
  color: var(--reader-pill-ink, var(--kk-color-accent-text));
  font-family: var(--kk-font-mono);
  font-size: 0.72rem;
  font-weight: 600;
}

.tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.34rem 0.62rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid transparent;
  background: transparent;
  color: var(--reader-ink-muted, var(--kk-color-text-secondary));
  font-family: var(--kk-font-body);
  font-size: 0.82rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    background var(--kk-duration-normal) ease,
    color var(--kk-duration-normal) ease,
    border-color var(--kk-duration-normal) ease;
}

.tool-btn:hover,
.tool-btn--active {
  background: var(--reader-hover-bg, var(--kk-glass-hover-bg));
  border-color: var(--reader-border, var(--kk-glass-hover-border));
  color: var(--reader-ink, var(--kk-color-primary));
}

@media (max-width: 720px) {
  .toolbar-meta {
    justify-content: flex-start;
  }

  .toolbar-sep,
  .toolbar-chapter,
  .tool-btn-label {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .reader-toolbar-wrap,
  .reader-progress-fill,
  .tool-btn {
    transition: none;
  }
}
</style>
