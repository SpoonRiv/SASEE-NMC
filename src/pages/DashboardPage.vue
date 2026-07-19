<script setup lang="ts">
import { computed, reactive } from 'vue'
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import MetricCard from '@/components/dashboard/MetricCard.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

const publishForm = reactive({
  taskName: '',
  taskType: '新闻稿',
  groupName: '新闻组',
  deadline: '',
  priority: '中' as const,
})

const topMetrics = computed(() => [
  { label: '待办任务', value: String(store.todoTaskCount), trend: '当前职责范围内需处理的任务' },
  { label: '已完成任务', value: String(store.completedTaskCount), trend: '已纳入归档与成果统计' },
  {
    label: '待填报工时',
    value: String(store.visibleTaskItems.filter((task) => task.status === '待填报工时').length),
    trend: '成员填报后进入归档整理',
  },
  {
    label: store.roleCapabilities.canReviewWorkHours ? '待审工时' : '我的工时',
    value: String(store.visibleWorkHours.length),
    trend: store.roleCapabilities.canReviewWorkHours ? '用于安排审核与汇总统计' : '查看本人近期填报记录',
  },
])

const roleActions = computed(() => {
  switch (store.currentUser?.role) {
    case 'COUNSELOR':
      return ['查看待办与完成数量', '发布任务', '总览全部活动进度']
    case 'MINISTER':
      return ['审核工时', '分配任务组', '填报工时', '整理归档上传链接']
    case 'LEADER':
      return ['给骨干分配个人任务', '管理任务进度', '填报工时']
    default:
      return ['管理我的任务进度', '填报工时', '查看审核修改意见']
  }
})

function submitPublishTask() {
  if (!publishForm.taskName || !publishForm.deadline) {
    return
  }

  store.publishTask({
    taskName: publishForm.taskName,
    taskType: publishForm.taskType,
    groupName: publishForm.groupName,
    deadline: publishForm.deadline,
    priority: publishForm.priority,
  })

  publishForm.taskName = ''
  publishForm.deadline = ''
  publishForm.priority = '中'
}
</script>

<template>
  <div class="space-y-5 sm:space-y-6">
    <section class="grid gap-3 sm:gap-4 lg:grid-cols-4">
      <MetricCard
        v-for="metric in topMetrics"
        :key="metric.label"
        :label="metric.label"
        :value="metric.value"
        :trend="metric.trend"
      />
    </section>

    <section class="grid gap-5 xl:grid-cols-[1.2fr_0.95fr]">
      <PanelCard
        title="今日工作重点"
        :subtitle="store.roleSummary"
      >
        <div class="app-card-strong rounded-[24px] p-5">
          <p class="text-sm text-white/72">
            当前登录
          </p>
          <h3 class="mt-2 text-2xl font-semibold">
            {{ store.currentUser?.name }}（{{ store.currentUser?.studentNo }}）
          </h3>
          <p class="mt-2 text-sm text-white/88">
            {{ store.roleLabel }} · {{ store.currentUser?.postName }}
          </p>
        </div>

        <div class="mt-4 grid gap-3 md:grid-cols-3">
          <article
            v-for="action in roleActions"
            :key="action"
            class="app-card rounded-[22px] p-4 text-sm text-[color:var(--text-primary)]"
          >
            {{ action }}
          </article>
        </div>

        <div class="mt-4 flex flex-wrap gap-3">
          <span
            v-for="groupName in store.currentUser?.managedGroups"
            :key="groupName"
            class="app-tag rounded-full px-4 py-2 text-sm"
          >
            分管 {{ groupName }}
          </span>
        </div>
      </PanelCard>

      <PanelCard
        v-if="store.roleCapabilities.canPublishTask"
        title="任务发布"
        subtitle="用于下发新任务，进入待分配后由业务负责人继续安排执行"
      >
        <div class="grid gap-3">
          <input
            v-model="publishForm.taskName"
            class="app-input rounded-2xl px-4 py-3 text-sm"
            placeholder="任务名称，例如：学院讲座新闻稿"
          >
          <div class="grid gap-3 sm:grid-cols-2">
            <input
              v-model="publishForm.taskType"
              class="app-input rounded-2xl px-4 py-3 text-sm"
              placeholder="任务类型"
            >
            <select
              v-model="publishForm.groupName"
              class="app-input rounded-2xl px-4 py-3 text-sm"
            >
              <option
                v-for="group in store.workGroups"
                :key="group.id"
                :value="group.name"
              >
                {{ group.name }}
              </option>
            </select>
          </div>
          <div class="grid gap-3 sm:grid-cols-2">
            <input
              v-model="publishForm.deadline"
              class="app-input rounded-2xl px-4 py-3 text-sm"
              placeholder="截止时间，例如 2026-09-28 18:00"
            >
            <select
              v-model="publishForm.priority"
              class="app-input rounded-2xl px-4 py-3 text-sm"
            >
              <option value="高">
                高
              </option>
              <option value="中">
                中
              </option>
              <option value="低">
                低
              </option>
            </select>
          </div>
          <button
            class="btn-primary btn-action rounded-2xl px-4 py-3 text-sm"
            @click="submitPublishTask"
          >
            发布任务
          </button>
        </div>
      </PanelCard>

      <PanelCard
        v-else
        title="本岗重点"
        subtitle="围绕本岗位常用工作快速查看今日处理重点"
      >
        <div class="space-y-3">
          <article class="app-card rounded-[22px] p-4">
            <p class="text-sm font-medium text-[color:var(--text-primary)]">
              当前待办
            </p>
            <p class="app-text-muted mt-2 text-sm">
              你当前有 {{ store.todoTaskCount }} 个待办任务，已完成 {{ store.completedTaskCount }} 个任务。
            </p>
          </article>
          <article class="app-card rounded-[22px] p-4">
            <p class="text-sm font-medium text-[color:var(--text-primary)]">
              任务中心
            </p>
            <p class="app-text-muted mt-2 text-sm">
              在任务中心可以看到当前身份能执行的分配、推进、填报工时和归档操作。
            </p>
          </article>
        </div>
      </PanelCard>
    </section>

    <section class="grid gap-5 xl:grid-cols-[1.1fr_1.1fr]">
      <PanelCard
        title="任务摘要"
        subtitle="聚焦当前岗位最需要跟进的任务"
      >
        <div class="space-y-3 sm:space-y-4">
          <article
            v-for="task in store.visibleTaskItems.slice(0, 5)"
            :key="task.id"
            class="app-card rounded-[22px] p-4"
          >
            <div class="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h3 class="text-base font-medium text-[color:var(--text-primary)]">
                  {{ task.taskName }}
                </h3>
                <p class="app-text-muted mt-1 text-sm">
                  {{ task.groupName }} · {{ task.assigneeName }} · 截止 {{ task.deadline }}
                </p>
              </div>
              <StatusChip :label="task.status" />
            </div>
          </article>
        </div>
      </PanelCard>

      <PanelCard
        title="工时与归档"
        subtitle="查看近期工时记录与成果归档情况"
      >
        <div class="space-y-3 sm:space-y-4">
          <article
            v-for="item in store.visibleWorkHours.slice(0, 5)"
            :key="item.id"
            class="app-card rounded-[22px] p-4"
          >
            <div class="flex items-center justify-between gap-3">
              <div>
                <h3 class="font-medium text-[color:var(--text-primary)]">
                  {{ item.userName }}
                </h3>
                <p class="app-text-muted mt-1 text-sm">
                  {{ item.workDate }} · {{ item.hours }} 小时
                </p>
              </div>
              <StatusChip :label="item.reviewStatus" />
            </div>
            <p
              v-if="item.reviewComment"
              class="app-text-muted mt-3 text-sm"
            >
              {{ item.reviewComment }}
            </p>
          </article>
        </div>
      </PanelCard>
    </section>
  </div>
</template>
