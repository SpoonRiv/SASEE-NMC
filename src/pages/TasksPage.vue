<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { Task, TaskStatus } from '@/types/demo'

const store = useAppStore()
const selectedTaskId = ref<number | null>(null)
const groupDrafts = reactive<Record<number, string>>({})
const assigneeDrafts = reactive<Record<number, string>>({})
const hourDrafts = reactive<Record<number, string>>({})
const hourCommentDrafts = reactive<Record<number, string>>({})
const archiveTitleDrafts = reactive<Record<number, string>>({})
const archiveLinkDrafts = reactive<Record<number, string>>({})

const nextStatusMap: Record<TaskStatus, TaskStatus> = {
  待分配: '进行中',
  进行中: '审核修改中',
  审核修改中: '待填报工时',
  待填报工时: '待整理归档',
  待整理归档: '已完成',
  已完成: '已完成',
}

const selectedTask = computed(() => {
  const fromSelection = store.visibleTaskItems.find((task) => task.id === selectedTaskId.value)
  return fromSelection ?? store.visibleTaskItems[0] ?? null
})

const selectedActivity = computed(() =>
  store.activities.find((item) => item.id === selectedTask.value?.activityId) ?? null,
)

const selectedTaskMembers = computed(() => {
  if (!selectedTask.value) {
    return []
  }

  const records = store.workHourItems.filter((item) => item.taskId === selectedTask.value?.id)
  const map = new Map(
    records.map((item) => [
      item.userName,
      {
        userName: item.userName,
        hours: item.hours,
        reviewStatus: item.reviewStatus,
        reviewComment: item.reviewComment,
      },
    ]),
  )

  if (selectedTask.value.assigneeName && !map.has(selectedTask.value.assigneeName)) {
    map.set(selectedTask.value.assigneeName, {
      userName: selectedTask.value.assigneeName,
      hours: 0,
      reviewStatus: '待审核',
      reviewComment: '暂未填报工时',
    })
  }

  return [...map.values()]
})

const selectedTaskTotalHours = computed(() =>
  selectedTaskMembers.value.reduce((sum, item) => sum + item.hours, 0),
)
const isCoreMember = computed(() => store.currentUser?.role === 'CORE_MEMBER')
const currentUserTaskHours = computed(() => {
  if (!selectedTask.value || !store.currentUser) {
    return []
  }
  return store.visibleWorkHours.filter(
    (record) => record.taskId === selectedTask.value?.id && record.userName === store.currentUser?.name,
  )
})

watch(
  () => store.visibleTaskItems,
  (items) => {
    if (!items.length) {
      selectedTaskId.value = null
      return
    }
    if (!items.some((task) => task.id === selectedTaskId.value)) {
      selectedTaskId.value = items[0].id
    }
    items.forEach((task) => {
      groupDrafts[task.id] ||= task.groupName
      assigneeDrafts[task.id] ||= task.assigneeName === '待指派' ? '' : task.assigneeName
      archiveTitleDrafts[task.id] ||= task.archiveTitle ?? ''
      archiveLinkDrafts[task.id] ||= task.archiveLink ?? ''
    })
  },
  { immediate: true, deep: true },
)

function selectTask(taskId: number) {
  selectedTaskId.value = taskId
}

function nextActionLabel(task: Task) {
  switch (task.status) {
    case '待分配':
      return '开始执行'
    case '进行中':
      return '提交审核'
    case '审核修改中':
      return '审核通过'
    case '待填报工时':
      return '进入归档'
    case '待整理归档':
      return '完成归档'
    default:
      return '已完成'
  }
}

function canAdvance(task: Task) {
  if (task.status === '待分配') {
    return store.currentUser?.role === 'MINISTER' || store.currentUser?.role === 'LEADER'
  }
  if (task.status === '进行中') {
    return store.roleCapabilities.canManageProgress
  }
  if (task.status === '审核修改中') {
    return store.currentUser?.role === 'MINISTER'
  }
  return false
}

function advanceTask(taskId: number, currentStatus: TaskStatus) {
  void store.updateTaskStatus(taskId, nextStatusMap[currentStatus])
}

function sendBack(taskId: number) {
  void store.updateTaskStatus(taskId, '进行中')
}

function assignGroup(taskId: number) {
  const groupName = groupDrafts[taskId]
  if (!groupName) {
    return
  }
  store.assignTaskGroup(taskId, groupName)
}

function assignMember(taskId: number) {
  const assigneeName = assigneeDrafts[taskId]
  if (!assigneeName) {
    return
  }
  store.assignTaskMember(taskId, assigneeName)
}

function submitHours(taskId: number) {
  const hours = Number(hourDrafts[taskId] ?? '')
  if (!hours) {
    return
  }
  store.submitWorkHour(taskId, hours, hourCommentDrafts[taskId] ?? '补充本次任务工时说明')
}

function saveArchive(taskId: number) {
  const archiveTitle = archiveTitleDrafts[taskId]
  const archiveLink = archiveLinkDrafts[taskId]
  if (!archiveTitle || !archiveLink) {
    return
  }
  store.saveArchive(taskId, archiveTitle, archiveLink)
}
</script>

<template>
  <div class="space-y-6">
    <template v-if="isCoreMember">
      <section class="app-panel rounded-[28px] p-4 sm:p-5">
        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
          <article
            v-for="state in store.workflowStates"
            :key="state.code"
            class="app-card flex min-h-[120px] flex-col rounded-[20px] p-3"
          >
            <StatusChip :label="state.code" />
            <p class="app-text-muted mt-2 text-sm leading-5">
              {{ state.desc }}
            </p>
          </article>
        </div>
      </section>

      <section class="grid gap-6 xl:grid-cols-[minmax(0,1.18fr)_minmax(360px,0.82fr)] xl:items-stretch">
      <PanelCard
        title="我的任务"
        subtitle="每次进入系统时先看我的任务，再按需要补录工时"
        class="flex h-[min(70vh,760px)] min-h-[560px] flex-col"
      >
        <div class="flex min-h-0 flex-1 flex-col">
          <div class="flex-1 space-y-3 overflow-y-auto pr-2 [scrollbar-gutter:stable]">
            <button
              v-for="task in store.visibleTaskItems"
              :key="task.id"
              type="button"
              class="w-full rounded-[22px] border p-4 text-left transition"
              :class="
                selectedTask?.id === task.id
                  ? 'app-card-strong border-transparent'
                  : 'app-card border-[color:var(--border-soft)] hover:border-[color:var(--accent)]'
              "
              @click="selectTask(task.id)"
            >
              <div class="flex items-start justify-between gap-3">
                <div>
                  <h3
                    class="text-base font-medium"
                    :class="selectedTask?.id === task.id ? 'text-white' : 'text-[color:var(--text-primary)]'"
                  >
                    {{ task.taskName }}
                  </h3>
                  <p
                    class="mt-1 text-sm"
                    :class="selectedTask?.id === task.id ? 'text-white/88' : 'app-text-muted'"
                  >
                    {{ task.groupName }} · {{ task.taskType }}
                  </p>
                </div>
                <StatusChip :label="task.status" />
              </div>
              <p
                class="mt-4 text-sm"
                :class="selectedTask?.id === task.id ? 'text-white/88' : 'app-text-muted'"
              >
                截止 {{ task.deadline }}
              </p>
            </button>
          </div>
        </div>
      </PanelCard>

      <PanelCard
        title="工时填报"
        subtitle="这里用于查看当前任务并补录工时"
        class="flex h-[min(70vh,760px)] min-h-[560px] flex-col"
      >
        <div
          v-if="selectedTask"
          class="flex min-h-0 flex-1 flex-col gap-5 overflow-y-auto pr-2 [scrollbar-gutter:stable]"
        >
          <article
            v-if="selectedTask.status === '待填报工时'"
            class="app-card rounded-[22px] p-5"
          >
            <p class="text-sm font-medium text-[color:var(--text-primary)]">
              填报工时
            </p>
            <div class="mt-4 grid gap-3">
              <input
                v-model="hourDrafts[selectedTask.id]"
                class="app-input rounded-2xl px-4 py-3 text-sm"
                placeholder="填报工时，例如 2.5"
              >
              <input
                v-model="hourCommentDrafts[selectedTask.id]"
                class="app-input rounded-2xl px-4 py-3 text-sm"
                placeholder="填写本次工作说明"
              >
              <button
                class="btn-success btn-action rounded-2xl px-4 py-3 text-sm"
                @click="submitHours(selectedTask.id)"
              >
                提交工时
              </button>
            </div>
          </article>

          <article class="app-card rounded-[22px] p-5">
            <p class="text-sm font-medium text-[color:var(--text-primary)]">
              我的工时记录
            </p>
            <div
              v-if="currentUserTaskHours.length"
              class="mt-4 space-y-3"
            >
              <div
                v-for="record in currentUserTaskHours"
                :key="record.id"
                class="rounded-2xl border border-[color:var(--border-soft)] px-4 py-3"
              >
                <div class="flex items-center justify-between gap-3">
                  <span class="text-sm text-[color:var(--text-primary)]">{{ record.workDate }} · {{ record.hours }} 小时</span>
                  <StatusChip :label="record.reviewStatus" />
                </div>
                <p class="app-text-muted mt-2 text-sm">
                  {{ record.reviewComment || '暂未补充说明' }}
                </p>
              </div>
            </div>
            <p
              v-else
              class="app-text-muted mt-4 text-sm"
            >
              当前任务还没有你的工时记录。
            </p>
          </article>
        </div>

        <div
          v-else
          class="app-card flex min-h-0 flex-1 items-center rounded-[24px] p-6 text-sm text-[color:var(--text-secondary)]"
        >
          当前没有可查看的任务。
        </div>
      </PanelCard>
      </section>
    </template>

    <template v-else>
      <section class="grid gap-6 xl:grid-cols-[0.92fr_1.08fr]">
        <PanelCard
          title="任务列表"
          subtitle="点击任务即可查看完整信息、参与人员与成果链接"
        >
          <div class="space-y-3">
            <button
              v-for="task in store.visibleTaskItems"
              :key="task.id"
              type="button"
              class="w-full rounded-[22px] border p-4 text-left transition"
              :class="
                selectedTask?.id === task.id
                  ? 'app-card-strong border-transparent'
                  : 'app-card border-[color:var(--border-soft)] hover:border-[color:var(--accent)]'
              "
              @click="selectTask(task.id)"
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
              <div class="mt-4 grid grid-cols-2 gap-3 text-sm">
                <div>
                  <p class="app-text-soft">
                    负责人
                  </p>
                  <p class="mt-1 text-[color:var(--text-primary)]">
                    {{ task.reviewerName }}
                  </p>
                </div>
                <div>
                  <p class="app-text-soft">
                    任务成员
                  </p>
                  <p class="mt-1 text-[color:var(--text-primary)]">
                    {{ store.workHourItems.filter((item) => item.taskId === task.id).length || 1 }} 人
                  </p>
                </div>
              </div>
              <p class="app-text-muted mt-4 text-sm">
                截止 {{ task.deadline }}
              </p>
            </button>
          </div>
        </PanelCard>

        <PanelCard
          title="任务详情卡片"
          subtitle="以单条任务为单位查看执行、工时和归档信息"
        >
          <div
            v-if="selectedTask"
            class="space-y-5"
          >
            <div class="app-card-strong rounded-[24px] p-5">
              <div class="flex flex-wrap items-start justify-between gap-4">
                <div>
                  <p class="text-sm text-white/72">
                    {{ selectedActivity?.title || '当前任务' }}
                  </p>
                  <h3 class="mt-2 text-2xl font-semibold">
                    {{ selectedTask.taskName }}
                  </h3>
                  <p class="mt-2 text-sm text-white/84">
                    {{ selectedTask.groupName }} · {{ selectedTask.taskType }} · 截止 {{ selectedTask.deadline }}
                  </p>
                </div>
                <StatusChip :label="selectedTask.status" />
              </div>
            </div>

            <div class="grid gap-4 md:grid-cols-2">
              <article class="app-card rounded-[22px] p-4">
                <p class="app-text-soft text-xs uppercase tracking-[0.22em]">
                  数据字段
                </p>
                <div class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
                  <p>任务名称：{{ selectedTask.taskName }}</p>
                  <p>活动名称：{{ selectedActivity?.title || '未关联活动标题' }}</p>
                  <p>工作组：{{ selectedTask.groupName }}</p>
                  <p>审核负责人：{{ selectedTask.reviewerName }}</p>
                  <p>任务优先级：{{ selectedTask.priority }}</p>
                </div>
              </article>

              <article class="app-card rounded-[22px] p-4">
                <p class="app-text-soft text-xs uppercase tracking-[0.22em]">
                  发布与归档
                </p>
                <div class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
                  <p>发布链接标题：{{ selectedTask.archiveTitle || '待补充' }}</p>
                  <p class="break-all">
                    发布链接：
                    <a
                      v-if="selectedTask.archiveLink"
                      :href="selectedTask.archiveLink"
                      target="_blank"
                      rel="noreferrer"
                      class="text-[color:var(--accent)] underline-offset-2 hover:underline"
                    >
                      {{ selectedTask.archiveLink }}
                    </a>
                    <span v-else>待补充</span>
                  </p>
                  <p>累计工时：{{ selectedTaskTotalHours.toFixed(1) }} 小时</p>
                </div>
              </article>
            </div>

            <PanelCard
              title="工作人员及工时"
              subtitle="支持一条任务对应多名骨干协作与多条工时记录"
            >
              <div class="grid gap-3">
                <article
                  v-for="member in selectedTaskMembers"
                  :key="member.userName"
                  class="app-card rounded-[20px] p-4"
                >
                  <div class="flex flex-wrap items-center justify-between gap-3">
                    <div>
                      <h4 class="font-medium text-[color:var(--text-primary)]">
                        {{ member.userName }}
                      </h4>
                      <p class="app-text-muted mt-1 text-sm">
                        工时 {{ member.hours || 0 }} 小时
                      </p>
                    </div>
                    <StatusChip :label="member.reviewStatus" />
                  </div>
                  <p class="app-text-muted mt-3 text-sm">
                    {{ member.reviewComment || '暂未补充说明' }}
                  </p>
                </article>
              </div>
            </PanelCard>

            <PanelCard
              title="业务操作"
              subtitle="围绕当前任务继续推进分配、工时和归档处理"
            >
              <div class="grid gap-3">
                <div
                  v-if="store.roleCapabilities.canAssignGroup && selectedTask.status === '待分配'"
                  class="grid gap-3 md:grid-cols-[1fr_auto]"
                >
                  <select
                    v-model="groupDrafts[selectedTask.id]"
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
                  <button
                    class="btn-secondary btn-action rounded-2xl px-4 py-3 text-sm"
                    @click="assignGroup(selectedTask.id)"
                  >
                    分配任务组
                  </button>
                </div>

                <div
                  v-if="store.roleCapabilities.canAssignMember && selectedTask.status === '待分配'"
                  class="grid gap-3 md:grid-cols-[1fr_auto]"
                >
                  <select
                    v-model="assigneeDrafts[selectedTask.id]"
                    class="app-input rounded-2xl px-4 py-3 text-sm"
                  >
                    <option value="">
                      选择执行人
                    </option>
                    <option
                      v-for="member in store.assignableUsers"
                      :key="member.id"
                      :value="member.name"
                    >
                      {{ member.name }}
                    </option>
                  </select>
                  <button
                    class="btn-secondary btn-action rounded-2xl px-4 py-3 text-sm"
                    @click="assignMember(selectedTask.id)"
                  >
                    分配执行人
                  </button>
                </div>

                <div
                  v-if="store.roleCapabilities.canSubmitWorkHours && selectedTask.status === '待填报工时'"
                  class="grid gap-3 md:grid-cols-2"
                >
                  <input
                    v-model="hourDrafts[selectedTask.id]"
                    class="app-input rounded-2xl px-4 py-3 text-sm"
                    placeholder="填报工时，例如 2.5"
                  >
                  <input
                    v-model="hourCommentDrafts[selectedTask.id]"
                    class="app-input rounded-2xl px-4 py-3 text-sm"
                    placeholder="填写本次工作说明"
                  >
                  <button
                    class="btn-success btn-action rounded-2xl px-4 py-3 text-sm md:col-span-2"
                    @click="submitHours(selectedTask.id)"
                  >
                    提交工时
                  </button>
                </div>

                <div
                  v-if="store.roleCapabilities.canArchiveTasks && selectedTask.status === '待整理归档'"
                  class="grid gap-3"
                >
                  <input
                    v-model="archiveTitleDrafts[selectedTask.id]"
                    class="app-input rounded-2xl px-4 py-3 text-sm"
                    placeholder="填写发布标题或归档标题"
                  >
                  <input
                    v-model="archiveLinkDrafts[selectedTask.id]"
                    class="app-input rounded-2xl px-4 py-3 text-sm"
                    placeholder="填写新闻发布链接或网盘归档链接"
                  >
                  <button
                    class="btn-success btn-action rounded-2xl px-4 py-3 text-sm"
                    @click="saveArchive(selectedTask.id)"
                  >
                    保存归档信息
                  </button>
                </div>

                <div class="flex flex-wrap gap-3">
                  <button
                    v-if="canAdvance(selectedTask)"
                    class="btn-secondary btn-action rounded-2xl px-4 py-3 text-sm"
                    @click="advanceTask(selectedTask.id, selectedTask.status)"
                  >
                    {{ nextActionLabel(selectedTask) }}
                  </button>
                  <button
                    v-if="store.roleCapabilities.canManageProgress && selectedTask.status === '审核修改中'"
                    class="btn-danger btn-action rounded-2xl px-4 py-3 text-sm"
                    @click="sendBack(selectedTask.id)"
                  >
                    退回进行中
                  </button>
                </div>
              </div>
            </PanelCard>
          </div>

          <div
            v-else
            class="app-card rounded-[24px] p-6 text-sm text-[color:var(--text-secondary)]"
          >
            当前没有可查看的任务。
          </div>
        </PanelCard>
      </section>

      <PanelCard
        title="流程节点"
        subtitle="当前任务会围绕分配、执行、工时和归档逐步推进"
      >
        <div class="grid gap-4 sm:grid-cols-2 md:grid-cols-3 xl:grid-cols-6">
          <article
            v-for="state in store.workflowStates"
            :key="state.code"
            class="app-card rounded-[20px] p-4"
          >
            <StatusChip :label="state.code" />
            <p class="app-text-muted mt-3 text-sm leading-6">
              {{ state.desc }}
            </p>
          </article>
        </div>
      </PanelCard>
    </template>
  </div>
</template>
