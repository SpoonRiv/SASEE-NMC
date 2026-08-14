<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { CalendarCheck2, CheckCircle2, RotateCcw, Save } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { CreateCalendarPlanInput } from '@/services/api'

const store = useAppStore()
const route = useRoute()
const submitting = ref(false)
const submitError = ref('')
const completedMessage = ref('')
const selectedGroupNames = ref<string[]>([])

const taskTypeOptions = ['新闻稿', '推文', '摄影', '视频', '设计', '采访', '资料整理']

const form = reactive({
  publishDate: '',
  activityId: null as number | null,
  taskName: '',
  description: '',
  taskType: '',
})

const isMinister = computed(() => store.currentUser?.role === 'MINISTER')
const acceptedActivities = computed(() => store.activities.filter((activity) =>
  ['已受理', '待处理', '待补充'].includes(activity.status),
))
const prefilledActivityId = computed(() => {
  const raw = route.query.activityId
  const id = typeof raw === 'string' ? Number.parseInt(raw, 10) : null
  return id && !Number.isNaN(id) ? id : null
})
const isPrefilled = computed(() => prefilledActivityId.value !== null)
const selectedActivity = computed(() =>
  form.activityId !== null ? store.activities.find((item) => item.id === form.activityId) : undefined,
)
const isMultiGroupDraft = computed(() => selectedGroupNames.value.length > 1)
const actionLabel = computed(() => isMultiGroupDraft.value
  ? `制定 ${selectedGroupNames.value.length} 条计划`
  : '制定计划')
const planHint = computed(() => isMultiGroupDraft.value
  ? '选择多个工作组时，系统会按组创建独立的宣传日历条目；后续可在任务中心将这些计划生成执行任务。'
  : '制定后条目会进入宣传日历，原宣传需求将标记为"已转任务"；后续可在任务中心生成执行任务。')
const availableGroups = computed(() => store.workGroups.filter((group) =>
  group.organization === store.currentUser?.organization,
))

const canSubmit = computed(() => Boolean(
  form.publishDate &&
  form.activityId !== null &&
  form.taskName.trim() &&
  form.description.trim() &&
  form.taskType &&
  selectedGroupNames.value.length > 0 &&
  isMinister.value,
))

watch(() => form.activityId, (activityId) => {
  const activity = store.activities.find((item) => item.id === activityId)
  if (activity) {
    if (!form.taskName.trim()) {
      form.taskName = activity.title
    }
    if (!form.description.trim()) {
      form.description = activity.summary
    }
    if (!form.publishDate) {
      form.publishDate = activity.publishDate.slice(0, 10)
    }
  }
})

function applyPrefill() {
  const activityId = prefilledActivityId.value
  if (!activityId || form.activityId !== null) return
  const activity = store.activities.find((item) => item.id === activityId)
  if (activity && ['待处理', '已受理', '待补充'].includes(activity.status)) {
    form.activityId = activityId
    form.taskName = activity.title
    form.description = activity.summary
    form.publishDate = activity.publishDate.slice(0, 10)
  }
}

onMounted(applyPrefill)
watch(() => store.activities.length, applyPrefill)
watch(prefilledActivityId, applyPrefill)

function resetForm() {
  form.publishDate = ''
  form.activityId = null
  form.taskName = ''
  form.description = ''
  form.taskType = ''
  selectedGroupNames.value = []
  submitError.value = ''
  completedMessage.value = ''
}

async function submitForm() {
  submitError.value = ''
  completedMessage.value = ''
  if (!canSubmit.value || form.activityId === null) {
    submitError.value = '请填写预计发布时间、关联宣传需求、计划名称、说明、任务类型，并至少选择一个工作组。'
    return
  }

  submitting.value = true
  const planName = form.taskName.trim()
  const input: CreateCalendarPlanInput = {
    publishDate: form.publishDate,
    activityId: form.activityId,
    taskName: planName,
    description: form.description.trim(),
    taskType: form.taskType,
    groupName: selectedGroupNames.value[0] ?? '',
  }
  try {
    if (isMultiGroupDraft.value) {
      await store.createCalendarPlanBatch(input, selectedGroupNames.value)
    } else {
      await store.createCalendarPlan(input)
    }
    resetForm()
    completedMessage.value = isMultiGroupDraft.value
      ? `计划“${planName}”已按 ${selectedGroupNames.value.length} 个工作组制定完成，并同步到宣传日历。`
      : `计划“${planName}”已制定完成，并同步到宣传日历。`
  } catch (error) {
    submitError.value = error instanceof Error ? error.message : '计划制定失败，请检查网络或当前需求状态。'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="制定计划" />

    <section
      v-if="!isMinister"
      class="app-panel rounded-xl px-5 py-14 text-center"
    >
      <h2 class="text-base font-semibold text-[color:var(--text-primary)]">
        制定计划由主席或部长负责
      </h2>
      <p class="app-text-muted mt-2 text-sm">
        辅导员提交宣传需求，主席部长在此把需求细化成宣传日历条目。之后可在任务中心将计划生成执行任务。
      </p>
    </section>

    <div
      v-if="completedMessage"
      class="flex items-start gap-3 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/35 dark:text-emerald-200"
      role="status"
    >
      <CheckCircle2 class="mt-0.5 h-5 w-5 shrink-0" />
      <p class="text-sm font-medium">
        {{ completedMessage }}
      </p>
    </div>

    <form
      v-if="isMinister"
      class="app-panel overflow-hidden rounded-xl"
      @submit.prevent="submitForm"
    >
      <section class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="mb-4 flex flex-col items-start justify-between gap-3 sm:flex-row">
          <div>
            <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
              计划信息
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              从待处理的宣传需求出发，确定发布时间、任务类型和负责工作组。
            </p>
          </div>
          <span class="app-tag inline-flex h-8 shrink-0 items-center gap-2 rounded-md px-3 text-xs font-medium">
            <CalendarCheck2 class="h-4 w-4" />宣传计划
          </span>
        </div>
        <div class="grid gap-4 md:grid-cols-2">
          <label class="space-y-1.5">
            <span class="text-xs font-medium">预计发布时间 <span class="text-red-500">*</span></span>
            <input
              v-model="form.publishDate"
              type="date"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
          </label>
          <label class="space-y-1.5">
            <span class="text-xs font-medium">关联宣传需求 <span class="text-red-500">*</span></span>
            <select
              v-if="!isPrefilled"
              v-model.number="form.activityId"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                :value="null"
                disabled
              >请选择待处理的宣传需求</option>
              <option
                v-for="activity in acceptedActivities"
                :key="activity.id"
                :value="activity.id"
              >{{ activity.title }}</option>
            </select>
            <div
              v-else-if="selectedActivity"
              class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
            >
              <p class="text-sm font-medium text-[color:var(--text-primary)]">
                {{ selectedActivity.title }}
              </p>
              <p class="app-text-muted mt-1 line-clamp-2 text-xs">
                {{ selectedActivity.summary }}
              </p>
              <p class="app-text-soft mt-2 text-[11px]">
                期望发布：{{ selectedActivity.publishDate.slice(0, 10) }} · 宣传形式：{{ selectedActivity.columnName }}
              </p>
            </div>
            <p
              v-if="isPrefilled"
              class="app-text-soft text-[11px]"
            >
              已从宣传需求带入，如需更换请返回需求列表重新选择。
            </p>
          </label>
          <label class="space-y-1.5 md:col-span-2">
            <span class="text-xs font-medium">计划名称 <span class="text-red-500">*</span></span>
            <input
              v-model="form.taskName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              maxlength="80"
              placeholder="例如：学院品牌活动新闻稿统稿"
              required
            >
          </label>
          <label class="space-y-1.5">
            <span class="text-xs font-medium">任务类型 <span class="text-red-500">*</span></span>
            <select
              v-model="form.taskType"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                value=""
                disabled
              >请选择任务类型</option>
              <option
                v-for="option in taskTypeOptions"
                :key="option"
                :value="option"
              >{{ option }}</option>
            </select>
          </label>
          <label class="space-y-1.5 md:col-span-2">
            <span class="text-xs font-medium">计划说明 <span class="text-red-500">*</span></span>
            <textarea
              v-model="form.description"
              class="app-input min-h-24 w-full resize-y rounded-lg px-3 py-2.5 text-sm"
              maxlength="1000"
              placeholder="写清交付要求、素材范围和注意事项"
              required
            />
          </label>
        </div>
      </section>

      <section class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="mb-4">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            工作组
          </h2>
          <p class="app-text-muted mt-1 text-xs">
            {{ planHint }}
          </p>
        </div>
        <fieldset class="space-y-2">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <legend class="text-xs font-medium">
              负责工作组（可多选） <span class="text-red-500">*</span>
            </legend>
            <span class="app-tag rounded-md px-2 py-1 text-xs">已选 {{ selectedGroupNames.length }} 个</span>
          </div>
          <div class="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
            <label
              v-for="group in availableGroups"
              :key="group.id"
              class="flex min-h-10 cursor-pointer items-center gap-2 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-3 py-2 text-sm"
            >
              <input
                v-model="selectedGroupNames"
                type="checkbox"
                :value="group.name"
                class="size-4 accent-[color:var(--accent)]"
              >
              <span class="min-w-0">
                <strong class="block truncate font-medium">{{ group.name }}</strong>
                <span class="app-text-soft block truncate text-[11px]">{{ group.organization }}</span>
              </span>
            </label>
          </div>
        </fieldset>
      </section>

      <div class="flex flex-col-reverse items-stretch justify-between gap-3 bg-[color:var(--surface-secondary)] px-4 py-3 sm:flex-row sm:items-center sm:px-5">
        <p
          v-if="submitError"
          class="text-sm text-red-600 dark:text-red-300"
          role="alert"
        >
          {{ submitError }}
        </p>
        <p
          v-else
          class="app-text-muted text-xs"
        >
          写操作失败时不会生成本地假数据。
        </p>
        <div class="flex gap-2 sm:shrink-0">
          <button
            type="button"
            class="btn-secondary inline-flex h-10 flex-1 items-center justify-center gap-2 rounded-lg px-4 text-sm sm:flex-none"
            :disabled="submitting"
            @click="resetForm"
          >
            <RotateCcw class="h-4 w-4" />重置
          </button>
          <button
            type="submit"
            class="btn-primary inline-flex h-10 flex-[1.3] items-center justify-center gap-2 rounded-lg px-6 text-sm font-medium sm:flex-none"
            :disabled="submitting || !canSubmit"
          >
            <Save class="h-4 w-4" />
            {{ submitting ? '保存中…' : actionLabel }}
          </button>
        </div>
      </div>
    </form>
  </div>
</template>
