import {ElMessage, ElMessageBox} from 'element-plus'
import {computed, ref} from 'vue'

import {deleteMemory, getMemoryDetail, listMemories, updateMemoryStatus} from '@/api/memory'
import type {MemoryDetailResponse, MemoryItem, MemoryStatus} from '@/types/memory'
import {getErrorMessage} from '@/utils/error'

export type MemoryFilterKey = 'ALL' | 'ACTIVE' | 'PRACTICING' | 'NEW' | 'MASTERED' | 'ARCHIVED'

export function useMemoryManager() {
  const loading = ref(false)
  const items = ref<MemoryItem[]>([])
  const countsByStatus = ref<Record<string, number>>({})
  const activeFilter = ref<MemoryFilterKey>('ALL')

  const drawerOpen = ref(false)
  const detailLoading = ref(false)
  const activeDetail = ref<MemoryDetailResponse | null>(null)
  const mutatingId = ref<number | null>(null)

  const filteredItems = computed(() => {
    if (activeFilter.value === 'ALL') {
      return items.value
    }
    return items.value.filter((item) => item.status === activeFilter.value)
  })

  const totalCount = computed(() =>
      Object.entries(countsByStatus.value)
          .filter(([status]) => status !== 'SUPERSEDED')
          .reduce((sum, [, count]) => sum + (count || 0), 0),
  )

  async function loadMemories() {
    loading.value = true
    try {
      const {data} = await listMemories()
      items.value = data.items ?? []
      countsByStatus.value = data.countsByStatus ?? {}
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '加载薄弱点记忆失败'))
    } finally {
      loading.value = false
    }
  }

  async function openDetail(id: number) {
    drawerOpen.value = true
    detailLoading.value = true
    activeDetail.value = null
    try {
      const {data} = await getMemoryDetail(id)
      activeDetail.value = data
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '加载记忆时间线失败'))
      drawerOpen.value = false
    } finally {
      detailLoading.value = false
    }
  }

  async function changeStatus(
      id: number,
      target: Extract<MemoryStatus, 'ACTIVE' | 'MASTERED' | 'ARCHIVED'>,
  ) {
    mutatingId.value = id
    try {
      const {data} = await updateMemoryStatus(id, target)
      const labels: Record<string, string> = {
        ACTIVE: '已恢复追踪',
        MASTERED: '已标记为掌握',
        ARCHIVED: '已归档',
      }
      ElMessage.success(labels[target] ?? '状态已更新')
      await loadMemories()
      if (activeDetail.value?.memory.id === id) {
        activeDetail.value = {
          ...activeDetail.value,
          memory: data,
        }
      }
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '更新记忆状态失败'))
    } finally {
      mutatingId.value = null
    }
  }

  async function removeMemory(item: MemoryItem) {
    try {
      await ElMessageBox.confirm(
          `确定删除「${item.title}」及其关联追踪记录吗？原始对话分析不会被删除。`,
          '删除微习惯记忆',
          {
            type: 'warning',
            confirmButtonText: '删除',
            cancelButtonText: '取消',
          },
      )
    } catch {
      return
    }
    mutatingId.value = item.id
    try {
      await deleteMemory(item.id)
      ElMessage.success('已删除')
      if (activeDetail.value?.memory.id === item.id) {
        drawerOpen.value = false
        activeDetail.value = null
      }
      await loadMemories()
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '删除记忆失败'))
    } finally {
      mutatingId.value = null
    }
  }

  return {
    loading,
    items,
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
  }
}
