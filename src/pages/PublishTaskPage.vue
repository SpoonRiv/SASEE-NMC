<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { CalendarCheck2, CheckCircle2, RotateCcw, Save, Send } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { Task, TaskParticipant, User } from '@/types/domain'

const store = useAppStore()
const submitting = ref(false)
const submitError = ref('')
const completedMessage = ref('')
const participants = ref<TaskParticipant[]>([])

const taskTypeOptions = ['新闻稿', '推文', '摄影', '视频', '设计', '采访', '资料整理']

const form = reactive({
  publishDate: '',
  activityId: null as number | null,
  taskName: '',
  description: '',
  taskType: '',
  groupName: '',
  reviewerName: '',
  deadline: '',
  priority: '中' as Task['priority'],
  performanceWeight: 1,
  needWorkHour: true,
})

const publicationStatus = computed(() =>
  store.currentUser?.role === 'COUNSELOR' ? '已发布' as const : '草稿' as const,
)
const isFormalPublish = computed(() => publicationStatus.value === '已发布')
const counselorDrafts = computed(() => store.visibleTaskItems.filter((task) => task.publicationStatus === '草稿'))
const canAssignParticipants = computed(() => store.roleCapabilities.canAssignMember)
const actionLabel = computed(() => isFormalPublish.value ? '正式发布' : '保存草稿')
const participantIds = computed(() => new Set(participants.value.map((item) => item.userId)))
const primaryParticipant = computed(() => participants.value.find((item) => item.isPrimary) ?? null)
const reviewerOptions = computed(() => {
  const names = [
    store.currentUser?.name,
    ...store.workGroups.flatMap((group) => [group.leaderName, ...group.managerNames]),
  ].filter((name): name is string => Boolean(name && name !== '待补充'))
  return [...new Set(names)]
})

const hasValidParticipants = computed(() => {
  if (!canAssignParticipants.value) return true
  if (!participants.value.length) {
    return !isFormalPublish.value
  }
  return participants.value.filter((item) => item.isPrimary).length === 1 &&
    participants.value.every((item) => item.division.trim()) && Boolean(form.groupName)
})

const canSubmit = computed(() => Boolean(
  form.publishDate &&
  form.activityId !== null &&
  form.taskName.trim() &&
  form.description.trim() &&
  form.taskType &&
    form.deadline &&
    form.performanceWeight >= 0.1 &&
    form.performanceWeight <= 10 &&
  hasValidParticipants.value &&
    (!isFormalPublish.value || (form.groupName && (!canAssignParticipants.value || (form.reviewerName && participants.value.length)))),
))

function selectGroup() {
  const group = store.workGroups.find((item) => item.name === form.groupName)
  if (group?.leaderName) {
    form.reviewerName = group.leaderName
  }
}

function toggleParticipant(user: User) {
  const index = participants.value.findIndex((item) => item.userId === user.id)
  if (index >= 0) {
    const wasPrimary = participants.value[index]?.isPrimary
    participants.value.splice(index, 1)
    if (wasPrimary && participants.value[0]) {
      participants.value[0].isPrimary = true
    }
    return
  }
  participants.value.push({
    userId: user.id,
    userName: user.name,
    division: '',
    isPrimary: participants.value.length === 0,
  })
}

function setPrimary(userId: number) {
  participants.value.forEach((participant) => {
    participant.isPrimary = participant.userId === userId
  })
}

function resetForm() {
  form.publishDate = ''
  form.activityId = null
  form.taskName = ''
  form.description = ''
  form.taskType = ''
  form.groupName = ''
  form.reviewerName = store.currentUser?.name ?? ''
  form.deadline = ''
  form.priority = '中'
  form.performanceWeight = 1
  form.needWorkHour = true
  participants.value = []
  submitError.value = ''
  completedMessage.value = ''
}

function draftReady(task: Task) {
  const taskParticipants = store.taskParticipants(task)
  return Boolean(task.groupName && taskParticipants.length && taskParticipants.some((item) => item.isPrimary))
}

async function publishExistingDraft(task: Task) {
  submitError.value = ''
  completedMessage.value = ''
  if (!draftReady(task)) {
    submitError.value = '请先在任务中心补齐工作组、参与人和主要负责人。'
    return
  }
  submitting.value = true
  try {
    await store.publishDraft(task.id)
    completedMessage.value = `任务“${task.taskName}”已正式发布并同步宣传日历。`
  } catch (error) {
    submitError.value = error instanceof Error ? error.message : '发布失败，请稍后重试。'
  } finally {
    submitting.value = false
  }
}

async function submitForm() {
  submitError.value = ''
  completedMessage.value = ''
  if (!canSubmit.value || form.activityId === null) {
    submitError.value = isFormalPublish.value
      ? '请完整填写任务信息、工作组、参与人分工和主要负责人。'
      : '请至少填写活动、任务内容、时间和基本说明；已选参与人必须补充分工。'
    return
  }
  if (form.deadline.slice(0, 10) > form.publishDate) {
    submitError.value = '任务截止时间不能晚于预计发布时间。'
    return
  }

  submitting.value = true
  const taskName = form.taskName.trim()
  try {
    await store.createDraft({
      publishDate: form.publishDate,
      activityId: form.activityId,
      taskName,
      description: form.description.trim(),
      taskType: form.taskType,
      groupName: form.groupName,
      assigneeName: primaryParticipant.value?.userName ?? '',
      reviewerName: form.reviewerName || store.currentUser?.name || '',
      deadline: form.deadline.replace('T', ' '),
      priority: form.priority,
      performanceWeight: form.performanceWeight,
      needWorkHour: form.needWorkHour,
      publicationStatus: '草稿',
      participants: participants.value.map((item) => ({ ...item, division: item.division.trim() })),
    })
    resetForm()
    completedMessage.value = isFormalPublish.value
      ? `任务“${taskName}”已正式发布并同步日历。`
      : `任务“${taskName}”已保存为草稿，等待辅导员正式发布。`
  } catch (error) {
    submitError.value = error instanceof Error ? error.message : '保存失败，请稍后重试。'
  } finally {
    submitting.value = false
  }
}

if (store.currentUser?.name) {
  form.reviewerName = store.currentUser.name
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader :title="isFormalPublish ? '正式发布任务' : '创建任务草稿'" />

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

    <section
      v-if="isFormalPublish"
      class="app-panel overflow-hidden rounded-xl"
    >
      <div class="flex flex-col items-start justify-between gap-3 border-b border-[color:var(--border-soft)] p-4 sm:flex-row sm:p-5">
        <div>
          <h2 class="text-sm font-semibold">
            待正式发布的草稿
          </h2>
          <p class="app-text-muted mt-1 text-xs">
            主席或部长完成草稿与执行安排后，由辅导员确认发布；发布后自动生成宣传日历。
          </p>
        </div>
        <span class="app-tag inline-flex h-8 shrink-0 items-center gap-2 rounded-md px-3 text-xs font-medium">
          <CalendarCheck2 class="h-4 w-4" />正式发布
        </span>
      </div>
      <div
        v-if="counselorDrafts.length"
        class="grid gap-3 p-3 sm:p-4 lg:grid-cols-2"
      >
        <article
          v-for="task in counselorDrafts"
          :key="task.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-4"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h3 class="truncate text-sm font-semibold">
                {{ task.taskName }}
              </h3>
              <p class="app-text-muted mt-1 text-xs">
                {{ task.groupName || '待分配工作组' }} · 截止 {{ task.deadline }}
              </p>
            </div>
            <span class="app-tag shrink-0 rounded px-2 py-1 text-xs">{{ draftReady(task) ? '待确认' : '待完善' }}</span>
          </div>
          <p class="app-text-muted mt-3 line-clamp-2 text-xs">
            {{ task.description }}
          </p>
          <div class="mt-4 flex flex-col gap-2 sm:flex-row">
            <RouterLink
              :to="{ path: '/tasks', query: { task: String(task.id) } }"
              class="btn-secondary inline-flex h-9 flex-1 items-center justify-center rounded-md px-3 text-sm"
            >
              查看与完善
            </RouterLink>
            <button
              type="button"
              class="btn-primary h-9 flex-1 rounded-md px-3 text-sm"
              :disabled="submitting || !draftReady(task)"
              @click="publishExistingDraft(task)"
            >
              {{ submitting ? '发布中…' : '确认正式发布' }}
            </button>
          </div>
        </article>
      </div>
      <p
        v-else
        class="app-text-muted px-4 py-12 text-center text-sm"
      >
        暂无待发布草稿。
      </p>
      <p
        v-if="submitError"
        class="mx-4 mb-4 rounded-md bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200"
        role="alert"
      >
        {{ submitError }}
      </p>
    </section>

    <form
      v-else
      class="app-panel overflow-hidden rounded-xl"
      @submit.prevent="submitForm"
    >
      <section class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="mb-4 flex flex-col items-start justify-between gap-3 sm:flex-row">
          <div>
            <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
              基本信息
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              明确所属活动、任务内容和计划时间。
            </p>
          </div>
          <span class="app-tag inline-flex h-8 shrink-0 items-center gap-2 rounded-md px-3 text-xs font-medium">
            <CalendarCheck2 class="h-4 w-4" />草稿模式
          </span>
        </div>
        <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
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
            <span class="text-xs font-medium">所属活动 <span class="text-red-500">*</span></span>
            <select
              v-model.number="form.activityId"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                :value="null"
                disabled
              >请选择所属活动</option>
              <option
                v-for="activity in store.visibleActivities"
                :key="activity.id"
                :value="activity.id"
              >{{ activity.title }}</option>
            </select>
          </label>
          <label class="space-y-1.5 md:col-span-2">
            <span class="text-xs font-medium">任务名称 <span class="text-red-500">*</span></span>
            <input
              v-model="form.taskName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              maxlength="80"
              placeholder="例如：学院品牌活动新闻稿统稿"
              required
            >
          </label>
          <label class="space-y-1.5 md:col-span-2 xl:col-span-4">
            <span class="text-xs font-medium">任务内容 / 说明 <span class="text-red-500">*</span></span>
            <textarea
              v-model="form.description"
              class="app-input min-h-24 w-full resize-y rounded-lg px-3 py-2.5 text-sm"
              maxlength="1000"
              placeholder="写清交付要求、素材范围和注意事项"
              required
            />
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
          <label class="space-y-1.5">
            <span class="text-xs font-medium">优先级 <span class="text-red-500">*</span></span>
            <select
              v-model="form.priority"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
            >
              <option value="高">高</option><option value="中">中</option><option value="低">低</option>
            </select>
          </label>
          <label class="space-y-1.5">
            <span class="text-xs font-medium">任务截止时间 <span class="text-red-500">*</span></span>
            <input
              v-model="form.deadline"
              type="datetime-local"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
          </label>
          <label class="space-y-1.5">
            <span class="text-xs font-medium">绩效权重 <span class="text-red-500">*</span></span>
            <input
              v-model.number="form.performanceWeight"
              type="number"
              min="0.1"
              max="10"
              step="0.1"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
            <span class="app-text-soft block text-[11px]">有效工时 × 权重，范围 0.1–10</span>
          </label>
          <label class="flex min-h-10 items-center gap-3 self-end rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-3 py-2.5 text-sm">
            <input
              v-model="form.needWorkHour"
              type="checkbox"
              class="size-4 accent-[color:var(--accent)]"
            >
            需要所有参与人填报并审核工时
          </label>
        </div>
      </section>

      <section class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="mb-4">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            执行安排
          </h2>
          <p class="app-text-muted mt-1 text-xs">
            {{ canAssignParticipants ? '正式发布必须指定工作组、负责人和参与人；草稿可稍后补齐。' : '辅导员只选择工作组，具体执行人由主席、部长或组长分配。' }}
          </p>
        </div>
        <div class="grid gap-4 md:grid-cols-2">
          <label class="space-y-1.5">
            <span class="text-xs font-medium">工作组 <span
              v-if="isFormalPublish"
              class="text-red-500"
            >*</span></span>
            <select
              v-model="form.groupName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              @change="selectGroup"
            >
              <option value="">请选择工作组</option>
              <option
                v-for="group in store.workGroups"
                :key="group.id"
                :value="group.name"
              >{{ group.name }} · {{ group.organization }}</option>
            </select>
          </label>
          <label
            v-if="canAssignParticipants"
            class="space-y-1.5"
          >
            <span class="text-xs font-medium">任务负责人 <span
              v-if="isFormalPublish"
              class="text-red-500"
            >*</span></span>
            <select
              v-model="form.reviewerName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
            >
              <option value="">请选择负责人</option>
              <option
                v-for="name in reviewerOptions"
                :key="name"
                :value="name"
              >{{ name }}</option>
            </select>
          </label>
        </div>

        <div
          v-if="canAssignParticipants"
          class="mt-5"
        >
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h3 class="text-sm font-medium text-[color:var(--text-primary)]">
              参与人、主要负责人和分工
            </h3>
            <span class="app-tag rounded-md px-2 py-1 text-xs">已选 {{ participants.length }} 人</span>
          </div>
          <div class="mt-3 grid gap-2 sm:grid-cols-2 xl:grid-cols-3">
            <button
              v-for="member in store.assignableUsers"
              :key="member.id"
              type="button"
              class="flex items-center justify-between gap-3 rounded-lg border px-3 py-2.5 text-left text-sm"
              :class="participantIds.has(member.id) ? 'border-blue-400 bg-blue-50 dark:bg-blue-950/25' : 'border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)]'"
              @click="toggleParticipant(member)"
            >
              <span class="min-w-0"><strong class="block truncate font-medium">{{ member.name }}</strong><span class="app-text-muted block truncate text-xs">{{ member.postName }}</span></span>
              <span class="shrink-0 text-xs text-[color:var(--accent)]">{{ participantIds.has(member.id) ? '已选择' : '选择' }}</span>
            </button>
          </div>
          <div
            v-if="participants.length"
            class="mt-3 grid gap-2"
          >
            <article
              v-for="participant in participants"
              :key="participant.userId"
              class="grid gap-2 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3 sm:grid-cols-[150px_minmax(0,1fr)] sm:items-center"
            >
              <label class="flex items-center gap-2 text-sm font-medium">
                <input
                  :checked="participant.isPrimary"
                  type="radio"
                  name="primary-participant"
                  class="size-4 accent-[color:var(--accent)]"
                  @change="setPrimary(participant.userId)"
                >
                {{ participant.userName }}
                <span
                  v-if="participant.isPrimary"
                  class="app-tag rounded px-1.5 py-0.5 text-[10px]"
                >主要</span>
              </label>
              <input
                v-model="participant.division"
                class="app-input h-9 min-w-0 px-3 text-sm"
                maxlength="120"
                placeholder="填写该成员的具体分工"
              >
            </article>
          </div>
        </div>
        <p
          v-else
          class="app-text-muted mt-4 rounded-lg bg-[color:var(--surface-secondary)] px-3 py-2.5 text-xs"
        >
          辅导员仅选择工作组；具体参与人由主席、部长或组长后续分配。
        </p>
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
            <component
              :is="isFormalPublish ? Send : Save"
              class="h-4 w-4"
            />
            {{ submitting ? '处理中…' : actionLabel }}
          </button>
        </div>
      </div>
    </form>
  </div>
</template>
