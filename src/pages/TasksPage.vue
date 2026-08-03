<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  Clock3,
  ExternalLink,
  RotateCcw,
  Search,
  UserRound,
} from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { Task, TaskStatus } from '@/types/domain'

const store = useAppStore()
const selectedTaskId = ref<number | null>(null)
const keyword = ref('')
const statusFilter = ref<TaskStatus | ''>('')
const groupFilter = ref('')
const actionMessage = ref('')
const groupDrafts = reactive<Record<number, string>>({})
const assigneeDrafts = reactive<Record<number, string>>({})
const hourDrafts = reactive<Record<number, string>>({})
const hourCommentDrafts = reactive<Record<number, string>>({})
const archiveTitleDrafts = reactive<Record<number, string>>({})
const archiveLinkDrafts = reactive<Record<number, string>>({})

const nextStatusMap: Record<TaskStatus, TaskStatus> = {
  待分配: '进行中',
  进行中: '审核修改中',
  审核修改中: '待填报工时',
  待填报工时: '待整理归档',
  待整理归档: '已完成',
  已完成: '已完成',
}

const filteredTasks = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()
  return store.visibleTaskItems.filter((task) => {
    const activity = store.activities.find((item) => item.id === task.activityId)
    const matchesKeyword =
      !normalizedKeyword ||
      [
        task.taskName,
        task.taskType,
        task.groupName,
        task.assigneeName,
        task.reviewerName,
        activity?.title ?? '',
      ].some((value) => value.toLocaleLowerCase().includes(normalizedKeyword))
    const matchesStatus = !statusFilter.value || task.status === statusFilter.value
    const matchesGroup = !groupFilter.value || task.groupName === groupFilter.value
    return matchesKeyword && matchesStatus && matchesGroup
  })
})

const selectedTask = computed(() =>
  filteredTasks.value.find((task) => task.id === selectedTaskId.value) ??
  filteredTasks.value[0] ??
  null,
)

const selectedActivity = computed(() =>
  store.activities.find((item) => item.id === selectedTask.value?.activityId) ?? null,
)

const selectedTaskHours = computed(() => {
  if (!selectedTask.value) {
    return []
  }
  return store.workHourItems.filter((item) => item.taskId === selectedTask.value?.id)
})

const selectedTaskTotalHours = computed(() =>
  selectedTaskHours.value.reduce((total, item) => total + item.hours, 0),
)

const groupOptions = computed(() =>
  [...new Set(store.visibleTaskItems.map((task) => task.groupName))],
)

const hasActiveFilters = computed(() =>
  Boolean(keyword.value.trim() || statusFilter.value || groupFilter.value),
)

const hasTaskAction = computed(() => {
  const task = selectedTask.value
  if (!task) {
    return false
  }
  return (
    (store.roleCapabilities.canAssignGroup && task.status === '待分配') ||
    (store.roleCapabilities.canAssignMember && task.status === '待分配') ||
    canAdvance(task) ||
    (store.roleCapabilities.canManageProgress && task.status === '审核修改中') ||
    (store.roleCapabilities.canSubmitWorkHours && task.status === '待填报工时') ||
    (store.roleCapabilities.canArchiveTasks && task.status === '待整理归档')
  )
})

watch(
  () => store.visibleTaskItems,
  (items) => {
    if (!items.some((task) => task.id === selectedTaskId.value)) {
      selectedTaskId.value = items[0]?.id ?? null
    }
    items.forEach((task) => {
      groupDrafts[task.id] ||= task.groupName
      assigneeDrafts[task.id] ||= task.assigneeName === '待指派' ? '' : task.assigneeName
      archiveTitleDrafts[task.id] ||= task.archiveTitle ?? ''
      archiveLinkDrafts[task.id] ||= task.archiveLink ?? ''
    })
  },
  { immediate: true, deep: true },
)

watch(filteredTasks, (items) => {
  if (!items.some((task) => task.id === selectedTaskId.value)) {
    selectedTaskId.value = items[0]?.id ?? null
  }
})

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
  groupFilter.value = ''
}

function selectTask(taskId: number) {
  selectedTaskId.value = taskId
  actionMessage.value = ''
}

function activityTitle(task: Task) {
  return store.activities.find((item) => item.id === task.activityId)?.title ?? '未关联活动'
}

function canAdvance(task: Task) {
  if (task.status === '待分配') {
    return store.currentUser?.role === 'MINISTER' || store.currentUser?.role === 'LEADER'
  }
  if (task.status === '进行中') {
    return store.roleCapabilities.canManageProgress
  }
  if (task.status === '审核修改中') {
    return store.currentUser?.role === 'MINISTER'
  }
  return false
}

function nextActionLabel(task: Task) {
  switch (task.status) {
    case '待分配':
      return '开始执行'
    case '进行中':
      return '提交审核'
    case '审核修改中':
      return '审核通过'
    default:
      return '推进任务'
  }
}

async function advanceTask(task: Task) {
  await store.updateTaskStatus(task.id, nextStatusMap[task.status])
  actionMessage.value = '任务阶段已更新。'
}

async function sendBack(taskId: number) {
  await store.updateTaskStatus(taskId, '进行中')
  actionMessage.value = '任务已退回进行中。'
}

function assignGroup(taskId: number) {
  const groupName = groupDrafts[taskId]
  if (!groupName) {
    return
  }
  store.assignTaskGroup(taskId, groupName)
  actionMessage.value = '工作组已更新。'
}

function assignMember(taskId: number) {
  const assigneeName = assigneeDrafts[taskId]
  if (!assigneeName) {
    return
  }
  store.assignTaskMember(taskId, assigneeName)
  actionMessage.value = '执行人已更新。'
}

function submitHours(taskId: number) {
  const hours = Number(hourDrafts[taskId] ?? '')
  if (!hours) {
    actionMessage.value = '请输入有效工时。'
    return
  }
  store.submitWorkHour(taskId, hours, hourCommentDrafts[taskId] ?? '补充本次任务工时说明')
  actionMessage.value = '工时已提交。'
}

function saveArchive(taskId: number) {
  const archiveTitle = archiveTitleDrafts[taskId]
  const archiveLink = archiveLinkDrafts[taskId]
  if (!archiveTitle || !archiveLink) {
    actionMessage.value = '请完整填写归档标题和链接。'
    return
  }
  store.saveArchive(taskId, archiveTitle, archiveLink)
  actionMessage.value = '归档信息已保存。'
}
</script>

<template>
  <div class="space-y-4">
    <PageHeader
      eyebrow="任务协同"
      title="任务中心"
      subtitle="统一查看任务台账、执行关系、当前进度与成果归档。"
    >
      <template #actions>
        <div class="flex items-center gap-2">
          <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">
            待办 {{ store.pendingTasks.length }}
          </span>
          <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">
            已完成 {{ store.completedTaskCount }}
          </span>
        </div>
      </template>
    </PageHeader>

    <div class="grid items-start gap-4 2xl:grid-cols-[minmax(0,1.45fr)_minmax(340px,0.55fr)]">
      <section class="app-panel min-w-0 overflow-hidden">
        <div class="border-b border-[color:var(--border-soft)] p-3">
          <div class="grid gap-2 md:grid-cols-2 xl:grid-cols-[minmax(240px,1fr)_150px_150px_auto]">
            <label class="relative">
              <span class="sr-only">搜索任务</span>
              <Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
              <input
                v-model="keyword"
                type="search"
                class="app-input h-9 w-full pr-3 pl-9 text-sm"
                placeholder="搜索任务、活动或成员"
              >
            </label>
            <select
              v-model="statusFilter"
              class="app-input h-9 px-3 text-sm"
              aria-label="筛选任务状态"
            >
              <option value="">
                全部状态
              </option>
              <option
                v-for="state in store.workflowStates"
                :key="state.code"
                :value="state.code"
              >
                {{ state.code }}
              </option>
            </select>
            <select
              v-model="groupFilter"
              class="app-input h-9 px-3 text-sm"
              aria-label="筛选工作组"
            >
              <option value="">
                全部工作组
              </option>
              <option
                v-for="group in groupOptions"
                :key="group"
                :value="group"
              >
                {{ group }}
              </option>
            </select>
            <button
              type="button"
              class="btn-secondary btn-action inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
              :disabled="!hasActiveFilters"
              @click="resetFilters"
            >
              <RotateCcw class="h-4 w-4" />
              重置
            </button>
          </div>
        </div>

        <div class="flex items-center justify-between border-b border-[color:var(--border-soft)] px-4 py-2 text-xs">
          <span class="app-text-muted">当前显示 {{ filteredTasks.length }} 项</span>
          <span class="app-text-soft">点击行查看详情</span>
        </div>

        <div
          v-if="filteredTasks.length"
          class="hidden max-h-[660px] overflow-auto md:block"
        >
          <table class="app-table min-w-[860px] text-sm">
            <thead class="sticky top-0 z-10">
              <tr>
                <th>任务 / 活动</th>
                <th class="w-[100px]">
                  工作组
                </th>
                <th class="w-[112px]">
                  执行人
                </th>
                <th class="w-[142px]">
                  截止时间
                </th>
                <th class="w-[92px]">
                  优先级
                </th>
                <th class="w-[128px]">
                  状态
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="task in filteredTasks"
                :key="task.id"
                class="cursor-pointer"
                :class="{ 'is-selected': selectedTask?.id === task.id }"
                tabindex="0"
                @click="selectTask(task.id)"
                @keydown.enter="selectTask(task.id)"
              >
                <td>
                  <p class="font-medium text-[color:var(--text-primary)]">
                    {{ task.taskName }}
                  </p>
                  <p class="app-text-soft mt-0.5 max-w-[340px] truncate text-xs">
                    {{ activityTitle(task) }} · {{ task.taskType }}
                  </p>
                </td>
                <td>{{ task.groupName }}</td>
                <td>{{ task.assigneeName }}</td>
                <td class="whitespace-nowrap">
                  {{ task.deadline }}
                </td>
                <td>{{ task.priority }}</td>
                <td><StatusChip :label="task.status" /></td>
              </tr>
            </tbody>
          </table>
        </div>

        <div
          v-if="filteredTasks.length"
          class="grid gap-2 p-3 md:hidden"
        >
          <button
            v-for="task in filteredTasks"
            :key="task.id"
            type="button"
            class="w-full rounded-lg border p-3 text-left"
            :class="selectedTask?.id === task.id ? 'border-blue-400 bg-blue-50 dark:bg-blue-950/25' : 'border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)]'"
            @click="selectTask(task.id)"
          >
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <p class="truncate text-sm font-medium text-[color:var(--text-primary)]">
                  {{ task.taskName }}
                </p>
                <p class="app-text-muted mt-1 text-xs">
                  {{ task.groupName }} · {{ task.assigneeName }}
                </p>
              </div>
              <StatusChip :label="task.status" />
            </div>
            <p class="app-text-soft mt-2 text-xs">
              截止 {{ task.deadline }}
            </p>
          </button>
        </div>

        <div
          v-if="!filteredTasks.length"
          class="px-4 py-14 text-center"
        >
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            没有匹配的任务
          </p>
          <button
            v-if="hasActiveFilters"
            type="button"
            class="btn-secondary mt-3 rounded-md px-4 py-2 text-sm"
            @click="resetFilters"
          >
            重置筛选
          </button>
        </div>
      </section>

      <aside class="app-panel overflow-hidden 2xl:sticky 2xl:top-20">
        <template v-if="selectedTask">
          <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <p class="app-text-soft truncate text-xs">
                  {{ selectedActivity?.title || '未关联活动' }}
                </p>
                <h2 class="mt-1 text-base font-semibold text-[color:var(--text-primary)]">
                  {{ selectedTask.taskName }}
                </h2>
              </div>
              <StatusChip :label="selectedTask.status" />
            </div>
          </header>

          <dl class="grid grid-cols-2 gap-x-4 gap-y-3 border-b border-[color:var(--border-soft)] px-4 py-3 text-xs">
            <div>
              <dt class="app-text-soft">
                工作组
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTask.groupName }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                任务类型
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTask.taskType }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                执行人
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTask.assigneeName }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                负责人
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTask.reviewerName }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                累计工时
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTaskTotalHours.toFixed(1) }} 小时
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                优先级
              </dt>
              <dd class="mt-1 text-[color:var(--text-primary)]">
                {{ selectedTask.priority }}
              </dd>
            </div>
          </dl>

          <section class="border-b border-[color:var(--border-soft)] px-4 py-3">
            <div class="mb-2 flex items-center gap-2">
              <UserRound class="h-4 w-4 text-[color:var(--accent)]" />
              <h3 class="text-sm font-semibold text-[color:var(--text-primary)]">
                协作与工时
              </h3>
            </div>
            <div
              v-if="selectedTaskHours.length"
              class="space-y-2"
            >
              <div
                v-for="record in selectedTaskHours"
                :key="record.id"
                class="flex items-center justify-between gap-3 text-xs"
              >
                <span class="truncate text-[color:var(--text-primary)]">{{ record.userName }}</span>
                <span class="app-text-muted shrink-0">{{ record.hours }} h · {{ record.reviewStatus }}</span>
              </div>
            </div>
            <p
              v-else
              class="app-text-muted text-xs"
            >
              暂无工时记录。
            </p>
          </section>

          <section class="border-b border-[color:var(--border-soft)] px-4 py-3">
            <div class="mb-2 flex items-center gap-2">
              <ExternalLink class="h-4 w-4 text-[color:var(--accent)]" />
              <h3 class="text-sm font-semibold text-[color:var(--text-primary)]">
                成果归档
              </h3>
            </div>
            <a
              v-if="selectedTask.archiveLink"
              :href="selectedTask.archiveLink"
              target="_blank"
              rel="noreferrer"
              class="block truncate text-xs text-[color:var(--accent)] hover:underline"
            >
              {{ selectedTask.archiveTitle || selectedTask.archiveLink }}
            </a>
            <p
              v-else
              class="app-text-muted text-xs"
            >
              尚未提交发布或归档链接。
            </p>
          </section>

          <section class="space-y-3 px-4 py-3">
            <div class="flex items-center gap-2">
              <Clock3 class="h-4 w-4 text-[color:var(--accent)]" />
              <h3 class="text-sm font-semibold text-[color:var(--text-primary)]">
                业务操作
              </h3>
            </div>

            <div
              v-if="store.roleCapabilities.canAssignGroup && selectedTask.status === '待分配'"
              class="flex gap-2"
            >
              <select
                v-model="groupDrafts[selectedTask.id]"
                class="app-input h-9 min-w-0 flex-1 px-2 text-xs"
              >
                <option
                  v-for="group in store.workGroups"
                  :key="group.id"
                  :value="group.name"
                >
                  {{ group.name }}
                </option>
              </select>
              <button
                class="btn-secondary rounded-md px-3 text-xs"
                @click="assignGroup(selectedTask.id)"
              >
                分配组
              </button>
            </div>

            <div
              v-if="store.roleCapabilities.canAssignMember && selectedTask.status === '待分配'"
              class="flex gap-2"
            >
              <select
                v-model="assigneeDrafts[selectedTask.id]"
                class="app-input h-9 min-w-0 flex-1 px-2 text-xs"
              >
                <option value="">
                  选择执行人
                </option>
                <option
                  v-for="member in store.assignableUsers"
                  :key="member.id"
                  :value="member.name"
                >
                  {{ member.name }}
                </option>
              </select>
              <button
                class="btn-secondary rounded-md px-3 text-xs"
                @click="assignMember(selectedTask.id)"
              >
                分配人
              </button>
            </div>

            <div
              v-if="store.roleCapabilities.canSubmitWorkHours && selectedTask.status === '待填报工时'"
              class="grid grid-cols-2 gap-2"
            >
              <input
                v-model="hourDrafts[selectedTask.id]"
                class="app-input h-9 px-2 text-xs"
                placeholder="工时"
              >
              <input
                v-model="hourCommentDrafts[selectedTask.id]"
                class="app-input h-9 px-2 text-xs"
                placeholder="工作说明"
              >
              <button
                class="btn-success col-span-2 h-9 rounded-md text-xs"
                @click="submitHours(selectedTask.id)"
              >
                提交工时
              </button>
            </div>

            <div
              v-if="store.roleCapabilities.canArchiveTasks && selectedTask.status === '待整理归档'"
              class="grid gap-2"
            >
              <input
                v-model="archiveTitleDrafts[selectedTask.id]"
                class="app-input h-9 px-2 text-xs"
                placeholder="归档标题"
              >
              <input
                v-model="archiveLinkDrafts[selectedTask.id]"
                class="app-input h-9 px-2 text-xs"
                placeholder="归档链接"
              >
              <button
                class="btn-success h-9 rounded-md text-xs"
                @click="saveArchive(selectedTask.id)"
              >
                保存归档
              </button>
            </div>

            <div class="flex flex-wrap gap-2">
              <button
                v-if="canAdvance(selectedTask)"
                class="btn-primary rounded-md px-3 py-2 text-xs"
                @click="advanceTask(selectedTask)"
              >
                {{ nextActionLabel(selectedTask) }}
              </button>
              <button
                v-if="store.roleCapabilities.canManageProgress && selectedTask.status === '审核修改中'"
                class="btn-danger rounded-md px-3 py-2 text-xs"
                @click="sendBack(selectedTask.id)"
              >
                退回修改
              </button>
            </div>

            <p
              v-if="!hasTaskAction"
              class="app-text-muted rounded-md bg-[color:var(--surface-secondary)] px-3 py-2 text-xs"
            >
              当前账号在此任务节点为只读状态。
            </p>
            <p
              v-if="actionMessage"
              class="text-xs text-[color:var(--accent)]"
              role="status"
            >
              {{ actionMessage }}
            </p>
          </section>
        </template>

        <div
          v-else
          class="px-4 py-14 text-center text-sm text-[color:var(--text-secondary)]"
        >
          请选择一条任务查看详情。
        </div>
      </aside>
    </div>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          流程节点
        </h2>
      </header>
      <div class="grid sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
        <div
          v-for="(state, index) in store.workflowStates"
          :key="state.code"
          class="border-b border-[color:var(--border-soft)] px-4 py-3 sm:border-r xl:border-b-0"
        >
          <p class="app-text-soft text-[11px]">
            0{{ index + 1 }}
          </p>
          <div class="mt-1">
            <StatusChip :label="state.code" />
          </div>
          <p class="app-text-muted mt-2 text-xs leading-5">
            {{ state.desc }}
          </p>
        </div>
      </div>
    </section>
  </div>
</template>
