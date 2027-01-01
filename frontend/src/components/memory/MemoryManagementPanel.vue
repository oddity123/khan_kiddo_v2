<script setup lang="ts">
import {computed, onMounted} from 'vue'
import {useRouter} from 'vue-router'

import MemoryDetailDrawer from '@/components/memory/MemoryDetailDrawer.vue'
import {type MemoryFilterKey, useMemoryManager} from '@/composables/useMemoryManager'

const router = useRouter()
const {
  loading,
  filteredItems,
  countsByStatus,
  totalCount,
  activeFilter,
  drawerOpen,
  detailLoading,
  activeDetail,
  mutatingId,
  loadMemories,
  openDetail,
  changeStatus,
  removeMemory,
} = useMemoryManager()

const tabs = computed<{ key: MemoryFilterKey; label: string; count: number }[]>(() => [
  {key: 'ALL', label: '全部', count: totalCount.value},
  {key: 'ACTIVE', label: '追踪中', count: countsByStatus.value.ACTIVE ?? 0},
  {key: 'PRACTICING', label: '练习中', count: countsByStatus.value.PRACTICING ?? 0},
  {key: 'NEW', label: '观察中', count: countsByStatus.value.NEW ?? 0},
  {key: 'MASTERED', label: '已掌握', count: countsByStatus.value.MASTERED ?? 0},
  {key: 'ARCHIVED', label: '已归档', count: countsByStatus.value.ARCHIVED ?? 0},
])

function statusLabel(status: string): string {
  const map: Record<string, string> = {
    NEW: '观察中',
    ACTIVE: '追踪中',
    PRACTICING: '练习中',
    MASTERED: '已掌握',
    ARCHIVED: '已归档',
  }
  return map[status] ?? status
}

onMounted(() => {
  void loadMemories()
})
</script>

<template>
  <section class="dashboard-panel memory-panel" aria-labelledby="memory-panel-title" v-loading="loading">
    <div class="memory-head">
      <div>
        <span class="stat-kicker">MEMORY</span>
        <h3 id="memory-panel-title" class="memory-title">口语微习惯记忆</h3>
        <p class="memory-subtitle">跨对话自动归并的表达微习惯，点击卡片查看完整演进时间线</p>
      </div>
    </div>

    <div class="memory-tabs" role="tablist" aria-label="按记忆状态筛选">
      <button
          v-for="tab in tabs"
          :key="tab.key"
          type="button"
          class="memory-tab"
          :class="{ 'memory-tab--active': activeFilter === tab.key }"
          role="tab"
          :aria-selected="activeFilter === tab.key"
          @click="activeFilter = tab.key"
      >
        {{ tab.label }}
        <span class="memory-tab-count">{{ tab.count }}</span>
      </button>
    </div>

    <div v-if="filteredItems.length" class="memory-grid">
      <article
          v-for="item in filteredItems"
          :key="item.id"
          class="memory-card"
      >
        <div class="memory-card-top">
          <button type="button" class="memory-card-title" @click="openDetail(item.id)">
            {{ item.title }}
          </button>
          <span class="status-badge" :class="`status-badge--${item.status.toLowerCase()}`">
            {{ statusLabel(item.status) }}
          </span>
        </div>

        <p v-if="item.triggerCue" class="memory-cue">自检：{{ item.triggerCue }}</p>

        <div v-if="item.latestEvidenceOriginal" class="memory-example">
          <p class="memory-example-bad">{{ item.latestEvidenceOriginal }}</p>
          <p v-if="item.latestEvidenceCorrected" class="memory-example-good">
            → {{ item.latestEvidenceCorrected }}
          </p>
        </div>

        <div class="memory-meta">
          <span>命中 {{ item.hitCount }}</span>
          <span>正确 {{ item.correctCount }}</span>
          <span>掌握度 {{ Math.round(Number(item.masteryLevel || 0)) }}%</span>
        </div>
        <el-progress
            :percentage="Math.min(100, Math.round(Number(item.masteryLevel || 0)))"
            :stroke-width="5"
            :show-text="false"
        />

        <div class="memory-actions">
          <button type="button" class="action-btn" @click="openDetail(item.id)">时间线</button>
          <button
              v-if="item.status !== 'MASTERED'"
              type="button"
              class="action-btn action-btn--success"
              :disabled="mutatingId === item.id"
              @click="changeStatus(item.id, 'MASTERED')"
          >
            已掌握
          </button>
          <button
              v-if="item.status !== 'ARCHIVED'"
              type="button"
              class="action-btn"
              :disabled="mutatingId === item.id"
              @click="changeStatus(item.id, 'ARCHIVED')"
          >
            归档
          </button>
          <button
              v-else
              type="button"
              class="action-btn"
              :disabled="mutatingId === item.id"
              @click="changeStatus(item.id, 'ACTIVE')"
          >
            恢复
          </button>
          <button
              type="button"
              class="action-btn action-btn--danger"
              :disabled="mutatingId === item.id"
              @click="removeMemory(item)"
          >
            删除
          </button>
        </div>
      </article>
    </div>

    <div v-else-if="!loading" class="memory-empty">
      <p class="memory-empty-text">当前筛选下还没有微习惯记忆</p>
      <button
          v-if="totalCount === 0"
          type="button"
          class="memory-empty-btn"
          @click="router.push('/conversation/analyze')"
      >
        去完成一次分析
      </button>
    </div>

    <MemoryDetailDrawer
        v-model:open="drawerOpen"
        :loading="detailLoading"
        :detail="activeDetail"
        :mutating="mutatingId !== null"
        @update-status="changeStatus"
    />
  </section>
</template>

<style scoped>
.memory-panel {
  padding: 1rem 1.05rem 1.15rem;
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.memory-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
}

.stat-kicker {
  display: inline-flex;
  align-items: center;
  padding: 0.16rem 0.42rem;
  border-radius: var(--kk-radius-sm);
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-primary);
  font-family: var(--kk-font-mono);
  font-size: 0.68rem;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.memory-title {
  margin: 0.35rem 0 0;
  font-family: var(--kk-font-display);
  font-size: 1.08rem;
  font-weight: 700;
  color: var(--kk-color-primary);
}

.memory-subtitle {
  margin: 0.2rem 0 0;
  font-size: 0.82rem;
  color: var(--kk-color-text-muted);
}

.memory-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.memory-tab {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.32rem 0.7rem;
  border-radius: var(--kk-radius-pill);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-text-secondary);
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
}

.memory-tab--active {
  background: var(--kk-color-primary);
  color: var(--kk-color-surface-solid);
  border-color: var(--kk-color-primary);
}

.memory-tab-count {
  font-family: var(--kk-font-mono);
  font-size: 0.7rem;
  opacity: 0.82;
}

.memory-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(17.5rem, 1fr));
  gap: 0.75rem;
}

.memory-card {
  padding: 0.9rem;
  border-radius: var(--kk-radius-md);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  box-shadow: var(--kk-shadow-card);
}

.memory-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.55rem;
}

.memory-card-title {
  border: none;
  background: transparent;
  padding: 0;
  text-align: left;
  font-family: var(--kk-font-body);
  font-size: 0.92rem;
  font-weight: 700;
  color: var(--kk-color-text);
  line-height: 1.38;
  cursor: pointer;
}

.memory-card-title:hover {
  color: var(--kk-color-primary);
}

.status-badge {
  flex-shrink: 0;
  padding: 0.14rem 0.48rem;
  border-radius: var(--kk-radius-pill);
  font-size: 0.68rem;
  font-weight: 600;
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-text-secondary);
}

.status-badge--active,
.status-badge--practicing {
  background: var(--kk-color-warn-bg);
  color: var(--kk-color-warn);
}

.status-badge--mastered {
  background: var(--kk-color-success-bg);
  color: var(--kk-color-success);
}

.memory-cue {
  margin: 0;
  font-size: 0.8rem;
  color: var(--kk-color-text-secondary);
}

.memory-example {
  padding: 0.5rem 0.65rem;
  border-radius: var(--kk-radius-sm);
  background: var(--kk-color-surface-muted);
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.memory-example-bad {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.76rem;
  color: var(--kk-color-text);
  line-height: 1.4;
  word-break: break-word;
}

.memory-example-good {
  margin: 0;
  font-family: var(--kk-font-mono);
  font-size: 0.74rem;
  color: var(--kk-color-success);
  line-height: 1.4;
  word-break: break-word;
}

.memory-meta {
  display: flex;
  gap: 0.75rem;
  font-family: var(--kk-font-mono);
  font-size: 0.72rem;
  color: var(--kk-color-text-subtle);
}

.memory-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
  padding-top: 0.2rem;
  margin-top: auto;
}

.action-btn {
  padding: 0.24rem 0.56rem;
  border-radius: var(--kk-radius-sm);
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-muted);
  color: var(--kk-color-text-secondary);
  font-size: 0.74rem;
  font-weight: 600;
  cursor: pointer;
}

.action-btn:hover:not(:disabled) {
  color: var(--kk-color-primary);
  border-color: var(--kk-color-primary-soft);
}

.action-btn--success:hover:not(:disabled) {
  color: var(--kk-color-success);
  border-color: var(--kk-color-success);
}

.action-btn--danger:hover:not(:disabled) {
  color: var(--kk-color-danger);
  border-color: var(--kk-color-danger);
}

.action-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.memory-empty {
  padding: 1.2rem 0.5rem;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.65rem;
}

.memory-empty-text {
  margin: 0;
  font-size: 0.88rem;
  color: var(--kk-color-text-muted);
}

.memory-empty-btn {
  padding: 0.5rem 1.05rem;
  border: 1px solid var(--kk-color-primary);
  border-radius: var(--kk-radius-pill);
  background: transparent;
  color: var(--kk-color-primary);
  font-size: 0.84rem;
  font-weight: 600;
  cursor: pointer;
}
</style>
