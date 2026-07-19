<script setup lang="ts">
import PanelCard from '@/components/common/PanelCard.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

function width(value: number) {
  return `${Math.max(value * 5, 18)}%`
}
</script>

<template>
  <div class="space-y-6">
    <section class="grid gap-6 lg:grid-cols-2">
      <PanelCard
        title="任务状态分布"
        subtitle="用简化图形呈现当前任务流程的状态占比"
      >
        <div class="space-y-4">
          <article
            v-for="item in store.taskStatusBoard"
            :key="item.label"
            class="space-y-2"
          >
            <div class="app-text-muted flex items-center justify-between text-sm">
              <span>{{ item.label }}</span>
              <span>{{ item.value }}</span>
            </div>
            <div class="h-3 rounded-full bg-slate-200 dark:bg-slate-800">
              <div
                class="h-full rounded-full bg-[linear-gradient(90deg,#22d3ee,#f59e0b)]"
                :style="{ width: width(item.value) }"
              />
            </div>
          </article>
        </div>
      </PanelCard>

      <PanelCard
        title="工作组负荷排行"
        subtitle="辅助辅导员和主席部长判断分工是否均衡"
      >
        <div class="space-y-4">
          <article
            v-for="item in store.groupWorkload"
            :key="item.label"
            class="space-y-2"
          >
            <div class="app-text-muted flex items-center justify-between text-sm">
              <span>{{ item.label }}</span>
              <span>{{ item.value }} 项</span>
            </div>
            <div class="h-3 rounded-full bg-slate-200 dark:bg-slate-800">
              <div
                class="h-full rounded-full bg-[linear-gradient(90deg,#38bdf8,#818cf8)]"
                :style="{ width: width(item.value) }"
              />
            </div>
          </article>
        </div>
      </PanelCard>
    </section>

    <PanelCard
      title="业务观察"
      subtitle="围绕组织、任务和成员三个维度查看当前执行情况"
    >
      <div class="grid gap-4 md:grid-cols-3">
        <article class="app-card rounded-[22px] p-5">
          <h3 class="text-base font-medium text-[color:var(--text-primary)]">
            组织维度
          </h3>
          <p class="app-text-muted mt-3 text-sm leading-7">
            可按本科学生会整体、宣传一部、宣传二部和各工作组分别统计活动完成率。
          </p>
        </article>
        <article class="app-card rounded-[22px] p-5">
          <h3 class="text-base font-medium text-[color:var(--text-primary)]">
            任务维度
          </h3>
          <p class="app-text-muted mt-3 text-sm leading-7">
            支持按新闻、摄影、设计、节庆、机动、专栏等任务类型输出工作量。
          </p>
        </article>
        <article class="app-card rounded-[22px] p-5">
          <h3 class="text-base font-medium text-[color:var(--text-primary)]">
            成员维度
          </h3>
          <p class="app-text-muted mt-3 text-sm leading-7">
            可统计骨干个人任务量、工时、审核通过率和归档完成情况。
          </p>
        </article>
      </div>
    </PanelCard>
  </div>
</template>
