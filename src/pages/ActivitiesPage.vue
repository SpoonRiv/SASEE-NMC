<script setup lang="ts">
import { computed, ref } from 'vue'
import { RotateCcw, Search } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const keyword = ref('')
const statusFilter = ref('')

const filteredActivities = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()
  return store.activities.filter((activity) => {
    const matchesKeyword =
      !normalizedKeyword ||
      [
        activity.title,
        activity.organization,
        activity.columnName,
        activity.ownerName,
        activity.summary,
      ].some((value) => value.toLocaleLowerCase().includes(normalizedKeyword))
    const matchesStatus = !statusFilter.value || activity.status === statusFilter.value
    return matchesKeyword && matchesStatus
  })
})

const statusOptions = computed(() =>
  [...new Set(store.activities.map((activity) => activity.status))],
)

function displayStatus(status: string) {
  if (status === '已归档') {
    return '已完成'
  }
  if (status === '推进中') {
    return '进行中'
  }
  return '审核修改中'
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
}
</script>

<template>
  <div class="space-y-4">
    <PageHeader
      eyebrow="宣传统筹"
      title="活动管理"
      subtitle="按活动查看宣传计划、负责人、栏目与实际发布时间。"
    >
      <template #actions>
        <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">
          共 {{ store.activities.length }} 个活动
        </span>
      </template>
    </PageHeader>

    <section class="app-panel overflow-hidden">
      <div class="border-b border-[color:var(--border-soft)] p-3">
        <div class="grid gap-2 md:grid-cols-[minmax(260px,1fr)_180px_auto]">
          <label class="relative">
            <span class="sr-only">搜索活动</span>
            <Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
            <input
              v-model="keyword"
              type="search"
              class="app-input h-9 w-full pr-3 pl-9 text-sm"
              placeholder="搜索活动、栏目、组织或负责人"
            >
          </label>
          <select
            v-model="statusFilter"
            class="app-input h-9 px-3 text-sm"
            aria-label="筛选活动状态"
          >
            <option value="">
              全部状态
            </option>
            <option
              v-for="status in statusOptions"
              :key="status"
              :value="status"
            >
              {{ status }}
            </option>
          </select>
          <button
            type="button"
            class="btn-secondary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
            :disabled="!keyword && !statusFilter"
            @click="resetFilters"
          >
            <RotateCcw class="h-4 w-4" />
            重置
          </button>
        </div>
      </div>

      <div class="hidden overflow-x-auto md:block">
        <table class="app-table min-w-[980px] text-sm">
          <thead>
            <tr>
              <th>活动名称</th>
              <th class="w-[150px]">
                栏目
              </th>
              <th class="w-[130px]">
                所属组织
              </th>
              <th class="w-[100px]">
                负责人
              </th>
              <th class="w-[156px]">
                计划发布时间
              </th>
              <th class="w-[156px]">
                实际发布时间
              </th>
              <th class="w-[116px]">
                状态
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="activity in filteredActivities"
              :key="activity.id"
            >
              <td>
                <p class="font-medium text-[color:var(--text-primary)]">
                  {{ activity.title }}
                </p>
                <p class="app-text-soft mt-0.5 max-w-[360px] truncate text-xs">
                  {{ activity.summary }}
                </p>
              </td>
              <td>{{ activity.columnName }}</td>
              <td>{{ activity.organization }}</td>
              <td>{{ activity.ownerName }}</td>
              <td class="whitespace-nowrap">
                {{ activity.plannedPublishTime }}
              </td>
              <td class="whitespace-nowrap">
                {{ activity.actualPublishTime || '—' }}
              </td>
              <td><StatusChip :label="displayStatus(activity.status)" /></td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="grid gap-2 p-3 md:hidden">
        <article
          v-for="activity in filteredActivities"
          :key="activity.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h2 class="text-sm font-medium text-[color:var(--text-primary)]">
                {{ activity.title }}
              </h2>
              <p class="app-text-muted mt-1 text-xs">
                {{ activity.columnName }} · {{ activity.ownerName }}
              </p>
            </div>
            <StatusChip :label="displayStatus(activity.status)" />
          </div>
          <dl class="mt-3 grid grid-cols-2 gap-2 border-t border-[color:var(--border-soft)] pt-3 text-xs">
            <div>
              <dt class="app-text-soft">
                计划发布
              </dt><dd class="mt-0.5">
                {{ activity.plannedPublishTime }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                实际发布
              </dt><dd class="mt-0.5">
                {{ activity.actualPublishTime || '—' }}
              </dd>
            </div>
          </dl>
        </article>
      </div>

      <div
        v-if="!filteredActivities.length"
        class="px-4 py-12 text-center text-sm text-[color:var(--text-secondary)]"
      >
        没有匹配的活动。
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          活动到任务的协同流程
        </h2>
      </header>
      <ol class="grid sm:grid-cols-2 lg:grid-cols-4">
        <li
          v-for="(item, index) in ['确定活动主题与排期', '发布任务并选择工作组', '执行人推进与提交成果', '填报工时并整理归档']"
          :key="item"
          class="border-b border-[color:var(--border-soft)] px-4 py-3 sm:border-r lg:border-b-0"
        >
          <p class="app-text-soft text-[11px]">
            0{{ index + 1 }}
          </p>
          <p class="mt-1 text-sm text-[color:var(--text-primary)]">
            {{ item }}
          </p>
        </li>
      </ol>
    </section>
  </div>
</template>
