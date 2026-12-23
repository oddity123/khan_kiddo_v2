import type {
  ReadingFontFamily,
  ReadingLineHeightPreset,
  ReadingSettings,
  ReadingTheme,
  ReadingWidthPreset,
} from '@/types/reading'

export const READING_SETTINGS_STORAGE_KEY = 'kk_reading_settings_v1'

export const READING_FONT_SIZE_MIN = 15
export const READING_FONT_SIZE_MAX = 24

export const DEFAULT_READING_SETTINGS: ReadingSettings = {
  theme: 'parchment',
  fontFamily: 'serif',
  fontSize: 18,
  lineHeight: 'comfortable',
  maxWidth: 'standard',
}

export interface ReadingThemeMeta {
  id: ReadingTheme
  label: string
  swatchBg: string
  swatchInk: string
}

export const READING_THEMES: ReadingThemeMeta[] = [
  {id: 'day', label: '纸白', swatchBg: '#FAF9F6', swatchInk: '#1E2230'},
  {id: 'parchment', label: '羊皮纸', swatchBg: '#F4ECD8', swatchInk: '#3E3224'},
  {id: 'sage', label: '青黛', swatchBg: '#EAF1EC', swatchInk: '#223029'},
  {id: 'midnight', label: '夜读', swatchBg: '#141923', swatchInk: '#D6DCE8'},
]

export const READING_FONT_OPTIONS: Array<{id: ReadingFontFamily; label: string; sample: string}> = [
  {id: 'serif', label: '衬线', sample: 'Aa'},
  {id: 'sans', label: '无衬线', sample: 'Aa'},
  {id: 'mono', label: '等宽', sample: 'Aa'},
]

export const READING_LINE_HEIGHT_VALUES: Record<ReadingLineHeightPreset, number> = {
  compact: 1.6,
  comfortable: 1.85,
  relaxed: 2.1,
}

export const READING_WIDTH_VALUES: Record<ReadingWidthPreset, string> = {
  narrow: '56ch',
  standard: '68ch',
  wide: '80ch',
}

export function clampReadingFontSize(size: number): number {
  if (!Number.isFinite(size)) {
    return DEFAULT_READING_SETTINGS.fontSize
  }
  return Math.min(READING_FONT_SIZE_MAX, Math.max(READING_FONT_SIZE_MIN, Math.round(size)))
}

export function sanitizeReadingSettings(raw: Partial<ReadingSettings> | null | undefined): ReadingSettings {
  if (!raw || typeof raw !== 'object') {
    return {...DEFAULT_READING_SETTINGS}
  }
  const theme: ReadingTheme = READING_THEMES.some((t) => t.id === raw.theme)
    ? (raw.theme as ReadingTheme)
    : DEFAULT_READING_SETTINGS.theme
  const fontFamily: ReadingFontFamily = READING_FONT_OPTIONS.some((f) => f.id === raw.fontFamily)
    ? (raw.fontFamily as ReadingFontFamily)
    : DEFAULT_READING_SETTINGS.fontFamily
  const lineHeight: ReadingLineHeightPreset =
    raw.lineHeight && raw.lineHeight in READING_LINE_HEIGHT_VALUES
      ? raw.lineHeight
      : DEFAULT_READING_SETTINGS.lineHeight
  const maxWidth: ReadingWidthPreset =
    raw.maxWidth && raw.maxWidth in READING_WIDTH_VALUES
      ? raw.maxWidth
      : DEFAULT_READING_SETTINGS.maxWidth

  return {
    theme,
    fontFamily,
    fontSize: clampReadingFontSize(raw.fontSize ?? DEFAULT_READING_SETTINGS.fontSize),
    lineHeight,
    maxWidth,
  }
}

export function loadReadingSettings(): ReadingSettings {
  if (typeof window === 'undefined' || !window.localStorage) {
    return {...DEFAULT_READING_SETTINGS}
  }
  try {
    const raw = window.localStorage.getItem(READING_SETTINGS_STORAGE_KEY)
    if (!raw) {
      return {...DEFAULT_READING_SETTINGS}
    }
    return sanitizeReadingSettings(JSON.parse(raw) as Partial<ReadingSettings>)
  } catch {
    return {...DEFAULT_READING_SETTINGS}
  }
}

export function saveReadingSettings(settings: ReadingSettings): void {
  if (typeof window === 'undefined' || !window.localStorage) {
    return
  }
  try {
    window.localStorage.setItem(READING_SETTINGS_STORAGE_KEY, JSON.stringify(settings))
  } catch {
    // ignore storage quota errors
  }
}
