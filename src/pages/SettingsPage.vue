<script setup lang="ts">
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()
</script>

<template>
  <div class="space-y-4">
    <PageHeader
      eyebrow="系统规则"
      title="流程配置"
      subtitle="查看当前任务节点、岗位职责和业务边界。"
    >
      <template #actions>
        <span class="app-tag rounded-md px-2.5 py-1.5 text-xs">
          {{ store.workflowStates.length }} 个节点已启用
        </span>
      </template>
    </PageHeader>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          任务流程
        </h2>
        <p class="app-text-muted mt-0.5 text-xs">
          任务按下列顺序推进，页面使用同一状态口径。
        </p>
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
              <td>{{ state.desc }}</td>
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
            {{ state.desc }}
          </p>
        </li>
      </ol>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="border-b border-[color:var(--border-soft)] px-4 py-3">
        <h2 class="text-sm font-semibold text-[color:var(--text-primary)]">
          岗位职责模板
        </h2>
        <p class="app-text-muted mt-0.5 text-xs">
          角色决定业务操作能力，身份菜单权限在“组织权限”中统一配置。
        </p>
      </header>
      <div class="overflow-x-auto">
        <table class="app-table min-w-[860px] text-sm">
          <thead>
            <tr>
              <th class="w-[130px]">
                角色
              </th>
              <th class="w-[260px]">
                岗位
              </th>
              <th>数据范围</th>
              <th>主要操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in store.roleMatrix"
              :key="row.role"
            >
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ row.role }}
              </td>
              <td>{{ row.post }}</td>
              <td>{{ row.scope }}</td>
              <td>{{ row.actions }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>
