<script setup lang="ts">
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
</script>

<template>
  <div class="space-y-6">
    <PanelCard
      title="活动总览"
      subtitle="一个活动可拆分为多个宣传任务，并关联成果与工时"
    >
      <div class="grid gap-4 xl:grid-cols-3">
        <article
          v-for="activity in store.activities"
          :key="activity.id"
          class="app-card rounded-[24px] p-5"
        >
          <div class="flex items-start justify-between gap-4">
            <div>
              <p class="text-xs uppercase tracking-[0.28em] text-[color:var(--accent)]">
                {{ activity.organization }}
              </p>
              <h3 class="mt-2 text-xl font-medium text-[color:var(--text-primary)]">
                {{ activity.title }}
              </h3>
            </div>
            <StatusChip :label="activity.status === '已归档' ? '已完成' : activity.status === '推进中' ? '进行中' : '审核修改中'" />
          </div>

          <div class="mt-5 space-y-2 text-sm text-[color:var(--text-primary)]">
            <p>栏目：{{ activity.columnName }}</p>
            <p>负责人：{{ activity.ownerName }}</p>
            <p>预计发布时间：{{ activity.plannedPublishTime }}</p>
            <p v-if="activity.actualPublishTime">
              实际发布时间：{{ activity.actualPublishTime }}
            </p>
          </div>
          <p class="app-text-muted mt-5 text-sm leading-7">
            {{ activity.summary }}
          </p>
        </article>
      </div>
    </PanelCard>

    <PanelCard
      title="活动拆分示意"
      subtitle="展示系统如何将一次活动拆成不同工作组任务"
    >
      <div class="grid gap-4 lg:grid-cols-3">
        <article class="app-card-strong rounded-[24px] p-5">
          <p class="text-sm font-medium text-white/78">
            活动主线
          </p>
          <h3 class="mt-3 text-lg font-semibold">
            校庆嘉年华全媒体宣传
          </h3>
          <p class="mt-3 text-sm leading-7 text-white/82">
            统一策划主题、发布时间、对接组织和归档要求。
          </p>
        </article>
        <article class="app-card rounded-[24px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            子任务拆分
          </p>
          <ul class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
            <li>新闻统稿 -> 新闻组</li>
            <li>活动摄影 -> 摄影组</li>
            <li>主题设计 -> 设计组</li>
            <li>现场保障 -> 机动组</li>
          </ul>
        </article>
        <article class="app-card rounded-[24px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            流程节点
          </p>
          <ul class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
            <li>内容审核结束后进入待填报工时</li>
            <li>工时填报完成后进入待整理归档</li>
            <li>后续可扩展复审、暂停、取消等状态</li>
          </ul>
        </article>
      </div>
    </PanelCard>
  </div>
</template>
