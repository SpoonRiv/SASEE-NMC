<script setup lang="ts">
import { computed, ref } from 'vue'
import { Download, RotateCcw } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import { downloadWorkbook, localDateKey } from '@/utils/csv'
import { displayBusinessText } from '@/utils/display'

const store = useAppStore()
const startDate = ref('')
const endDate = ref('')
const exporting = ref(false)
const exportError = ref('')

function dateOnly(value?: string) {
  return value?.match(/^\d{4}-\d{2}-\d{2}/)?.[0] ?? ''
}

const dateRangeError = computed(() =>
  startDate.value && endDate.value && startDate.value > endDate.value
    ? '开始日期不能晚于结束日期。'
    : '',
)
const filteredActivities = computed(() => store.visibleActivities.filter((activity) => {
  const publishDate = dateOnly(activity.publishDate)
  return publishDate &&
    (!startDate.value || publishDate >= startDate.value) &&
    (!endDate.value || publishDate <= endDate.value)
}))
const filteredActivityIds = computed(() => new Set(filteredActivities.value.map((activity) => activity.id)))
const filteredTasks = computed(() => store.visibleTaskItems.filter((task) => filteredActivityIds.value.has(task.activityId)))
const publishedActivities = computed(() => filteredActivities.value.filter((activity) =>
  ['已完成', '已归档'].includes(activity.status),
))
const publicationTotal = computed(() => publishedActivities.value.length)
const pushPublicationTotal = computed(() => publishedActivities.value.filter((activity) =>
  activity.columnName.split(/[、,，/]/).some((channel) => channel.trim() === '推送'),
).length)
const newsPublicationTotal = computed(() => publishedActivities.value.filter((activity) =>
  activity.columnName.split(/[、,，/]/).some((channel) => channel.trim() === '新闻'),
).length)
const planTotal = computed(() => filteredActivities.value.length)
const metricCards = computed(() => [
  { code: 'publicationTotal', label: '总体发布', value: publicationTotal.value },
  { code: 'pushPublicationTotal', label: '推送发布', value: pushPublicationTotal.value },
  { code: 'newsPublicationTotal', label: '新闻发布', value: newsPublicationTotal.value },
  { code: 'planTotal', label: '计划数量', value: planTotal.value },
])
const hasActiveFilters = computed(() => Boolean(startDate.value || endDate.value))

function resetFilters() {
  startDate.value = ''
  endDate.value = ''
  exportError.value = ''
}

async function exportExcel() {
  if (dateRangeError.value || exporting.value) return
  exporting.value = true
  exportError.value = ''
  const filterStart = startDate.value || '不限'
  const filterEnd = endDate.value || '不限'
  const activityById = new Map(filteredActivities.value.map((activity) => [activity.id, activity]))
  const summaryRows = [
    ['SASEE-NMC 统计报表'],
    ['导出时间', new Date().toLocaleString('zh-CN')],
    ['数据范围', store.currentUser?.role === 'COUNSELOR' ? '全部组织' : store.currentUser?.organization ?? '当前权限范围'],
    ['筛选开始日期', filterStart],
    ['筛选结束日期', filterEnd],
    ['筛选依据', '活动发布日期'],
    [],
    ['指标', '数值'],
    ...metricCards.value.map((item) => [item.label, item.value]),
    [],
    ['活动编号', '活动名称', '发布日期', '宣传形式', '承接组织', '需求方', '活动状态', '计划数量'],
    ...filteredActivities.value.map((activity) => [
      activity.id,
      activity.title,
      dateOnly(activity.publishDate),
      activity.columnName,
      activity.organization,
      activity.ownerName,
      displayBusinessText(activity.status),
      filteredTasks.value.filter((task) => task.activityId === activity.id).length,
    ]),
  ]
  const detailRows = [
    ['计划编号', '活动名称', '活动发布日期', '计划名称', '计划类型', '工作组', '主要负责人', '审核人', '计划状态', '截止时间', '优先级', '需要工作积分', '归档标题', '归档链接'],
    ...filteredTasks.value.map((task) => {
      const activity = activityById.get(task.activityId)
      return [
        task.id,
        activity?.title ?? '未关联活动',
        dateOnly(activity?.publishDate),
        task.taskName,
        task.taskType,
        task.groupName,
        task.assigneeName,
        task.reviewerName,
        displayBusinessText(task.status),
        task.deadline,
        task.priority,
        task.needWorkHour ? '是' : '否',
        task.archiveTitle ?? '',
        task.archiveLink ?? '',
      ]
    }),
  ]

  try {
    await downloadWorkbook(`SASEE-NMC_统计报表_${filterStart}_${filterEnd}_${localDateKey()}.xlsx`, [
      { name: '发布汇总', rows: summaryRows },
      { name: '计划明细', rows: detailRows },
    ])
  } catch {
    exportError.value = '统计报表导出失败，请稍后重试。'
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="统计报表" />

    <section class="app-panel overflow-hidden">
      <div class="flex flex-col gap-3 border-b border-[color:var(--border-soft)] px-3 py-3 sm:px-4 lg:flex-row lg:items-end lg:justify-between">
        <div class="grid gap-3 sm:grid-cols-2">
          <label>
            <span class="app-text-muted mb-1 block text-xs">开始日期</span>
            <input
              v-model="startDate"
              type="date"
              class="app-input h-9 w-full rounded-md px-3 text-sm sm:w-[168px]"
              :max="endDate || undefined"
            >
          </label>
          <label>
            <span class="app-text-muted mb-1 block text-xs">结束日期</span>
            <input
              v-model="endDate"
              type="date"
              class="app-input h-9 w-full rounded-md px-3 text-sm sm:w-[168px]"
              :min="startDate || undefined"
            >
          </label>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <button
            type="button"
            class="btn-secondary btn-action inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
            :disabled="!hasActiveFilters"
            @click="resetFilters"
          >
            <RotateCcw class="h-4 w-4" />重置
          </button>
          <button
            type="button"
            class="btn-primary inline-flex h-9 items-center gap-2 rounded-md px-3 text-sm disabled:cursor-not-allowed disabled:opacity-60"
            :disabled="Boolean(dateRangeError) || exporting"
            @click="exportExcel"
          >
            <Download class="h-4 w-4" />{{ exporting ? '导出中…' : '导出 Excel' }}
          </button>
        </div>
      </div>
      <p
        v-if="dateRangeError"
        class="border-b border-[color:var(--border-soft)] bg-red-50 px-4 py-2 text-xs text-red-700 dark:bg-red-950/30 dark:text-red-200"
        role="alert"
      >
        {{ dateRangeError }}
      </p>
      <div class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-2.5">
        <span class="app-text-muted text-xs">按活动发布日期统计发布与计划数量</span>
        <span class="app-text-soft text-xs">当前 {{ filteredActivities.length }} 项活动</span>
      </div>
      <div class="grid gap-3 bg-[color:var(--surface-secondary)] p-3 sm:grid-cols-2 xl:grid-cols-4">
        <article
          v-for="metric in metricCards"
          :key="metric.code"
          class="min-w-0 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] p-5"
        >
          <p class="app-text-muted text-sm">
            {{ metric.label }}
          </p>
          <strong class="mt-3 block break-words text-3xl font-semibold text-[color:var(--text-primary)]">{{ metric.value }}</strong>
        </article>
      </div>
      <p
        v-if="exportError"
        class="border-t border-[color:var(--border-soft)] bg-red-50 px-4 py-2 text-xs text-red-700 dark:bg-red-950/30 dark:text-red-200"
        role="alert"
      >
        {{ exportError }}
      </p>
    </section>
  </div>
</template>
