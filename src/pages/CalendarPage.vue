<script setup lang="ts">
import { computed, markRaw, ref } from 'vue'
import {
  Check,
  CircleCheckBig,
  CirclePlay,
  Clock3,
  FileSearch,
  FolderArchive,
  Pencil,
  RotateCcw,
  Search,
  UserRoundPlus,
  Workflow,
  X,
} from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import { displayBusinessText } from '@/utils/display'
import type { CalendarEntry, TaskStatus } from '@/types/domain'

const store = useAppStore()
const today = new Date()
const defaultMonth = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}`
const keyword = ref('')
const month = ref(defaultMonth)
const editingEntryId = ref<number | null>(null)
const publishDateDraft = ref('')
const saving = ref(false)
const editError = ref('')
const canManageCalendar = computed(() => store.currentUser?.role === 'MINISTER')

type CalendarBoardRow = CalendarEntry & {
  actualPublishDate: string
  currentStatus: TaskStatus
  maintenanceDate: string
}

const workflowVisuals = {
  待分配: {
    icon: markRaw(UserRoundPlus),
    panelClass: 'border-slate-200 bg-slate-50/80 dark:border-slate-700/70 dark:bg-slate-900/40',
    iconClass: 'bg-slate-100 text-slate-700 ring-slate-200 dark:bg-slate-800 dark:text-slate-200 dark:ring-slate-700',
    stepClass: 'text-slate-600 dark:text-slate-300',
    connectorClass: 'bg-slate-300 dark:bg-slate-700',
  },
  进行中: {
    icon: markRaw(CirclePlay),
    panelClass: 'border-sky-200 bg-sky-50/80 dark:border-sky-900/70 dark:bg-sky-950/35',
    iconClass: 'bg-sky-100 text-sky-700 ring-sky-200 dark:bg-sky-950 dark:text-sky-200 dark:ring-sky-900',
    stepClass: 'text-sky-700 dark:text-sky-200',
    connectorClass: 'bg-sky-300 dark:bg-sky-800',
  },
  审核修改中: {
    icon: markRaw(FileSearch),
    panelClass: 'border-amber-200 bg-amber-50/80 dark:border-amber-900/70 dark:bg-amber-950/35',
    iconClass: 'bg-amber-100 text-amber-700 ring-amber-200 dark:bg-amber-950 dark:text-amber-200 dark:ring-amber-900',
    stepClass: 'text-amber-700 dark:text-amber-200',
    connectorClass: 'bg-amber-300 dark:bg-amber-800',
  },
  待填报工时: {
    icon: markRaw(Clock3),
    panelClass: 'border-violet-200 bg-violet-50/80 dark:border-violet-900/70 dark:bg-violet-950/35',
    iconClass: 'bg-violet-100 text-violet-700 ring-violet-200 dark:bg-violet-950 dark:text-violet-200 dark:ring-violet-900',
    stepClass: 'text-violet-700 dark:text-violet-200',
    connectorClass: 'bg-violet-300 dark:bg-violet-800',
  },
  待整理归档: {
    icon: markRaw(FolderArchive),
    panelClass: 'border-cyan-200 bg-cyan-50/80 dark:border-cyan-900/70 dark:bg-cyan-950/35',
    iconClass: 'bg-cyan-100 text-cyan-700 ring-cyan-200 dark:bg-cyan-950 dark:text-cyan-200 dark:ring-cyan-900',
    stepClass: 'text-cyan-700 dark:text-cyan-200',
    connectorClass: 'bg-cyan-300 dark:bg-cyan-800',
  },
  已完成: {
    icon: markRaw(CircleCheckBig),
    panelClass: 'border-emerald-200 bg-emerald-50/80 dark:border-emerald-900/70 dark:bg-emerald-950/35',
    iconClass: 'bg-emerald-100 text-emerald-700 ring-emerald-200 dark:bg-emerald-950 dark:text-emerald-200 dark:ring-emerald-900',
    stepClass: 'text-emerald-700 dark:text-emerald-200',
    connectorClass: 'bg-emerald-300 dark:bg-emerald-800',
  },
} as const

const workflowOrder: TaskStatus[] = [
  '待分配',
  '进行中',
  '审核修改中',
  '待填报工时',
  '待整理归档',
  '已完成',
]
const workflowFallbackDescriptions: Record<TaskStatus, string> = {
  待分配: '任务已创建，等待分配工作组和执行人',
  进行中: '任务已分配，参与人正在推进',
  审核修改中: '成果正在两级审核，或已退回等待参与人提交新版本',
  待填报工时: '任务执行已完成，等待所有参与人补齐并通过工作积分审核',
  待整理归档: '任务执行已完成且所需工作积分均已通过，等待主席或部长归档',
  已完成: '已填写正式发布链接并完成归档',
}

const workflowNodes = computed(() => workflowOrder.map((code, index) => {
  const state = store.workflowStates.find((item) => item.code === code)
  return {
    code,
    label: displayBusinessText(code),
    description: displayBusinessText(state?.desc ?? workflowFallbackDescriptions[code]),
    step: index + 1,
    visual: workflowVisuals[code],
  }
}))

function dateOnly(value?: string) {
  return value?.match(/^\d{4}-\d{2}-\d{2}/)?.[0] ?? ''
}

function toBoardRow(entry: CalendarEntry): CalendarBoardRow {
  const task = store.taskItems.find((item) => {
    if (item.taskName !== entry.taskName || item.groupName !== entry.groupName) return false
    const taskActivity = store.activities.find((activity) => activity.id === item.activityId)
    return !taskActivity || taskActivity.title === entry.activityTitle
  })
  const currentStatus = task?.status ?? entry.status
  const activity = (task && store.activities.find((item) => item.id === task.activityId))
    ?? store.activities.find((item) => item.title === entry.activityTitle)

  return {
    ...entry,
    // 实际发布日期只在本行任务完成后读取；同一需求的其他子任务不会提前显示。
    actualPublishDate: currentStatus === '已完成' ? dateOnly(activity?.actualPublishTime) : '',
    currentStatus,
    maintenanceDate: dateOnly(entry.updatedAt),
  }
}

const calendarRows = computed<CalendarBoardRow[]>(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()

  return store.calendarEntries
    .map(toBoardRow)
    .filter((row) => {
      const matchesMonth = !month.value || row.publishDate.startsWith(month.value)
      const matchesKeyword =
        !normalizedKeyword ||
        [
          row.activityTitle,
          row.taskName,
          row.groupName,
          row.currentStatus,
        ].some((value) => value.toLocaleLowerCase().includes(normalizedKeyword))

      return matchesMonth && matchesKeyword
    })
    .sort((left, right) => {
      const dateOrder = left.publishDate.localeCompare(right.publishDate)
      return dateOrder || left.id - right.id
    })
})

const hasActiveFilters = computed(() => Boolean(keyword.value.trim() || month.value !== defaultMonth))

function resetFilters() {
  keyword.value = ''
  month.value = defaultMonth
}

function startEdit(entry: CalendarEntry) {
  editingEntryId.value = entry.id
  publishDateDraft.value = entry.publishDate
  editError.value = ''
}

function cancelEdit() {
  editingEntryId.value = null
  publishDateDraft.value = ''
  editError.value = ''
}

async function savePublishDate(entryId: number) {
  if (!publishDateDraft.value) {
    editError.value = '请选择预计发布日期。'
    return
  }
  saving.value = true
  editError.value = ''
  try {
    await store.updateCalendarPublishDate(entryId, publishDateDraft.value)
    cancelEdit()
  } catch (error) {
    editError.value = error instanceof Error ? displayBusinessText(error.message) : '日期更新失败。'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="宣传日历" />

    <section class="app-panel overflow-hidden rounded-xl">
      <div class="border-b border-[color:var(--border-soft)] p-3">
        <div class="mb-3 flex flex-wrap items-end justify-between gap-2 px-1">
          <div>
            <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
              共享宣传计划表
            </h2>
            <p class="app-text-muted mt-0.5 text-xs">
              默认展示当前月份，所有成员共享查看完整计划进度。
            </p>
          </div>
        </div>

        <div class="grid gap-2 md:grid-cols-[minmax(260px,1fr)_180px_auto]">
          <label class="relative block">
            <span class="sr-only">搜索宣传任务</span>
            <Search
              aria-hidden="true"
              class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2"
            />
            <input
              v-model="keyword"
              type="search"
              class="app-input h-9 w-full rounded-md pr-3 pl-9 text-sm"
              placeholder="搜索工作任务、工作组或当前阶段"
            >
          </label>

          <label>
            <span class="sr-only">筛选发布月份</span>
            <input
              v-model="month"
              type="month"
              class="app-input h-9 w-full rounded-md px-3 text-sm"
              aria-label="筛选发布月份"
            >
          </label>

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

      <div class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-2.5">
        <p class="app-text-muted text-xs">
          当前显示 {{ calendarRows.length }} / {{ store.calendarEntries.length }} 项
        </p>
        <p class="app-text-soft hidden text-xs sm:block">
          已展示所选月份内全部阶段
        </p>
      </div>

      <div
        v-if="calendarRows.length"
        class="grid gap-3 p-3 xl:hidden"
      >
        <article
          v-for="row in calendarRows"
          :key="row.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-4"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <p class="app-text-soft text-xs">
                预计发布 {{ row.publishDate }}
              </p>
              <h2 class="mt-1 truncate text-sm font-semibold text-[color:var(--text-primary)]">
                {{ row.taskName }}
              </h2>
            </div>
            <StatusChip :label="row.currentStatus" />
          </div>

          <dl class="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 border-t border-[color:var(--border-soft)] pt-3 text-xs">
            <div>
              <dt class="app-text-soft">
                实际发布日期
              </dt>
              <dd class="mt-0.5 min-h-4 text-[color:var(--text-primary)]">
                {{ row.actualPublishDate }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                主责中心
              </dt>
              <dd class="mt-0.5 text-[color:var(--text-primary)]">
                新闻媒体中心
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                工作组
              </dt>
              <dd class="mt-0.5 text-[color:var(--text-primary)]">
                {{ row.groupName }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                维护日期
              </dt>
              <dd class="mt-0.5 text-[color:var(--text-primary)]">
                {{ row.maintenanceDate }}
              </dd>
            </div>
          </dl>
          <div
            v-if="canManageCalendar"
            class="mt-3 border-t border-[color:var(--border-soft)] pt-3"
          >
            <div
              v-if="editingEntryId === row.id"
              class="flex flex-wrap gap-2"
            >
              <input
                v-model="publishDateDraft"
                type="date"
                class="app-input h-9 min-w-0 flex-1 px-3 text-xs"
              >
              <button
                type="button"
                class="btn-success h-9 w-9 rounded-md"
                :disabled="saving"
                aria-label="保存日期"
                @click="savePublishDate(row.id)"
              >
                <Check class="mx-auto h-4 w-4" />
              </button>
              <button
                type="button"
                class="btn-secondary h-9 w-9 rounded-md"
                :disabled="saving"
                aria-label="取消编辑"
                @click="cancelEdit"
              >
                <X class="mx-auto h-4 w-4" />
              </button>
            </div>
            <button
              v-else
              type="button"
              class="btn-secondary ml-auto flex h-9 w-9 items-center justify-center rounded-md"
              aria-label="编辑预计发布日期"
              title="编辑预计发布日期"
              @click="startEdit(row)"
            >
              <Pencil class="h-3.5 w-3.5" />
            </button>
          </div>
        </article>
      </div>

      <div
        v-if="calendarRows.length"
        class="hidden overflow-x-auto xl:block"
      >
        <table class="app-table min-w-[1000px] text-sm">
          <thead>
            <tr>
              <th class="w-[148px]">
                预计发布日期
              </th>
              <th class="w-[132px]">
                实际发布日期
              </th>
              <th class="w-[132px]">
                主责中心
              </th>
              <th>工作任务</th>
              <th class="w-[112px]">
                工作组
              </th>
              <th class="w-[132px]">
                当前阶段
              </th>
              <th class="w-[168px]">
                维护日期
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in calendarRows"
              :key="row.id"
            >
              <td class="whitespace-nowrap">
                <input
                  v-if="editingEntryId === row.id"
                  v-model="publishDateDraft"
                  type="date"
                  class="app-input h-8 w-[132px] px-2 text-xs"
                >
                <template v-else>
                  {{ row.publishDate }}
                </template>
              </td>
              <td class="whitespace-nowrap">
                {{ row.actualPublishDate }}
              </td>
              <td>新闻媒体中心</td>
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ row.taskName }}
              </td>
              <td>{{ row.groupName }}</td>
              <td>
                <StatusChip :label="row.currentStatus" />
              </td>
              <td class="whitespace-nowrap">
                <div class="flex items-center gap-2">
                  <span>{{ row.maintenanceDate }}</span>
                  <template v-if="canManageCalendar">
                    <template v-if="editingEntryId === row.id">
                      <button
                        type="button"
                        class="btn-success h-8 w-8 rounded-md"
                        :disabled="saving"
                        aria-label="保存日期"
                        @click="savePublishDate(row.id)"
                      >
                        <Check class="mx-auto h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        class="btn-secondary h-8 w-8 rounded-md"
                        :disabled="saving"
                        aria-label="取消编辑"
                        @click="cancelEdit"
                      >
                        <X class="mx-auto h-3.5 w-3.5" />
                      </button>
                    </template>
                    <button
                      v-else
                      type="button"
                      class="btn-secondary flex h-8 w-8 items-center justify-center rounded-md"
                      aria-label="编辑预计发布日期"
                      title="编辑预计发布日期"
                      @click="startEdit(row)"
                    >
                      <Pencil class="h-3.5 w-3.5" />
                    </button>
                  </template>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="!calendarRows.length"
        class="px-4 py-14 text-center"
      >
        <p class="text-sm font-medium text-[color:var(--text-primary)]">
          没有匹配的宣传任务
        </p>
        <p class="app-text-muted mt-1 text-xs">
          请调整搜索条件，或重置筛选后查看全部日程。
        </p>
        <button
          v-if="hasActiveFilters"
          type="button"
          class="btn-secondary btn-action mt-4 rounded-lg px-4 py-2 text-sm"
          @click="resetFilters"
        >
          重置筛选
        </button>
      </div>
      <p
        v-if="editError"
        class="border-t border-[color:var(--border-soft)] bg-red-50 px-4 py-2 text-xs text-red-700 dark:bg-red-950/30 dark:text-red-200"
        role="alert"
      >
        {{ editError }}
      </p>
    </section>

    <section
      class="app-panel overflow-hidden rounded-xl"
      aria-labelledby="calendar-workflow-title"
    >
      <header class="flex flex-wrap items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
        <div class="flex min-w-0 items-start gap-3">
          <span class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
            <Workflow
              class="h-5 w-5"
              aria-hidden="true"
            />
          </span>
          <div class="min-w-0">
            <h2
              id="calendar-workflow-title"
              class="text-sm font-semibold text-[color:var(--text-primary)]"
            >
              宣传工作流程
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              当前阶段依次经过以下节点，所有成员均可查看并熟悉完整办理规则。
            </p>
          </div>
        </div>
        <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">共 {{ workflowNodes.length }} 个节点</span>
      </header>

      <div class="p-3 sm:p-4">
        <ol
          class="grid gap-3 md:grid-cols-2 xl:grid-cols-6"
          aria-label="宣传任务阶段顺序"
        >
          <li
            v-for="(node, index) in workflowNodes"
            :key="node.code"
            class="relative min-w-0"
          >
            <span
              v-if="index < workflowNodes.length - 1"
              class="absolute top-6 -right-3 hidden h-0.5 w-3 xl:block"
              :class="node.visual.connectorClass"
              aria-hidden="true"
            />
            <article
              class="h-full rounded-xl border p-3.5"
              :class="node.visual.panelClass"
            >
              <div class="flex items-center justify-between gap-3">
                <span
                  class="flex size-9 shrink-0 items-center justify-center rounded-lg ring-1"
                  :class="node.visual.iconClass"
                >
                  <component
                    :is="node.visual.icon"
                    class="h-4 w-4"
                    aria-hidden="true"
                  />
                </span>
                <span
                  class="text-[11px] font-medium"
                  :class="node.visual.stepClass"
                >
                  第 {{ node.step }} 步
                </span>
              </div>
              <h3 class="mt-3 text-sm font-semibold text-[color:var(--text-primary)]">
                {{ node.label }}
              </h3>
              <p class="app-text-muted mt-1.5 text-xs leading-5">
                {{ node.description }}
              </p>
            </article>
          </li>
        </ol>

        <p class="app-text-muted mt-3 flex items-start gap-2 rounded-lg bg-[color:var(--surface-secondary)] px-3 py-2.5 text-xs leading-5">
          <RotateCcw
            class="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-600 dark:text-amber-300"
            aria-hidden="true"
          />
          审核未通过时会退回修改；重新提交后再次进入审核，通过后继续完成工作积分填报与归档。
        </p>
      </div>
    </section>
  </div>
</template>
