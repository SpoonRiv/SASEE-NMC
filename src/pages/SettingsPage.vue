<script setup lang="ts">
import { computed, markRaw, ref, watch } from 'vue'
import {
  CircleCheckBig,
  CirclePlay,
  Clock3,
  FileSearch,
  FolderArchive,
  RotateCcw,
  UserRoundPlus,
  Workflow,
} from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import { useAppStore } from '@/stores/app'
import { displayBusinessText } from '@/utils/display'
import type { MenuPermissionCode, UserRole } from '@/types/domain'

const store = useAppStore()

const workflowVisuals = {
  待分配: {
    icon: markRaw(UserRoundPlus),
    panelClass: 'border-slate-200 bg-slate-50/80 dark:border-slate-700/70 dark:bg-slate-900/40',
    iconClass: 'bg-slate-100 text-slate-700 ring-slate-200 dark:bg-slate-800 dark:text-slate-200 dark:ring-slate-700',
    stepClass: 'text-slate-600 dark:text-slate-300',
    connectorClass: 'bg-slate-300 dark:bg-slate-700',
  },
  进行中: {
    icon: markRaw(CirclePlay),
    panelClass: 'border-sky-200 bg-sky-50/80 dark:border-sky-900/70 dark:bg-sky-950/35',
    iconClass: 'bg-sky-100 text-sky-700 ring-sky-200 dark:bg-sky-950 dark:text-sky-200 dark:ring-sky-900',
    stepClass: 'text-sky-700 dark:text-sky-200',
    connectorClass: 'bg-sky-300 dark:bg-sky-800',
  },
  审核修改中: {
    icon: markRaw(FileSearch),
    panelClass: 'border-amber-200 bg-amber-50/80 dark:border-amber-900/70 dark:bg-amber-950/35',
    iconClass: 'bg-amber-100 text-amber-700 ring-amber-200 dark:bg-amber-950 dark:text-amber-200 dark:ring-amber-900',
    stepClass: 'text-amber-700 dark:text-amber-200',
    connectorClass: 'bg-amber-300 dark:bg-amber-800',
  },
  待填报工时: {
    icon: markRaw(Clock3),
    panelClass: 'border-violet-200 bg-violet-50/80 dark:border-violet-900/70 dark:bg-violet-950/35',
    iconClass: 'bg-violet-100 text-violet-700 ring-violet-200 dark:bg-violet-950 dark:text-violet-200 dark:ring-violet-900',
    stepClass: 'text-violet-700 dark:text-violet-200',
    connectorClass: 'bg-violet-300 dark:bg-violet-800',
  },
  待整理归档: {
    icon: markRaw(FolderArchive),
    panelClass: 'border-cyan-200 bg-cyan-50/80 dark:border-cyan-900/70 dark:bg-cyan-950/35',
    iconClass: 'bg-cyan-100 text-cyan-700 ring-cyan-200 dark:bg-cyan-950 dark:text-cyan-200 dark:ring-cyan-900',
    stepClass: 'text-cyan-700 dark:text-cyan-200',
    connectorClass: 'bg-cyan-300 dark:bg-cyan-800',
  },
  已完成: {
    icon: markRaw(CircleCheckBig),
    panelClass: 'border-emerald-200 bg-emerald-50/80 dark:border-emerald-900/70 dark:bg-emerald-950/35',
    iconClass: 'bg-emerald-100 text-emerald-700 ring-emerald-200 dark:bg-emerald-950 dark:text-emerald-200 dark:ring-emerald-900',
    stepClass: 'text-emerald-700 dark:text-emerald-200',
    connectorClass: 'bg-emerald-300 dark:bg-emerald-800',
  },
} as const

const workflowNodes = computed(() => store.workflowStates.map((state, index) => ({
  ...state,
  label: displayBusinessText(state.code),
  description: displayBusinessText(state.desc),
  step: index + 1,
  visual: workflowVisuals[state.code],
})))

const roleOptions = [
  { value: 'COUNSELOR', label: '辅导员' },
  { value: 'MINISTER', label: '主席部长' },
  { value: 'LEADER', label: '组长' },
  { value: 'CORE_MEMBER', label: '骨干' },
] as const satisfies ReadonlyArray<{ value: UserRole; label: string }>

const permissionDrafts = ref<Record<UserRole, MenuPermissionCode[]>>({
  COUNSELOR: [],
  MINISTER: [],
  LEADER: [],
  CORE_MEMBER: [],
})
const permissionError = ref('')
const permissionMessage = ref('')
const savingPermissionRole = ref<UserRole | null>(null)

const canConfigurePermissions = computed(() => store.currentUser?.role === 'COUNSELOR')

function roleText(role: UserRole) {
  return roleOptions.find((option) => option.value === role)?.label ?? '骨干'
}

function orderedPermissionCodes(role: UserRole, permissionCodes: MenuPermissionCode[]) {
  const codes = new Set<MenuPermissionCode>(permissionCodes)
  codes.add('ORGANIZATION')
  codes.add('CALENDAR')
  codes.add('SETTINGS')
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
  const configured = store.rolePermissions.find((item) => item.role === role)?.menuPermissions ?? []
  return orderedPermissionCodes(role, configured)
}

function isRequiredPermission(role: UserRole, code: MenuPermissionCode) {
  return code === 'ORGANIZATION' ||
    code === 'CALENDAR' ||
    code === 'SETTINGS' ||
    (role === 'MINISTER' && code === 'PUBLISH_TASK') ||
    (role === 'LEADER' && code === 'WORKHOURS')
}

function canEditRole(role: UserRole) {
  return canConfigurePermissions.value && role !== 'COUNSELOR'
}

function visibleMenuCount(role: UserRole) {
  return permissionDrafts.value[role].length
}

function handlePermissionChange(role: UserRole) {
  permissionError.value = ''
  permissionMessage.value = ''
  void savePermissions(role)
}

async function savePermissions(role: UserRole) {
  if (!canEditRole(role) || savingPermissionRole.value) {
    permissionDrafts.value[role] = effectivePermissionCodes(role)
    return
  }

  const orderedCodes = orderedPermissionCodes(role, permissionDrafts.value[role])
  savingPermissionRole.value = role
  try {
    await store.updateRoleMenuPermissions(role, orderedCodes)
    permissionDrafts.value[role] = effectivePermissionCodes(role)
    permissionMessage.value = `“${roleText(role)}”身份可见菜单已保存。`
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
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="流程配置" />

    <section
      class="app-panel overflow-hidden rounded-xl"
      aria-labelledby="task-workflow-title"
    >
      <header class="flex flex-wrap items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
        <div class="flex min-w-0 items-start gap-3">
          <span class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
            <Workflow
              class="h-5 w-5"
              aria-hidden="true"
            />
          </span>
          <div class="min-w-0">
            <h2
              id="task-workflow-title"
              class="text-sm font-semibold text-[color:var(--text-primary)]"
            >
              任务流程
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              任务依次经过以下节点，所有身份均可查看完整办理规则。
            </p>
          </div>
        </div>
        <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">共 {{ workflowNodes.length }} 个节点</span>
      </header>

      <div class="p-3 sm:p-4">
        <ol
          class="grid gap-3 md:grid-cols-2 xl:grid-cols-6"
          aria-label="任务阶段顺序"
        >
          <li
            v-for="(node, index) in workflowNodes"
            :key="node.code"
            class="relative min-w-0"
          >
            <span
              v-if="index < workflowNodes.length - 1"
              class="absolute top-6 -right-3 hidden h-0.5 w-3 xl:block"
              :class="node.visual.connectorClass"
              aria-hidden="true"
            />
            <article
              class="h-full rounded-xl border p-3.5"
              :class="node.visual.panelClass"
            >
              <div class="flex items-center justify-between gap-3">
                <span
                  class="flex size-9 shrink-0 items-center justify-center rounded-lg ring-1"
                  :class="node.visual.iconClass"
                >
                  <component
                    :is="node.visual.icon"
                    class="h-4 w-4"
                    aria-hidden="true"
                  />
                </span>
                <span
                  class="text-[11px] font-medium"
                  :class="node.visual.stepClass"
                >
                  第 {{ node.step }} 步
                </span>
              </div>
              <h3 class="mt-3 text-sm font-semibold text-[color:var(--text-primary)]">
                {{ node.label }}
              </h3>
              <p class="app-text-muted mt-1.5 text-xs leading-5">
                {{ node.description }}
              </p>
            </article>
          </li>
        </ol>

        <p class="app-text-muted mt-3 flex items-start gap-2 rounded-lg bg-[color:var(--surface-secondary)] px-3 py-2.5 text-xs leading-5">
          <RotateCcw
            class="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-600 dark:text-amber-300"
            aria-hidden="true"
          />
          审核未通过时退回修改；重新提交并通过审核后，继续完成工作积分填报与归档。
        </p>
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="flex flex-col gap-2 border-b border-[color:var(--border-soft)] px-4 py-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            身份可见菜单
          </h2>
          <p
            id="identity-menu-help"
            class="app-text-muted mt-0.5 text-xs"
          >
            同一身份的所有成员共享可见菜单；勾选后即时保存。
          </p>
        </div>
        <p class="app-text-soft text-xs">
          灰色勾选为系统必选；组织成员、宣传日历与流程配置全员固定。
        </p>
      </header>

      <div class="hidden overflow-x-auto xl:block">
        <table
          class="app-table min-w-[880px] table-fixed text-xs"
          aria-describedby="identity-menu-help"
        >
          <caption class="sr-only">
            各身份可见菜单配置矩阵
          </caption>
          <thead>
            <tr>
              <th
                scope="col"
                class="w-[120px]"
              >
                身份
              </th>
              <th
                scope="col"
                class="w-[60px] text-center"
              >
                页面数
              </th>
              <th
                v-for="menu in store.menuPermissionOptions"
                :key="menu.code"
                scope="col"
                class="w-[88px] text-center"
                :title="menu.description"
              >
                {{ menu.label }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="identity in roleOptions"
              :key="identity.value"
            >
              <th
                scope="row"
                class="text-left font-medium text-[color:var(--text-primary)]"
              >
                {{ identity.label }}
              </th>
              <td class="text-center text-[color:var(--text-tertiary)]">
                {{ visibleMenuCount(identity.value) }}
              </td>
              <td
                v-for="menu in store.menuPermissionOptions"
                :key="menu.code"
                class="text-center"
              >
                <label
                  class="inline-flex size-9 items-center justify-center rounded-md"
                  :class="isRequiredPermission(identity.value, menu.code)
                    ? 'cursor-not-allowed bg-[color:var(--surface-secondary)]'
                    : canEditRole(identity.value)
                      ? 'cursor-pointer hover:bg-[color:var(--accent-soft)]'
                      : 'cursor-not-allowed'"
                  :title="menu.description"
                >
                  <input
                    v-model="permissionDrafts[identity.value]"
                    type="checkbox"
                    :value="menu.code"
                    :disabled="!canEditRole(identity.value) || isRequiredPermission(identity.value, menu.code) || Boolean(savingPermissionRole)"
                    class="size-4 accent-[color:var(--accent)]"
                    @change="handlePermissionChange(identity.value)"
                  >
                  <span class="sr-only">
                    {{ identity.label }}身份：{{ menu.label }}{{ isRequiredPermission(identity.value, menu.code) ? '，系统必选' : '' }}
                  </span>
                </label>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        class="divide-y divide-[color:var(--border-soft)] xl:hidden"
        aria-describedby="identity-menu-help"
      >
        <article
          v-for="identity in roleOptions"
          :key="identity.value"
          class="space-y-3 px-4 py-3"
        >
          <div class="flex items-center justify-between gap-3">
            <h3 class="font-medium text-[color:var(--text-primary)]">
              {{ identity.label }}身份
            </h3>
            <span class="app-text-soft text-xs">
              {{ visibleMenuCount(identity.value) }} 个页面
            </span>
          </div>

          <div class="grid grid-cols-1 gap-1.5 sm:grid-cols-2">
            <label
              v-for="menu in store.menuPermissionOptions"
              :key="menu.code"
              class="flex min-w-0 items-center justify-between gap-3 rounded-md border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-3 py-2 text-xs"
              :class="isRequiredPermission(identity.value, menu.code) || !canEditRole(identity.value)
                ? 'cursor-not-allowed'
                : 'cursor-pointer hover:border-[color:var(--accent)]'"
              :title="menu.description"
            >
              <span class="min-w-0">
                <span class="block truncate text-[color:var(--text-secondary)]">{{ menu.label }}</span>
                <span
                  v-if="isRequiredPermission(identity.value, menu.code)"
                  class="app-text-soft mt-0.5 block text-[11px]"
                >系统必选</span>
              </span>
              <input
                v-model="permissionDrafts[identity.value]"
                type="checkbox"
                :value="menu.code"
                :disabled="!canEditRole(identity.value) || isRequiredPermission(identity.value, menu.code) || Boolean(savingPermissionRole)"
                class="size-4 shrink-0 accent-[color:var(--accent)]"
                @change="handlePermissionChange(identity.value)"
              >
              <span class="sr-only">
                {{ identity.label }}身份：{{ menu.label }}{{ isRequiredPermission(identity.value, menu.code) ? '，系统必选' : '' }}
              </span>
            </label>
          </div>
        </article>
      </div>

      <div
        v-if="permissionError || permissionMessage"
        class="border-t border-[color:var(--border-soft)] px-4 py-3 text-sm"
        :class="permissionError ? 'text-red-700 dark:text-red-200' : 'text-emerald-700 dark:text-emerald-200'"
        :role="permissionError ? 'alert' : 'status'"
        aria-live="polite"
      >
        {{ permissionError || permissionMessage }}
      </div>
    </section>
  </div>
</template>
