<script setup lang="ts">
import { computed } from 'vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import { displayBusinessText } from '@/utils/display'
import type { UserRole } from '@/types/domain'

const store = useAppStore()

const roleOptions = [
  { value: 'COUNSELOR', label: '辅导员' },
  { value: 'MINISTER', label: '主席部长' },
  { value: 'LEADER', label: '副部长' },
  { value: 'CORE_MEMBER', label: '成员' },
] satisfies Array<{ value: UserRole; label: string }>

const roleMenuRows = computed(() =>
  roleOptions.map((role) => {
    const permissionCodes = new Set(
      store.rolePermissions.find((item) => item.role === role.value)?.menuPermissions ?? [],
    )
    return {
      ...role,
      permissionCodes,
      menus: store.menuPermissionOptions.filter((option) => permissionCodes.has(option.code)),
    }
  }),
)
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="流程配置" />

    <section class="app-panel overflow-hidden">
      <header class="flex flex-col items-start justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-3 sm:flex-row">
        <div>
          <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
            任务流程
          </h2>
          <p class="app-text-muted mt-0.5 text-xs">
            任务按下列顺序推进，页面使用同一状态口径。
          </p>
        </div>
        <span class="app-tag shrink-0 rounded-md px-2.5 py-1.5 text-xs">
          {{ store.workflowStates.length }} 个节点已启用
        </span>
      </header>
      <div class="hidden overflow-x-auto md:block">
        <table class="app-table text-sm">
          <thead>
            <tr>
              <th class="w-[80px]">
                顺序
              </th>
              <th class="w-[160px]">
                节点
              </th>
              <th>业务说明</th>
              <th class="w-[100px]">
                启用状态
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="(state, index) in store.workflowStates"
              :key="state.code"
            >
              <td>0{{ index + 1 }}</td>
              <td><StatusChip :label="state.code" /></td>
              <td>{{ displayBusinessText(state.desc) }}</td>
              <td><span class="text-sm text-emerald-600 dark:text-emerald-300">已启用</span></td>
            </tr>
          </tbody>
        </table>
      </div>
      <ol class="divide-y divide-[color:var(--border-soft)] md:hidden">
        <li
          v-for="(state, index) in store.workflowStates"
          :key="state.code"
          class="px-4 py-3"
        >
          <div class="flex items-center justify-between gap-3">
            <div class="flex items-center gap-2">
              <span class="app-text-soft text-xs">0{{ index + 1 }}</span>
              <StatusChip :label="state.code" />
            </div>
            <span class="text-xs text-emerald-600 dark:text-emerald-300">已启用</span>
          </div>
          <p class="app-text-muted mt-2 text-xs leading-5">
            {{ displayBusinessText(state.desc) }}
          </p>
        </li>
      </ol>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          角色可见菜单
        </h2>
        <p class="app-text-muted mt-0.5 text-xs">
          展示各角色当前可以进入的菜单页面，具体权限在“组织成员”中统一维护。
        </p>
      </header>

      <div class="hidden overflow-x-auto xl:block">
        <table class="app-table min-w-[880px] table-fixed text-xs">
          <thead>
            <tr>
              <th class="w-[120px]">
                角色
              </th>
              <th class="w-[60px] text-center">
                页面数
              </th>
              <th
                v-for="menu in store.menuPermissionOptions"
                :key="menu.code"
                class="w-[88px] text-center"
                :title="menu.description"
              >
                {{ menu.label }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in roleMenuRows"
              :key="row.value"
            >
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ row.label }}
              </td>
              <td class="text-center text-[color:var(--text-tertiary)]">
                {{ row.menus.length }}
              </td>
              <td
                v-for="menu in store.menuPermissionOptions"
                :key="menu.code"
                class="text-center"
              >
                <span
                  v-if="row.permissionCodes.has(menu.code)"
                  class="app-tag inline-flex min-w-10 justify-center rounded-md px-2 py-1 text-[11px]"
                >可见</span>
                <span
                  v-else
                  class="app-text-soft"
                  aria-label="不可见"
                >—</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="divide-y divide-[color:var(--border-soft)] xl:hidden">
        <article
          v-for="row in roleMenuRows"
          :key="row.value"
          class="space-y-3 px-4 py-3"
        >
          <div class="flex items-center justify-between gap-3">
            <span class="font-medium text-[color:var(--text-primary)]">
              {{ row.label }}
            </span>
            <span class="app-text-soft text-xs">
              {{ row.menus.length }} 个页面
            </span>
          </div>

          <div class="grid grid-cols-2 gap-1.5">
            <div
              v-for="menu in store.menuPermissionOptions"
              :key="menu.code"
              class="flex min-w-0 items-center justify-between gap-2 rounded-md border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-2 py-1.5 text-xs"
            >
              <span class="truncate text-[color:var(--text-secondary)]">{{ menu.label }}</span>
              <span
                class="shrink-0 text-[11px]"
                :class="row.permissionCodes.has(menu.code) ? 'text-[color:var(--accent)]' : 'app-text-soft'"
              >{{ row.permissionCodes.has(menu.code) ? '可见' : '—' }}</span>
            </div>
          </div>
        </article>
      </div>
    </section>
  </div>
</template>
