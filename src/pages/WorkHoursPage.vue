<script setup lang="ts">
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

function approve(recordId: number) {
  store.reviewWorkHour(recordId, '已通过', '审核通过，任务可进入归档。')
}

function reject(recordId: number) {
  store.reviewWorkHour(recordId, '已驳回', '请补充工作说明或调整工时后重新提交。')
}
</script>

<template>
  <div class="space-y-6">
    <PanelCard
      title="工时审核"
      subtitle="主席部长可审核工时，其他角色在任务中心填报自己的工时"
    >
      <div
        v-if="store.roleCapabilities.canReviewWorkHours"
        class="grid gap-4 lg:grid-cols-3"
      >
        <article
          v-for="record in store.workHourItems"
          :key="record.id"
          class="app-card rounded-[24px] p-5"
        >
          <div class="flex items-start justify-between gap-4">
            <div>
              <p class="app-text-soft text-xs uppercase tracking-[0.28em]">
                工时记录
              </p>
              <h3 class="mt-2 text-lg font-medium text-[color:var(--text-primary)]">
                {{ record.userName }}
              </h3>
              <p class="app-text-muted mt-2 text-sm">
                {{ record.workDate }} · {{ record.hours }} 小时
              </p>
            </div>
            <StatusChip :label="record.reviewStatus" />
          </div>

          <p class="app-panel-soft mt-4 rounded-2xl px-4 py-3 text-sm leading-7 text-[color:var(--text-secondary)]">
            {{ record.reviewComment || '待审核中，系统会在通过后自动允许任务归档。' }}
          </p>

          <div
            v-if="record.reviewStatus === '待审核'"
            class="mt-5 flex gap-3"
          >
            <button
              class="btn-success btn-action flex-1 rounded-2xl px-4 py-3 text-sm transition"
              @click="approve(record.id)"
            >
              审核通过
            </button>
            <button
              class="btn-danger btn-action flex-1 rounded-2xl px-4 py-3 text-sm transition"
              @click="reject(record.id)"
            >
              驳回修改
            </button>
          </div>
        </article>
      </div>

      <div
        v-else
        class="grid gap-4 md:grid-cols-2"
      >
        <article class="app-card rounded-[24px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            当前角色入口
          </p>
          <p class="app-text-muted mt-3 text-sm leading-7">
            你当前以 {{ store.roleLabel }} 身份登录，工时填报入口放在任务中心中，避免页面层级过深。
          </p>
        </article>
        <article class="app-card rounded-[24px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            我的工时记录
          </p>
          <div class="mt-3 space-y-3">
            <div
              v-for="record in store.visibleWorkHours"
              :key="record.id"
              class="rounded-2xl border border-[color:var(--border-soft)] px-4 py-3"
            >
              <div class="flex items-center justify-between gap-3">
                <span class="text-sm text-[color:var(--text-primary)]">{{ record.workDate }} · {{ record.hours }} 小时</span>
                <StatusChip :label="record.reviewStatus" />
              </div>
            </div>
          </div>
        </article>
      </div>
    </PanelCard>

    <PanelCard
      title="闭环说明"
      subtitle="任务成果、工时、归档三者联动"
    >
      <div class="grid gap-4 md:grid-cols-3">
        <article class="app-card rounded-[22px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            1. 成果通过
          </p>
          <p class="app-text-muted mt-3 text-sm leading-7">
            任务从审核修改中转入待填报工时，执行人可提交工时。
          </p>
        </article>
        <article class="app-card rounded-[22px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            2. 工时审核
          </p>
          <p class="app-text-muted mt-3 text-sm leading-7">
            主席部长审核工时，审核通过后任务进入待整理归档。
          </p>
        </article>
        <article class="app-card rounded-[22px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            3. 整理归档
          </p>
          <p class="app-text-muted mt-3 text-sm leading-7">
            上传发布链接或归档材料后任务标记为已完成，辅导员可统一查看下载。
          </p>
        </article>
      </div>
    </PanelCard>
  </div>
</template>
