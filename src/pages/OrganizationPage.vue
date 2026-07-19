<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { User } from '@/types/demo'

const store = useAppStore()
const selectedUserId = ref<number | null>(null)

const selectedUser = computed(() =>
  store.users.find((user) => user.id === selectedUserId.value) ?? store.users[0] ?? null,
)

const selectedUserGroups = computed(() =>
  selectedUser.value ? store.getJoinedGroups(selectedUser.value) : [],
)

const selectedUserPendingTasks = computed(() =>
  selectedUser.value ? store.getUserPendingTasks(selectedUser.value) : [],
)

watch(
  () => store.users,
  (users) => {
    if (!users.length) {
      selectedUserId.value = null
      return
    }
    if (!users.some((user) => user.id === selectedUserId.value)) {
      selectedUserId.value = users[0].id
    }
  },
  { immediate: true, deep: true },
)

function selectUser(user: User) {
  selectedUserId.value = user.id
}

function roleText(role: User['role']) {
  switch (role) {
    case 'COUNSELOR':
      return '辅导员'
    case 'MINISTER':
      return '主席 / 部长'
    case 'LEADER':
      return '组长'
    default:
      return '骨干'
  }
}
</script>

<template>
  <div class="space-y-6">
    <section class="grid gap-5 lg:grid-cols-[0.92fr_1.08fr]">
      <PanelCard
        title="成员卡片"
        subtitle="点击成员卡片可查看组别、联系方式和当前待办任务"
      >
        <div class="grid gap-4 md:grid-cols-2">
          <button
            v-for="user in store.users"
            :key="user.id"
            type="button"
            class="w-full rounded-[24px] border p-5 text-left transition"
            :class="
              selectedUser?.id === user.id
                ? 'app-card-strong border-transparent'
                : 'app-card border-[color:var(--border-soft)] hover:border-[color:var(--accent)]'
            "
            @click="selectUser(user)"
          >
            <div class="flex items-start justify-between gap-3">
              <div>
                <h3 class="text-lg font-medium text-[color:var(--text-primary)]">
                  {{ user.name }}
                </h3>
                <p class="app-text-muted mt-1 text-sm">
                  {{ roleText(user.role) }} · {{ user.postName }}
                </p>
              </div>
              <span class="app-tag rounded-full px-3 py-1 text-xs">
                {{ store.getUserPendingTasks(user).length }} 个待办
              </span>
            </div>
            <div class="mt-4 space-y-2 text-sm text-[color:var(--text-primary)]">
              <p>学号：{{ user.studentNo }}</p>
              <p>所属：{{ user.organization }}</p>
              <p>加入组别：{{ store.getJoinedGroups(user).join('、') || '待补充' }}</p>
            </div>
          </button>
        </div>
      </PanelCard>

      <PanelCard
        title="成员详情"
        subtitle="查看个人信息、所在组别和当前需要跟进的任务"
      >
        <div
          v-if="selectedUser"
          class="space-y-5"
        >
          <div class="app-card-strong rounded-[24px] p-5">
            <p class="text-sm text-white/72">
              {{ roleText(selectedUser.role) }}
            </p>
            <h3 class="mt-2 text-2xl font-semibold">
              {{ selectedUser.name }}
            </h3>
            <p class="mt-2 text-sm text-white/88">
              {{ selectedUser.postName }} · {{ selectedUser.organization }}
            </p>
          </div>

          <div class="grid gap-4 md:grid-cols-2">
            <article class="app-card rounded-[22px] p-4">
              <p class="app-text-soft text-xs uppercase tracking-[0.22em]">
                基本信息
              </p>
              <div class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
                <p>姓名：{{ selectedUser.name }}</p>
                <p>学号：{{ selectedUser.studentNo }}</p>
                <p>手机号：{{ selectedUser.phone }}</p>
                <p>岗位：{{ selectedUser.postName }}</p>
              </div>
            </article>

            <article class="app-card rounded-[22px] p-4">
              <p class="app-text-soft text-xs uppercase tracking-[0.22em]">
                组别与职责
              </p>
              <div class="mt-4 space-y-3 text-sm text-[color:var(--text-primary)]">
                <p>加入组别：{{ selectedUserGroups.join('、') || '待补充' }}</p>
                <p>所属组织：{{ selectedUser.organization }}</p>
                <p>当前待办：{{ selectedUserPendingTasks.length }} 项</p>
              </div>
            </article>
          </div>

          <PanelCard
            title="当前待办任务"
            subtitle="展示该成员当前需要推进或跟进的任务"
          >
            <div
              v-if="selectedUserPendingTasks.length"
              class="space-y-3"
            >
              <article
                v-for="task in selectedUserPendingTasks"
                :key="task.id"
                class="app-card rounded-[20px] p-4"
              >
                <div class="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h4 class="font-medium text-[color:var(--text-primary)]">
                      {{ task.taskName }}
                    </h4>
                    <p class="app-text-muted mt-1 text-sm">
                      {{ task.groupName }} · 截止 {{ task.deadline }}
                    </p>
                  </div>
                  <StatusChip :label="task.status" />
                </div>
              </article>
            </div>
            <div
              v-else
              class="app-card rounded-[20px] p-4 text-sm text-[color:var(--text-secondary)]"
            >
              当前没有待办任务。
            </div>
          </PanelCard>
        </div>
      </PanelCard>
    </section>

    <section class="grid gap-5 lg:grid-cols-[0.92fr_1.08fr]">
      <PanelCard
        title="组织结构"
        subtitle="按组织、岗位和工作组查看当前成员分布"
      >
        <div class="space-y-4">
          <article
            v-for="org in store.organizationSummaries"
            :key="org.name"
            class="app-card rounded-[24px] p-5"
          >
            <h3 class="text-lg font-medium text-[color:var(--text-primary)]">
              {{ org.name }}
            </h3>
            <p class="app-text-muted mt-2 text-sm leading-7">
              {{ org.description }}
            </p>
            <div class="mt-4 flex flex-wrap gap-2">
              <span
                v-for="department in org.departments"
                :key="department"
                class="btn-secondary rounded-full px-3 py-2 text-xs"
              >
                {{ department }}
              </span>
            </div>
          </article>
        </div>
      </PanelCard>

      <PanelCard
        title="工作组与分管关系"
        subtitle="查看工作组负责人、组长和成员规模"
      >
        <div class="grid gap-4 md:grid-cols-2">
          <article
            v-for="group in store.workGroups"
            :key="group.id"
            class="app-card rounded-[22px] p-4"
          >
            <div class="flex items-start justify-between gap-3">
              <div>
                <h3 class="font-medium text-[color:var(--text-primary)]">
                  {{ group.name }}
                </h3>
                <p class="app-text-muted mt-1 text-sm">
                  {{ group.organization }}
                </p>
              </div>
              <span class="app-tag rounded-full px-3 py-1 text-xs">
                {{ group.memberCount }} 人
              </span>
            </div>
            <p class="mt-4 text-sm text-[color:var(--text-primary)]">
              组长：{{ group.leaderName }}
            </p>
            <p class="app-text-muted mt-2 text-sm">
              分管：{{ group.managerNames.join('、') }}
            </p>
          </article>
        </div>
      </PanelCard>
    </section>
  </div>
</template>
