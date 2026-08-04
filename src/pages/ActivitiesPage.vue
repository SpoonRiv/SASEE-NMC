<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { Pencil, Plus, RotateCcw, Search, X } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { Activity } from '@/types/domain'

const store = useAppStore()
const keyword = ref('')
const statusFilter = ref('')
const showEditor = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const formError = ref('')
const form = reactive({
  title: '',
  organization: '本科学生会',
  columnName: '',
  status: '待发布',
  plannedPublishTime: '',
  actualPublishTime: '',
  ownerName: '',
  summary: '',
})
const canManageActivities = computed(() => store.roleCapabilities.canManageActivities)
const isMinister = computed(() => store.currentUser?.role === 'MINISTER')
const ownerOptions = computed(() => store.users.filter((user) =>
  (user.role === 'COUNSELOR' || user.role === 'MINISTER') &&
  (user.role === 'COUNSELOR' || user.organization === form.organization),
))

const filteredActivities = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()
  return store.visibleActivities.filter((activity) => {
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
  [...new Set(store.visibleActivities.map((activity) => activity.status))],
)

function displayStatus(status: string) {
  if (status === '已归档') {
    return '已完成'
  }
  if (status === '推进中') {
    return '进行中'
  }
  return status
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
}

function dateOnly(value?: string) {
  return value?.slice(0, 10) ?? ''
}

function openEditor(activity?: Activity) {
  editingId.value = activity?.id ?? null
  form.title = activity?.title ?? ''
  form.organization = activity?.organization ?? (isMinister.value
    ? store.currentUser?.organization
    : store.organizationSummaries[0]?.name) ?? '本科学生会'
  if (isMinister.value && store.currentUser) form.organization = store.currentUser.organization
  form.columnName = activity?.columnName ?? ''
  form.status = activity?.status ?? '待发布'
  form.plannedPublishTime = dateOnly(activity?.plannedPublishTime)
  form.actualPublishTime = dateOnly(activity?.actualPublishTime)
  form.ownerName = activity?.ownerName ?? store.currentUser?.name ?? ''
  form.summary = activity?.summary ?? ''
  formError.value = ''
  showEditor.value = true
}

function closeEditor() {
  if (!saving.value) showEditor.value = false
}

async function saveActivity() {
  if (!form.title.trim() || !form.columnName.trim() || !form.plannedPublishTime || !form.ownerName.trim() || !form.summary.trim()) {
    formError.value = '请完整填写活动名称、栏目、计划发布日期、负责人和活动说明。'
    return
  }
  saving.value = true
  formError.value = ''
  try {
    await store.saveActivity({
      title: form.title.trim(),
      organization: form.organization.trim(),
      columnName: form.columnName.trim(),
      status: form.status,
      plannedPublishTime: form.plannedPublishTime,
      actualPublishTime: form.actualPublishTime || undefined,
      ownerName: form.ownerName.trim(),
      summary: form.summary.trim(),
    }, editingId.value ?? undefined)
    showEditor.value = false
  } catch (error) {
    formError.value = error instanceof Error ? error.message : '保存失败，请稍后重试。'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="活动管理" />

    <section class="app-panel overflow-hidden">
      <div class="border-b border-[color:var(--border-soft)] p-3">
        <div class="grid gap-2 md:grid-cols-2 xl:grid-cols-[minmax(260px,1fr)_180px_auto_auto]">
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
          <div class="flex min-w-0 items-center justify-between gap-2 xl:justify-end">
            <span class="app-tag shrink-0 rounded-md px-2.5 py-1.5 text-xs">共 {{ store.visibleActivities.length }} 个活动</span>
            <button
              v-if="canManageActivities"
              type="button"
              class="btn-primary inline-flex h-9 shrink-0 items-center gap-2 rounded-md px-3 text-sm"
              @click="openEditor()"
            >
              <Plus class="h-4 w-4" />新建活动
            </button>
          </div>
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
                计划发布日期
              </th>
              <th class="w-[156px]">
                实际发布日期
              </th>
              <th class="w-[116px]">
                状态
              </th>
              <th
                v-if="canManageActivities"
                class="w-[64px] text-center"
              >
                操作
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
                {{ dateOnly(activity.plannedPublishTime) }}
              </td>
              <td class="whitespace-nowrap">
                {{ dateOnly(activity.actualPublishTime) || '—' }}
              </td>
              <td><StatusChip :label="displayStatus(activity.status)" /></td>
              <td
                v-if="canManageActivities"
                class="text-center"
              >
                <button
                  type="button"
                  class="btn-secondary inline-flex h-8 w-8 items-center justify-center rounded-md"
                  title="编辑活动"
                  :aria-label="`编辑活动：${activity.title}`"
                  @click="openEditor(activity)"
                >
                  <Pencil class="h-4 w-4" />
                </button>
              </td>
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
                {{ dateOnly(activity.plannedPublishTime) }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                实际发布
              </dt><dd class="mt-0.5">
                {{ dateOnly(activity.actualPublishTime) || '—' }}
              </dd>
            </div>
          </dl>
          <button
            v-if="canManageActivities"
            type="button"
            class="btn-secondary mt-3 ml-auto flex h-9 w-9 items-center justify-center rounded-md"
            title="编辑活动"
            :aria-label="`编辑活动：${activity.title}`"
            @click="openEditor(activity)"
          >
            <Pencil class="h-4 w-4" />
          </button>
        </article>
      </div>

      <div
        v-if="!filteredActivities.length"
        class="px-4 py-12 text-center text-sm text-[color:var(--text-secondary)]"
      >
        没有匹配的活动。
      </div>
    </section>

    <div
      v-if="showEditor"
      class="fixed inset-0 z-[70] flex items-end justify-center bg-slate-950/45 sm:items-center sm:p-4"
      @click.self="closeEditor"
    >
      <form
        class="app-panel max-h-[92vh] w-full max-w-2xl overflow-y-auto rounded-t-xl sm:rounded-xl"
        @submit.prevent="saveActivity"
      >
        <header class="flex items-start justify-between gap-3 border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2 class="text-base font-semibold">
              {{ editingId ? '编辑活动' : '新建活动' }}
            </h2><p class="app-text-muted mt-1 text-xs">
              辅导员主要负责；主席或部长可在突发情况下维护。
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary h-8 w-8 rounded-md"
            aria-label="关闭"
            @click="closeEditor"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <div class="grid gap-4 p-5 sm:grid-cols-2">
          <label class="space-y-1.5 sm:col-span-2"><span class="text-xs font-medium">活动名称 *</span><input
            v-model="form.title"
            class="app-input h-10 w-full px-3 text-sm"
            maxlength="100"
          ></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">所属组织 *</span><input
            v-model="form.organization"
            class="app-input h-10 w-full px-3 text-sm"
            :readonly="isMinister"
          ><span
            v-if="isMinister"
            class="app-text-soft block text-[11px]"
          >主席和部长只能维护本组织活动</span></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">栏目 *</span><input
            v-model="form.columnName"
            class="app-input h-10 w-full px-3 text-sm"
          ></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">计划发布日期 *</span><input
            v-model="form.plannedPublishTime"
            type="date"
            class="app-input h-10 w-full px-3 text-sm"
          ></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">实际发布日期</span><input
            v-model="form.actualPublishTime"
            type="date"
            class="app-input h-10 w-full px-3 text-sm"
          ></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">负责人 *</span><select
            v-model="form.ownerName"
            class="app-input h-10 w-full px-3 text-sm"
          ><option
            value=""
            disabled
          >请选择真实成员</option><option
            v-for="owner in ownerOptions"
            :key="owner.id"
            :value="owner.name"
          >{{ owner.name }} · {{ owner.postName }}</option></select></label>
          <label class="space-y-1.5"><span class="text-xs font-medium">状态 *</span><select
            v-model="form.status"
            class="app-input h-10 w-full px-3 text-sm"
          ><option value="待发布">待发布</option><option value="推进中">推进中</option><option value="已归档">已完成</option></select></label>
          <label class="space-y-1.5 sm:col-span-2"><span class="text-xs font-medium">活动说明 *</span><textarea
            v-model="form.summary"
            class="app-input min-h-24 w-full resize-y px-3 py-2.5 text-sm"
            maxlength="1000"
          /></label>
          <p
            v-if="formError"
            class="rounded-md bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200 sm:col-span-2"
            role="alert"
          >
            {{ formError }}
          </p>
        </div>
        <footer class="flex justify-end gap-2 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3">
          <button
            type="button"
            class="btn-secondary h-9 rounded-md px-4 text-sm"
            :disabled="saving"
            @click="closeEditor"
          >
            取消
          </button><button
            type="submit"
            class="btn-primary h-9 rounded-md px-5 text-sm"
            :disabled="saving"
          >
            {{ saving ? '保存中…' : '保存活动' }}
          </button>
        </footer>
      </form>
    </div>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          活动到任务的协同流程
        </h2>
      </header>
      <ol class="grid sm:grid-cols-2 lg:grid-cols-4">
        <li
          v-for="(item, index) in ['确定活动主题与排期', '发布任务并选择工作组', '执行人按分工推进任务', '填报工时并整理归档']"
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
