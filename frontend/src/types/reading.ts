export type ReadingLookupMode = 'word' | 'sentence'

export type ReadingTheme = 'day' | 'parchment' | 'sage' | 'midnight'
export type ReadingFontFamily = 'serif' | 'sans' | 'mono'
export type ReadingLineHeightPreset = 'compact' | 'comfortable' | 'relaxed'
export type ReadingWidthPreset = 'narrow' | 'standard' | 'wide'

export interface ReadingSettings {
  theme: ReadingTheme
  fontFamily: ReadingFontFamily
  fontSize: number
  lineHeight: ReadingLineHeightPreset
  maxWidth: ReadingWidthPreset
}

export interface ReadingConfig {
  allowedExtensions: string[]
  maxFileSizeBytes: number
}

export interface ReadingBookSummary {
  bookId: string
  title: string
  author?: string | null
  format: string
  coverTheme: string
  totalChapters: number
  totalWords: number
  currentChapterIndex: number
  scrollProgress: number
  lastReadAt?: string | null
  createdAt?: string | null
}

export interface ReadingChapterToc {
  chapterIndex: number
  title: string
  wordCount: number
}

export interface ReadingCollectedCard {
  cardId: string
  type: 'vocab' | 'expression' | string
  front: string
  back: string
  reason?: string | null
  sourceRef: string
}

export interface ReadingBookDetail {
  book: ReadingBookSummary
  chapters: ReadingChapterToc[]
  collectedCards: ReadingCollectedCard[]
}

export interface ReadingChapterContent {
  bookId: string
  chapterIndex: number
  title: string
  contentHtml: string
  wordCount: number
  totalChapters: number
}

export interface ReadingWordSense {
  partOfSpeech: string
  meaning: string
}

export interface ReadingWordCollocation {
  phrase: string
  meaning: string
}

export interface ReadingWordLookup {
  word: string
  lemma: string
  phonetic: string
  senses: ReadingWordSense[]
  contextMeaning: string
  collocations: ReadingWordCollocation[]
}

export interface ReadingSentencePhrase {
  phrase: string
  meaning: string
  note: string
}

export interface ReadingSentenceLookup {
  translation: string
  phrases: ReadingSentencePhrase[]
  insight: string
}

export interface ReadingLookupResponse {
  mode: ReadingLookupMode
  text: string
  wordResult?: ReadingWordLookup | null
  sentenceResult?: ReadingSentenceLookup | null
}

export interface ReadingLookupRequest {
  mode: ReadingLookupMode
  text: string
  contextSentence?: string
  bookId?: string
}

export interface ReadingCollectRequest {
  bookId: string
  mode: ReadingLookupMode
  front: string
  back?: string
  reason?: string
  contextSentence?: string
  chapterTitle?: string
}
