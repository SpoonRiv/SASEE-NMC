<script setup lang="ts">
import { computed } from 'vue'
import { Download } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import { downloadCsv, localDateKey } from '@/utils/csv'
import { displayBusinessText } from '@/utils/display'

const store = useAppStore()
const taskMax = computed(() => Math.max(...store.taskStatusBoard.map((item) => item.value), 1))
const groupMax = computed(() => Math.max(...store.groupWorkload.map((item) => item.value), 1))
const totalTasks = computed(() => store.taskStatusBoard.reduce((total, item) => total + item.value, 0))

function rateText(value: number) {
  const percentage = value > 1 ? value : value * 100
  return `${percentage.toFixed(1)}%`
}

const metricCards = computed(() => [
  { code: 'completionRate', label: '任务完成率', value: rateText(store.businessMetrics.completionRate), description: '已完成任务占正式发布任务的比例' },
  { code: 'overdueTasks', label: '逾期任务', value: String(store.businessMetrics.overdueTasks), description: '已过截止时间且尚未完成的任务' },
  { code: 'effectiveHours', label: '成员有效工作积分', value: `${store.businessMetrics.effectiveHours.toFixed(1)} 积分`, description: '审核通过后计入；紧急代改按 50/50 拆分' },
  { code: 'resultPassRate', label: '成果通过率', value: rateText(store.businessMetrics.resultPassRate), description: '已通过成果版本占全部提交版本的比例' },
  { code: 'weightedPerformance', label: '加权绩效', value: store.businessMetrics.weightedPerformance.toFixed(1), description: '按任务有效工作积分 × 绩效权重计算' },
  { code: 'pendingAppeals', label: '待处理申诉', value: String(store.businessMetrics.pendingAppeals), description: '等待辅导员、主席或部长审批的工作积分修订申请' },
  { code: 'archiveRate', label: '归档完成率', value: rateText(store.businessMetrics.archiveRate), description: '已补齐正式发布链接并完成归档的比例' },
])

function width(value: number, max: number) {
  return `${Math.max((value / max) * 100, value ? 6 : 0)}%`
}

function exportCsv() {
  const rows: Array<Array<string | number | boolean>> = [
    ['SASEE-NMC V1 统计报表'],
    ['导出时间', new Date().toLocaleString('zh-CN')],
    ['数据范围', store.currentUser?.role === 'COUNSELOR' ? '全部组织' : store.currentUser?.organization ?? '当前权限范围'],
    [],
    ['指标', '数值', '说明'],
    ...metricCards.value.map((item) => [item.label, item.value, item.description]),
    [],
    ['成员绩效', '有效工作积分', '加权绩效', '任务数'],
    ...store.performanceItems.map((item) => [item.userName, item.effectiveHours, item.weightedPerformance, item.taskCount ?? '']),
    [],
    ['待处理工作积分申诉', '申请人', '申请工作积分', '原因'],
    ...store.visibleWorkHourAppeals
      .filter((item) => item.status === '待处理')
      .map((item) => [item.id, item.applicantName, item.requestedHours, item.reason]),
    [],
    ['任务名称', '活动', '工作组', '发布状态', '任务进度', '主要负责人', '截止时间', '是否需要工作积分', '归档链接'],
    ...store.visibleTaskItems.map((task) => [
      task.taskName,
      store.activities.find((activity) => activity.id === task.activityId)?.title ?? '',
      task.groupName,
      task.publicationStatus ?? '已发布',
      displayBusinessText(task.status),
      task.assigneeName,
      task.deadline,
      task.needWorkHour ? '是' : '否',
      task.archiveLink ?? '',
    ]),
  ]
  downloadCsv(`SASEE-NMC_V1统计_${localDateKey()}.csv`, rows)
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="统计报表" />

    <section class="app-panel overflow-hidden">
      <div class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-3 py-2.5 sm:px-4">
        <span class="app-text-muted text-xs">核心指标</span>
        <button
          type="button"
          class="btn-primary inline-flex h-9 items-center gap-2 rounded-md px-3 text-sm"
          @click="exportCsv"
        >
          <Download class="h-4 w-4" />导出 CSV
        </button>
      </div>
      <div class="grid gap-3 bg-[color:var(--surface-secondary)] p-3 sm:grid-cols-2 xl:grid-cols-3">
        <article
          v-for="metric in metricCards"
          :key="metric.code"
          class="min-w-0 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] p-4"
        >
          <p class="app-text-muted text-xs">
            {{ metric.label }}
          </p>
          <strong class="mt-2 block break-words text-2xl font-semibold text-[color:var(--text-primary)]">{{ metric.value }}</strong>
          <p class="app-text-soft mt-2 text-xs leading-5">
            {{ metric.description }}
          </p>
        </article>
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold">
          成员加权绩效
        </h2>
        <p class="app-text-muted mt-0.5 text-xs">
          以后端汇总的有效工作积分和任务权重为准。
        </p>
      </header>
      <div
        v-if="store.performanceItems.length"
        class="hidden overflow-x-auto md:block"
      >
        <table class="app-table min-w-[620px] text-sm">
          <thead><tr><th>成员</th><th>有效工作积分</th><th>加权绩效</th><th>参与任务</th></tr></thead>
          <tbody>
            <tr
              v-for="item in store.performanceItems"
              :key="item.userId ?? item.userName"
            >
              <td class="font-medium">
                {{ item.userName }}
              </td><td>{{ item.effectiveHours.toFixed(1) }} 积分</td><td>{{ item.weightedPerformance.toFixed(1) }}</td><td>{{ item.taskCount ?? '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div
        v-if="store.performanceItems.length"
        class="grid gap-2 p-3 md:hidden"
      >
        <article
          v-for="item in store.performanceItems"
          :key="item.userId ?? item.userName"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
        >
          <div class="flex items-center justify-between gap-3">
            <strong class="text-sm">{{ item.userName }}</strong><span class="app-tag rounded px-2 py-1 text-xs">{{ item.weightedPerformance.toFixed(1) }}</span>
          </div>
          <p class="app-text-muted mt-1 text-xs">
            有效 {{ item.effectiveHours.toFixed(1) }} 积分 · {{ item.taskCount ?? 0 }} 个任务
          </p>
        </article>
      </div>
      <p
        v-if="!store.performanceItems.length"
        class="px-4 py-10 text-center text-sm text-[color:var(--text-secondary)]"
      >
        暂无成员绩效数据。
      </p>
    </section>

    <section class="grid gap-4 lg:grid-cols-2">
      <article class="app-panel overflow-hidden">
        <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
          <h2 class="text-sm font-semibold">
            任务状态分布
          </h2><p class="app-text-muted mt-0.5 text-xs">
            当前权限范围共 {{ totalTasks }} 项。
          </p>
        </header>
        <div class="divide-y divide-[color:var(--border-soft)]">
          <div
            v-for="item in store.taskStatusBoard"
            :key="item.label"
            class="grid grid-cols-[100px_minmax(0,1fr)_36px] items-center gap-3 px-4 py-3 sm:grid-cols-[112px_minmax(0,1fr)_40px]"
          >
            <span class="truncate text-sm">{{ displayBusinessText(item.label) }}</span><div class="h-2 overflow-hidden rounded-sm bg-[color:var(--surface-secondary)]">
              <div
                class="h-full rounded-sm bg-[color:var(--accent)]"
                :style="{ width: width(item.value, taskMax) }"
              />
            </div><strong class="text-right text-sm">{{ item.value }}</strong>
          </div>
        </div>
      </article>

      <article class="app-panel overflow-hidden">
        <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
          <h2 class="text-sm font-semibold">
            工作组负荷
          </h2><p class="app-text-muted mt-0.5 text-xs">
            比较当前范围内各工作组承接任务数量。
          </p>
        </header>
        <div
          v-if="store.groupWorkload.length"
          class="divide-y divide-[color:var(--border-soft)]"
        >
          <div
            v-for="item in store.groupWorkload"
            :key="item.label"
            class="grid grid-cols-[100px_minmax(0,1fr)_48px] items-center gap-3 px-4 py-3 sm:grid-cols-[112px_minmax(0,1fr)_54px]"
          >
            <span class="truncate text-sm">{{ item.label }}</span><div class="h-2 overflow-hidden rounded-sm bg-[color:var(--surface-secondary)]">
              <div
                class="h-full rounded-sm bg-sky-500"
                :style="{ width: width(item.value, groupMax) }"
              />
            </div><strong class="text-right text-sm">{{ item.value }} 项</strong>
          </div>
        </div>
        <p
          v-else
          class="px-4 py-10 text-center text-sm text-[color:var(--text-secondary)]"
        >
          当前范围没有工作组任务。
        </p>
      </article>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold">
          指标口径
        </h2>
      </header>
      <div class="grid md:grid-cols-3">
        <article
          v-for="item in [
            { title: '权限范围', text: '辅导员查看全部；主席和部长查看本组织；其他角色不显示报表菜单。' },
            { title: '有效工作积分', text: '只有审核通过的记录计入。紧急代改时，填报人与代改审核人各计一半。' },
            { title: '归档完成', text: '任务进入待整理归档状态，且需要的工作积分均审核通过后，方可填写正式链接并归档。' },
          ]"
          :key="item.title"
          class="border-b border-[color:var(--border-soft)] px-4 py-4 md:border-r md:border-b-0"
        >
          <h3 class="text-sm font-semibold">
            {{ item.title }}
          </h3><p class="app-text-muted mt-1.5 text-xs leading-5">
            {{ item.text }}
          </p>
        </article>
      </div>
    </section>
  </div>
</template>
