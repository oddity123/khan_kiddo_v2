export type MemoryStatus = 'NEW' | 'ACTIVE' | 'MASTERED' | 'ARCHIVED'

export interface MemoryItem {
  id: number
  title: string
  triggerCue?: string | null
  canonicalBad?: string | null
  canonicalGood?: string | null
  memoryType: string
  familyId?: string | null
  pointId?: string | null
  status: MemoryStatus
  hitCount: number
  recentHitCount: number
  practicedCount: number
  correctCount: number
  masteryLevel: number
  consecutiveCorrect: number
  priorityScore?: number | null
  firstSeenAt?: string | null
  lastSeenAt?: string | null
  lastPracticedAt?: string | null
  nextReviewAt?: string | null
  latestEvidenceOriginal?: string | null
  latestEvidenceCorrected?: string | null
}

export interface MemoryListResponse {
  items: MemoryItem[]
  countsByStatus: Record<string, number>
}

export interface MemoryEventItem {
  id: number
  analysisId?: string | null
  analysisItemId?: number | null
  sentenceId?: string | null
  evidenceType: 'HIT' | 'TRANSFER_SUCCESS' | 'PROMPTED_CORRECT' | string
  originalText?: string | null
  correctedText?: string | null
  confidence?: number | null
  createdAt?: string | null
}

export interface MemoryDetailResponse {
  memory: MemoryItem
  evidences: MemoryEventItem[]
}

export interface MemoryExampleSnippet {
  analysisId?: string | null
  sentenceId?: string | null
  originalText?: string | null
  correctedText?: string | null
  createdAt?: string | null
}

export interface RelapseInsight {
  memoryId: number
  title: string
  triggerCue?: string | null
  status: MemoryStatus
  pointId?: string | null
  hitCount: number
  firstTime: boolean
  masteryLevel: number
  currentExamples: MemoryExampleSnippet[]
  previousExample?: MemoryExampleSnippet | null
}

export interface TransferInsight {
  memoryId: number
  title: string
  triggerCue?: string | null
  status: MemoryStatus
  pointId?: string | null
  eventType: string
  quote?: string | null
  correction?: string | null
  masteryLevel: number
  createdAt?: string | null
}

export interface AnalysisMemoryInsightsResponse {
  analysisId: string
  memoryStatus?: 'PENDING' | 'DONE' | 'FAILED' | 'SKIPPED' | string
  relapses: RelapseInsight[]
  transfers: TransferInsight[]
}
