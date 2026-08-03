<script setup lang="ts">
import { Search, ShieldCheck, X } from '@lucide/vue'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { MenuPermissionCode, User } from '@/types/domain'

const store = useAppStore()

const keyword = ref('')
const roleFilter = ref<'' | User['role']>('')
const organizationFilter = ref('')
const showPermissionDialog = ref(false)
const selectedUser = ref<User | null>(null)
const permissionDraft = ref<MenuPermissionCode[]>([])
const permissionError = ref('')
const submitting = ref(false)

const roleOptions: Array<{ value: User['role']; label: string }> = [
  { value: 'COUNSELOR', label: '辅导员' },
  { value: 'MINISTER', label: '主席 / 部长' },
  { value: 'LEADER', label: '组长' },
  { value: 'CORE_MEMBER', label: '骨干' },
]

const canConfigurePermissions = computed(() => store.currentUser?.role === 'COUNSELOR')
const organizationOptions = computed(() =>
  [...new Set(store.users.map((user) => user.organization).filter(Boolean))].sort((left, right) =>
    left.localeCompare(right, 'zh-CN'),
  ),
)
const calendarPermissionCode = computed<MenuPermissionCode | null>(
  () =>
    store.menuPermissionOptions.find((option) => option.label === '宣传日历')?.code ?? null,
)
const filteredUsers = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()

  return store.users.filter((user) => {
    if (roleFilter.value && user.role !== roleFilter.value) {
      return false
    }
    if (organizationFilter.value && user.organization !== organizationFilter.value) {
      return false
    }
    if (!query) {
      return true
    }

    const searchableText = [
      user.name,
      user.studentNo,
      user.loginName,
      user.postName,
      user.organization,
      ...store.getJoinedGroups(user),
    ]
      .join(' ')
      .toLocaleLowerCase()

    return searchableText.includes(query)
  })
})
const activeFilterCount = computed(
  () => Number(Boolean(keyword.value.trim())) + Number(Boolean(roleFilter.value)) + Number(Boolean(organizationFilter.value)),
)
const studentCount = computed(() => store.users.filter((user) => user.role !== 'COUNSELOR').length)

function roleText(role: User['role']) {
  return roleOptions.find((option) => option.value === role)?.label ?? '成员'
}

function groupRelationText(user: User) {
  if (user.role === 'COUNSELOR' || user.role === 'MINISTER') {
    return '组织级岗位'
  }
  return store.getJoinedGroups(user).join('、') || '未加入工作组'
}

function effectivePermissionCodes(user: User) {
  const codes = [...(user.menuPermissions ?? [])]
  const requiredCode = calendarPermissionCode.value

  if (requiredCode && !codes.includes(requiredCode)) {
    codes.unshift(requiredCode)
  }
  return codes
}

function permissionLabels(user: User) {
  const codes = new Set(effectivePermissionCodes(user))
  return store.menuPermissionOptions
    .filter((option) => codes.has(option.code))
    .map((option) => option.label)
}

function pendingTaskCount(user: User) {
  return store.getUserPendingTasks(user).length
}

function canEditUser(user: User) {
  return canConfigurePermissions.value && user.role !== 'COUNSELOR'
}

function actionLabel(user: User) {
  if (user.role === 'COUNSELOR') {
    return '不可配置'
  }
  return canConfigurePermissions.value ? '配置权限' : '只读'
}

function actionHelp(user: User) {
  if (user.role === 'COUNSELOR') {
    return '辅导员账号不能在此修改'
  }
  return canConfigurePermissions.value ? '配置该学生可见的菜单' : '仅辅导员可以配置菜单权限'
}

function clearFilters() {
  keyword.value = ''
  roleFilter.value = ''
  organizationFilter.value = ''
}

function openPermissionEditor(user: User) {
  if (!canEditUser(user)) {
    return
  }

  selectedUser.value = user
  permissionDraft.value = effectivePermissionCodes(user)
  permissionError.value = ''
  showPermissionDialog.value = true
}

function closePermissionEditor() {
  if (submitting.value) {
    return
  }
  showPermissionDialog.value = false
  selectedUser.value = null
  permissionDraft.value = []
  permissionError.value = ''
}

async function savePermissions() {
  const user = selectedUser.value
  if (!user || !canEditUser(user)) {
    return
  }

  const selectedCodes = new Set(permissionDraft.value)
  if (calendarPermissionCode.value) {
    selectedCodes.add(calendarPermissionCode.value)
  }

  const orderedCodes = store.menuPermissionOptions
    .filter((option) => selectedCodes.has(option.code))
    .map((option) => option.code)

  submitting.value = true
  permissionError.value = ''
  try {
    await store.updateUserMenuPermissions(user.id, orderedCodes)
  } catch (error) {
    permissionError.value = error instanceof Error ? error.message : '保存失败，请稍后重试。'
    return
  } finally {
    submitting.value = false
  }
  closePermissionEditor()
}

watch(showPermissionDialog, (isOpen) => {
  document.body.style.overflow = isOpen ? 'hidden' : ''
})

onBeforeUnmount(() => {
  document.body.style.overflow = ''
})
</script>

<template>
  <div>
    <PageHeader
      eyebrow="人员与访问控制"
      title="组织权限"
      subtitle="统一查看成员归属和菜单权限；学生权限由辅导员集中维护。"
    />

    <section class="app-panel overflow-hidden rounded-xl">
      <div class="border-b border-[color:var(--border-soft)] p-4 sm:p-5">
        <div class="grid gap-3 xl:grid-cols-[minmax(280px,1fr)_180px_220px_auto] xl:items-end">
          <label class="block">
            <span class="mb-1.5 block text-xs font-medium text-[color:var(--text-secondary)]">
              搜索成员
            </span>
            <span class="relative block">
              <Search
                :size="17"
                class="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-[color:var(--text-tertiary)]"
              />
              <input
                v-model="keyword"
                type="search"
                class="app-input h-10 w-full rounded-lg pl-10 pr-3 text-sm"
                placeholder="姓名、账号、岗位或工作组"
              >
            </span>
          </label>

          <label class="block">
            <span class="mb-1.5 block text-xs font-medium text-[color:var(--text-secondary)]">
              身份
            </span>
            <select
              v-model="roleFilter"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
            >
              <option value="">
                全部身份
              </option>
              <option
                v-for="option in roleOptions"
                :key="option.value"
                :value="option.value"
              >
                {{ option.label }}
              </option>
            </select>
          </label>

          <label class="block">
            <span class="mb-1.5 block text-xs font-medium text-[color:var(--text-secondary)]">
              组织
            </span>
            <select
              v-model="organizationFilter"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
            >
              <option value="">
                全部组织
              </option>
              <option
                v-for="organization in organizationOptions"
                :key="organization"
                :value="organization"
              >
                {{ organization }}
              </option>
            </select>
          </label>

          <div class="flex h-10 items-center justify-between gap-3 xl:justify-end">
            <p class="whitespace-nowrap text-sm text-[color:var(--text-secondary)]">
              共 <strong class="font-semibold text-[color:var(--text-primary)]">{{ store.users.length }}</strong> 人
              <span class="mx-1 text-[color:var(--border-strong)]">·</span>
              学生 {{ studentCount }} 人
            </p>
            <button
              v-if="activeFilterCount"
              type="button"
              class="btn-secondary h-9 whitespace-nowrap rounded-lg px-3 text-xs"
              @click="clearFilters"
            >
              清除筛选
            </button>
          </div>
        </div>

        <div class="mt-3 flex flex-wrap items-center justify-between gap-2 text-xs text-[color:var(--text-secondary)]">
          <span>当前显示 {{ filteredUsers.length }} 人</span>
          <span v-if="canConfigurePermissions">宣传日历为所有学生的固定菜单，不可取消。</span>
          <span v-else>当前为只读视图，权限配置由辅导员维护。</span>
        </div>
      </div>

      <div
        v-if="filteredUsers.length"
        class="hidden lg:block"
      >
        <div class="app-table-wrap rounded-none border-0">
          <table class="app-table min-w-[940px] text-sm">
            <thead>
              <tr>
                <th class="w-[120px]">
                  姓名
                </th>
                <th class="w-[120px]">
                  账号
                </th>
                <th class="w-[150px]">
                  身份 / 岗位
                </th>
                <th class="w-[160px]">
                  组织 / 工作组
                </th>
                <th>菜单权限</th>
                <th class="w-[64px] text-center">
                  待办
                </th>
                <th class="w-[100px] text-right">
                  操作
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="user in filteredUsers"
                :key="user.id"
                class="transition-colors hover:bg-[color:var(--surface-primary)]"
              >
                <td>
                  <div class="flex items-center gap-3">
                    <span class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-[color:var(--accent-soft)] text-sm font-semibold text-[color:var(--accent)]">
                      {{ user.name.slice(-2) }}
                    </span>
                    <div class="min-w-0">
                      <p class="truncate font-medium text-[color:var(--text-primary)]">
                        {{ user.name }}
                      </p>
                      <p class="mt-0.5 text-xs text-[color:var(--text-tertiary)]">
                        ID {{ user.id }}
                      </p>
                    </div>
                  </div>
                </td>
                <td>
                  <p class="font-medium text-[color:var(--text-primary)]">
                    {{ user.studentNo }}
                  </p>
                  <p
                    v-if="user.loginName !== user.studentNo"
                    class="mt-1 text-xs text-[color:var(--text-tertiary)]"
                  >
                    登录名 {{ user.loginName }}
                  </p>
                </td>
                <td>
                  <span class="inline-flex rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
                    {{ roleText(user.role) }}
                  </span>
                  <p class="mt-1.5 leading-5 text-[color:var(--text-secondary)]">
                    {{ user.postName }}
                  </p>
                </td>
                <td>
                  <p class="font-medium text-[color:var(--text-primary)]">
                    {{ user.organization }}
                  </p>
                  <p class="mt-1 text-xs leading-5 text-[color:var(--text-secondary)]">
                    {{ groupRelationText(user) }}
                  </p>
                </td>
                <td>
                  <div
                    v-if="permissionLabels(user).length"
                    class="flex max-w-[360px] flex-wrap gap-1.5"
                  >
                    <span
                      v-for="label in permissionLabels(user).slice(0, 3)"
                      :key="label"
                      class="rounded-md border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] px-2 py-1 text-xs text-[color:var(--text-secondary)]"
                    >
                      {{ label }}
                    </span>
                    <span
                      v-if="permissionLabels(user).length > 3"
                      class="rounded-md px-1.5 py-1 text-xs text-[color:var(--text-tertiary)]"
                    >
                      +{{ permissionLabels(user).length - 3 }}
                    </span>
                  </div>
                  <span
                    v-else
                    class="text-xs text-[color:var(--text-tertiary)]"
                  >
                    未配置
                  </span>
                </td>
                <td class="text-center">
                  <span class="inline-flex min-w-8 items-center justify-center rounded-md bg-[color:var(--surface-primary)] px-2 py-1 font-medium text-[color:var(--text-primary)]">
                    {{ pendingTaskCount(user) }}
                  </span>
                </td>
                <td class="text-right">
                  <button
                    type="button"
                    class="btn-secondary h-9 rounded-lg px-3 text-xs transition disabled:cursor-not-allowed disabled:opacity-50"
                    :disabled="!canEditUser(user)"
                    :title="actionHelp(user)"
                    @click="openPermissionEditor(user)"
                  >
                    {{ actionLabel(user) }}
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <div
        v-if="filteredUsers.length"
        class="grid gap-3 p-3 lg:hidden"
      >
        <article
          v-for="user in filteredUsers"
          :key="user.id"
          class="rounded-xl border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-4"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="flex min-w-0 items-center gap-3">
              <span class="flex size-10 shrink-0 items-center justify-center rounded-lg bg-[color:var(--accent-soft)] text-sm font-semibold text-[color:var(--accent)]">
                {{ user.name.slice(-2) }}
              </span>
              <div class="min-w-0">
                <h2 class="truncate font-medium text-[color:var(--text-primary)]">
                  {{ user.name }}
                </h2>
                <p class="mt-0.5 text-xs text-[color:var(--text-secondary)]">
                  {{ user.studentNo }}
                </p>
              </div>
            </div>
            <span class="rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
              {{ roleText(user.role) }}
            </span>
          </div>

          <dl class="mt-4 grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                身份岗位
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ user.postName }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                当前待办
              </dt>
              <dd class="mt-1 font-medium text-[color:var(--text-primary)]">
                {{ pendingTaskCount(user) }} 项
              </dd>
            </div>
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                所属组织
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ user.organization }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                工作组
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ groupRelationText(user) }}
              </dd>
            </div>
          </dl>

          <div class="mt-4 border-t border-[color:var(--border-soft)] pt-3">
            <p class="text-xs text-[color:var(--text-tertiary)]">
              菜单权限
            </p>
            <div
              v-if="permissionLabels(user).length"
              class="mt-2 flex flex-wrap gap-1.5"
            >
              <span
                v-for="label in permissionLabels(user)"
                :key="label"
                class="rounded-md border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] px-2 py-1 text-xs text-[color:var(--text-secondary)]"
              >
                {{ label }}
              </span>
            </div>
            <p
              v-else
              class="mt-2 text-xs text-[color:var(--text-tertiary)]"
            >
              未配置
            </p>
          </div>

          <button
            type="button"
            class="btn-secondary mt-4 h-10 w-full rounded-lg text-sm transition disabled:cursor-not-allowed disabled:opacity-50"
            :disabled="!canEditUser(user)"
            :title="actionHelp(user)"
            @click="openPermissionEditor(user)"
          >
            {{ actionLabel(user) }}
          </button>
        </article>
      </div>

      <div
        v-if="!filteredUsers.length"
        class="px-5 py-16 text-center"
      >
        <Search
          :size="28"
          class="mx-auto text-[color:var(--text-tertiary)]"
        />
        <p class="mt-3 text-sm font-medium text-[color:var(--text-primary)]">
          没有符合条件的成员
        </p>
        <p class="mt-1 text-xs text-[color:var(--text-secondary)]">
          请调整关键词或筛选条件后重试。
        </p>
        <button
          type="button"
          class="btn-secondary mt-4 h-9 rounded-lg px-4 text-xs"
          @click="clearFilters"
        >
          清除筛选
        </button>
      </div>
    </section>

    <Teleport to="body">
      <div
        v-if="showPermissionDialog && selectedUser"
        class="fixed inset-0 z-[80] flex items-center justify-center bg-slate-950/40 p-4 backdrop-blur-[2px]"
        @click.self="closePermissionEditor"
      >
        <section
          role="dialog"
          aria-modal="true"
          aria-labelledby="permission-dialog-title"
          class="app-panel flex max-h-[min(720px,calc(100vh-32px))] w-full max-w-2xl flex-col overflow-hidden rounded-2xl"
        >
          <header class="flex items-start justify-between gap-4 border-b border-[color:var(--border-soft)] px-5 py-4">
            <div class="min-w-0">
              <div class="flex items-center gap-2">
                <ShieldCheck
                  :size="19"
                  class="shrink-0 text-[color:var(--accent)]"
                />
                <h2
                  id="permission-dialog-title"
                  class="truncate text-base font-semibold text-[color:var(--text-primary)]"
                >
                  配置菜单权限
                </h2>
              </div>
              <p class="mt-1.5 text-sm text-[color:var(--text-secondary)]">
                {{ selectedUser.name }} · {{ selectedUser.studentNo }} · {{ selectedUser.postName }}
              </p>
            </div>
            <button
              type="button"
              class="btn-secondary flex size-9 shrink-0 items-center justify-center rounded-lg"
              aria-label="关闭权限配置"
              :disabled="submitting"
              @click="closePermissionEditor"
            >
              <X :size="17" />
            </button>
          </header>

          <form
            class="flex min-h-0 flex-1 flex-col"
            @submit.prevent="savePermissions"
          >
            <div class="min-h-0 flex-1 overflow-y-auto px-5 py-4">
              <div class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--accent-soft)] px-3.5 py-3 text-xs leading-5 text-[color:var(--text-secondary)]">
                勾选后，该成员登录时会看到对应菜单。宣传日历是全员共享只读页面，始终保留。
              </div>

              <fieldset class="mt-4">
                <legend class="text-sm font-medium text-[color:var(--text-primary)]">
                  可见菜单
                </legend>
                <div class="mt-3 grid gap-2 sm:grid-cols-2">
                  <label
                    v-for="option in store.menuPermissionOptions"
                    :key="option.code"
                    class="flex cursor-pointer gap-3 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3 transition hover:border-[color:var(--border-strong)]"
                    :class="{ 'cursor-not-allowed opacity-75': option.code === calendarPermissionCode }"
                  >
                    <input
                      v-model="permissionDraft"
                      type="checkbox"
                      :value="option.code"
                      :disabled="option.code === calendarPermissionCode"
                      class="mt-0.5 size-4 shrink-0 accent-[color:var(--accent)]"
                    >
                    <span class="min-w-0">
                      <span class="flex flex-wrap items-center gap-2 text-sm font-medium text-[color:var(--text-primary)]">
                        {{ option.label }}
                        <span
                          v-if="option.code === calendarPermissionCode"
                          class="rounded bg-[color:var(--surface-primary)] px-1.5 py-0.5 text-[10px] font-normal text-[color:var(--accent)]"
                        >
                          必选
                        </span>
                      </span>
                      <span class="mt-1 block text-xs leading-5 text-[color:var(--text-secondary)]">
                        {{ option.description }}
                      </span>
                    </span>
                  </label>
                </div>
              </fieldset>

              <p
                v-if="permissionError"
                class="mt-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-sm text-red-700 dark:border-red-900/60 dark:bg-red-950/30 dark:text-red-200"
                role="alert"
              >
                {{ permissionError }}
              </p>
            </div>

            <footer class="flex items-center justify-end gap-2 border-t border-[color:var(--border-soft)] px-5 py-4">
              <button
                type="button"
                class="btn-secondary h-10 rounded-lg px-4 text-sm"
                :disabled="submitting"
                @click="closePermissionEditor"
              >
                取消
              </button>
              <button
                type="submit"
                class="btn-primary h-10 min-w-[104px] rounded-lg px-4 text-sm disabled:cursor-not-allowed disabled:opacity-60"
                :disabled="submitting"
              >
                {{ submitting ? '保存中…' : '保存权限' }}
              </button>
            </footer>
          </form>
        </section>
      </div>
    </Teleport>
  </div>
</template>
