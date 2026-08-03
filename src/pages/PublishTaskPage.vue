<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { CalendarCheck2, CheckCircle2, RotateCcw } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { Task } from '@/types/domain'

const store = useAppStore()
const submitting = ref(false)
const submitError = ref('')
const publishedTaskName = ref('')

const taskTypeOptions = ['新闻稿', '推文', '摄影', '视频', '设计', '采访', '资料整理']

const form = reactive({
  publishDate: '',
  activityId: null as number | null,
  taskName: '',
  taskType: '',
  groupName: '',
  assigneeName: '',
  reviewerName: '',
  deadline: '',
  priority: '中' as Task['priority'],
})

const reviewerOptions = computed(() => {
  const names = [
    store.currentUser?.name,
    ...store.workGroups.flatMap((group) => [
      group.leaderName,
      ...group.managerNames,
    ]),
    ...store.assignableUsers.map((user) => user.name),
  ].filter((name): name is string => Boolean(name && name !== '待补充'))

  return [...new Set(names)]
})

const canSubmit = computed(() =>
  Boolean(
    form.publishDate &&
      form.activityId !== null &&
      form.taskName.trim() &&
      form.taskType &&
      form.groupName &&
      form.assigneeName &&
      form.reviewerName &&
      form.deadline,
  ),
)

function resetForm() {
  form.publishDate = ''
  form.activityId = null
  form.taskName = ''
  form.taskType = ''
  form.groupName = ''
  form.assigneeName = ''
  form.reviewerName = store.currentUser?.name ?? ''
  form.deadline = ''
  form.priority = '中'
  submitError.value = ''
  publishedTaskName.value = ''
}

async function submitForm() {
  submitError.value = ''
  publishedTaskName.value = ''

  if (!canSubmit.value || form.activityId === null) {
    submitError.value = '请完整填写任务信息与执行安排。'
    return
  }

  if (form.deadline.slice(0, 10) > form.publishDate) {
    submitError.value = '任务截止时间不能晚于预计发布时间。'
    return
  }

  submitting.value = true
  const taskName = form.taskName.trim()

  try {
    await store.publishTask({
      publishDate: form.publishDate,
      activityId: form.activityId,
      taskName,
      taskType: form.taskType,
      groupName: form.groupName,
      assigneeName: form.assigneeName,
      reviewerName: form.reviewerName,
      deadline: form.deadline.replace('T', ' '),
      priority: form.priority,
    })
    resetForm()
    publishedTaskName.value = taskName
  } catch (error) {
    submitError.value = error instanceof Error ? error.message : '发布失败，请稍后重试。'
  } finally {
    submitting.value = false
  }
}

if (store.currentUser?.name) {
  form.reviewerName = store.currentUser.name
}
</script>

<template>
  <div>
    <PageHeader
      eyebrow="任务管理"
      title="发布任务"
      subtitle="创建新的宣传任务；发布成功后，任务会自动同步到共享宣传日历。"
    >
      <template #actions>
        <span class="app-tag inline-flex h-8 items-center gap-2 rounded-md px-3 text-xs font-medium">
          <CalendarCheck2 class="h-4 w-4" />
          自动同步日历
        </span>
      </template>
    </PageHeader>

    <div
      v-if="publishedTaskName"
      class="mb-4 flex items-start gap-3 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/35 dark:text-emerald-200"
      role="status"
    >
      <CheckCircle2 class="mt-0.5 h-5 w-5 shrink-0" />
      <div>
        <p class="text-sm font-medium">
          任务“{{ publishedTaskName }}”已发布
        </p>
        <p class="mt-0.5 text-xs opacity-80">
          该任务已同步到宣传日历，所有成员均可在共享日历中查看。
        </p>
      </div>
    </div>

    <form
      class="app-panel overflow-hidden rounded-xl"
      @submit.prevent="submitForm"
    >
      <section class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="mb-4">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            基本信息
          </h2>
          <p class="app-text-muted mt-1 text-xs">
            明确任务内容、所属活动与计划发布时间。
          </p>
        </div>

        <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              预计发布时间 <span class="text-red-500">*</span>
            </span>
            <input
              v-model="form.publishDate"
              type="date"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              所属活动 <span class="text-red-500">*</span>
            </span>
            <select
              v-model.number="form.activityId"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                :value="null"
                disabled
              >
                请选择所属活动
              </option>
              <option
                v-for="activity in store.activities"
                :key="activity.id"
                :value="activity.id"
              >
                {{ activity.title }}
              </option>
            </select>
          </label>

          <label class="space-y-1.5 md:col-span-2">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              任务名称 <span class="text-red-500">*</span>
            </span>
            <input
              v-model="form.taskName"
              type="text"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              maxlength="80"
              placeholder="例如：学院品牌活动新闻稿统稿"
              required
            >
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              任务类型 <span class="text-red-500">*</span>
            </span>
            <select
              v-model="form.taskType"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                value=""
                disabled
              >
                请选择任务类型
              </option>
              <option
                v-for="option in taskTypeOptions"
                :key="option"
                :value="option"
              >
                {{ option }}
              </option>
            </select>
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              优先级 <span class="text-red-500">*</span>
            </span>
            <select
              v-model="form.priority"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option value="高">高</option>
              <option value="中">中</option>
              <option value="低">低</option>
            </select>
          </label>
        </div>
      </section>

      <section class="p-4 sm:p-5">
        <div class="mb-4">
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            执行安排
          </h2>
          <p class="app-text-muted mt-1 text-xs">
            从现有工作组和成员中选择任务承接关系。
          </p>
        </div>

        <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              工作组 <span class="text-red-500">*</span>
            </span>
            <select
              v-model="form.groupName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                value=""
                disabled
              >
                请选择工作组
              </option>
              <option
                v-for="group in store.workGroups"
                :key="group.id"
                :value="group.name"
              >
                {{ group.name }} · {{ group.organization }}
              </option>
            </select>
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              执行人 <span class="text-red-500">*</span>
            </span>
            <select
              v-model="form.assigneeName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                value=""
                disabled
              >
                请选择执行人
              </option>
              <option
                v-for="member in store.assignableUsers"
                :key="member.id"
                :value="member.name"
              >
                {{ member.name }} · {{ member.postName }}
              </option>
            </select>
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              负责人 <span class="text-red-500">*</span>
            </span>
            <select
              v-model="form.reviewerName"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
              <option
                value=""
                disabled
              >
                请选择负责人
              </option>
              <option
                v-for="name in reviewerOptions"
                :key="name"
                :value="name"
              >
                {{ name }}
              </option>
            </select>
          </label>

          <label class="space-y-1.5">
            <span class="text-xs font-medium text-[color:var(--text-primary)]">
              任务截止时间 <span class="text-red-500">*</span>
            </span>
            <input
              v-model="form.deadline"
              type="datetime-local"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
              required
            >
          </label>
        </div>
      </section>

      <div class="flex flex-col-reverse items-stretch justify-between gap-3 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-4 py-3 sm:flex-row sm:items-center sm:px-5">
        <p
          v-if="submitError"
          class="text-sm text-red-600 dark:text-red-300"
          role="alert"
        >
          {{ submitError }}
        </p>
        <p
          v-else
          class="app-text-muted text-xs"
        >
          带 * 的项目为必填项。
        </p>

        <div class="flex gap-2 sm:shrink-0">
          <button
            type="button"
            class="btn-secondary btn-action inline-flex h-10 flex-1 items-center justify-center gap-2 rounded-lg px-4 text-sm sm:flex-none"
            :disabled="submitting"
            @click="resetForm"
          >
            <RotateCcw class="h-4 w-4" />
            重置
          </button>
          <button
            type="submit"
            class="btn-primary btn-action h-10 flex-[1.3] rounded-lg px-6 text-sm font-medium sm:flex-none"
            :disabled="submitting || !canSubmit"
          >
            {{ submitting ? '发布中…' : '发布任务' }}
          </button>
        </div>
      </div>
    </form>
  </div>
</template>
