export type MemoryStatus = 'NEW' | 'ACTIVE' | 'PRACTICING' | 'MASTERED' | 'ARCHIVED' | 'SUPERSEDED'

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
  supersededBy?: number | null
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
  evidenceType: 'HIT' | 'PRACTICE_ERROR' | 'TRANSFER_SUCCESS' | 'PROMPTED_CORRECT' | string
  originalText?: string | null
  correctedText?: string | null
  confidence?: number | null
  createdAt?: string | null
}

export interface PracticeAttemptItem {
  id: number
  attemptNo: number
  userResponse?: string | null
  expectedResponse?: string | null
  isCorrect: boolean
  independent: boolean
  hintUsed: boolean
  score: number
  feedback?: string | null
  createdAt?: string | null
}

export interface PracticeSessionItem {
  id: number
  memoryId: number
  practiceType: string
  targetPointId: string
  status: string
  sourceConversationId?: string | null
  analysisId?: string | null
  totalAttempts: number
  correctAttempts: number
  startedAt?: string | null
  completedAt?: string | null
  createdAt?: string | null
  attempts: PracticeAttemptItem[]
}

export interface MemoryDetailResponse {
  memory: MemoryItem
  evidences: MemoryEventItem[]
  sessions: PracticeSessionItem[]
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
  relapses: RelapseInsight[]
  transfers: TransferInsight[]
}
