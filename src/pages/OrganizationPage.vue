<script setup lang="ts">
import { CheckCircle2, Download, FileSpreadsheet, Search, ShieldCheck, Upload, X } from '@lucide/vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import type { MenuPermissionCode, PersonnelImportResult, User, UserRole } from '@/types/domain'

const store = useAppStore()

const keyword = ref('')
const roleFilter = ref<'' | UserRole>('')
const workGroupFilter = ref('')
const showPermissionDialog = ref(false)
const selectedRole = ref<UserRole | null>(null)
const permissionDraft = ref<MenuPermissionCode[]>([])
const permissionError = ref('')
const submitting = ref(false)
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
const selectedRoleOption = computed(
  () => roleOptions.find((option) => option.value === selectedRole.value) ?? null,
)
const selectedRoleMemberCount = computed(
  () => store.users.filter((user) => user.role === selectedRole.value).length,
)
const organizationUsers = computed(() =>
  store.users.filter((user) => user.organization === '本科学生会'),
)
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

function memberCountForRole(role: UserRole) {
  return store.users.filter((user) => user.role === role).length
}

function effectivePermissionCodes(role: UserRole) {
  const configured =
    store.rolePermissions.find((item) => item.role === role)?.menuPermissions ?? []
  const codes = new Set<MenuPermissionCode>(configured)
  if (calendarPermissionCode.value) {
    codes.add(calendarPermissionCode.value)
  }
  if (role === 'MINISTER') {
    codes.add('PUBLISH_TASK')
  }
  return store.menuPermissionOptions
    .filter((option) => codes.has(option.code))
    .map((option) => option.code)
}

function permissionLabels(role: UserRole) {
  const codes = new Set(effectivePermissionCodes(role))
  return store.menuPermissionOptions
    .filter((option) => codes.has(option.code))
    .map((option) => option.label)
}

function isRequiredPermission(code: MenuPermissionCode) {
  return code === calendarPermissionCode.value || (selectedRole.value === 'MINISTER' && code === 'PUBLISH_TASK')
}

function canEditRole(role: UserRole) {
  return canConfigurePermissions.value && role !== 'COUNSELOR'
}

function roleActionLabel(role: UserRole) {
  if (role === 'COUNSELOR') {
    return '系统固定'
  }
  return canConfigurePermissions.value ? '配置权限' : '只读'
}

function roleActionHelp(role: UserRole) {
  if (role === 'COUNSELOR') {
    return '辅导员权限为系统固定配置'
  }
  return canConfigurePermissions.value
    ? `统一配置“${roleText(role)}”身份的菜单权限`
    : '仅辅导员可以配置身份权限'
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

function openPermissionEditor(role: UserRole) {
  if (!canEditRole(role)) {
    return
  }

  selectedRole.value = role
  permissionDraft.value = effectivePermissionCodes(role)
  permissionError.value = ''
  showPermissionDialog.value = true
}

function closePermissionEditor() {
  if (submitting.value) {
    return
  }
  showPermissionDialog.value = false
  selectedRole.value = null
  permissionDraft.value = []
  permissionError.value = ''
}

async function savePermissions() {
  const role = selectedRole.value
  if (!role || !canEditRole(role)) {
    return
  }

  const selectedCodes = new Set(permissionDraft.value)
  if (calendarPermissionCode.value) {
    selectedCodes.add(calendarPermissionCode.value)
  }
  if (role === 'MINISTER') {
    selectedCodes.add('PUBLISH_TASK')
  }

  const orderedCodes = store.menuPermissionOptions
    .filter((option) => selectedCodes.has(option.code))
    .map((option) => option.code)

  submitting.value = true
  permissionError.value = ''
  try {
    await store.updateRoleMenuPermissions(role, orderedCodes)
  } catch (error) {
    permissionError.value = error instanceof Error ? error.message : '保存失败，请稍后重试。'
    return
  } finally {
    submitting.value = false
  }
  closePermissionEditor()
}

watch(() => showPermissionDialog.value || showImportDialog.value, (isOpen) => {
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
    <PageHeader title="组织权限" />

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
          宣传日历为固定菜单；主席部长保留任务发布流程入口，用于创建草稿。
        </p>
      </header>

      <div class="hidden grid-cols-[150px_90px_minmax(0,1fr)_104px] gap-4 border-b border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3 text-xs font-medium text-[color:var(--text-secondary)] md:grid">
        <span>身份</span>
        <span>成员</span>
        <span>菜单权限</span>
        <span class="text-right">操作</span>
      </div>

      <div class="divide-y divide-[color:var(--border-soft)]">
        <article
          v-for="option in roleOptions"
          :key="option.value"
          class="grid gap-3 px-4 py-4 md:grid-cols-[150px_90px_minmax(0,1fr)_104px] md:items-center md:gap-4 md:px-5"
        >
          <div class="flex items-center justify-between gap-3 md:block">
            <span class="inline-flex rounded-md bg-[color:var(--accent-soft)] px-2 py-1 text-xs font-medium text-[color:var(--accent)]">
              {{ option.label }}
            </span>
            <span class="text-xs text-[color:var(--text-tertiary)] md:hidden">
              {{ memberCountForRole(option.value) }} 人
            </span>
          </div>

          <span class="hidden text-sm text-[color:var(--text-secondary)] md:block">
            {{ memberCountForRole(option.value) }} 人
          </span>

          <div class="flex min-w-0 flex-wrap gap-1.5">
            <span
              v-for="label in permissionLabels(option.value).slice(0, 5)"
              :key="label"
              class="rounded-md border border-[color:var(--border-soft)] bg-[color:var(--surface-primary)] px-2 py-1 text-xs text-[color:var(--text-secondary)]"
            >
              {{ label }}
            </span>
            <span
              v-if="permissionLabels(option.value).length > 5"
              class="rounded-md px-1.5 py-1 text-xs text-[color:var(--text-tertiary)]"
            >
              +{{ permissionLabels(option.value).length - 5 }}
            </span>
          </div>

          <button
            type="button"
            class="btn-secondary h-9 w-full rounded-lg px-3 text-xs transition disabled:cursor-not-allowed disabled:opacity-50 md:w-auto"
            :disabled="!canEditRole(option.value)"
            :title="roleActionHelp(option.value)"
            @click="openPermissionEditor(option.value)"
          >
            {{ roleActionLabel(option.value) }}
          </button>
        </article>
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
              当前共 {{ organizationUsers.length }} 名成员
            </p>
          </div>
          <div class="flex flex-wrap items-center justify-end gap-2">
            <span
              v-if="activeFilterCount"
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

        <div class="mt-4 grid gap-3 xl:grid-cols-[minmax(280px,1fr)_180px_220px_auto] xl:items-end">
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
        v-if="filteredUsers.length"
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
                v-for="user in filteredUsers"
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
        v-if="filteredUsers.length"
        class="grid gap-3 p-3 lg:hidden"
      >
        <article
          v-for="user in filteredUsers"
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
        v-if="showPermissionDialog && selectedRole && selectedRoleOption"
        class="fixed inset-0 z-[80] flex items-end justify-center bg-slate-950/40 p-0 backdrop-blur-[2px] sm:items-center sm:p-4"
        @click.self="closePermissionEditor"
      >
        <section
          role="dialog"
          aria-modal="true"
          aria-labelledby="permission-dialog-title"
          class="app-panel flex max-h-[min(760px,calc(100vh-24px))] w-full max-w-2xl flex-col overflow-hidden rounded-b-none rounded-t-2xl sm:rounded-2xl"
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
                  配置“{{ selectedRoleOption.label }}”权限
                </h2>
              </div>
              <p class="mt-1.5 text-sm text-[color:var(--text-secondary)]">
                保存后，该身份下 {{ selectedRoleMemberCount }} 名成员统一生效。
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
                勾选后，该身份的所有成员登录时都会看到对应菜单。标记为必选的菜单不能取消。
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
                    :class="{ 'cursor-not-allowed opacity-75': isRequiredPermission(option.code) }"
                  >
                    <input
                      v-model="permissionDraft"
                      type="checkbox"
                      :value="option.code"
                      :disabled="isRequiredPermission(option.code)"
                      class="mt-0.5 size-4 shrink-0 accent-[color:var(--accent)]"
                    >
                    <span class="min-w-0">
                      <span class="flex flex-wrap items-center gap-2 text-sm font-medium text-[color:var(--text-primary)]">
                        {{ option.label }}
                        <span
                          v-if="isRequiredPermission(option.code)"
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

            <footer class="safe-panel-bottom flex items-center justify-end gap-2 border-t border-[color:var(--border-soft)] px-5 py-4">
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
