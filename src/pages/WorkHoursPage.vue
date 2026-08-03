<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { Clock3, RotateCcw, Search, X } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { WorkHourRecord, WorkHourStatus } from '@/types/domain'

const store = useAppStore()
const keyword = ref('')
const statusFilter = ref<WorkHourStatus | ''>('')
const reviewingRecordId = ref<number | null>(null)
const reviewHours = ref('')
const reviewComment = ref('')
const feedback = ref('')
const hourDrafts = reactive<Record<number, string>>({})
const hourCommentDrafts = reactive<Record<number, string>>({})

const filteredRecords = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()
  return store.visibleWorkHours.filter((record) => {
    const task = store.taskItems.find((item) => item.id === record.taskId)
    const matchesKeyword =
      !normalizedKeyword ||
      [record.userName, record.reviewComment ?? '', task?.taskName ?? ''].some((value) =>
        value.toLocaleLowerCase().includes(normalizedKeyword),
      )
    const matchesStatus = !statusFilter.value || record.reviewStatus === statusFilter.value
    return matchesKeyword && matchesStatus
  })
})

const pendingHourTasks = computed(() =>
  store.visibleTaskItems.filter((task) => task.status === '待填报工时'),
)

const reviewingRecord = computed(() =>
  store.workHourItems.find((item) => item.id === reviewingRecordId.value) ?? null,
)

const totalHours = computed(() =>
  store.visibleWorkHours.reduce((total, item) => total + item.hours, 0),
)

const pendingReviewCount = computed(() =>
  store.visibleWorkHours.filter((item) => item.reviewStatus === '待审核').length,
)

const hasActiveFilters = computed(() => Boolean(keyword.value.trim() || statusFilter.value))

watch(
  () => store.workHourItems,
  (items) => {
    items.forEach((record) => {
      hourDrafts[record.id] ||= String(record.hours)
      hourCommentDrafts[record.id] ||= record.reviewComment ?? ''
    })
  },
  { immediate: true, deep: true },
)

function taskName(record: WorkHourRecord) {
  return store.taskItems.find((item) => item.id === record.taskId)?.taskName ?? `任务 #${record.taskId}`
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
}

function openReview(record: WorkHourRecord) {
  if (!store.roleCapabilities.canReviewWorkHours || record.reviewStatus !== '待审核') {
    return
  }
  reviewingRecordId.value = record.id
  reviewHours.value = String(record.hours)
  reviewComment.value = record.reviewComment ?? ''
  feedback.value = ''
}

function closeReview() {
  reviewingRecordId.value = null
  reviewHours.value = ''
  reviewComment.value = ''
}

async function submitReview(status: '已通过' | '已驳回') {
  const record = reviewingRecord.value
  const hours = Number(reviewHours.value)
  if (!record || !hours) {
    feedback.value = '请输入有效工时。'
    return
  }
  await store.updateWorkHour(record.id, hours, reviewComment.value)
  await store.reviewWorkHour(
    record.id,
    status,
    reviewComment.value || (status === '已通过' ? '审核通过。' : '请补充说明后重新提交。'),
  )
  feedback.value = status === '已通过' ? '工时已审核通过。' : '工时已驳回。'
  closeReview()
}

function submitHours(taskId: number) {
  const hours = Number(hourDrafts[taskId] ?? '')
  if (!hours) {
    feedback.value = '请输入有效工时。'
    return
  }
  store.submitWorkHour(taskId, hours, hourCommentDrafts[taskId] ?? '补充本次任务工时说明')
  hourDrafts[taskId] = ''
  hourCommentDrafts[taskId] = ''
  feedback.value = '工时已提交，等待审核。'
}
</script>

<template>
  <div class="space-y-4">
    <PageHeader
      eyebrow="工作量管理"
      title="工时管理"
      subtitle="统一查看任务工时台账、待填报任务与审核状态。"
    >
      <template #actions>
        <div class="flex items-center gap-2 text-xs">
          <span class="app-tag rounded-md px-2.5 py-1.5">累计 {{ totalHours.toFixed(1) }} h</span>
          <span class="app-tag rounded-md px-2.5 py-1.5">待审 {{ pendingReviewCount }}</span>
        </div>
      </template>
    </PageHeader>

    <section class="app-panel overflow-hidden">
      <div class="border-b border-[color:var(--border-soft)] p-3">
        <div class="grid gap-2 md:grid-cols-[minmax(240px,1fr)_180px_auto]">
          <label class="relative">
            <span class="sr-only">搜索工时记录</span>
            <Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
            <input
              v-model="keyword"
              type="search"
              class="app-input h-9 w-full pr-3 pl-9 text-sm"
              placeholder="搜索任务、成员或说明"
            >
          </label>
          <select
            v-model="statusFilter"
            class="app-input h-9 px-3 text-sm"
            aria-label="筛选审核状态"
          >
            <option value="">
              全部审核状态
            </option>
            <option value="待审核">
              待审核
            </option>
            <option value="已通过">
              已通过
            </option>
            <option value="已驳回">
              已驳回
            </option>
          </select>
          <button
            type="button"
            class="btn-secondary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
            :disabled="!hasActiveFilters"
            @click="resetFilters"
          >
            <RotateCcw class="h-4 w-4" />
            重置
          </button>
        </div>
      </div>

      <div class="flex items-center justify-between border-b border-[color:var(--border-soft)] px-4 py-2 text-xs">
        <span class="app-text-muted">工时记录 {{ filteredRecords.length }} 条</span>
        <span
          v-if="feedback"
          class="text-[color:var(--accent)]"
          role="status"
        >
          {{ feedback }}
        </span>
      </div>

      <div
        v-if="filteredRecords.length"
        class="hidden overflow-x-auto md:block"
      >
        <table class="app-table min-w-[860px] text-sm">
          <thead>
            <tr>
              <th>任务</th>
              <th class="w-[110px]">
                成员
              </th>
              <th class="w-[110px]">
                日期
              </th>
              <th class="w-[90px]">
                工时
              </th>
              <th>工作说明</th>
              <th class="w-[116px]">
                状态
              </th>
              <th class="w-[92px]">
                操作
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="record in filteredRecords"
              :key="record.id"
            >
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ taskName(record) }}
              </td>
              <td>{{ record.userName }}</td>
              <td>{{ record.workDate }}</td>
              <td>{{ record.hours }} h</td>
              <td class="max-w-[320px] truncate">
                {{ record.reviewComment || '暂未填写' }}
              </td>
              <td><StatusChip :label="record.reviewStatus" /></td>
              <td>
                <button
                  type="button"
                  class="btn-secondary h-8 rounded-md px-3 text-xs"
                  :disabled="!store.roleCapabilities.canReviewWorkHours || record.reviewStatus !== '待审核'"
                  @click="openReview(record)"
                >
                  审核
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="filteredRecords.length"
        class="grid gap-2 p-3 md:hidden"
      >
        <article
          v-for="record in filteredRecords"
          :key="record.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <p class="truncate text-sm font-medium text-[color:var(--text-primary)]">
                {{ taskName(record) }}
              </p>
              <p class="app-text-muted mt-1 text-xs">
                {{ record.userName }} · {{ record.workDate }} · {{ record.hours }} h
              </p>
            </div>
            <StatusChip :label="record.reviewStatus" />
          </div>
          <p class="app-text-muted mt-2 text-xs">
            {{ record.reviewComment || '暂未填写工作说明' }}
          </p>
          <button
            type="button"
            class="btn-secondary mt-3 h-8 w-full rounded-md text-xs"
            :disabled="!store.roleCapabilities.canReviewWorkHours || record.reviewStatus !== '待审核'"
            @click="openReview(record)"
          >
            审核记录
          </button>
        </article>
      </div>

      <div
        v-if="!filteredRecords.length"
        class="px-4 py-12 text-center text-sm text-[color:var(--text-secondary)]"
      >
        没有匹配的工时记录。
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-3">
        <div>
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            待填报任务
          </h2>
          <p class="app-text-muted mt-0.5 text-xs">
            成果确认后在这里登记实际投入时长。
          </p>
        </div>
        <span class="app-tag rounded-md px-2 py-1 text-xs">{{ pendingHourTasks.length }} 项</span>
      </header>

      <div
        v-if="pendingHourTasks.length"
        class="grid divide-y divide-[color:var(--border-soft)] xl:grid-cols-2 xl:divide-y-0"
      >
        <article
          v-for="task in pendingHourTasks"
          :key="task.id"
          class="border-b border-[color:var(--border-soft)] p-4 xl:border-r"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h3 class="truncate text-sm font-medium text-[color:var(--text-primary)]">
                {{ task.taskName }}
              </h3>
              <p class="app-text-muted mt-1 text-xs">
                {{ task.groupName }} · 截止 {{ task.deadline }}
              </p>
            </div>
            <StatusChip :label="task.status" />
          </div>
          <div class="mt-3 grid gap-2 sm:grid-cols-[110px_minmax(0,1fr)_auto]">
            <input
              v-model="hourDrafts[task.id]"
              class="app-input h-9 px-3 text-sm"
              placeholder="工时"
              :disabled="!store.roleCapabilities.canSubmitWorkHours"
            >
            <input
              v-model="hourCommentDrafts[task.id]"
              class="app-input h-9 px-3 text-sm"
              placeholder="工作说明"
              :disabled="!store.roleCapabilities.canSubmitWorkHours"
            >
            <button
              type="button"
              class="btn-primary h-9 rounded-md px-4 text-sm"
              :disabled="!store.roleCapabilities.canSubmitWorkHours"
              @click="submitHours(task.id)"
            >
              提交
            </button>
          </div>
        </article>
      </div>
      <div
        v-else
        class="px-4 py-10 text-center text-sm text-[color:var(--text-secondary)]"
      >
        当前没有待填报工时的任务。
      </div>
    </section>

    <div
      v-if="reviewingRecord"
      class="fixed inset-0 z-[70] flex items-end justify-center bg-slate-950/45 sm:items-center sm:px-4"
      @click.self="closeReview"
    >
      <form
        class="app-panel w-full max-w-lg overflow-hidden rounded-t-xl sm:rounded-lg"
        @submit.prevent="submitReview('已通过')"
      >
        <header class="flex items-start justify-between border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2 class="text-base font-semibold text-[color:var(--text-primary)]">
              审核工时
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              {{ taskName(reviewingRecord) }} · {{ reviewingRecord.userName }}
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary h-8 w-8 rounded-md"
            aria-label="关闭"
            @click="closeReview"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <div class="grid gap-4 p-5">
          <label>
            <span class="app-text-muted mb-1.5 block text-xs">确认工时</span>
            <div class="relative">
              <Clock3 class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
              <input
                v-model="reviewHours"
                class="app-input h-10 w-full pr-3 pl-9 text-sm"
              >
            </div>
          </label>
          <label>
            <span class="app-text-muted mb-1.5 block text-xs">审核说明</span>
            <textarea
              v-model="reviewComment"
              class="app-input min-h-24 w-full resize-y px-3 py-2.5 text-sm"
            />
          </label>
        </div>
        <footer class="flex justify-end gap-2 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3">
          <button
            type="button"
            class="btn-secondary rounded-md px-4 py-2 text-sm"
            @click="closeReview"
          >
            取消
          </button>
          <button
            type="button"
            class="btn-danger rounded-md px-4 py-2 text-sm"
            @click="submitReview('已驳回')"
          >
            驳回
          </button>
          <button
            type="submit"
            class="btn-primary rounded-md px-4 py-2 text-sm"
          >
            通过
          </button>
        </footer>
      </form>
    </div>
  </div>
</template>
