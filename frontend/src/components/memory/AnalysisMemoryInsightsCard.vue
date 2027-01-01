<script setup lang="ts">
import {ArrowRight, TrendCharts, WarningFilled} from '@element-plus/icons-vue'
import {computed, onBeforeUnmount, onMounted, ref, watch} from 'vue'
import {useRouter} from 'vue-router'

import {getAnalysisMemoryInsights} from '@/api/memory'
import type {AnalysisMemoryInsightsResponse} from '@/types/memory'

const props = defineProps<{
  analysisId: string
  createdAt?: string | null
}>()

const router = useRouter()
const insights = ref<AnalysisMemoryInsightsResponse | null>(null)
const hasRetried = ref(false)
let retryTimer: number | null = null

const hasData = computed(() =>
    Boolean(insights.value && (insights.value.relapses.length > 0 || insights.value.transfers.length > 0)),
)

function clearRetryTimer() {
  if (retryTimer !== null) {
    window.clearTimeout(retryTimer)
    retryTimer = null
  }
}

function isRecentlyCreated(iso?: string | null): boolean {
  if (!iso) {
    return false
  }
  const ts = Date.parse(iso)
  if (Number.isNaN(ts)) {
    return false
  }
  return Date.now() - ts < 20_000
}

function formatMastery(value?: number | null): string {
  const num = Number(value ?? 0)
  return `${Math.round(Number.isFinite(num) ? num : 0)}%`
}

async function fetchInsights(isRetry = false) {
  if (!props.analysisId) {
    insights.value = null
    return
  }
  try {
    const {data} = await getAnalysisMemoryInsights(props.analysisId)
    insights.value = data
    const empty = (!data.relapses || data.relapses.length === 0)
        && (!data.transfers || data.transfers.length === 0)
    if (empty && !isRetry && !hasRetried.value && isRecentlyCreated(props.createdAt)) {
      hasRetried.value = true
      clearRetryTimer()
      retryTimer = window.setTimeout(() => {
        void fetchInsights(true)
      }, 4000)
    }
  } catch {
    insights.value = null
  }
}

onMounted(() => {
  void fetchInsights()
})

watch(() => props.analysisId, () => {
  hasRetried.value = false
  clearRetryTimer()
  void fetchInsights()
})

onBeforeUnmount(clearRetryTimer)
</script>

<template>
  <section
      v-if="hasData"
      class="memory-insights kk-glass kk-glass--panel"
      aria-label="跨场记忆追踪"
  >
    <header class="insights-head">
      <div class="insights-head-copy">
        <span class="insights-eyebrow">Memory Trace</span>
        <h2 class="insights-title">跨场记忆追踪</h2>
      </div>
      <button type="button" class="insights-link" @click="router.push('/review')">
        在复盘中心管理
        <el-icon><ArrowRight/></el-icon>
      </button>
    </header>

    <div v-if="insights?.transfers.length" class="insights-group">
      <p class="group-label group-label--success">
        <el-icon><TrendCharts/></el-icon>
        本次正向迁移（说对了）
      </p>
      <div class="insights-list">
        <article
            v-for="item in insights.transfers"
            :key="`tr-${item.memoryId}-${item.quote}`"
            class="insight-card insight-card--transfer"
        >
          <div class="insight-card-top">
            <h3 class="insight-title">{{ item.title }}</h3>
            <span class="insight-badge insight-badge--success">
              {{ item.eventType === 'TRANSFER_SUCCESS' ? '自然说对' : '提示后用对' }} · {{ formatMastery(item.masteryLevel) }}
            </span>
          </div>
          <p v-if="item.quote" class="example-line example-line--good">
            {{ item.quote }}
          </p>
          <p v-if="item.triggerCue" class="insight-cue">自检：{{ item.triggerCue }}</p>
        </article>
      </div>
    </div>

    <div v-if="insights?.relapses.length" class="insights-group">
      <p class="group-label group-label--warn">
        <el-icon><WarningFilled/></el-icon>
        本场关联微习惯
      </p>
      <div class="insights-list">
        <article
            v-for="item in insights.relapses"
            :key="`rel-${item.memoryId}`"
            class="insight-card"
            :class="item.firstTime ? 'insight-card--new' : 'insight-card--relapse'"
        >
          <div class="insight-card-top">
            <h3 class="insight-title">{{ item.title }}</h3>
            <span
                class="insight-badge"
                :class="item.firstTime ? 'insight-badge--new' : 'insight-badge--warn'"
            >
              {{ item.firstTime ? '首次捕捉' : `累计第 ${item.hitCount} 次` }}
            </span>
          </div>
          <p v-if="item.triggerCue" class="insight-cue">开口自检：{{ item.triggerCue }}</p>
          <div v-if="item.currentExamples.length" class="compare-block">
            <span class="compare-label">本场</span>
            <p class="example-line example-line--bad">{{ item.currentExamples[0]?.originalText }}</p>
            <p v-if="item.currentExamples[0]?.correctedText" class="example-line example-line--fix">
              → {{ item.currentExamples[0]?.correctedText }}
            </p>
          </div>
          <div v-if="item.previousExample?.originalText" class="compare-block compare-block--prev">
            <span class="compare-label">上次</span>
            <p class="example-line example-line--prev">{{ item.previousExample.originalText }}</p>
          </div>
        </article>
      </div>
    </div>
  </section>
</template>

<style scoped>
.memory-insights {
  padding: 1.15rem 1.25rem;
  border-radius: var(--kk-radius-lg);
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.insights-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
}

.insights-eyebrow {
  display: block;
  font-family: var(--kk-font-mono);
  font-size: 0.68rem;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: var(--kk-color-text-subtle);
  margin-bottom: 0.15rem;
}

.insights-title {
  margin: 0;
  font-family: var(--kk-font-display);
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--kk-color-primary);
}

.insights-link {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.35rem 0.65rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-glass-inner-bg);
  color: var(--kk-color-primary);
  font-size: 0.8rem;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}

.insights-link:hover {
  background: var(--kk-color-accent-bg);
  color: var(--kk-color-accent-text);
  border-color: var(--kk-color-accent-soft);
}

.insights-group {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.group-label {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.8rem;
  font-weight: 700;
}

.group-label--success {
  color: var(--kk-color-success);
}

.group-label--warn {
  color: var(--kk-color-accent-text);
}

.insights-list {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.insight-card {
  padding: 0.8rem 0.95rem;
  border-radius: var(--kk-radius-md);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-glass-inner-bg);
  display: flex;
  flex-direction: column;
  gap: 0.4rem;
}

.insight-card--transfer {
  border-left: 3px solid var(--kk-color-success);
}

.insight-card--relapse {
  border-left: 3px solid var(--kk-color-accent);
}

.insight-card--new {
  border-left: 3px solid var(--kk-color-primary-soft);
}

.insight-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.insight-title {
  margin: 0;
  font-size: 0.94rem;
  font-weight: 700;
  color: var(--kk-color-text);
  line-height: 1.4;
}

.insight-badge {
  flex-shrink: 0;
  padding: 0.14rem 0.5rem;
  border-radius: var(--kk-radius-pill);
  font-family: var(--kk-font-mono);
  font-size: 0.68rem;
  font-weight: 600;
}

.insight-badge--success {
  background: var(--kk-color-success-bg);
  color: var(--kk-color-success);
}

.insight-badge--warn {
  background: var(--kk-color-warn-bg);
  color: var(--kk-color-warn);
}

.insight-badge--new {
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-primary);
}

.insight-cue {
  margin: 0;
  font-size: 0.8rem;
  color: var(--kk-color-text-secondary);
}

.compare-block {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
  padding-top: 0.25rem;
}

.compare-block--prev {
  border-top: 1px dashed var(--kk-color-border);
}

.compare-label {
  font-family: var(--kk-font-mono);
  font-size: 0.66rem;
  color: var(--kk-color-text-subtle);
  text-transform: uppercase;
}

.example-line {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.8rem;
  line-height: 1.45;
  word-break: break-word;
}

.example-line--bad {
  color: var(--kk-color-text);
}

.example-line--fix {
  color: var(--kk-color-success);
}

.example-line--good {
  color: var(--kk-color-success);
}

.example-line--prev {
  color: var(--kk-color-text-muted);
}
</style>
