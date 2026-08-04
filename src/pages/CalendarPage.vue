<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, Pencil, RotateCcw, Search, X } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { CalendarEntry, TaskStatus } from '@/types/domain'

const store = useAppStore()
const keyword = ref('')
const month = ref('')
const status = ref<TaskStatus | ''>('')
const editingEntryId = ref<number | null>(null)
const publishDateDraft = ref('')
const saving = ref(false)
const editError = ref('')
const canManageCalendar = computed(() =>
  store.currentUser?.role === 'COUNSELOR' || store.currentUser?.role === 'MINISTER',
)

const statusOptions = computed<TaskStatus[]>(() => {
  const values = new Set<TaskStatus>(store.workflowStates.map((item) => item.code))
  store.calendarEntries.forEach((item) => values.add(item.status))
  return [...values]
})

const calendarRows = computed<CalendarEntry[]>(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()

  return [...store.calendarEntries]
    .filter((entry) => {
      const matchesMonth = !month.value || entry.publishDate.startsWith(month.value)
      const matchesStatus = !status.value || entry.status === status.value
      const matchesKeyword =
        !normalizedKeyword ||
        [
          entry.activityTitle,
          entry.taskName,
          entry.groupName,
          entry.ownerName,
          entry.assigneeName,
        ].some((value) => value.toLocaleLowerCase().includes(normalizedKeyword))

      return matchesMonth && matchesStatus && matchesKeyword
    })
    .sort((left, right) => {
      const dateOrder = left.publishDate.localeCompare(right.publishDate)
      return dateOrder || left.id - right.id
    })
})

const hasActiveFilters = computed(() => Boolean(keyword.value.trim() || month.value || status.value))

function resetFilters() {
  keyword.value = ''
  month.value = ''
  status.value = ''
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
    editError.value = error instanceof Error ? error.message : '日期更新失败。'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="宣传协同"
      title="宣传日历"
      :subtitle="canManageCalendar ? '辅导员、主席和部长查看全部排期，并可维护预计发布日期。' : '统一查看全部宣传任务的发布时间与当前进度。'"
    >
      <template #actions>
        <span class="app-tag inline-flex h-8 items-center rounded-md px-3 text-xs font-medium">
          共 {{ store.calendarEntries.length }} 项
        </span>
      </template>
    </PageHeader>

    <section class="app-panel overflow-hidden rounded-xl">
      <div class="border-b border-[color:var(--border-soft)] p-3 sm:p-4">
        <div class="grid gap-3 md:grid-cols-2 xl:grid-cols-[minmax(260px,1fr)_180px_180px_auto]">
          <label class="relative block">
            <span class="sr-only">搜索宣传任务</span>
            <Search
              aria-hidden="true"
              class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2"
            />
            <input
              v-model="keyword"
              type="search"
              class="app-input h-10 w-full rounded-lg pr-3 pl-9 text-sm"
              placeholder="搜索活动、任务、工作组或成员"
            >
          </label>

          <label>
            <span class="sr-only">筛选发布月份</span>
            <input
              v-model="month"
              type="month"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              aria-label="筛选发布月份"
            >
          </label>

          <label>
            <span class="sr-only">筛选任务状态</span>
            <select
              v-model="status"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              aria-label="筛选任务状态"
            >
              <option value="">
                全部状态
              </option>
              <option
                v-for="option in statusOptions"
                :key="option"
                :value="option"
              >
                {{ option }}
              </option>
            </select>
          </label>

          <button
            type="button"
            class="btn-secondary btn-action inline-flex h-10 items-center justify-center gap-2 rounded-lg px-4 text-sm"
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
          当前显示 {{ calendarRows.length }} 项
        </p>
        <p class="app-text-soft hidden text-xs sm:block">
          只读共享视图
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
                {{ row.publishDate }}
              </p>
              <h2 class="mt-1 truncate text-sm font-semibold text-[color:var(--text-primary)]">
                {{ row.taskName }}
              </h2>
              <p class="app-text-muted mt-1 truncate text-xs">
                {{ row.activityTitle }}
              </p>
            </div>
            <StatusChip :label="row.status" />
          </div>

          <dl class="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 border-t border-[color:var(--border-soft)] pt-3 text-xs">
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
                负责人
              </dt>
              <dd class="mt-0.5 text-[color:var(--text-primary)]">
                {{ row.ownerName }}
              </dd>
            </div>
            <div class="col-span-2">
              <dt class="app-text-soft">
                执行人
              </dt>
              <dd class="mt-0.5 text-[color:var(--text-primary)]">
                {{ row.assigneeName }}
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
              class="btn-secondary inline-flex h-9 w-full items-center justify-center gap-2 rounded-md text-xs"
              @click="startEdit(row)"
            >
              <Pencil class="h-3.5 w-3.5" />编辑预计发布日期
            </button>
          </div>
        </article>
      </div>

      <div
        v-if="calendarRows.length"
        class="hidden overflow-x-auto xl:block"
      >
        <table class="app-table min-w-[920px] text-sm">
          <thead>
            <tr>
              <th class="w-[128px]">
                预计发布时间
              </th>
              <th>所属活动</th>
              <th>工作任务</th>
              <th class="w-[112px]">
                工作组
              </th>
              <th class="w-[104px]">
                负责人
              </th>
              <th class="w-[104px]">
                执行人
              </th>
              <th class="w-[132px]">
                当前阶段
              </th>
              <th
                v-if="canManageCalendar"
                class="w-[210px]"
              >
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
                {{ row.publishDate }}
              </td>
              <td>{{ row.activityTitle }}</td>
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ row.taskName }}
              </td>
              <td>{{ row.groupName }}</td>
              <td>{{ row.ownerName }}</td>
              <td>{{ row.assigneeName }}</td>
              <td>
                <StatusChip :label="row.status" />
              </td>
              <td v-if="canManageCalendar">
                <div
                  v-if="editingEntryId === row.id"
                  class="flex items-center gap-1.5"
                >
                  <input
                    v-model="publishDateDraft"
                    type="date"
                    class="app-input h-8 min-w-[132px] px-2 text-xs"
                  >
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
                </div>
                <button
                  v-else
                  type="button"
                  class="btn-secondary inline-flex h-8 items-center gap-1 rounded-md px-2.5 text-xs"
                  @click="startEdit(row)"
                >
                  <Pencil class="h-3.5 w-3.5" />编辑日期
                </button>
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
