<script setup lang="ts">
import PanelCard from '@/components/common/PanelCard.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
</script>

<template>
  <div class="space-y-6">
    <PanelCard
      title="流程配置"
      subtitle="当前业务围绕 6 个任务节点推进"
    >
      <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
        <article
          v-for="state in store.workflowStates"
          :key="state.code"
          class="app-card rounded-[22px] p-5"
        >
          <div class="flex items-center justify-between gap-3">
            <h3 class="text-base font-medium text-[color:var(--text-primary)]">
              {{ state.code }}
            </h3>
            <span class="btn-secondary rounded-full px-3 py-1 text-xs">已启用</span>
          </div>
          <p class="app-text-muted mt-3 text-sm leading-7">
            {{ state.desc }}
          </p>
        </article>
      </div>
    </PanelCard>

    <section class="grid gap-6 lg:grid-cols-2">
      <PanelCard
        title="权限模板"
        subtitle="按岗位职责划分可查看和可处理的业务范围"
      >
        <ul class="space-y-4 text-sm text-[color:var(--text-primary)]">
          <li class="app-card rounded-[20px] p-4">
            辅导员：查看待办与完成数量、发布任务、查看全部组织与统计
          </li>
          <li class="app-card rounded-[20px] p-4">
            主席和部长：查看待办与完成数量、分配任务组、审核工时、填报工时、整理归档
          </li>
          <li class="app-card rounded-[20px] p-4">
            组长：给骨干分配个人任务、管理任务进度、填报工时
          </li>
          <li class="app-card rounded-[20px] p-4">
            骨干：管理我的任务进度、填报工时
          </li>
        </ul>
      </PanelCard>

      <PanelCard
        title="业务说明"
        subtitle="围绕任务、工时和归档形成完整闭环"
      >
        <div class="space-y-4 text-sm leading-7 text-[color:var(--text-primary)]">
          <p class="app-card rounded-[20px] p-4">
            每条任务都会经过分配、执行、工时填报和归档整理，形成完整业务台账。
          </p>
          <p class="app-card rounded-[20px] p-4">
            工时和发布链接会沉淀为任务明细，便于主席部长复盘，也便于辅导员下载归档。
          </p>
          <p class="app-card rounded-[20px] p-4">
            历史计划表可继续整理导入，作为成员、活动和历史任务的基础台账。
          </p>
        </div>
      </PanelCard>
    </section>
  </div>
</template>
