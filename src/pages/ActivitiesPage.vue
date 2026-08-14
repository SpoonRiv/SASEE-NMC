<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { Pencil, Plus, RotateCcw, Search, Send, X } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { Activity } from '@/types/domain'
import { useRouter } from 'vue-router'

const store = useAppStore()
const router = useRouter()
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
  publishDate: '',
  ownerName: '',
  summary: '',
})
const canManageActivities = computed(() => store.roleCapabilities.canManageActivities)
const isMinister = computed(() => store.currentUser?.role === 'MINISTER')
const isCounselor = computed(() => store.currentUser?.role === 'COUNSELOR')
const receivingOrganization = computed(() =>
  store.workGroups.find((group) => group.organization !== store.currentUser?.organization)?.organization
    ?? store.workGroups[0]?.organization
    ?? store.currentUser?.organization
    ?? '本科学生会',
)
const ownerOptions = computed(() => store.users.filter((user) => user.role === 'COUNSELOR'))

const requestStatuses = ['待处理', '待补充', '已受理', '已转任务', '已完成'] as const
const channelOptions = ['推送', '新闻', '视频', '平面'] as const

const filteredActivities = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLocaleLowerCase()
  return store.visibleActivities.filter((activity) => {
    const matchesKeyword =
      !normalizedKeyword ||
      [
        activity.title,
        activity.columnName,
        activity.ownerName,
        activity.summary,
      ].some((value) => value.toLocaleLowerCase().includes(normalizedKeyword))
    const matchesStatus = !statusFilter.value || displayStatus(activity.status) === statusFilter.value
    return matchesKeyword && matchesStatus
  })
})

const statusOptions = computed(() => [...new Set([
  ...store.visibleActivities.map((activity) => displayStatus(activity.status)),
  ...requestStatuses,
])])

function displayStatus(status: string) {
  if (status === '已归档') {
    return '已完成'
  }
  if (status === '推进中') {
    return '已转任务'
  }
  if (status === '待发布' || status === '筹备中') {
    return '待处理'
  }
  return status
}

function canEditRequest(activity: Activity) {
  return isCounselor.value && activity.createdById === store.currentUser?.id
}

function canPlanActivity(activity: Activity) {
  return isMinister.value && ['待处理', '已受理', '待补充'].includes(activity.status)
}

function goPlan(activity: Activity) {
  router.push({ name: 'plan', query: { activityId: String(activity.id) } })
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
}

function dateOnly(value?: string) {
  return value?.slice(0, 10) ?? ''
}

function selectedChannels() {
  return channelOptions.filter((channel) => form.columnName.split(/[、,，/]/).map((item) => item.trim()).includes(channel))
}

function toggleChannel(channel: typeof channelOptions[number]) {
  const channels = selectedChannels()
  form.columnName = channels.includes(channel)
    ? channels.filter((item) => item !== channel).join('、')
    : [...channels, channel].join('、')
}

function openEditor(activity?: Activity) {
  if (activity && !canEditRequest(activity)) return
  editingId.value = activity?.id ?? null
  form.title = activity?.title ?? ''
  form.organization = activity?.organization ?? (isMinister.value
    ? store.currentUser?.organization
    : receivingOrganization.value) ?? '本科学生会'
  form.columnName = activity?.columnName ?? ''
  form.status = activity ? displayStatus(activity.status) : '待处理'
  form.publishDate = dateOnly(activity?.publishDate)
  const owner = activity?.ownerUserId
    ? store.users.find((user) => user.id === activity.ownerUserId)
    : undefined
  form.ownerName = owner?.name ?? store.currentUser?.name ?? ''
  form.summary = activity?.summary ?? ''
  formError.value = ''
  showEditor.value = true
}

function closeEditor() {
  if (!saving.value) showEditor.value = false
}

async function saveActivity() {
  if (!form.title.trim() || !form.columnName.trim() || !form.publishDate || !form.ownerName.trim() || !form.summary.trim()) {
    formError.value = '请完整填写需求主题、宣传形式、期望发布日期、需求方和需求说明。'
    return
  }
  saving.value = true
  formError.value = ''
  try {
    await store.saveActivity({
      title: form.title.trim(),
      organization: form.organization.trim(),
      columnName: form.columnName.trim(),
      publishDate: form.publishDate,
      status: isCounselor.value ? '待处理' : form.status,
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
    <PageHeader title="宣传需求" />

    <section class="app-panel flex min-h-[calc(100vh-8.5rem)] flex-col overflow-hidden">
      <div class="border-b border-[color:var(--border-soft)] p-3">
        <div class="grid gap-2 md:grid-cols-[minmax(260px,1fr)_180px_auto]">
          <label class="relative">
            <span class="sr-only">搜索宣传需求</span>
            <Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" />
            <input
              v-model="keyword"
              type="search"
              class="app-input h-9 w-full pr-3 pl-9 text-sm"
              placeholder="搜索需求主题、宣传形式或需求方"
            >
          </label>
          <select
            v-model="statusFilter"
            class="app-input h-9 px-3 text-sm"
            aria-label="筛选需求状态"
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
          <div class="flex min-w-0 items-center justify-end gap-2">
            <button
              type="button"
              class="btn-secondary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
              :disabled="!keyword && !statusFilter"
              @click="resetFilters"
            >
              <RotateCcw class="h-4 w-4" />
              重置
            </button>
            <button
              v-if="canManageActivities"
              type="button"
              class="btn-primary inline-flex h-9 shrink-0 items-center gap-2 rounded-md px-3 text-sm"
              @click="openEditor()"
            >
              <Plus class="h-4 w-4" />提交需求
            </button>
          </div>
        </div>
        <div class="mt-2 flex items-center justify-between gap-3 px-1">
          <p class="app-text-muted text-xs">
            显示 {{ filteredActivities.length }} / {{ store.visibleActivities.length }} 条需求
          </p>
          <p class="app-text-soft hidden text-xs sm:block">
            辅导员提交需求，主席部长制定宣传计划
          </p>
        </div>
      </div>

      <div class="hidden flex-1 overflow-auto md:block">
        <table class="app-table min-w-[980px] text-sm">
          <thead>
            <tr>
              <th>需求主题</th>
              <th class="w-[150px]">
                宣传形式
              </th>
              <th class="w-[100px]">
                需求方
              </th>
              <th class="w-[156px]">
                期望发布日期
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
              <td>新闻媒体中心</td>
              <td class="whitespace-nowrap">
                {{ dateOnly(activity.publishDate) }}
              </td>
              <td><StatusChip :label="displayStatus(activity.status)" /></td>
              <td
                v-if="canManageActivities"
                class="text-center"
              >
                <div class="inline-flex items-center gap-1">
                  <button
                    v-if="canPlanActivity(activity)"
                    type="button"
                    class="btn-primary inline-flex h-8 w-8 items-center justify-center rounded-md"
                    title="制定计划"
                    :aria-label="`制定计划：${activity.title}`"
                    @click="goPlan(activity)"
                  >
                    <Send class="h-4 w-4" />
                  </button>
                  <button
                    v-if="canEditRequest(activity)"
                    type="button"
                    class="btn-secondary inline-flex h-8 w-8 items-center justify-center rounded-md"
                    title="编辑宣传需求"
                    :aria-label="`编辑宣传需求：${activity.title}`"
                    @click="openEditor(activity)"
                  >
                    <Pencil class="h-4 w-4" />
                  </button>
                </div>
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
                期望发布
              </dt><dd class="mt-0.5">
                {{ dateOnly(activity.publishDate) }}
              </dd>
            </div>
            <div>
              <dt class="app-text-soft">
                需求方
              </dt><dd class="mt-0.5">
                新闻媒体中心
              </dd>
            </div>
          </dl>
          <div class="mt-3 ml-auto flex gap-2">
            <button
              v-if="canPlanActivity(activity)"
              type="button"
              class="btn-primary inline-flex h-9 items-center gap-1.5 rounded-md px-3 text-sm"
              @click="goPlan(activity)"
            >
              <Send class="h-4 w-4" />制定计划
            </button>
            <button
              v-if="canEditRequest(activity)"
              type="button"
              class="btn-secondary inline-flex h-9 w-9 items-center justify-center rounded-md"
              title="编辑宣传需求"
              :aria-label="`编辑宣传需求：${activity.title}`"
              @click="openEditor(activity)"
            >
              <Pencil class="h-4 w-4" />
            </button>
          </div>
        </article>
      </div>

      <div
        v-if="!filteredActivities.length"
        class="px-4 py-12 text-center text-sm text-[color:var(--text-secondary)]"
      >
        没有匹配的宣传需求。
      </div>
      <p class="app-text-muted mt-auto border-t border-[color:var(--border-soft)] px-4 py-2.5 text-xs leading-5">
        说明：辅导员提交宣传需求，主席部长据此制定宣传计划；计划制定后需求将自动从列表移除。
      </p>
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
              {{ editingId ? '编辑宣传需求' : '提交宣传需求' }}
            </h2><p class="app-text-muted mt-1 text-xs">
              {{ isCounselor
                ? '只需说明宣传目标和交付期待，无需选择内部工作组或执行人。'
                : '在这里维护需求信息；受理后前往任务编排拆分工作组任务。' }}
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
          <label class="space-y-1.5 sm:col-span-2"><span class="text-xs font-medium">需求主题 *</span><input
            v-model="form.title"
            class="app-input h-10 w-full px-3 text-sm"
            maxlength="100"
            placeholder="例如：学院品牌活动专题宣传"
          ></label>
          <fieldset class="space-y-1.5 sm:col-span-2">
            <legend class="text-xs font-medium">
              宣传形式 / 渠道 *
            </legend>
            <div class="grid grid-cols-2 gap-2 sm:grid-cols-4">
              <label
                v-for="channel in channelOptions"
                :key="channel"
                class="flex h-10 cursor-pointer items-center gap-2 rounded-md border px-3 text-sm transition"
                :class="selectedChannels().includes(channel)
                  ? 'border-[color:var(--accent)] bg-[color:var(--accent-soft)] text-[color:var(--accent)]'
                  : 'border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] text-[color:var(--text-secondary)]'"
              >
                <input
                  type="checkbox"
                  :checked="selectedChannels().includes(channel)"
                  class="size-4 accent-[color:var(--accent)]"
                  @change="toggleChannel(channel)"
                >
                <span>{{ channel }}</span>
              </label>
            </div>
          </fieldset>
          <label class="space-y-1.5"><span class="text-xs font-medium">发布日期 *</span><input
            v-model="form.publishDate"
            type="date"
            class="app-input h-10 w-full px-3 text-sm"
          ><span class="app-text-soft block text-[11px]">发布前为预计日期；任务完结后由整理归档角色改为实际发布日期</span></label>
          <label
            v-if="isMinister"
            class="space-y-1.5"
          ><span class="text-xs font-medium">需求方 / 联系人 *</span><select
            v-model="form.ownerName"
            class="app-input h-10 w-full px-3 text-sm"
          ><option
            value=""
            disabled
          >请选择需求方</option><option
            v-for="owner in ownerOptions"
            :key="owner.id"
            :value="owner.name"
          >{{ owner.name }} · {{ owner.postName }}</option></select></label>
          <div
            v-else
            class="space-y-1.5"
          >
            <span class="text-xs font-medium">需求方</span>
            <div class="flex h-10 items-center text-sm">
              {{ form.ownerName }}
            </div>
          </div>
          <label
            v-if="isMinister"
            class="space-y-1.5"
          ><span class="text-xs font-medium">需求状态 *</span><select
            v-model="form.status"
            class="app-input h-10 w-full px-3 text-sm"
          ><option
            v-for="status in requestStatuses"
            :key="status"
            :value="status"
          >{{ status }}</option></select></label>
          <div
            v-else
            class="space-y-1.5"
          >
            <span class="text-xs font-medium">需求状态</span>
            <div class="flex h-10 items-center">
              <StatusChip :label="form.status" />
            </div>
          </div>
          <label class="space-y-1.5 sm:col-span-2"><span class="text-xs font-medium">需求说明 *</span><textarea
            v-model="form.summary"
            class="app-input min-h-24 w-full resize-y px-3 py-2.5 text-sm"
            maxlength="1000"
            placeholder="请写清宣传背景、目标受众、必要素材、交付要求和联系方式"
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
            {{ saving ? '保存中…' : editingId ? '保存需求' : '提交需求' }}
          </button>
        </footer>
      </form>
    </div>
  </div>
</template>
