import {computed, ref, watch} from 'vue'

import type {
  ReadingFontFamily,
  ReadingLineHeightPreset,
  ReadingSettings,
  ReadingTheme,
  ReadingWidthPreset,
} from '@/types/reading'
import {
  clampReadingFontSize,
  loadReadingSettings,
  READING_FONT_SIZE_MAX,
  READING_FONT_SIZE_MIN,
  READING_LINE_HEIGHT_VALUES,
  READING_WIDTH_VALUES,
  saveReadingSettings,
} from '@/utils/readingPreferences'

export function useReadingSettings() {
  const settings = ref<ReadingSettings>(loadReadingSettings())

  watch(
    settings,
    (next) => {
      saveReadingSettings(next)
    },
    {deep: true},
  )

  const contentStyle = computed(() => {
    const fontVar =
      settings.value.fontFamily === 'serif'
        ? 'var(--kk-font-display)'
        : settings.value.fontFamily === 'mono'
          ? 'var(--kk-font-mono)'
          : 'var(--kk-font-body)'
    return {
      '--reader-font-family': fontVar,
      '--reader-font-size': `${settings.value.fontSize}px`,
      '--reader-line-height': String(READING_LINE_HEIGHT_VALUES[settings.value.lineHeight]),
      '--reader-max-width': READING_WIDTH_VALUES[settings.value.maxWidth],
    }
  })

  function setTheme(theme: ReadingTheme) {
    settings.value.theme = theme
  }

  function setFontFamily(fontFamily: ReadingFontFamily) {
    settings.value.fontFamily = fontFamily
  }

  function stepFontSize(delta: number) {
    settings.value.fontSize = clampReadingFontSize(settings.value.fontSize + delta)
  }

  function setLineHeight(lineHeight: ReadingLineHeightPreset) {
    settings.value.lineHeight = lineHeight
  }

  function setMaxWidth(maxWidth: ReadingWidthPreset) {
    settings.value.maxWidth = maxWidth
  }

  const canDecreaseFont = computed(() => settings.value.fontSize > READING_FONT_SIZE_MIN)
  const canIncreaseFont = computed(() => settings.value.fontSize < READING_FONT_SIZE_MAX)

  return {
    settings,
    contentStyle,
    canDecreaseFont,
    canIncreaseFont,
    setTheme,
    setFontFamily,
    stepFontSize,
    setLineHeight,
    setMaxWidth,
  }
}
