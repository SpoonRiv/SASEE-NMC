<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Archive, ExternalLink, RotateCcw, Search, UsersRound } from '@lucide/vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import { displayBusinessText } from '@/utils/display'
import type { ResultDecision, Task, TaskParticipant, TaskPublicationStatus, TaskStatus, User } from '@/types/domain'

const store = useAppStore()
const route = useRoute()
const selectedTaskId = ref<number | null>(Number(route.query.task) || null)
const keyword = ref('')
const statusFilter = ref<TaskStatus | ''>('')
const publicationFilter = ref<TaskPublicationStatus | ''>('')
const showCompletedTasks = ref(false)
const actionMessage = ref('')
const actionError = ref('')
const actionBusy = ref(false)
const detailPanel = ref<HTMLElement | null>(null)
const isCounselor = computed(() => store.currentUser?.role === 'COUNSELOR')

const assignmentGroup = ref('')
const assignmentParticipants = ref<TaskParticipant[]>([])
const archiveTitle = ref('')
const archiveLink = ref('')
const reopenReason = ref('')
const resultType = ref('文件或链接')
const resultFileName = ref('')
const resultLink = ref('')
const reviewComment = ref('')

const filteredTasks = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()
  return store.taskCenterItems
    .filter((task) => {
      if (!showCompletedTasks.value && task.status === '已完成') {
        return false
      }
      const activity = store.activities.find((item) => item.id === task.activityId)
      const participantText = store.taskParticipants(task).map((item) => `${item.userName} ${item.division}`).join(' ')
      const matchesKeyword = !query || [
        task.taskName,
        task.description ?? '',
        task.taskType,
        task.groupName,
        task.assigneeName,
        task.reviewerName,
        activity?.title ?? '',
        participantText,
      ].some((value) => value.toLocaleLowerCase().includes(query))
      return matchesKeyword &&
        (!statusFilter.value || task.status === statusFilter.value) &&
        (!publicationFilter.value || task.publicationStatus === publicationFilter.value)
    })
    .sort((left, right) => {
      const actionableOrder = Number(store.isTaskActionable(right)) - Number(store.isTaskActionable(left))
      return actionableOrder || left.deadline.localeCompare(right.deadline) || left.id - right.id
    })
})

const selectedTask = computed(() =>
  filteredTasks.value.find((task) => task.id === selectedTaskId.value) ?? filteredTasks.value[0] ?? null,
)
const selectedActivity = computed(() =>
  store.activities.find((item) => item.id === selectedTask.value?.activityId) ?? null,
)
const selectedParticipants = computed(() => selectedTask.value ? store.taskParticipants(selectedTask.value) : [])
const selectedHours = computed(() =>
  store.visibleWorkHours.filter((item) => item.taskId === selectedTask.value?.id),
)
const latestSubmission = computed(() => selectedTask.value
  ? store.latestSubmissionForTask(selectedTask.value.id)
  : null)
const assignmentParticipantIds = computed(() => new Set(assignmentParticipants.value.map((item) => item.userId)))
const hasActiveFilters = computed(() => Boolean(
  keyword.value.trim() || statusFilter.value || publicationFilter.value || showCompletedTasks.value,
))
const canEditAssignment = computed(() => Boolean(
  selectedTask.value &&
  selectedTask.value.status !== '已完成' &&
  store.currentUser?.role !== 'COUNSELOR' &&
  store.roleCapabilities.canAssignMember &&
  (store.currentUser?.role !== 'MINISTER' ||
    selectedActivity.value?.organization === store.currentUser.organization) &&
  (store.currentUser?.role !== 'LEADER' || store.currentUser.managedGroups.includes(selectedTask.value.groupName)),
))
const canEditGroup = computed(() => store.currentUser?.role === 'MINISTER')
const canSubmitResult = computed(() => {
  const task = selectedTask.value
  const user = store.currentUser
  return Boolean(
    task && user && user.role !== 'COUNSELOR' && task.publicationStatus === '已发布' &&
    ['待提交', '退回修改'].includes(task.reviewStage ?? '待提交') &&
    store.taskParticipants(task).some((item) => item.userId === user.id || item.userName === user.name),
  )
})
const canReviewResult = computed(() => Boolean(
  selectedTask.value && latestSubmission.value && store.currentUser?.role === 'MINISTER' &&
  store.canReviewSubmission(selectedTask.value),
))
const canPublishDraft = computed(() => Boolean(
  selectedTask.value?.publicationStatus === '草稿' &&
  store.currentUser?.role === 'MINISTER' &&
  selectedTask.value.groupName &&
  selectedParticipants.value.length > 0 &&
  selectedParticipants.value.filter((participant) => participant.isPrimary).length === 1 &&
  selectedParticipants.value.every((participant) => participant.division.trim()),
))
const nextProgressStatus = computed(() => selectedTask.value ? store.nextTaskStatus(selectedTask.value) : null)
const canAdvanceProgress = computed(() => Boolean(
  selectedTask.value?.publicationStatus === '已发布' &&
  nextProgressStatus.value &&
  store.currentUser?.role !== 'COUNSELOR' &&
  store.roleCapabilities.canManageProgress,
))
const progressActionLabel = computed(() => {
  if (nextProgressStatus.value === '进行中') return '开始推进任务'
  if (nextProgressStatus.value === '待填报工时') return '完成执行，进入工作积分填报'
  if (nextProgressStatus.value === '待整理归档') return '完成执行，进入归档'
  return ''
})
const canShowArchive = computed(() => Boolean(
  selectedTask.value &&
  store.currentUser?.role === 'MINISTER' &&
  selectedActivity.value?.organization === store.currentUser.organization &&
  selectedTask.value.status !== '已完成',
))
const archiveReady = computed(() => Boolean(selectedTask.value && store.canArchiveTask(selectedTask.value)))

watch(filteredTasks, (items) => {
  if (!items.some((task) => task.id === selectedTaskId.value)) {
    selectedTaskId.value = items[0]?.id ?? null
  }
}, { immediate: true })

watch(statusFilter, (status) => {
  if (status === '已完成') {
    showCompletedTasks.value = true
  }
})

watch(() => route.query.task, (taskId) => {
  const normalizedId = Number(taskId)
  if (normalizedId) selectedTaskId.value = normalizedId
})

watch(selectedTask, (task) => {
  assignmentGroup.value = task?.groupName ?? ''
  assignmentParticipants.value = task ? store.taskParticipants(task).map((item) => ({ ...item })) : []
  archiveTitle.value = task?.archiveTitle ?? ''
  archiveLink.value = task?.archiveLink ?? ''
  reopenReason.value = ''
  resultFileName.value = ''
  resultLink.value = ''
  reviewComment.value = ''
  actionMessage.value = ''
  actionError.value = ''
  void nextTick(() => {
    if (detailPanel.value) detailPanel.value.scrollTop = 0
  })
}, { immediate: true })

function activityTitle(task: Task) {
  return store.activities.find((item) => item.id === task.activityId)?.title ?? '未关联活动'
}

function selectTask(taskId: number) {
  selectedTaskId.value = taskId
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
  publicationFilter.value = ''
  showCompletedTasks.value = false
}

function toggleCompletedTasks() {
  showCompletedTasks.value = !showCompletedTasks.value
  if (!showCompletedTasks.value && statusFilter.value === '已完成') {
    statusFilter.value = ''
  }
}

function toggleAssignmentParticipant(user: User) {
  const index = assignmentParticipants.value.findIndex((item) => item.userId === user.id)
  if (index >= 0) {
    const wasPrimary = assignmentParticipants.value[index]?.isPrimary
    assignmentParticipants.value.splice(index, 1)
    if (wasPrimary && assignmentParticipants.value[0]) {
      assignmentParticipants.value[0].isPrimary = true
    }
    return
  }
  assignmentParticipants.value.push({
    userId: user.id,
    userName: user.name,
    division: '',
    isPrimary: assignmentParticipants.value.length === 0,
  })
}

function setAssignmentPrimary(userId: number) {
  assignmentParticipants.value.forEach((participant) => {
    participant.isPrimary = participant.userId === userId
  })
}

async function runAction(action: () => Promise<unknown>, successMessage: string) {
  actionError.value = ''
  actionMessage.value = ''
  actionBusy.value = true
  try {
    await action()
    actionMessage.value = successMessage
  } catch (error) {
    actionError.value = error instanceof Error ? displayBusinessText(error.message) : '操作失败，请稍后重试。'
  } finally {
    actionBusy.value = false
  }
}

async function saveAssignment() {
  const task = selectedTask.value
  if (!task) return
  const groupName = canEditGroup.value ? assignmentGroup.value : task.groupName
  if (!groupName) {
    actionError.value = '请选择工作组。'
    return
  }
  if (!assignmentParticipants.value.length ||
      assignmentParticipants.value.filter((item) => item.isPrimary).length !== 1 ||
      assignmentParticipants.value.some((item) => !item.division.trim())) {
    actionError.value = '必须指定一名主要负责人，并填写每位参与人的分工。'
    return
  }
  await runAction(
    () => store.updateTaskAssignment(
      task.id,
      groupName,
      assignmentParticipants.value.map((item) => ({ ...item, division: item.division.trim() })),
    ),
    '执行安排已保存。',
  )
}

async function submitResult() {
  const task = selectedTask.value
  if (!task || (!resultFileName.value.trim() && !resultLink.value.trim())) {
    actionError.value = '请填写成果名称或成果链接。'
    return
  }
  await runAction(
    () => store.submitResult(task.id, {
      type: resultType.value.trim() || '文件或链接',
      fileName: resultFileName.value.trim() || '成果链接',
      link: resultLink.value.trim() || undefined,
    }),
    '新成果版本已提交，历史版本仍会保留。',
  )
  resultFileName.value = ''
  resultLink.value = ''
}

async function reviewResult(decision: ResultDecision) {
  const submission = latestSubmission.value
  if (!submission || !reviewComment.value.trim()) {
    actionError.value = '请先填写审核意见。'
    return
  }
  await runAction(
    () => store.reviewSubmission(submission.id, decision, reviewComment.value),
    decision === '通过' ? '审核意见已记录。' : decision === '待定' ? '已标记为待定。' : '成果已退回修订。',
  )
  reviewComment.value = ''
}

async function publishDraft() {
  const task = selectedTask.value
  if (!task) return
  await runAction(() => store.publishDraft(task.id), '任务已正式发布并同步宣传日历。')
}

async function advanceProgress() {
  const task = selectedTask.value
  const status = nextProgressStatus.value
  if (!task || !status) return
  const successMessage = status === '进行中'
    ? '任务已开始推进。'
    : status === '待填报工时'
      ? '执行已完成，请参与人填报工作积分。'
      : '执行已完成，可整理归档。'
  await runAction(() => store.updateTaskStatus(task.id, status), successMessage)
}

async function saveArchive() {
  const task = selectedTask.value
  if (!task || !archiveTitle.value.trim() || !archiveLink.value.trim()) {
    actionError.value = '请完整填写归档标题和正式发布链接。'
    return
  }
  await runAction(
    () => store.saveArchive(task.id, archiveTitle.value, archiveLink.value),
    '任务已完成归档。',
  )
}

async function reopenTask() {
  const task = selectedTask.value
  if (!task || !reopenReason.value.trim()) {
    actionError.value = '请填写重新打开的原因。'
    return
  }
  await runAction(() => store.reopenTask(task.id, reopenReason.value), '任务已重新打开并保留原因。')
  reopenReason.value = ''
}
</script>

<template>
  <div class="space-y-3 md:flex md:h-full md:min-h-0 md:flex-col md:space-y-0 md:gap-3">
    <div
      v-if="store.connectionMessage"
      class="shrink-0 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 dark:border-amber-900/60 dark:bg-amber-950/30 dark:text-amber-200"
    >
      {{ store.connectionMessage }}
    </div>

    <section class="app-panel shrink-0 overflow-hidden">
      <h1 class="sr-only">
        任务中心
      </h1>
      <div class="grid gap-2 border-b border-[color:var(--border-soft)] p-3 md:grid-cols-2 xl:grid-cols-[minmax(240px,1fr)_170px_150px_auto]">
        <label class="relative">
          <span class="sr-only">搜索任务</span>
          <Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
          <input
            v-model="keyword"
            type="search"
            class="app-input h-9 w-full pr-3 pl-9 text-sm"
            placeholder="搜索任务、活动、成员或分工"
          >
        </label>
        <select
          v-model="statusFilter"
          class="app-input h-9 px-3 text-sm"
          aria-label="筛选任务状态"
        >
          <option value="">
            全部业务状态
          </option>
          <option
            v-for="state in store.workflowStates"
            :key="state.code"
            :value="state.code"
          >
            {{ displayBusinessText(state.code) }}
          </option>
        </select>
        <select
          v-model="publicationFilter"
          class="app-input h-9 px-3 text-sm"
          aria-label="筛选发布状态"
        >
          <option value="">
            全部发布状态
          </option><option value="草稿">
            草稿
          </option><option value="已发布">
            已发布
          </option>
        </select>
        <div class="flex flex-wrap items-center justify-end gap-2 text-xs">
          <span class="app-tag rounded-md px-2.5 py-1.5">待我处理 {{ store.todoTaskCount }}</span>
          <button
            type="button"
            class="inline-flex h-9 items-center justify-center rounded-md border px-3 text-xs font-medium transition disabled:cursor-not-allowed disabled:opacity-50"
            :class="showCompletedTasks
              ? 'border-[color:var(--accent)] bg-[color:var(--accent-soft)] text-[color:var(--accent)]'
              : 'border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] text-[color:var(--text-secondary)]'"
            :aria-pressed="showCompletedTasks"
            :disabled="store.completedTaskCount === 0"
            @click="toggleCompletedTasks"
          >
            {{ showCompletedTasks ? '隐藏已完成' : '显示已完成' }} {{ store.completedTaskCount }}
          </button>
          <button
            type="button"
            class="btn-secondary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
            :disabled="!hasActiveFilters"
            @click="resetFilters"
          >
            <RotateCcw class="h-4 w-4" />重置
          </button>
        </div>
      </div>
    </section>

    <div class="grid min-h-0 flex-1 gap-3 md:grid-cols-[minmax(220px,0.7fr)_minmax(0,1.3fr)] md:items-stretch md:overflow-hidden">
      <section class="app-panel min-w-0 overflow-hidden md:flex md:h-full md:min-h-0 md:flex-col">
        <header class="shrink-0 border-b border-[color:var(--border-soft)] px-4 py-3 text-xs text-[color:var(--text-secondary)]">
          当前显示 {{ filteredTasks.length }} 项
          <span v-if="!showCompletedTasks && store.completedTaskCount">
            · 已完成任务默认隐藏
          </span>
        </header>
        <div
          v-if="filteredTasks.length"
          class="app-scroll-area grid content-start gap-2 p-3 sm:grid-cols-2 md:min-h-0 md:flex-1 md:grid-cols-1 md:overflow-y-auto"
        >
          <button
            v-for="task in filteredTasks"
            :key="task.id"
            type="button"
            class="w-full rounded-lg border p-3 text-left transition"
            :class="selectedTask?.id === task.id ? 'border-blue-400 bg-blue-50 dark:bg-blue-950/25' : 'border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)]'"
            @click="selectTask(task.id)"
          >
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <p class="truncate text-sm font-medium text-[color:var(--text-primary)]">
                  {{ task.taskName }}
                </p>
                <p class="app-text-muted mt-1 truncate text-xs">
                  {{ activityTitle(task) }} · {{ task.groupName || '未分组' }}
                </p>
              </div>
              <StatusChip :label="task.publicationStatus || '已发布'" />
            </div>
            <div class="mt-2 flex flex-wrap items-center gap-2 text-xs">
              <StatusChip :label="task.status" />
              <span
                v-if="task.status !== '已完成'"
                class="rounded px-1.5 py-0.5 text-[11px]"
                :class="store.isTaskActionable(task)
                  ? 'bg-blue-50 text-blue-700 dark:bg-blue-950/35 dark:text-blue-200'
                  : 'bg-[color:var(--surface-tertiary)] text-[color:var(--text-secondary)]'"
              >{{ store.isTaskActionable(task) ? '待我处理' : '等待其他环节' }}</span>
              <span class="app-text-soft ml-auto">截止 {{ task.deadline.slice(0, 10) }}</span>
            </div>
          </button>
        </div>
        <div
          v-else
          class="px-4 py-14 text-center text-sm text-[color:var(--text-secondary)] md:flex md:min-h-0 md:flex-1 md:items-center md:justify-center"
        >
          没有匹配的任务。
        </div>
      </section>

      <article
        v-if="selectedTask"
        ref="detailPanel"
        class="app-panel app-scroll-area min-w-0 overflow-hidden md:h-full md:min-h-0 md:overflow-y-auto"
      >
        <header class="border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div class="min-w-0">
              <p class="app-text-soft text-xs">
                {{ selectedActivity?.title || '未关联活动' }}
              </p>
              <h2 class="mt-1 text-lg font-semibold text-[color:var(--text-primary)]">
                {{ selectedTask.taskName }}
              </h2>
            </div>
            <div class="flex flex-wrap gap-2">
              <StatusChip :label="selectedTask.publicationStatus || '已发布'" /><StatusChip :label="selectedTask.status" />
            </div>
          </div>
          <p class="app-text-muted mt-3 whitespace-pre-wrap text-sm leading-6">
            {{ selectedTask.description || '暂未填写任务说明。' }}
          </p>
        </header>

        <dl class="grid grid-cols-2 gap-x-4 gap-y-3 border-b border-[color:var(--border-soft)] px-4 py-4 text-xs sm:grid-cols-3 sm:px-5">
          <div>
            <dt class="app-text-soft">
              工作组
            </dt><dd class="mt-1 font-medium">
              {{ selectedTask.groupName || '待分配' }}
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              任务负责人
            </dt><dd class="mt-1 font-medium">
              {{ selectedTask.reviewerName || '待指定' }}
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              截止时间
            </dt><dd class="mt-1 font-medium">
              {{ selectedTask.deadline }}
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              是否填工作积分
            </dt><dd class="mt-1">
              {{ selectedTask.needWorkHour ? '需要' : '不需要' }}
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              创建人
            </dt><dd class="mt-1">
              {{ selectedTask.createdByName || '—' }}
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              成果审核
            </dt>
            <dd class="mt-1">
              <StatusChip :label="selectedTask.reviewStage || '待提交'" />
            </dd>
          </div>
          <div>
            <dt class="app-text-soft">
              绩效权重
            </dt>
            <dd class="mt-1 font-medium">
              {{ selectedTask.performanceWeight ?? 1 }}
            </dd>
          </div>
        </dl>

        <section class="border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
          <div class="mb-3 flex items-center gap-2">
            <UsersRound class="h-4 w-4 text-[color:var(--accent)]" /><h3 class="text-sm font-semibold">
              参与人和分工
            </h3>
          </div>
          <div
            v-if="selectedParticipants.length"
            class="grid gap-2 sm:grid-cols-2"
          >
            <div
              v-for="participant in selectedParticipants"
              :key="participant.userId"
              class="rounded-lg bg-[color:var(--surface-secondary)] p-3 text-sm"
            >
              <div class="flex items-center gap-2">
                <strong class="font-medium">{{ participant.userName }}</strong><span
                  v-if="participant.isPrimary"
                  class="app-tag rounded px-1.5 py-0.5 text-[10px]"
                >主要负责人</span>
              </div>
              <p class="app-text-muted mt-1 text-xs leading-5">
                {{ participant.division || '待补充分工' }}
              </p>
            </div>
          </div>
          <p
            v-else
            class="app-text-muted text-xs"
          >
            尚未分配参与人。
          </p>
        </section>

        <section class="border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
          <div class="mb-3 flex items-center justify-between gap-3">
            <div class="flex items-center gap-2">
              <Archive class="h-4 w-4 text-[color:var(--accent)]" /><h3 class="text-sm font-semibold">
                工作积分与归档
              </h3>
            </div><span class="app-tag rounded px-2 py-1 text-xs">工作积分 {{ selectedHours.length }} 条</span>
          </div>
          <div class="grid gap-2 sm:grid-cols-2">
            <div
              v-for="record in selectedHours"
              :key="record.id"
              class="flex items-center justify-between gap-3 rounded-lg bg-[color:var(--surface-secondary)] px-3 py-2 text-xs"
            >
              <span class="truncate">{{ record.userName }} · {{ record.workDate }}</span><span class="app-text-muted shrink-0">{{ record.hours }} 积分 · {{ record.reviewStatus }}</span>
            </div>
          </div>
          <a
            v-if="selectedTask.archiveLink"
            :href="selectedTask.archiveLink"
            target="_blank"
            rel="noreferrer"
            class="mt-3 inline-flex items-center gap-1 text-xs text-[color:var(--accent)] hover:underline"
          ><ExternalLink class="h-3.5 w-3.5" />{{ selectedTask.archiveTitle || '查看归档链接' }}</a>
          <p
            v-if="selectedTask.reopenReason"
            class="mt-3 rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800 dark:bg-amber-950/30 dark:text-amber-200"
          >
            最近重开原因：{{ selectedTask.reopenReason }}
          </p>
        </section>

        <section class="space-y-3 px-4 py-4 sm:px-5">
          <h3 class="text-sm font-semibold">
            当前可办理操作
          </h3>

          <details
            v-if="canEditAssignment"
            class="rounded-lg border border-[color:var(--border-soft)]"
            open
          >
            <summary class="cursor-pointer px-3 py-2.5 text-sm font-medium">
              {{ canEditGroup ? '调整工作组、参与人和分工' : '调整参与人和分工' }}
            </summary>
            <div class="space-y-3 border-t border-[color:var(--border-soft)] p-3">
              <select
                v-if="canEditGroup"
                v-model="assignmentGroup"
                class="app-input h-9 w-full px-3 text-sm"
              >
                <option value="">
                  选择工作组
                </option><option
                  v-for="group in store.workGroups"
                  :key="group.id"
                  :value="group.name"
                >
                  {{ group.name }}
                </option>
              </select>
              <p
                v-else
                class="rounded-md bg-[color:var(--surface-secondary)] px-3 py-2 text-xs"
              >
                工作组：{{ selectedTask.groupName }}（组长只能调整本组参与人）
              </p>
              <div
                v-if="canEditAssignment"
                class="grid gap-2 sm:grid-cols-2"
              >
                <button
                  v-for="member in store.assignableUsers"
                  :key="member.id"
                  type="button"
                  class="rounded-lg border px-3 py-2 text-left text-xs"
                  :class="assignmentParticipantIds.has(member.id) ? 'border-blue-400 bg-blue-50 dark:bg-blue-950/25' : 'border-[color:var(--border-soft)]'"
                  @click="toggleAssignmentParticipant(member)"
                >
                  {{ member.name }} · {{ member.postName }}
                </button>
              </div>
              <template v-if="canEditAssignment">
                <div
                  v-for="participant in assignmentParticipants"
                  :key="participant.userId"
                  class="grid gap-2 sm:grid-cols-[140px_minmax(0,1fr)] sm:items-center"
                >
                  <label class="flex items-center gap-2 text-xs"><input
                    :checked="participant.isPrimary"
                    type="radio"
                    name="assignment-primary"
                    @change="setAssignmentPrimary(participant.userId)"
                  >{{ participant.userName }}<span v-if="participant.isPrimary">（主要）</span></label>
                  <input
                    v-model="participant.division"
                    class="app-input h-9 px-3 text-xs"
                    placeholder="具体分工"
                  >
                </div>
              </template>
              <button
                type="button"
                class="btn-primary h-9 w-full rounded-md text-sm"
                :disabled="actionBusy"
                @click="saveAssignment"
              >
                保存执行安排
              </button>
            </div>
          </details>

          <details
            v-if="canSubmitResult"
            class="rounded-lg border border-[color:var(--border-soft)]"
            open
          >
            <summary class="cursor-pointer px-3 py-2.5 text-sm font-medium">
              提交新成果版本
            </summary>
            <div class="grid gap-2 border-t border-[color:var(--border-soft)] p-3 sm:grid-cols-2">
              <input
                v-model="resultType"
                class="app-input h-9 px-3 text-sm"
                placeholder="成果类型"
              >
              <input
                v-model="resultFileName"
                class="app-input h-9 px-3 text-sm"
                placeholder="文件或成果名称"
              >
              <input
                v-model="resultLink"
                class="app-input h-9 px-3 text-sm sm:col-span-2"
                placeholder="成果链接（可选）"
              >
              <button
                type="button"
                class="btn-primary h-9 rounded-md text-sm sm:col-span-2"
                :disabled="actionBusy"
                @click="submitResult"
              >
                提交成果版本
              </button>
            </div>
          </details>

          <details
            v-if="canReviewResult"
            class="rounded-lg border border-[color:var(--border-soft)]"
            open
          >
            <summary class="cursor-pointer px-3 py-2.5 text-sm font-medium">
              办理 {{ selectedTask.reviewStage }}
            </summary>
            <div class="space-y-2 border-t border-[color:var(--border-soft)] p-3">
              <textarea
                v-model="reviewComment"
                class="app-input min-h-20 w-full px-3 py-2 text-sm"
                placeholder="审核意见（必填）"
              />
              <div class="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  class="btn-success h-9 rounded-md text-xs"
                  :disabled="actionBusy"
                  @click="reviewResult('通过')"
                >
                  通过
                </button>
                <button
                  type="button"
                  class="btn-danger h-9 rounded-md text-xs"
                  :disabled="actionBusy"
                  @click="reviewResult('不通过')"
                >
                  不通过
                </button>
              </div>
            </div>
          </details>

          <button
            v-if="canPublishDraft"
            type="button"
            class="btn-primary h-10 w-full rounded-md text-sm"
            :disabled="actionBusy"
            @click="publishDraft"
          >
            发布到宣传日历
          </button>

          <button
            v-if="canAdvanceProgress"
            type="button"
            class="btn-primary h-10 w-full rounded-md text-sm"
            :disabled="actionBusy"
            @click="advanceProgress"
          >
            {{ progressActionLabel }}
          </button>

          <details
            v-if="canShowArchive"
            class="rounded-lg border border-[color:var(--border-soft)]"
          >
            <summary class="cursor-pointer px-3 py-2.5 text-sm font-medium">
              完成任务归档
            </summary>
            <div class="space-y-2 border-t border-[color:var(--border-soft)] p-3">
              <p
                v-if="!archiveReady"
                class="rounded-md bg-amber-50 px-3 py-2 text-xs text-amber-800 dark:bg-amber-950/30 dark:text-amber-200"
              >
                任务需先进入“待整理归档”，需要工作积分时还应确保所有参与人的工作积分均审核通过。
              </p>
              <input
                v-model="archiveTitle"
                class="app-input h-9 w-full px-3 text-sm"
                placeholder="归档标题"
              >
              <input
                v-model="archiveLink"
                class="app-input h-9 w-full px-3 text-sm"
                placeholder="正式发布链接"
              >
              <button
                type="button"
                class="btn-success h-9 w-full rounded-md text-sm"
                :disabled="actionBusy || !archiveReady"
                @click="saveArchive"
              >
                确认归档
              </button>
            </div>
          </details>

          <details
            v-if="store.canReopenTask(selectedTask)"
            class="rounded-lg border border-[color:var(--border-soft)]"
          >
            <summary class="cursor-pointer px-3 py-2.5 text-sm font-medium">
              重新打开已完成任务
            </summary>
            <div class="space-y-2 border-t border-[color:var(--border-soft)] p-3">
              <textarea
                v-model="reopenReason"
                class="app-input min-h-20 w-full px-3 py-2 text-sm"
                placeholder="重新打开原因（必填）"
              /><button
                type="button"
                class="btn-danger h-9 w-full rounded-md text-sm"
                :disabled="actionBusy"
                @click="reopenTask"
              >
                重新打开
              </button>
            </div>
          </details>

          <p
            v-if="actionMessage"
            class="rounded-md bg-emerald-50 px-3 py-2 text-sm text-emerald-700 dark:bg-emerald-950/30 dark:text-emerald-200"
            role="status"
          >
            {{ actionMessage }}
          </p>
          <p
            v-if="actionError"
            class="rounded-md bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200"
            role="alert"
          >
            {{ actionError }}
          </p>
          <p
            v-if="!canEditAssignment && !canSubmitResult && !canReviewResult && !canPublishDraft && !canAdvanceProgress && !canShowArchive && !store.canReopenTask(selectedTask)"
            class="app-text-muted rounded-md bg-[color:var(--surface-secondary)] px-3 py-2 text-xs"
          >
            {{ isCounselor
              ? '辅导员在任务中心仅查看进度；工作积分审核请前往“工作积分”。'
              : '当前账号在此任务上没有可办理操作。' }}
          </p>
        </section>
      </article>
    </div>
  </div>
</template>
