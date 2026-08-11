<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  Check,
  Pencil,
  RotateCcw,
  Search,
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
  currentStatus: TaskStatus
  maintenanceDate: string
}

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

  return {
    ...entry,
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
    editError.value = '请选择发布日期。'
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
                {{ row.currentStatus === '已完成' ? '实际发布' : '预计发布' }} {{ row.publishDate }}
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
              :aria-label="row.currentStatus === '已完成' ? '编辑实际发布日期' : '编辑预计发布日期'"
              :title="row.currentStatus === '已完成' ? '编辑实际发布日期' : '编辑预计发布日期'"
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
                发布日期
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
                  <span class="block">{{ row.publishDate }}</span>
                  <span class="app-text-soft mt-0.5 block text-[11px]">{{ row.currentStatus === '已完成' ? '实际日期' : '预计日期' }}</span>
                </template>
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
                      :aria-label="row.currentStatus === '已完成' ? '编辑实际发布日期' : '编辑预计发布日期'"
                      :title="row.currentStatus === '已完成' ? '编辑实际发布日期' : '编辑预计发布日期'"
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
  </div>
</template>
