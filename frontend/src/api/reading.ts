import http from './http'
import type {
  ReadingBookDetail,
  ReadingBookSummary,
  ReadingChapterContent,
  ReadingCollectRequest,
  ReadingCollectedCard,
  ReadingConfig,
  ReadingLookupRequest,
  ReadingLookupResponse,
} from '@/types/reading'

export function fetchReadingConfig() {
  return http.get<ReadingConfig>('/api/reading/config')
}

export function fetchReadingBooks() {
  return http.get<ReadingBookSummary[]>('/api/reading/books')
}

export function importReadingBook(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return http.post<ReadingBookSummary>('/api/reading/books/import', formData, {
    headers: {'Content-Type': 'multipart/form-data'},
    timeout: 60_000,
  })
}

export function importSampleReadingBook() {
  return http.post<ReadingBookSummary>('/api/reading/books/sample')
}

export function fetchReadingBookDetail(bookId: string) {
  return http.get<ReadingBookDetail>(`/api/reading/books/${encodeURIComponent(bookId)}`)
}

export function fetchReadingChapter(bookId: string, chapterIndex: number) {
  return http.get<ReadingChapterContent>(
    `/api/reading/books/${encodeURIComponent(bookId)}/chapters/${chapterIndex}`,
  )
}

export function updateReadingProgress(bookId: string, chapterIndex: number, scrollProgress: number) {
  return http.put<ReadingBookSummary>(
    `/api/reading/books/${encodeURIComponent(bookId)}/progress`,
    {chapterIndex, scrollProgress},
  )
}

export function deleteReadingBook(bookId: string) {
  return http.delete<void>(`/api/reading/books/${encodeURIComponent(bookId)}`)
}

export function lookupReadingSelection(body: ReadingLookupRequest) {
  return http.post<ReadingLookupResponse>('/api/reading/lookup', body, {
    timeout: 60_000,
  })
}

export function collectReadingGrowthCard(body: ReadingCollectRequest) {
  return http.post<ReadingCollectedCard>('/api/reading/collect', body, {
    timeout: 60_000,
  })
}
