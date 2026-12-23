<script setup lang="ts">
import type {
  ReadingFontFamily,
  ReadingLineHeightPreset,
  ReadingSettings,
  ReadingTheme,
  ReadingWidthPreset,
} from '@/types/reading'
import {READING_FONT_OPTIONS, READING_THEMES} from '@/utils/readingPreferences'

defineProps<{
  open: boolean
  settings: ReadingSettings
  canDecreaseFont: boolean
  canIncreaseFont: boolean
}>()

const emit = defineEmits<{
  setTheme: [theme: ReadingTheme]
  setFontFamily: [font: ReadingFontFamily]
  stepFontSize: [delta: number]
  setLineHeight: [preset: ReadingLineHeightPreset]
  setMaxWidth: [preset: ReadingWidthPreset]
}>()

const LINE_HEIGHT_OPTIONS: Array<{id: ReadingLineHeightPreset; label: string}> = [
  {id: 'compact', label: '紧凑'},
  {id: 'comfortable', label: '舒适'},
  {id: 'relaxed', label: '宽松'},
]

const WIDTH_OPTIONS: Array<{id: ReadingWidthPreset; label: string}> = [
  {id: 'narrow', label: '窄栏'},
  {id: 'standard', label: '标准'},
  {id: 'wide', label: '宽栏'},
]
</script>

<template>
  <Transition name="settings-pop">
    <section
      v-if="open"
      class="settings-panel kk-glass"
      role="dialog"
      aria-label="阅读排版设置"
      @click.stop
    >
      <div class="setting-block">
        <span class="setting-label">纸张主题</span>
        <div class="theme-row">
          <button
            v-for="item in READING_THEMES"
            :key="item.id"
            type="button"
            class="theme-chip"
            :class="{'theme-chip--active': settings.theme === item.id}"
            @click="emit('setTheme', item.id)"
          >
            <span
              class="theme-swatch"
              :style="{backgroundColor: item.swatchBg, color: item.swatchInk}"
            >
              Aa
            </span>
            <span class="theme-name">{{ item.label }}</span>
          </button>
        </div>
      </div>

      <div class="setting-block">
        <span class="setting-label">字体</span>
        <div class="segmented-row">
          <button
            v-for="font in READING_FONT_OPTIONS"
            :key="font.id"
            type="button"
            class="seg-btn"
            :class="{
              'seg-btn--active': settings.fontFamily === font.id,
              [`seg-btn--${font.id}`]: true,
            }"
            @click="emit('setFontFamily', font.id)"
          >
            <span class="seg-sample">{{ font.sample }}</span>
            <span>{{ font.label }}</span>
          </button>
        </div>
      </div>

      <div class="setting-block">
        <div class="setting-row-between">
          <span class="setting-label">字号</span>
          <span class="size-value">{{ settings.fontSize }} px</span>
        </div>
        <div class="font-size-stepper">
          <button
            type="button"
            class="step-btn"
            :disabled="!canDecreaseFont"
            @click="emit('stepFontSize', -1)"
          >
            A-
          </button>
          <div class="step-track">
            <div
              class="step-fill"
              :style="{width: `${((settings.fontSize - 15) / 9) * 100}%`}"
            />
          </div>
          <button
            type="button"
            class="step-btn"
            :disabled="!canIncreaseFont"
            @click="emit('stepFontSize', 1)"
          >
            A+
          </button>
        </div>
      </div>

      <div class="setting-split">
        <div class="setting-block">
          <span class="setting-label">行距</span>
          <div class="segmented-row">
            <button
              v-for="opt in LINE_HEIGHT_OPTIONS"
              :key="opt.id"
              type="button"
              class="seg-btn seg-btn--compact"
              :class="{'seg-btn--active': settings.lineHeight === opt.id}"
              @click="emit('setLineHeight', opt.id)"
            >
              {{ opt.label }}
            </button>
          </div>
        </div>

        <div class="setting-block">
          <span class="setting-label">栏宽</span>
          <div class="segmented-row">
            <button
              v-for="opt in WIDTH_OPTIONS"
              :key="opt.id"
              type="button"
              class="seg-btn seg-btn--compact"
              :class="{'seg-btn--active': settings.maxWidth === opt.id}"
              @click="emit('setMaxWidth', opt.id)"
            >
              {{ opt.label }}
            </button>
          </div>
        </div>
      </div>
    </section>
  </Transition>
</template>

<style scoped>
.settings-panel {
  position: absolute;
  top: calc(var(--kk-navbar-offset) + 3.25rem);
  right: max(1rem, calc((100vw - var(--kk-page-width)) / 2));
  z-index: 40;
  width: min(320px, calc(100vw - 1.5rem));
  padding: 1rem;
  border-radius: var(--kk-radius-lg);
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
  background: var(--kk-glass-dropdown-bg);
}

@media (max-width: 768px) {
  .settings-panel {
    right: 0.75rem;
  }
}

.setting-block {
  display: flex;
  flex-direction: column;
  gap: 0.42rem;
}

.setting-row-between {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.setting-label {
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--kk-color-text-muted);
}

.size-value {
  font-family: var(--kk-font-mono);
  font-size: 0.74rem;
  font-weight: 600;
  color: var(--kk-color-primary);
}

.theme-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0.45rem;
}

.theme-chip {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.28rem;
  padding: 0.25rem;
  border: none;
  background: transparent;
  cursor: pointer;
}

.theme-swatch {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 2.35rem;
  height: 2.35rem;
  border-radius: var(--kk-radius-pill);
  font-family: var(--kk-font-display);
  font-size: 0.88rem;
  font-weight: 700;
  border: 1.5px solid var(--kk-color-border);
  box-shadow: 0 4px 10px rgba(11, 26, 125, 0.08);
  transition: transform 0.2s var(--kk-ease-out), box-shadow 0.2s var(--kk-ease-out), border-color 0.2s ease;
}

.theme-chip:hover .theme-swatch {
  transform: translateY(-1px);
}

.theme-chip--active .theme-swatch {
  border-color: var(--kk-color-accent);
  box-shadow:
    0 0 0 3px color-mix(in srgb, var(--kk-color-accent) 26%, transparent),
    0 6px 14px rgba(11, 26, 125, 0.14);
}

.theme-name {
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--kk-color-text-secondary);
}

.theme-chip--active .theme-name {
  color: var(--kk-color-primary);
}

.segmented-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.35rem;
}

.seg-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.28rem;
  padding: 0.42rem 0.35rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid var(--kk-glass-inner-border);
  background: var(--kk-glass-inner-bg);
  color: var(--kk-color-text-secondary);
  font-family: var(--kk-font-body);
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s var(--kk-ease-out);
}

.seg-btn--compact {
  padding: 0.36rem 0.25rem;
  font-size: 0.76rem;
}

.seg-btn--serif .seg-sample {
  font-family: var(--kk-font-display);
}
.seg-btn--sans .seg-sample {
  font-family: var(--kk-font-body);
}
.seg-btn--mono .seg-sample {
  font-family: var(--kk-font-mono);
}

.seg-sample {
  font-weight: 700;
}

.seg-btn--active {
  background: var(--kk-color-primary);
  border-color: var(--kk-color-primary);
  color: #fff;
}

.font-size-stepper {
  display: flex;
  align-items: center;
  gap: 0.55rem;
}

.step-btn {
  width: 2.4rem;
  height: 2rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid var(--kk-glass-inner-border);
  background: var(--kk-glass-inner-bg);
  color: var(--kk-color-primary);
  font-family: var(--kk-font-display);
  font-size: 0.85rem;
  font-weight: 700;
  cursor: pointer;
  transition: background 0.18s ease, opacity 0.18s ease;
}

.step-btn:hover:not(:disabled) {
  background: var(--kk-glass-hover-bg);
}

.step-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.step-track {
  flex: 1;
  height: 4px;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-color-border);
  overflow: hidden;
}

.step-fill {
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--kk-color-primary), var(--kk-color-accent));
  transition: width 0.2s var(--kk-ease-out);
}

.setting-split {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.65rem;
}

.settings-pop-enter-active,
.settings-pop-leave-active {
  transition: opacity 0.2s var(--kk-ease-out), transform 0.22s var(--kk-ease-out);
}
.settings-pop-enter-from,
.settings-pop-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(0.97);
}

@media (prefers-reduced-motion: reduce) {
  .settings-pop-enter-active,
  .settings-pop-leave-active,
  .theme-swatch,
  .seg-btn,
  .step-fill {
    transition: none;
  }
}
</style>
