<script setup lang="ts">
import {useRouter} from 'vue-router'

import type {MemoryDetailResponse, MemoryStatus} from '@/types/memory'
import {formatListTime} from '@/utils/analysisListDisplay'

defineProps<{
  open: boolean
  loading: boolean
  detail: MemoryDetailResponse | null
  mutating: boolean
}>()

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void
  (e: 'update-status', id: number, status: Extract<MemoryStatus, 'ACTIVE' | 'MASTERED' | 'ARCHIVED'>): void
}>()

const router = useRouter()

function statusLabel(status?: string): string {
  const map: Record<string, string> = {
    NEW: '观察中',
    ACTIVE: '追踪中',
    PRACTICING: '练习中',
    MASTERED: '已掌握',
    ARCHIVED: '已归档',
    SUPERSEDED: '已合并',
  }
  return map[status ?? ''] ?? (status || '—')
}

function eventLabel(type: string): string {
  const map: Record<string, string> = {
    HIT: '复发命中',
    TRANSFER_SUCCESS: '自然用对',
    PROMPTED_CORRECT: '提示后用对',
    PRACTICE_ERROR: '练习仍错',
  }
  return map[type] ?? type
}

function eventTone(type: string): string {
  if (type === 'TRANSFER_SUCCESS') return 'success'
  if (type === 'PROMPTED_CORRECT') return 'info'
  return 'warn'
}

function goAnalysis(analysisId?: string | null) {
  if (!analysisId) return
  emit('update:open', false)
  void router.push(`/conversation/analyses/${analysisId}`)
}
</script>

<template>
  <el-drawer
      :model-value="open"
      title="微习惯演进时间线"
      size="min(500px, 92vw)"
      @update:model-value="emit('update:open', Boolean($event))"
  >
    <div v-loading="loading" class="drawer-body">
      <template v-if="detail">
        <div class="summary-card">
          <div class="summary-top">
            <h3 class="summary-title">{{ detail.memory.title }}</h3>
            <span class="status-pill" :class="`status-pill--${detail.memory.status.toLowerCase()}`">
              {{ statusLabel(detail.memory.status) }}
            </span>
          </div>
          <p v-if="detail.memory.triggerCue" class="summary-cue">
            开口自检：{{ detail.memory.triggerCue }}
          </p>
          <div class="summary-metrics">
            <span>累计命中 {{ detail.memory.hitCount }} 次</span>
            <span>正确 {{ detail.memory.correctCount }} 次</span>
            <span>掌握度 {{ Math.round(Number(detail.memory.masteryLevel || 0)) }}%</span>
          </div>
          <el-progress
              :percentage="Math.min(100, Math.round(Number(detail.memory.masteryLevel || 0)))"
              :stroke-width="6"
              :show-text="false"
          />
          <div class="summary-actions">
            <el-button
                v-if="detail.memory.status !== 'MASTERED'"
                size="small"
                type="primary"
                plain
                :loading="mutating"
                @click="emit('update-status', detail.memory.id, 'MASTERED')"
            >
              标为已掌握
            </el-button>
            <el-button
                v-if="detail.memory.status !== 'ARCHIVED'"
                size="small"
                plain
                :loading="mutating"
                @click="emit('update-status', detail.memory.id, 'ARCHIVED')"
            >
              归档
            </el-button>
            <el-button
                v-if="detail.memory.status === 'ARCHIVED' || detail.memory.status === 'MASTERED'"
                size="small"
                plain
                :loading="mutating"
                @click="emit('update-status', detail.memory.id, 'ACTIVE')"
            >
              恢复追踪
            </el-button>
          </div>
        </div>

        <section class="timeline-section">
          <h4 class="timeline-head">证据时间线（{{ detail.evidences.length }} 条）</h4>
          <el-empty v-if="!detail.evidences.length" description="暂无关联事件"/>
          <ol v-else class="event-list">
            <li
                v-for="ev in detail.evidences"
                :key="ev.id"
                class="event-item"
                :class="`event-item--${eventTone(ev.evidenceType)}`"
            >
              <div class="event-meta">
                <span class="event-tag" :class="`event-tag--${eventTone(ev.evidenceType)}`">
                  {{ eventLabel(ev.evidenceType) }}
                </span>
                <span v-if="ev.createdAt" class="event-time">{{ formatListTime(ev.createdAt) }}</span>
                <button
                    v-if="ev.analysisId"
                    type="button"
                    class="event-link"
                    @click="goAnalysis(ev.analysisId)"
                >
                  回看分析
                </button>
              </div>
              <p v-if="ev.originalText" class="event-text">{{ ev.originalText }}</p>
              <p v-if="ev.correctedText" class="event-fix">→ {{ ev.correctedText }}</p>
            </li>
          </ol>
        </section>
      </template>
    </div>
  </el-drawer>
</template>

<style scoped>
.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 1.1rem;
  min-height: 200px;
}

.summary-card {
  padding: 1rem;
  border-radius: var(--kk-radius-md);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-muted);
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.summary-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.65rem;
}

.summary-title {
  margin: 0;
  font-family: var(--kk-font-display);
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--kk-color-primary);
  line-height: 1.35;
}

.summary-cue {
  margin: 0;
  font-size: 0.85rem;
  color: var(--kk-color-text-secondary);
}

.summary-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  font-family: var(--kk-font-mono);
  font-size: 0.74rem;
  color: var(--kk-color-text-muted);
}

.summary-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  padding-top: 0.25rem;
}

.status-pill {
  flex-shrink: 0;
  padding: 0.16rem 0.52rem;
  border-radius: var(--kk-radius-pill);
  font-size: 0.72rem;
  font-weight: 600;
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-text-secondary);
  border: 1px solid var(--kk-color-border);
}

.status-pill--active,
.status-pill--practicing {
  background: var(--kk-color-warn-bg);
  color: var(--kk-color-warn);
  border-color: var(--kk-color-accent-soft);
}

.status-pill--mastered {
  background: var(--kk-color-success-bg);
  color: var(--kk-color-success);
}

.timeline-section {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.timeline-head {
  margin: 0;
  font-size: 0.88rem;
  font-weight: 700;
  color: var(--kk-color-text);
}

.event-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.event-item {
  padding: 0.75rem 0.85rem;
  border-radius: var(--kk-radius-md);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.event-item--success {
  border-left: 3px solid var(--kk-color-success);
}

.event-item--info {
  border-left: 3px solid var(--kk-color-primary-soft);
}

.event-item--warn {
  border-left: 3px solid var(--kk-color-accent);
}

.event-meta {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.event-tag {
  font-family: var(--kk-font-mono);
  font-size: 0.68rem;
  font-weight: 600;
  padding: 0.1rem 0.42rem;
  border-radius: var(--kk-radius-sm);
}

.event-tag--success {
  background: var(--kk-color-success-bg);
  color: var(--kk-color-success);
}

.event-tag--info {
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-primary);
}

.event-tag--warn {
  background: var(--kk-color-warn-bg);
  color: var(--kk-color-warn);
}

.event-time {
  font-family: var(--kk-font-mono);
  font-size: 0.7rem;
  color: var(--kk-color-text-subtle);
}

.event-link {
  margin-left: auto;
  border: none;
  background: transparent;
  color: var(--kk-color-link);
  font-size: 0.75rem;
  font-weight: 600;
  cursor: pointer;
  padding: 0;
}

.event-link:hover {
  text-decoration: underline;
}

.event-text {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.8rem;
  color: var(--kk-color-text);
  line-height: 1.45;
  word-break: break-word;
}

.event-fix {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.78rem;
  color: var(--kk-color-success);
  line-height: 1.45;
  word-break: break-word;
}
</style>
