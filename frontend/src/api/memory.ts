import http from './http'
import type {
    AnalysisMemoryInsightsResponse,
    MemoryDetailResponse,
    MemoryItem,
    MemoryListResponse,
    MemoryStatus,
} from '@/types/memory'

export function listMemories(statuses?: MemoryStatus[]) {
  return http.get<MemoryListResponse>('/api/memories', {
    params: statuses?.length ? {status: statuses} : undefined,
  })
}

export function getMemoryDetail(id: number) {
  return http.get<MemoryDetailResponse>(`/api/memories/${id}`)
}

export function updateMemoryStatus(id: number, status: Extract<MemoryStatus, 'ACTIVE' | 'MASTERED' | 'ARCHIVED'>) {
  return http.patch<MemoryItem>(`/api/memories/${id}/status`, {status})
}

export function deleteMemory(id: number) {
  return http.delete<void>(`/api/memories/${id}`)
}

export function getAnalysisMemoryInsights(analysisId: string) {
  return http.get<AnalysisMemoryInsightsResponse>(
      `/api/memories/analysis-insights/${encodeURIComponent(analysisId)}`,
  )
}
