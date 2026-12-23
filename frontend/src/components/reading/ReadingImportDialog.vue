<script setup lang="ts">
import {DocumentAdd, UploadFilled} from '@element-plus/icons-vue'
import {ElMessage} from 'element-plus'
import {computed, ref} from 'vue'

import {importReadingBook} from '@/api/reading'
import type {ReadingBookSummary, ReadingConfig} from '@/types/reading'
import {getErrorMessage} from '@/utils/error'

const open = defineModel<boolean>({default: false})

const props = defineProps<{
  config: ReadingConfig
}>()

const emit = defineEmits<{
  imported: [book: ReadingBookSummary]
}>()

const dragging = ref(false)
const uploading = ref(false)
const selectedFile = ref<File | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)

const acceptAttr = computed(() =>
  (props.config.allowedExtensions?.length ? props.config.allowedExtensions : ['epub'])
    .map((ext) => `.${ext}`)
    .join(','),
)

const formatLabel = computed(() =>
  (props.config.allowedExtensions?.length ? props.config.allowedExtensions : ['epub'])
    .map((ext) => `.${ext.toUpperCase()}`)
    .join(' / '),
)

const maxMb = computed(() =>
  Math.max(1, Math.round((props.config.maxFileSizeBytes || 20 * 1024 * 1024) / (1024 * 1024))),
)

function pickFile() {
  if (!uploading.value) {
    fileInputRef.value?.click()
  }
}

function validateAndSetFile(file: File | null | undefined) {
  if (!file) {
    return
  }
  const allowed = props.config.allowedExtensions?.length ? props.config.allowedExtensions : ['epub']
  const ext = file.name.split('.').pop()?.toLowerCase() ?? ''
  if (!allowed.includes(ext)) {
    ElMessage.warning(`当前支持导入 ${formatLabel.value} 格式文件`)
    return
  }
  if (props.config.maxFileSizeBytes && file.size > props.config.maxFileSizeBytes) {
    ElMessage.warning(`文件体积不能超过 ${maxMb.value} MB`)
    return
  }
  selectedFile.value = file
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  validateAndSetFile(input.files?.[0])
  input.value = ''
}

function onDrop(event: DragEvent) {
  dragging.value = false
  validateAndSetFile(event.dataTransfer?.files?.[0])
}

async function submitImport() {
  if (!selectedFile.value || uploading.value) {
    return
  }
  uploading.value = true
  try {
    const {data} = await importReadingBook(selectedFile.value)
    ElMessage.success(`已导入《${data.title}》`)
    selectedFile.value = null
    open.value = false
    emit('imported', data)
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '导入失败，请确认电子书格式正常'))
  } finally {
    uploading.value = false
  }
}

function resetState() {
  if (!uploading.value) {
    selectedFile.value = null
    dragging.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="open"
    class="reading-import-dialog"
    title="导入英文书籍"
    width="min(480px, 94vw)"
    append-to-body
    align-center
    :close-on-click-modal="!uploading"
    @closed="resetState"
  >
    <div
      class="drop-zone"
      :class="{
        'drop-zone--dragging': dragging,
        'drop-zone--ready': Boolean(selectedFile),
      }"
      role="button"
      tabindex="0"
      @click="pickFile"
      @keydown.enter.prevent="pickFile"
      @keydown.space.prevent="pickFile"
      @dragover.prevent="dragging = true"
      @dragleave.prevent="dragging = false"
      @drop.prevent="onDrop"
    >
      <input
        ref="fileInputRef"
        class="drop-input"
        type="file"
        :accept="acceptAttr"
        @change="onFileChange"
      />
      <div class="drop-icon">
        <el-icon :size="28">
          <DocumentAdd v-if="selectedFile" />
          <UploadFilled v-else />
        </el-icon>
      </div>
      <template v-if="selectedFile">
        <p class="drop-title">{{ selectedFile.name }}</p>
        <p class="drop-sub">
          {{ (selectedFile.size / 1024 / 1024).toFixed(2) }} MB · 点击可更换文件
        </p>
      </template>
      <template v-else>
        <p class="drop-title">拖拽或点击选择电子书</p>
        <p class="drop-sub">支持 {{ formatLabel }} 格式，单本最大 {{ maxMb }} MB</p>
      </template>
    </div>

    <template #footer>
      <div class="dialog-foot">
        <button type="button" class="foot-btn foot-btn--ghost" :disabled="uploading" @click="open = false">
          取消
        </button>
        <button
          type="button"
          class="foot-btn foot-btn--primary"
          :disabled="!selectedFile || uploading"
          @click="submitImport"
        >
          {{ uploading ? '正在解析章节...' : '开始导入' }}
        </button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.drop-zone {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  padding: 2.1rem 1.25rem;
  border-radius: var(--kk-radius-lg);
  border: 1.5px dashed color-mix(in srgb, var(--kk-color-primary) 24%, transparent);
  background: var(--kk-color-surface-muted);
  text-align: center;
  cursor: pointer;
  transition:
    border-color var(--kk-duration-normal) var(--kk-ease-out),
    background var(--kk-duration-normal) var(--kk-ease-out),
    transform var(--kk-duration-normal) var(--kk-ease-out);
}

.drop-zone:hover,
.drop-zone--dragging {
  border-color: var(--kk-color-primary);
  background: color-mix(in srgb, var(--kk-color-primary) 5%, white);
  transform: translateY(-1px);
}

.drop-zone--ready {
  border-style: solid;
  border-color: color-mix(in srgb, var(--kk-color-accent) 65%, transparent);
  background: color-mix(in srgb, var(--kk-color-accent-bg) 42%, white);
}

.drop-input {
  display: none;
}

.drop-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 3.1rem;
  height: 3.1rem;
  border-radius: var(--kk-radius-pill);
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-primary);
  box-shadow: var(--kk-shadow-card);
}

.drop-title {
  margin: 0.25rem 0 0;
  font-family: var(--kk-font-body);
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--kk-color-text);
  word-break: break-all;
}

.drop-sub {
  margin: 0;
  font-size: 0.8rem;
  color: var(--kk-color-text-muted);
}

.dialog-foot {
  display: flex;
  justify-content: flex-end;
  gap: 0.55rem;
}

.foot-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 2.3rem;
  padding: 0.45rem 1rem;
  border-radius: var(--kk-radius-md);
  font-family: var(--kk-font-body);
  font-size: 0.88rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    transform var(--kk-duration-normal) var(--kk-ease-out),
    opacity var(--kk-duration-normal) ease,
    background var(--kk-duration-normal) ease;
}

.foot-btn--ghost {
  border: 1px solid var(--kk-color-border);
  background: var(--kk-color-surface-solid);
  color: var(--kk-color-text-secondary);
}

.foot-btn--primary {
  border: none;
  background: linear-gradient(135deg, var(--kk-color-primary), var(--kk-color-primary-soft));
  color: #fff;
  box-shadow: var(--kk-shadow-btn);
}

.foot-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.foot-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

@media (prefers-reduced-motion: reduce) {
  .drop-zone,
  .foot-btn {
    transition: none;
  }
}
</style>
