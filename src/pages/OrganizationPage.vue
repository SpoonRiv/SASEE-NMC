<script setup lang="ts">
import {
  Building2,
  CheckCircle2,
  ChevronRight,
  Download,
  FileSpreadsheet,
  Search,
  Upload,
  UsersRound,
  X,
} from '@lucide/vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { MenuPermissionCode, PersonnelImportResult, User, UserRole } from '@/types/domain'

const store = useAppStore()

const keyword = ref('')
const roleFilter = ref<'' | UserRole>('')
const workGroupFilter = ref('')
const memberView = ref<'organization' | 'name'>('organization')
const permissionDrafts = ref<Record<UserRole, MenuPermissionCode[]>>({
  COUNSELOR: [],
  MINISTER: [],
  LEADER: [],
  CORE_MEMBER: [],
})
const permissionError = ref('')
const permissionMessage = ref('')
const savingPermissionRole = ref<UserRole | null>(null)
const importFileInput = ref<HTMLInputElement | null>(null)
const importTrigger = ref<HTMLButtonElement | null>(null)
const importConfirmButton = ref<HTMLButtonElement | null>(null)
const importDialog = ref<HTMLElement | null>(null)
const showImportDialog = ref(false)
const selectedImportFile = ref<File | null>(null)
const importError = ref('')
const importValidationError = ref('')
const importing = ref(false)
const importResult = ref<PersonnelImportResult | null>(null)

const MAX_IMPORT_FILE_SIZE = 2 * 1024 * 1024
const ORGANIZATION_ROOT_NAME = '学生工作新闻媒体中心'
const pinyinNameCollator = new Intl.Collator('zh-CN-u-co-pinyin', {
  sensitivity: 'base',
  numeric: true,
})

const roleOptions: Array<{ value: UserRole; label: string }> = [
  { value: 'COUNSELOR', label: '辅导员' },
  { value: 'MINISTER', label: '主席部长' },
  { value: 'LEADER', label: '副部长' },
  { value: 'CORE_MEMBER', label: '成员' },
]
const memberRoleOptions = roleOptions.filter((option) => option.value !== 'COUNSELOR')

const canConfigurePermissions = computed(() => store.currentUser?.role === 'COUNSELOR')
const canImportRoster = computed(() => store.currentUser?.role === 'COUNSELOR')
const workGroupOptions = computed(() =>
  store.workGroups.map((group) => group.name).sort((left, right) => left.localeCompare(right, 'zh-CN')),
)
const calendarPermissionCode = computed<MenuPermissionCode | null>(
  () => store.menuPermissionOptions.find((option) => option.label === '宣传日历')?.code ?? null,
)
const organizationUsers = computed(() => store.users.filter((user) => user.role !== 'COUNSELOR'))
const filteredUsers = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()

  return organizationUsers.value.filter((user) => {
    if (roleFilter.value && user.role !== roleFilter.value) {
      return false
    }
    if (workGroupFilter.value && !store.getJoinedGroups(user).includes(workGroupFilter.value)) {
      return false
    }
    if (!query) {
      return true
    }

    const searchableText = [
      user.name,
      user.studentNo,
      user.loginName,
      user.phone,
      user.identityTag,
      user.postName,
      ...store.getJoinedGroups(user),
    ]
      .filter(Boolean)
      .join(' ')
      .toLocaleLowerCase()

    return searchableText.includes(query)
  })
})
const sortedFilteredUsers = computed(() => sortMembers(filteredUsers.value))
const managementMembers = computed(() =>
  sortMembers(organizationUsers.value.filter((user) => user.role === 'MINISTER')),
)
const workGroupTree = computed(() =>
  workGroupOptions.value.map((groupName) => {
    const members = organizationUsers.value.filter(
      (user) => user.role !== 'MINISTER' && store.getJoinedGroups(user).includes(groupName),
    )
    return {
      name: groupName,
      members: sortMembers(members),
    }
  }),
)
const ungroupedMembers = computed(() =>
  sortMembers(organizationUsers.value.filter(
    (user) => user.role !== 'MINISTER' && !store.getJoinedGroups(user).length,
  )),
)
const activeFilterCount = computed(
  () =>
    Number(Boolean(keyword.value.trim())) +
    Number(Boolean(roleFilter.value)) +
    Number(Boolean(workGroupFilter.value)),
)
const importRoleSummary = computed(() => {
  if (!importResult.value) {
    return ''
  }
  const labels: Record<string, string> = {
    MINISTER: '主席部长',
    LEADER: '副部长',
    CORE_MEMBER: '成员',
  }
  return ['MINISTER', 'LEADER', 'CORE_MEMBER']
    .filter((role) => (importResult.value?.roleCounts[role] ?? 0) > 0)
    .map((role) => `${labels[role]} ${importResult.value?.roleCounts[role] ?? 0} 人`)
    .join('、')
})

function roleText(role: UserRole) {
  return roleOptions.find((option) => option.value === role)?.label ?? '成员'
}

function identityText(user: User) {
  return user.role === 'MINISTER' ? roleText(user.role) : user.identityTag?.trim() || roleText(user.role)
}

function workGroupText(user: User) {
  return store.getJoinedGroups(user).join('、') || '—'
}

function sortMembers(users: User[]) {
  return [...users].sort((left, right) =>
    pinyinNameCollator.compare(left.name, right.name) || left.studentNo.localeCompare(right.studentNo),
  )
}

function memberCountForRole(role: UserRole) {
  return store.users.filter((user) => user.role === role).length
}

function orderedPermissionCodes(role: UserRole, permissionCodes: MenuPermissionCode[]) {
  const codes = new Set<MenuPermissionCode>(permissionCodes)
  codes.add('ORGANIZATION')
  if (calendarPermissionCode.value) {
    codes.add(calendarPermissionCode.value)
  }
  if (role === 'MINISTER') {
    codes.add('PUBLISH_TASK')
  }
  if (role === 'LEADER') {
    codes.add('WORKHOURS')
  }
  return store.menuPermissionOptions
    .filter((option) => codes.has(option.code))
    .map((option) => option.code)
}

function effectivePermissionCodes(role: UserRole) {
  const configured =
    store.rolePermissions.find((item) => item.role === role)?.menuPermissions ?? []
  return orderedPermissionCodes(role, configured)
}

function isRequiredPermission(role: UserRole, code: MenuPermissionCode) {
  return code === 'ORGANIZATION' ||
    code === calendarPermissionCode.value ||
    (role === 'MINISTER' && code === 'PUBLISH_TASK') ||
    (role === 'LEADER' && code === 'WORKHOURS')
}

function canEditRole(role: UserRole) {
  return canConfigurePermissions.value && role !== 'COUNSELOR'
}

function clearPermissionFeedback() {
  permissionError.value = ''
  permissionMessage.value = ''
}

function handlePermissionChange(role: UserRole) {
  clearPermissionFeedback()
  void savePermissions(role)
}

function clearFilters() {
  keyword.value = ''
  roleFilter.value = ''
  workGroupFilter.value = ''
}

function chooseImportFile() {
  if (!canImportRoster.value || importing.value) {
    return
  }
  importValidationError.value = ''
  if (importFileInput.value) {
    importFileInput.value.value = ''
    importFileInput.value.click()
  }
}

function handleImportFileSelected(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) {
    return
  }

  importResult.value = null
  importValidationError.value = ''
  if (!file.name.toLocaleLowerCase().endsWith('.xlsx')) {
    importValidationError.value = '请选择扩展名为 .xlsx 的 Excel 工作簿。'
    return
  }
  if (file.size > MAX_IMPORT_FILE_SIZE) {
    importValidationError.value = '文件不能超过 2 MiB，请精简工作簿后重试。'
    return
  }

  selectedImportFile.value = file
  importError.value = ''
  showImportDialog.value = true
}

function closeImportDialog() {
  if (importing.value) {
    return
  }
  showImportDialog.value = false
  selectedImportFile.value = null
  importError.value = ''
}

function trapImportDialogFocus(event: KeyboardEvent) {
  const dialog = importDialog.value
  if (!dialog) {
    return
  }
  const focusable = [...dialog.querySelectorAll<HTMLElement>(
    'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
  )]
  if (!focusable.length) {
    return
  }
  const first = focusable[0]
  const last = focusable[focusable.length - 1]
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first.focus()
  }
}

async function confirmPersonnelImport() {
  const file = selectedImportFile.value
  if (!file || importing.value || !canImportRoster.value) {
    return
  }

  importing.value = true
  importError.value = ''
  try {
    importResult.value = await store.importPersonnelRoster(file)
    showImportDialog.value = false
    selectedImportFile.value = null
  } catch (error) {
    importError.value = error instanceof Error ? error.message : '导入失败，请稍后重试。'
  } finally {
    importing.value = false
  }
}

async function savePermissions(role: UserRole) {
  if (!canEditRole(role) || savingPermissionRole.value) {
    permissionDrafts.value[role] = effectivePermissionCodes(role)
    return
  }

  const orderedCodes = orderedPermissionCodes(role, permissionDrafts.value[role])
  savingPermissionRole.value = role
  permissionError.value = ''
  permissionMessage.value = ''
  try {
    await store.updateRoleMenuPermissions(role, orderedCodes)
    permissionDrafts.value[role] = effectivePermissionCodes(role)
    permissionMessage.value = `“${roleText(role)}”菜单权限已保存。`
  } catch (error) {
    permissionDrafts.value[role] = effectivePermissionCodes(role)
    permissionError.value = error instanceof Error ? error.message : '保存失败，请稍后重试。'
  } finally {
    savingPermissionRole.value = null
  }
}

watch(
  () => store.rolePermissions.map((item) => `${item.role}:${item.menuPermissions.join(',')}`).join('|'),
  () => {
    for (const option of roleOptions) {
      permissionDrafts.value[option.value] = effectivePermissionCodes(option.value)
    }
  },
  { immediate: true },
)

watch(showImportDialog, (isOpen) => {
  document.body.style.overflow = isOpen ? 'hidden' : ''
})

watch(showImportDialog, async (isOpen) => {
  await nextTick()
  if (isOpen) {
    importConfirmButton.value?.focus()
  } else {
    importTrigger.value?.focus()
  }
})

onBeforeUnmount(() => {
  document.body.style.overflow = ''
})
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="组织成员" />

    <section class="app-panel overflow-hidden">
      <header class="flex flex-col gap-2 border-b border-[color:var(--border-soft)] px-4 py-4 sm:flex-row sm:items-end sm:justify-between sm:px-5">
        <div>
          <h2 class="font-semibold text-[color:var(--text-primary)]">
            身份权限
          </h2>
          <p class="mt-1 text-sm text-[color:var(--text-secondary)]">
            同一身份的所有成员共享一套菜单权限。
          </p>
        </div>
        <p class="text-xs text-[color:var(--text-tertiary)]">
          勾选后即时生效；灰色勾选为系统必选，组织成员与宣传日历全员固定。
        </p>
      </header>

      <div class="overflow-x-auto">
        <table class="w-full min-w-[920px] border-collapse text-sm">
          <caption class="sr-only">
            各身份可见菜单权限矩阵
          </caption>
          <thead class="bg-[color:var(--surface-secondary)] text-xs text-[color:var(--text-secondary)]">
            <tr>
              <th
                scope="col"
                class="sticky left-0 z-20 w-[150px] border-b border-r border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-4 py-3 text-left font-medium"
              >
                身份
              </th>
              <th
                v-for="permission in store.menuPermissionOptions"
                :key="permission.code"
                scope="col"
                class="min-w-[92px] border-b border-[color:var(--border-soft)] px-2 py-3 text-center font-medium"
                :title="permission.description"
              >
                {{ permission.label }}
              </th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[color:var(--border-soft)]">
            <tr
              v-for="roleOption in roleOptions"
              :key="roleOption.value"
              class="bg-[color:var(--surface-primary)]"
            >
              <th
                scope="row"
                class="sticky left-0 z-10 border-r border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] px-4 py-3 text-left"
              >
                <span class="inline-flex rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
                  {{ roleOption.label }}
                </span>
                <span class="ml-2 whitespace-nowrap text-xs font-normal text-[color:var(--text-tertiary)]">
                  {{ memberCountForRole(roleOption.value) }} 人
                </span>
              </th>
              <td
                v-for="permission in store.menuPermissionOptions"
                :key="permission.code"
                class="px-2 py-3 text-center"
              >
                <label
                  class="inline-flex size-9 items-center justify-center rounded-md"
                  :class="isRequiredPermission(roleOption.value, permission.code)
                    ? 'cursor-not-allowed bg-[color:var(--surface-secondary)]'
                    : canEditRole(roleOption.value)
                      ? 'cursor-pointer hover:bg-[color:var(--accent-soft)]'
                      : 'cursor-not-allowed'"
                >
                  <input
                    v-model="permissionDrafts[roleOption.value]"
                    type="checkbox"
                    :value="permission.code"
                    :disabled="!canEditRole(roleOption.value) || isRequiredPermission(roleOption.value, permission.code) || Boolean(savingPermissionRole)"
                    class="size-4 accent-[color:var(--accent)]"
                    @change="handlePermissionChange(roleOption.value)"
                  >
                  <span class="sr-only">
                    {{ roleOption.label }}：{{ permission.label }}{{ isRequiredPermission(roleOption.value, permission.code) ? '，系统必选' : '' }}
                  </span>
                </label>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="permissionError || permissionMessage"
        class="border-t border-[color:var(--border-soft)] px-4 py-3 text-sm sm:px-5"
        :class="permissionError ? 'text-red-700 dark:text-red-200' : 'text-emerald-700 dark:text-emerald-200'"
        :role="permissionError ? 'alert' : 'status'"
      >
        {{ permissionError || permissionMessage }}
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 class="font-semibold text-[color:var(--text-primary)]">
              成员与岗位
            </h2>
            <p class="mt-1 text-sm text-[color:var(--text-secondary)]">
              当前共 {{ organizationUsers.length }} 名成员 · {{ memberView === 'organization' ? '多组成员会在各组内分别展示' : '按姓氏拼音顺序排列' }}
            </p>
          </div>
          <div class="flex flex-wrap items-center justify-end gap-2">
            <div
              class="inline-flex rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-1"
              role="group"
              aria-label="成员展示方式"
            >
              <button
                type="button"
                class="h-7 rounded-md px-3 text-xs font-medium transition"
                :class="memberView === 'organization'
                  ? 'bg-[color:var(--surface-primary)] text-[color:var(--accent)] shadow-sm'
                  : 'text-[color:var(--text-secondary)] hover:text-[color:var(--text-primary)]'"
                :aria-pressed="memberView === 'organization'"
                @click="memberView = 'organization'"
              >
                按组织
              </button>
              <button
                type="button"
                class="h-7 rounded-md px-3 text-xs font-medium transition"
                :class="memberView === 'name'
                  ? 'bg-[color:var(--surface-primary)] text-[color:var(--accent)] shadow-sm'
                  : 'text-[color:var(--text-secondary)] hover:text-[color:var(--text-primary)]'"
                :aria-pressed="memberView === 'name'"
                @click="memberView = 'name'"
              >
                按姓名
              </button>
            </div>
            <span
              v-if="memberView === 'name' && activeFilterCount"
              class="mr-1 text-xs text-[color:var(--text-tertiary)]"
            >
              筛选结果 {{ filteredUsers.length }} 人
            </span>
            <a
              href="/人员名单导入模板.xlsx"
              download="人员名单导入模板.xlsx"
              class="btn-secondary inline-flex h-9 items-center gap-1.5 rounded-lg px-3 text-xs"
            >
              <Download :size="15" />
              下载模板
            </a>
            <template v-if="canImportRoster">
              <button
                ref="importTrigger"
                type="button"
                class="btn-primary inline-flex h-9 items-center gap-1.5 rounded-lg px-3 text-xs disabled:cursor-not-allowed disabled:opacity-60"
                :disabled="importing"
                @click="chooseImportFile"
              >
                <Upload :size="15" />
                导入覆盖
              </button>
              <input
                ref="importFileInput"
                type="file"
                accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                class="hidden"
                @change="handleImportFileSelected"
              >
            </template>
          </div>
        </div>

        <div
          v-if="memberView === 'name'"
          class="mt-4 grid gap-3 xl:grid-cols-[minmax(280px,1fr)_180px_220px_auto] xl:items-end"
        >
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
                placeholder="姓名、账号、联系方式、身份、岗位或工作组"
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
                v-for="option in memberRoleOptions"
                :key="option.value"
                :value="option.value"
              >
                {{ option.label }}
              </option>
            </select>
          </label>

          <label class="block">
            <span class="mb-1.5 block text-xs font-medium text-[color:var(--text-secondary)]">
              工作组
            </span>
            <select
              v-model="workGroupFilter"
              class="app-input h-10 w-full rounded-lg px-3 text-sm"
            >
              <option value="">
                全部工作组
              </option>
              <option
                v-for="groupName in workGroupOptions"
                :key="groupName"
                :value="groupName"
              >
                {{ groupName }}
              </option>
            </select>
          </label>

          <button
            v-if="activeFilterCount"
            type="button"
            class="btn-secondary h-10 whitespace-nowrap rounded-lg px-4 text-xs"
            @click="clearFilters"
          >
            清除筛选
          </button>
          <span
            v-else
            class="hidden xl:block"
          />
        </div>
      </header>

      <div
        v-if="importValidationError"
        class="border-b border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 dark:border-red-900/60 dark:bg-red-950/30 dark:text-red-200 sm:px-5"
        role="alert"
      >
        {{ importValidationError }}
      </div>

      <div
        v-if="importResult"
        class="border-b border-emerald-200 bg-emerald-50 px-4 py-3.5 text-sm text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/30 dark:text-emerald-100 sm:px-5"
        role="status"
      >
        <div class="flex items-start gap-2.5">
          <CheckCircle2
            :size="18"
            class="mt-0.5 shrink-0"
          />
          <div class="min-w-0">
            <p class="font-medium">
              导入完成：共 {{ importResult.importedCount }} 人，新增 {{ importResult.insertedCount }} 人，更新 {{ importResult.updatedCount }} 人，停用名单外账号 {{ importResult.deactivatedCount }} 人。
            </p>
            <p
              v-if="importRoleSummary || importResult.groupNames.length"
              class="mt-1 text-xs leading-5 opacity-90"
            >
              <span v-if="importRoleSummary">身份：{{ importRoleSummary }}</span>
              <span v-if="importRoleSummary && importResult.groupNames.length">；</span>
              <span v-if="importResult.groupNames.length">工作组：{{ importResult.groupNames.join('、') }}</span>
            </p>
            <ul
              v-if="importResult.warnings.length"
              class="mt-2 list-disc space-y-1 pl-4 text-xs leading-5 text-amber-800 dark:text-amber-200"
            >
              <li
                v-for="warning in importResult.warnings"
                :key="warning"
              >
                {{ warning }}
              </li>
            </ul>
          </div>
        </div>
      </div>

      <div
        v-if="memberView === 'organization'"
        class="p-3 sm:p-4 lg:p-5"
      >
        <details
          open
          class="tree-details overflow-hidden rounded-xl border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] shadow-sm"
        >
          <summary class="tree-summary flex cursor-pointer flex-wrap items-center justify-between gap-3 border-b border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-4 py-3.5 sm:px-5">
            <div class="flex min-w-0 items-center gap-3">
              <ChevronRight class="tree-chevron size-4 shrink-0 text-[color:var(--text-tertiary)] transition-transform" />
              <span class="flex size-8 shrink-0 items-center justify-center rounded-md bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
                <Building2 :size="18" />
              </span>
              <div class="min-w-0">
                <h3 class="truncate text-base font-semibold text-[color:var(--text-primary)]">
                  {{ ORGANIZATION_ROOT_NAME }}
                </h3>
                <p class="mt-0.5 text-xs text-[color:var(--text-tertiary)]">
                  主席部长直属中心，其余成员按工作组展开
                </p>
              </div>
            </div>
            <span class="text-sm text-[color:var(--text-tertiary)]">
              {{ organizationUsers.length }} 人
            </span>
          </summary>

          <div
            class="space-y-3 px-3 py-3 sm:px-5 sm:py-4"
            aria-label="组织成员完整层级"
          >
            <details
              v-if="managementMembers.length"
              open
              class="tree-details overflow-hidden rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--accent-soft)]/30"
            >
              <summary class="tree-summary flex cursor-pointer items-center justify-between gap-3 px-3.5 py-3 sm:px-4">
                <div class="flex min-w-0 items-center gap-2">
                  <ChevronRight class="tree-chevron size-4 shrink-0 text-[color:var(--accent)] transition-transform" />
                  <UsersRound
                    :size="18"
                    class="shrink-0 text-[color:var(--accent)]"
                  />
                  <h4 class="truncate text-[15px] font-semibold text-[color:var(--text-primary)]">
                    主席部长
                  </h4>
                </div>
                <span class="text-sm text-[color:var(--text-tertiary)]">
                  {{ managementMembers.length }} 人
                </span>
              </summary>
              <ul class="border-t border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] px-3 sm:px-4">
                <li
                  v-for="user in managementMembers"
                  :key="user.id"
                  class="grid min-w-0 items-center gap-2 border-b border-[color:var(--border-soft)] py-3 last:border-b-0 sm:grid-cols-[minmax(210px,1.3fr)_minmax(160px,1fr)_130px] sm:gap-4"
                >
                  <div class="flex min-w-0 items-center gap-3">
                    <span class="flex size-9 shrink-0 items-center justify-center rounded-full bg-[color:var(--accent-soft)] text-sm font-semibold text-[color:var(--accent)]">{{ user.name.slice(0, 1) }}</span>
                    <div class="min-w-0">
                      <p class="truncate text-[15px] font-semibold text-[color:var(--text-primary)]">
                        {{ user.name }}
                      </p>
                      <p class="mt-0.5 text-xs text-[color:var(--text-tertiary)]">
                        {{ identityText(user) }}
                      </p>
                    </div>
                  </div>
                  <p class="truncate text-sm text-[color:var(--text-secondary)]">
                    {{ user.postName }}
                  </p>
                  <div class="text-sm text-[color:var(--text-tertiary)] sm:text-right">
                    <p>{{ user.studentNo }}</p><p class="mt-0.5">
                      {{ user.phone }}
                    </p>
                  </div>
                </li>
              </ul>
            </details>

            <details
              v-for="group in workGroupTree"
              :key="group.name"
              open
              class="tree-details ml-3 overflow-hidden rounded-lg border border-[color:var(--border-soft)] sm:ml-6"
            >
              <summary class="tree-summary flex cursor-pointer items-center justify-between gap-3 bg-[color:var(--surface-secondary)] px-3.5 py-3 sm:px-4">
                <div class="flex min-w-0 items-center gap-2">
                  <ChevronRight class="tree-chevron size-4 shrink-0 text-[color:var(--text-tertiary)] transition-transform" />
                  <span class="size-2 shrink-0 rounded-full bg-[color:var(--accent)]" />
                  <h4 class="truncate text-[15px] font-semibold text-[color:var(--text-primary)]">
                    {{ group.name }}
                  </h4>
                </div>
                <span class="shrink-0 text-sm text-[color:var(--text-tertiary)]">
                  {{ group.members.length }} 人
                </span>
              </summary>
              <ul
                v-if="group.members.length"
                class="border-t border-[color:var(--border-soft)] px-3 sm:px-4"
              >
                <li
                  v-for="user in group.members"
                  :key="user.id"
                  class="grid min-w-0 items-center gap-2 border-b border-[color:var(--border-soft)] py-3 last:border-b-0 sm:grid-cols-[minmax(210px,1.3fr)_minmax(160px,1fr)_130px] sm:gap-4"
                >
                  <div class="flex min-w-0 items-center gap-3">
                    <span class="flex size-9 shrink-0 items-center justify-center rounded-full bg-[color:var(--accent-soft)] text-sm font-semibold text-[color:var(--accent)]">{{ user.name.slice(0, 1) }}</span>
                    <div class="min-w-0">
                      <p class="truncate text-[15px] font-semibold text-[color:var(--text-primary)]">
                        {{ user.name }}
                      </p>
                      <p class="mt-0.5 text-xs text-[color:var(--text-tertiary)]">
                        {{ identityText(user) }}
                      </p>
                    </div>
                  </div>
                  <p class="truncate text-sm text-[color:var(--text-secondary)]">
                    {{ user.postName }}
                  </p>
                  <div class="text-sm text-[color:var(--text-tertiary)] sm:text-right">
                    <p>{{ user.studentNo }}</p><p class="mt-0.5">
                      {{ user.phone }}
                    </p>
                  </div>
                </li>
              </ul>
              <p
                v-else
                class="border-t border-[color:var(--border-soft)] px-4 py-3 text-sm text-[color:var(--text-tertiary)]"
              >
                暂无成员
              </p>
            </details>

            <details
              v-if="ungroupedMembers.length"
              class="tree-details ml-3 overflow-hidden rounded-lg border border-dashed border-[color:var(--border-strong)] sm:ml-6"
            >
              <summary class="tree-summary flex cursor-pointer items-center justify-between gap-3 px-3.5 py-3 sm:px-4">
                <div class="flex items-center gap-2">
                  <ChevronRight class="tree-chevron size-4 text-[color:var(--text-tertiary)] transition-transform" />
                  <h4 class="text-[15px] font-semibold text-[color:var(--text-primary)]">
                    待分组成员
                  </h4>
                </div>
                <span class="text-sm text-[color:var(--text-tertiary)]">{{ ungroupedMembers.length }} 人</span>
              </summary>
              <ul class="border-t border-[color:var(--border-soft)] px-4">
                <li
                  v-for="user in ungroupedMembers"
                  :key="user.id"
                  class="flex items-center justify-between gap-4 border-b border-[color:var(--border-soft)] py-3 text-sm last:border-0"
                >
                  <span class="text-[15px] font-semibold text-[color:var(--text-primary)]">{{ user.name }}</span>
                  <span class="text-[color:var(--text-secondary)]">{{ user.postName }} · {{ user.studentNo }}</span>
                </li>
              </ul>
            </details>
          </div>
        </details>
      </div>

      <div
        v-if="memberView === 'name' && filteredUsers.length"
        class="hidden lg:block"
      >
        <div class="app-table-wrap rounded-none border-0">
          <table class="app-table min-w-[920px] text-sm">
            <thead>
              <tr>
                <th class="w-[120px]">
                  姓名
                </th>
                <th class="w-[140px]">
                  账号
                </th>
                <th class="w-[140px]">
                  联系方式
                </th>
                <th class="w-[120px]">
                  身份
                </th>
                <th>岗位</th>
                <th class="w-[160px]">
                  工作组
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="user in sortedFilteredUsers"
                :key="user.id"
              >
                <td>
                  <p class="font-medium text-[color:var(--text-primary)]">
                    {{ user.name }}
                  </p>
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
                <td class="leading-5 text-[color:var(--text-secondary)]">
                  {{ user.phone }}
                </td>
                <td>
                  <span class="inline-flex rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
                    {{ identityText(user) }}
                  </span>
                </td>
                <td class="leading-5 text-[color:var(--text-secondary)]">
                  {{ user.postName }}
                </td>
                <td class="leading-5 text-[color:var(--text-secondary)]">
                  {{ workGroupText(user) }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <div
        v-if="memberView === 'name' && filteredUsers.length"
        class="grid gap-3 p-3 lg:hidden"
      >
        <article
          v-for="user in sortedFilteredUsers"
          :key="user.id"
          class="rounded-xl border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-4"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h3 class="truncate font-medium text-[color:var(--text-primary)]">
                {{ user.name }}
              </h3>
              <p class="mt-1 text-xs text-[color:var(--text-secondary)]">
                {{ user.studentNo }}
              </p>
            </div>
            <span class="shrink-0 rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
              {{ identityText(user) }}
            </span>
          </div>

          <dl class="mt-4 grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                岗位
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ user.postName }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                工作组
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ workGroupText(user) }}
              </dd>
            </div>
            <div>
              <dt class="text-xs text-[color:var(--text-tertiary)]">
                联系方式
              </dt>
              <dd class="mt-1 leading-5 text-[color:var(--text-primary)]">
                {{ user.phone }}
              </dd>
            </div>
          </dl>
        </article>
      </div>

      <div
        v-if="memberView === 'name' && !filteredUsers.length"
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
        v-if="showImportDialog && selectedImportFile"
        class="fixed inset-0 z-[90] flex items-end justify-center bg-slate-950/40 p-0 backdrop-blur-[2px] sm:items-center sm:p-4"
        @click.self="closeImportDialog"
        @keydown.esc.prevent.stop="closeImportDialog"
      >
        <section
          ref="importDialog"
          role="dialog"
          aria-modal="true"
          aria-labelledby="personnel-import-dialog-title"
          aria-describedby="personnel-import-dialog-description"
          class="app-panel flex w-full max-w-xl flex-col overflow-hidden rounded-b-none rounded-t-2xl sm:rounded-2xl"
          @keydown.tab="trapImportDialogFocus"
        >
          <header class="flex items-start justify-between gap-4 border-b border-[color:var(--border-soft)] px-5 py-4">
            <div class="min-w-0">
              <div class="flex items-center gap-2">
                <FileSpreadsheet
                  :size="19"
                  class="shrink-0 text-[color:var(--accent)]"
                />
                <h2
                  id="personnel-import-dialog-title"
                  class="text-base font-semibold text-[color:var(--text-primary)]"
                >
                  导入覆盖本科学生会名单
                </h2>
              </div>
              <p
                id="personnel-import-dialog-description"
                class="mt-1.5 text-sm text-[color:var(--text-secondary)]"
              >
                请确认本次导入文件和覆盖范围。
              </p>
            </div>
            <button
              type="button"
              class="btn-secondary flex size-9 shrink-0 items-center justify-center rounded-lg disabled:cursor-not-allowed disabled:opacity-60"
              aria-label="关闭人员导入确认"
              :disabled="importing"
              @click="closeImportDialog"
            >
              <X :size="17" />
            </button>
          </header>

          <div class="px-5 py-4">
            <div class="flex items-center gap-3 rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-3.5 py-3">
              <FileSpreadsheet
                :size="20"
                class="shrink-0 text-[color:var(--accent)]"
              />
              <div class="min-w-0">
                <p class="text-xs text-[color:var(--text-tertiary)]">
                  待导入文件
                </p>
                <p class="mt-0.5 truncate text-sm font-medium text-[color:var(--text-primary)]">
                  {{ selectedImportFile.name }}
                </p>
              </div>
            </div>

            <div class="mt-4 rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-3 text-sm leading-6 text-amber-900 dark:border-amber-900/60 dark:bg-amber-950/30 dark:text-amber-100">
              <p class="font-medium">
                确认后将执行以下操作：
              </p>
              <ul class="mt-1 list-disc space-y-0.5 pl-5">
                <li>以该表格覆盖本科学生会当前人员名单；</li>
                <li>名单外的本科学生会账号将被停用；</li>
                <li>辅导员账号及其权限不受影响。</li>
              </ul>
            </div>

            <p
              v-if="importError"
              class="mt-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2.5 text-sm leading-5 text-red-700 dark:border-red-900/60 dark:bg-red-950/30 dark:text-red-200"
              role="alert"
            >
              {{ importError }}
            </p>
            <p
              v-if="importing"
              class="mt-4 text-xs text-[color:var(--text-tertiary)]"
              role="status"
            >
              正在导入并刷新人员数据，请勿关闭此窗口。
            </p>
          </div>

          <footer class="safe-panel-bottom flex items-center justify-end gap-2 border-t border-[color:var(--border-soft)] px-5 py-4">
            <button
              type="button"
              class="btn-secondary h-10 rounded-lg px-4 text-sm disabled:cursor-not-allowed disabled:opacity-60"
              :disabled="importing"
              @click="closeImportDialog"
            >
              取消
            </button>
            <button
              ref="importConfirmButton"
              type="button"
              class="btn-primary h-10 min-w-[112px] rounded-lg px-4 text-sm disabled:cursor-not-allowed disabled:opacity-60"
              :disabled="importing"
              @click="confirmPersonnelImport"
            >
              {{ importing ? '导入中…' : '确认覆盖导入' }}
            </button>
          </footer>
        </section>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.tree-summary {
  list-style: none;
}

.tree-summary::-webkit-details-marker {
  display: none;
}

.tree-details[open] > .tree-summary .tree-chevron {
  transform: rotate(90deg);
}
</style>
