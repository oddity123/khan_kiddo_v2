<script setup lang="ts">
import {Check, CollectionTag, Reading} from '@element-plus/icons-vue'

import type {ReadingLookupMode} from '@/types/reading'
import type {FloatingPosition} from '@/utils/readingSelection'

defineProps<{
  visible: boolean
  mode: ReadingLookupMode | null
  position: FloatingPosition
  collected: boolean
  collecting: boolean
}>()

const emit = defineEmits<{
  lookup: []
  collect: []
}>()
</script>

<template>
  <Teleport to="body">
    <Transition name="sel-bar-pop">
      <div
        v-if="visible && mode"
        class="sel-bar kk-glass"
        :style="{left: `${position.left}px`, top: `${position.top}px`}"
        role="toolbar"
        aria-label="阅读划词操作"
        @mousedown.prevent
        @pointerdown.stop
      >
        <button type="button" class="sel-btn sel-btn--primary" @click="emit('lookup')">
          <el-icon><Reading /></el-icon>
          <span>{{ mode === 'word' ? '查词' : '解读' }}</span>
        </button>

        <span class="sel-divider" aria-hidden="true" />

        <button
          type="button"
          class="sel-btn sel-btn--collect"
          :class="{'sel-btn--done': collected}"
          @click="emit('collect')"
        >
          <el-icon>
            <Check v-if="collected" />
            <CollectionTag v-else />
          </el-icon>
          <span>{{ collected ? '已收藏' : '收藏' }}</span>
        </button>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.sel-bar {
  position: fixed;
  z-index: 240;
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
  padding: 0.28rem 0.35rem;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-glass-dropdown-bg);
  box-shadow: var(--kk-shadow-card);
}

.sel-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.36rem 0.72rem;
  border-radius: var(--kk-radius-pill);
  border: none;
  font-family: var(--kk-font-body);
  font-size: 0.8rem;
  font-weight: 700;
  cursor: pointer;
  white-space: nowrap;
  transition:
    transform 0.16s var(--kk-ease-out),
    background 0.18s ease,
    color 0.18s ease;
}

.sel-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.sel-btn:disabled {
  opacity: 0.65;
  cursor: wait;
}

.sel-btn--primary {
  background: linear-gradient(135deg, var(--kk-color-primary), var(--kk-color-primary-soft));
  color: #fff;
}

.sel-btn--collect {
  background: transparent;
  color: var(--kk-color-text-secondary);
}

.sel-btn--collect:hover:not(:disabled) {
  background: var(--kk-glass-hover-bg);
  color: var(--kk-color-primary);
}

.sel-btn--done {
  background: var(--kk-color-accent-bg);
  color: var(--kk-color-accent-text);
}

.sel-divider {
  width: 1px;
  height: 1.15rem;
  background: var(--kk-color-border);
}

.sel-bar-pop-enter-active,
.sel-bar-pop-leave-active {
  transition: opacity 0.18s var(--kk-ease-out), transform 0.2s var(--kk-ease-out);
}
.sel-bar-pop-enter-from,
.sel-bar-pop-leave-to {
  opacity: 0;
  transform: translateY(4px) scale(0.94);
}

@media (prefers-reduced-motion: reduce) {
  .sel-bar-pop-enter-active,
  .sel-bar-pop-leave-active,
  .sel-btn {
    transition: none;
  }
}
</style>
