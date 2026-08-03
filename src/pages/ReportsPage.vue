<script setup lang="ts">
import { computed } from 'vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const taskMax = computed(() => Math.max(...store.taskStatusBoard.map((item) => item.value), 1))
const groupMax = computed(() => Math.max(...store.groupWorkload.map((item) => item.value), 1))
const totalTasks = computed(() =>
  store.taskStatusBoard.reduce((total, item) => total + item.value, 0),
)

function width(value: number, max: number) {
  return `${Math.max((value / max) * 100, value ? 6 : 0)}%`
}
</script>

<template>
  <div class="space-y-4">
    <PageHeader
      eyebrow="数据分析"
      title="统计报表"
      subtitle="集中查看任务状态、工作组负荷与当前业务规模。"
    >
      <template #actions>
        <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">
          任务总量 {{ totalTasks }}
        </span>
      </template>
    </PageHeader>

    <section class="grid gap-4 lg:grid-cols-2">
      <article class="app-panel overflow-hidden">
        <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            任务状态分布
          </h2>
          <p class="app-text-muted mt-0.5 text-xs">
            按流程节点统计当前任务数量。
          </p>
        </header>
        <div class="divide-y divide-[color:var(--border-soft)]">
          <div
            v-for="item in store.taskStatusBoard"
            :key="item.label"
            class="grid grid-cols-[112px_minmax(0,1fr)_40px] items-center gap-3 px-4 py-3"
          >
            <span class="text-sm text-[color:var(--text-primary)]">{{ item.label }}</span>
            <div class="h-2 overflow-hidden rounded-sm bg-[color:var(--surface-secondary)]">
              <div
                class="h-full rounded-sm bg-[color:var(--accent)]"
                :style="{ width: width(item.value, taskMax) }"
              />
            </div>
            <strong class="text-right text-sm text-[color:var(--text-primary)]">{{ item.value }}</strong>
          </div>
        </div>
      </article>

      <article class="app-panel overflow-hidden">
        <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            工作组负荷
          </h2>
          <p class="app-text-muted mt-0.5 text-xs">
            比较各工作组承接的任务数量。
          </p>
        </header>
        <div class="divide-y divide-[color:var(--border-soft)]">
          <div
            v-for="item in store.groupWorkload"
            :key="item.label"
            class="grid grid-cols-[112px_minmax(0,1fr)_54px] items-center gap-3 px-4 py-3"
          >
            <span class="text-sm text-[color:var(--text-primary)]">{{ item.label }}</span>
            <div class="h-2 overflow-hidden rounded-sm bg-[color:var(--surface-secondary)]">
              <div
                class="h-full rounded-sm bg-sky-500"
                :style="{ width: width(item.value, groupMax) }"
              />
            </div>
            <strong class="text-right text-sm text-[color:var(--text-primary)]">{{ item.value }} 项</strong>
          </div>
        </div>
      </article>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          分析维度
        </h2>
      </header>
      <div class="grid md:grid-cols-3">
        <article
          v-for="item in [
            { title: '组织维度', text: '按组织与工作组比较活动完成率、任务规模和资源分配。' },
            { title: '任务维度', text: '按内容类型、流程状态和优先级统计任务推进情况。' },
            { title: '成员维度', text: '汇总个人任务量、工时、审核状态与归档完成情况。' },
          ]"
          :key="item.title"
          class="border-b border-[color:var(--border-soft)] px-4 py-4 md:border-r md:border-b-0"
        >
          <h3 class="text-sm font-semibold text-[color:var(--text-primary)]">
            {{ item.title }}
          </h3>
          <p class="app-text-muted mt-1.5 text-xs leading-5">
            {{ item.text }}
          </p>
        </article>
      </div>
    </section>
  </div>
</template>
