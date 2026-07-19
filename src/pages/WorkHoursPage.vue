<script setup lang="ts">
import { computed, reactive, watch } from 'vue'
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import type { TaskStatus } from '@/types/demo'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
const hourDrafts = reactive<Record<number, string>>({})
const hourCommentDrafts = reactive<Record<number, string>>({})

const pageTitle = computed(() => (store.roleCapabilities.canReviewWorkHours ? '工时审核' : '工时填报'))
const pageSubtitle = computed(() =>
  store.roleCapabilities.canReviewWorkHours
    ? '主席部长可审核成员工时，审核通过后任务进入归档。'
    : '按任务查看当前进度，并在进入待填报工时后直接提交个人工时。'
)
const pendingHourTasks = computed(() =>
  store.visibleTaskItems.filter((task) => task.status === '待填报工时'),
)

/** 审核通过当前工时记录。 */
function approve(recordId: number) {
  store.reviewWorkHour(recordId, '已通过', '审核通过，任务可进入归档。')
}

/** 驳回当前工时记录并要求补充说明。 */
function reject(recordId: number) {
  store.reviewWorkHour(recordId, '已驳回', '请补充工作说明或调整工时后重新提交。')
}

/** 审核前保存负责人对工时和说明的修正。 */
function saveWorkHour(recordId: number) {
  const hours = Number(hourDrafts[recordId] ?? '')
  if (!hours) {
    return
  }
  store.updateWorkHour(recordId, hours, hourCommentDrafts[recordId] ?? '')
}

/** 提交单条任务的工时填报。 */
function submitHours(taskId: number) {
  const hours = Number(hourDrafts[taskId] ?? '')
  if (!hours) {
    return
  }
  store.submitWorkHour(taskId, hours, hourCommentDrafts[taskId] ?? '补充本次任务工时说明')
  hourDrafts[taskId] = ''
  hourCommentDrafts[taskId] = ''
}

/** 返回任务当前所处阶段的说明文案。 */
function getTaskStageText(status: TaskStatus) {
  switch (status) {
    case '待分配':
      return '任务刚创建，等待负责人继续分配。'
    case '进行中':
      return '任务正在微信等线上渠道推进执行。'
    case '审核修改中':
      return '任务成果已提交，当前处于审核或返修阶段。'
    case '待填报工时':
      return '任务成果已确认，当前可以补录本次工时。'
    case '待整理归档':
      return '工时已提交完成，等待负责人整理归档。'
    default:
      return '任务流程已完成。'
  }
}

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
</script>

<template>
  <div class="space-y-6">
    <PanelCard
      :title="pageTitle"
      :subtitle="pageSubtitle"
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
            class="mt-5 space-y-3"
          >
            <div class="grid gap-3">
              <input
                v-model="hourDrafts[record.id]"
                class="app-input rounded-2xl px-4 py-3 text-sm"
                placeholder="修改工时，例如 2.5"
              >
              <input
                v-model="hourCommentDrafts[record.id]"
                class="app-input rounded-2xl px-4 py-3 text-sm"
                placeholder="修改工时说明"
              >
            </div>
            <div class="flex gap-3">
              <button
                class="btn-secondary btn-action flex-1 rounded-2xl px-4 py-3 text-sm transition"
                @click="saveWorkHour(record.id)"
              >
                保存修改
              </button>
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
          </div>
        </article>
      </div>

      <div
        v-else
        class="grid gap-4 xl:grid-cols-[1.15fr_0.85fr]"
      >
        <article class="app-card rounded-[24px] p-5">
          <p class="text-sm font-medium text-[color:var(--text-primary)]">
            待填报任务
          </p>
          <div
            v-if="pendingHourTasks.length"
            class="mt-4 space-y-4"
          >
            <article
              v-for="task in pendingHourTasks"
              :key="task.id"
              class="rounded-[22px] border border-[color:var(--border-soft)] px-4 py-4"
            >
              <div class="flex items-start justify-between gap-3">
                <div>
                  <h3 class="text-base font-medium text-[color:var(--text-primary)]">
                    {{ task.taskName }}
                  </h3>
                  <p class="app-text-muted mt-1 text-sm">
                    {{ task.groupName }} · 截止 {{ task.deadline }}
                  </p>
                </div>
                <StatusChip :label="task.status" />
              </div>
              <p class="app-text-muted mt-3 text-sm leading-7">
                当前任务已推进到工时填报阶段，可直接补录本次任务投入时长。
              </p>
              <div class="mt-4 grid gap-3">
                <input
                  v-model="hourDrafts[task.id]"
                  class="app-input rounded-2xl px-4 py-3 text-sm"
                  placeholder="填报工时，例如 2.5"
                >
                <input
                  v-model="hourCommentDrafts[task.id]"
                  class="app-input rounded-2xl px-4 py-3 text-sm"
                  placeholder="填写本次工作说明"
                >
                <button
                  class="btn-success btn-action rounded-2xl px-4 py-3 text-sm"
                  @click="submitHours(task.id)"
                >
                  提交工时
                </button>
              </div>
            </article>
          </div>
          <p
            v-else
            class="app-text-muted mt-3 text-sm leading-7"
          >
            当前没有待填报工时的任务，你可以先在下方查看任务进度，等任务进入工时阶段后再回来填报。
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
      v-if="store.roleCapabilities.canReviewWorkHours"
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

    <PanelCard
      v-else
      title="任务进度"
      subtitle="以任务列表为导向查看当前任务处在执行、审核、填报还是归档阶段"
    >
      <div class="grid gap-4 lg:grid-cols-2">
        <article
          v-for="task in store.visibleTaskItems"
          :key="task.id"
          class="app-card rounded-[24px] p-5"
        >
          <div class="flex items-start justify-between gap-3">
            <div>
              <h3 class="text-base font-medium text-[color:var(--text-primary)]">
                {{ task.taskName }}
              </h3>
              <p class="app-text-muted mt-1 text-sm">
                {{ task.groupName }} · {{ task.taskType }}
              </p>
            </div>
            <StatusChip :label="task.status" />
          </div>
          <p class="app-text-muted mt-4 text-sm leading-7">
            {{ getTaskStageText(task.status) }}
          </p>
          <p class="app-text-soft mt-3 text-sm">
            截止 {{ task.deadline }}
          </p>
        </article>
      </div>
    </PanelCard>
  </div>
</template>
