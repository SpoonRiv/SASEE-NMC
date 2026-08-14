<script setup lang="ts">
import {
  Bell,
  CalendarDays,
  ChartColumnBig,
  ClipboardList,
  FolderKanban,
  KeyRound,
  LogOut,
  Menu,
  MoonStar,
  Send,
  Settings2,
  SunMedium,
  TimerReset,
  UsersRound,
  X,
} from '@lucide/vue'
import { computed, markRaw, onUnmounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import automationCollegeLogo from '@/assets/branding/automation-college-logo.png'
import AppBrandHeader from '@/components/common/AppBrandHeader.vue'
import { useTheme } from '@/composables/useTheme'
import { useAppStore } from '@/stores/app'
import { displayBusinessText } from '@/utils/display'
import type { MenuPermissionCode } from '@/types/domain'

const route = useRoute()
const router = useRouter()
const store = useAppStore()
const { isDark, toggleTheme } = useTheme()
const mainContent = ref<HTMLElement | null>(null)
const showCompactNav = ref(false)
const showNotifications = ref(false)
const showPasswordModal = ref(false)
const notificationError = ref('')
const passwordError = ref('')
const passwordSuccess = ref('')
const passwordForm = reactive({
  currentPassword: '',
  nextPassword: '',
  confirmPassword: '',
})

const menuRegistry = [
  {
    label: '组织成员',
    path: '/organization',
    icon: markRaw(UsersRound),
    permission: 'ORGANIZATION',
  },
  {
    label: '宣传需求',
    path: '/activities',
    icon: markRaw(ClipboardList),
    permission: 'ACTIVITIES',
  },
  {
    label: '宣传日历',
    path: '/calendar',
    icon: markRaw(CalendarDays),
    permission: 'CALENDAR',
  },
  {
    label: '任务编排',
    path: '/publish',
    icon: markRaw(Send),
    permission: 'PUBLISH_TASK',
  },
  {
    label: '任务中心',
    path: '/tasks',
    icon: markRaw(FolderKanban),
    permission: 'TASKS',
  },
  {
    label: '工作积分',
    path: '/workhours',
    icon: markRaw(TimerReset),
    permission: 'WORKHOURS',
  },
  {
    label: '统计报表',
    path: '/reports',
    icon: markRaw(ChartColumnBig),
    permission: 'REPORTS',
  },
  {
    label: '流程配置',
    path: '/settings',
    icon: markRaw(Settings2),
    permission: 'SETTINGS',
  },
] satisfies Array<{
  label: string
  path: string
  icon: ReturnType<typeof markRaw>
  permission: MenuPermissionCode
}>

const navItems = computed(() =>
  menuRegistry.filter((item) => store.hasMenuPermission(item.permission)),
)
const themeToggleLabel = computed(() => (isDark.value ? '切换浅色' : '切换深色'))

watch(
  () => route.fullPath,
  () => {
    showCompactNav.value = false
    showNotifications.value = false
    if (mainContent.value) mainContent.value.scrollTop = 0
  },
)

watch([showCompactNav, showNotifications, showPasswordModal], ([isNavigationOpen, isNotificationsOpen, isModalOpen]) => {
  const isOverlayOpen = isNavigationOpen || isNotificationsOpen || isModalOpen
  document.body.style.overflow = isOverlayOpen ? 'hidden' : ''
  if (mainContent.value) mainContent.value.style.overflowY = isOverlayOpen ? 'hidden' : ''
})

onUnmounted(() => {
  document.body.style.overflow = ''
  if (mainContent.value) mainContent.value.style.overflowY = ''
})

function isMenuItemActive(path: string) {
  return route.path === path || route.path.startsWith(`${path}/`)
}

function closeCompactNav() {
  showCompactNav.value = false
}

function openNotifications() {
  showNotifications.value = true
  notificationError.value = ''
}

async function openNotification(notificationId: number, taskId?: number) {
  notificationError.value = ''
  const notification = store.notifications.find((item) => item.id === notificationId)
  try {
    if (notification && !notification.read) await store.markNotificationRead(notificationId)
    showNotifications.value = false
    if (taskId) await router.push({ path: '/tasks', query: { task: String(taskId) } })
  } catch (error) {
    notificationError.value = error instanceof Error ? error.message : '通知状态更新失败。'
  }
}

function openPasswordModal() {
  closeCompactNav()
  showPasswordModal.value = true
  passwordError.value = ''
  passwordSuccess.value = ''
}

function closePasswordModal() {
  showPasswordModal.value = false
  passwordForm.currentPassword = ''
  passwordForm.nextPassword = ''
  passwordForm.confirmPassword = ''
  passwordError.value = ''
  passwordSuccess.value = ''
}

function submitPasswordChange() {
  passwordError.value = ''
  passwordSuccess.value = ''

  if (!passwordForm.currentPassword || !passwordForm.nextPassword || !passwordForm.confirmPassword) {
    passwordError.value = '请完整填写当前密码、新密码和确认密码。'
    return
  }

  if (passwordForm.nextPassword.length < 6) {
    passwordError.value = '新密码至少需要 6 位。'
    return
  }

  if (passwordForm.nextPassword !== passwordForm.confirmPassword) {
    passwordError.value = '两次输入的新密码不一致。'
    return
  }

  passwordError.value = '测试阶段暂不支持自助修改密码，请联系系统管理员处理。'
}

async function handleLogout() {
  store.logout()
  closeCompactNav()
  await router.push('/login')
}
</script>

<template>
  <div class="app-surface h-[100dvh] overflow-hidden">
    <AppBrandHeader>
      <template #leading>
        <button
          type="button"
          class="btn-secondary btn-action inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md lg:hidden"
          aria-label="打开导航菜单"
          aria-controls="compact-navigation"
          :aria-expanded="showCompactNav"
          @click="showCompactNav = true"
        >
          <Menu class="h-5 w-5" />
        </button>
      </template>

      <template #actions>
        <button
          title="通知"
          aria-label="打开通知"
          class="btn-secondary btn-action relative inline-flex h-9 w-9 items-center justify-center rounded-md"
          @click="openNotifications"
        >
          <Bell class="h-[18px] w-[18px]" />
          <span
            v-if="store.unreadNotificationCount"
            class="absolute -top-1 -right-1 flex min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] leading-4 text-white"
          >{{ store.unreadNotificationCount > 9 ? '9+' : store.unreadNotificationCount }}</span>
        </button>
        <button
          title="修改密码"
          aria-label="修改密码"
          class="btn-secondary btn-action hidden h-9 w-9 items-center justify-center rounded-md lg:inline-flex"
          @click="openPasswordModal"
        >
          <KeyRound class="h-[18px] w-[18px]" />
        </button>
        <button
          :title="themeToggleLabel"
          :aria-label="themeToggleLabel"
          class="btn-secondary btn-action inline-flex h-9 w-9 items-center justify-center rounded-md"
          @click="toggleTheme"
        >
          <component
            :is="isDark ? SunMedium : MoonStar"
            class="h-[18px] w-[18px]"
          />
        </button>
        <div
          v-if="store.currentUser"
          class="ml-1 hidden h-9 min-w-0 items-center gap-2.5 border-l border-[color:var(--border-soft)] pl-3 sm:flex"
          aria-label="当前登录用户"
        >
          <div
            class="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-blue-500 to-blue-600 text-sm font-semibold text-white shadow-sm"
            :title="store.currentUser.name"
            aria-hidden="true"
          >
            {{ store.currentUser.name.slice(0, 1) }}
          </div>
          <div class="min-w-0 max-w-[140px] text-left">
            <p
              class="truncate text-[15px] font-semibold leading-5 tracking-[0.01em] text-[color:var(--text-primary)]"
              :title="store.currentUser.name"
            >
              {{ store.currentUser.name }}
            </p>
            <p
              class="mt-0.5 truncate font-mono text-[11px] font-medium leading-4 tracking-[0.04em] text-[color:var(--text-tertiary)]"
              :title="store.currentUser.studentNo"
            >
              {{ store.currentUser.studentNo }}
            </p>
          </div>
          <span class="app-tag hidden shrink-0 rounded-md px-2 py-1 text-[10px] font-medium md:inline-flex">
            {{ store.roleLabel }}
          </span>
          <button
            type="button"
            class="btn-danger btn-action inline-flex h-9 items-center gap-1.5 rounded-md px-2.5 text-xs"
            @click="handleLogout"
          >
            <LogOut class="h-4 w-4" />
            <span class="hidden xl:inline">退出登录</span>
          </button>
        </div>
      </template>
    </AppBrandHeader>

    <aside class="app-sidebar fixed bottom-0 left-0 top-14 z-30 hidden w-60 flex-col lg:flex">
      <div class="min-h-0 flex-1 overflow-y-auto px-3 py-3">
        <nav
          class="space-y-1"
          aria-label="主要导航"
        >
          <RouterLink
            v-for="item in navItems"
            :key="item.path"
            :to="item.path"
            class="app-nav-link flex min-h-10 items-center gap-3 px-3 py-2.5 text-sm font-medium"
            :class="{ 'app-nav-link-active': isMenuItemActive(item.path) }"
            :aria-current="isMenuItemActive(item.path) ? 'page' : undefined"
          >
            <component
              :is="item.icon"
              class="h-[18px] w-[18px] shrink-0"
            />
            <span class="truncate">{{ item.label }}</span>
            <span
              v-if="item.path === '/tasks' && store.todoTaskCount"
              class="app-tag app-nav-badge ml-auto flex min-w-5 shrink-0 items-center justify-center rounded-full px-1.5 text-[10px] font-semibold leading-5"
              :title="`${store.todoTaskCount} 项待办任务`"
            >{{ store.todoTaskCount > 99 ? '99+' : store.todoTaskCount }}</span>
          </RouterLink>
        </nav>
      </div>
    </aside>

    <div class="h-[calc(100dvh-3.5rem)] min-h-0 min-w-0 overflow-hidden lg:pl-60">
      <main
        ref="mainContent"
        class="h-full min-h-0 w-full overflow-hidden px-4 py-3 sm:px-6 lg:px-6"
      >
        <div
          class="app-scroll-area h-full min-h-0 w-full"
          :class="route.name === 'tasks' ? 'overflow-y-auto md:overflow-hidden' : 'overflow-y-auto'"
        >
          <router-view />
        </div>
      </main>
    </div>

    <div
      v-if="showCompactNav"
      class="fixed inset-0 z-50 lg:hidden"
    >
      <button
        type="button"
        class="absolute inset-0 h-full w-full bg-slate-950/45"
        aria-label="关闭导航菜单"
        @click="closeCompactNav"
      />
      <aside
        id="compact-navigation"
        class="app-sidebar absolute inset-y-0 left-0 flex w-[min(86vw,320px)] flex-col"
      >
        <div class="flex h-14 items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4">
          <img
            :src="automationCollegeLogo"
            alt="自动化科学与电气工程学院"
            class="h-10 w-auto max-w-[220px] object-contain dark:brightness-0 dark:invert dark:opacity-90"
          >
          <button
            type="button"
            class="btn-secondary btn-action inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md"
            aria-label="关闭导航菜单"
            @click="closeCompactNav"
          >
            <X class="h-5 w-5" />
          </button>
        </div>

        <div class="min-h-0 flex-1 overflow-y-auto px-3 py-3">
          <nav
            class="space-y-1"
            aria-label="移动端主要导航"
          >
            <RouterLink
              v-for="item in navItems"
              :key="item.path"
              :to="item.path"
              class="app-nav-link flex min-h-11 items-center gap-3 px-3 py-2.5 text-sm font-medium"
              :class="{ 'app-nav-link-active': isMenuItemActive(item.path) }"
              :aria-current="isMenuItemActive(item.path) ? 'page' : undefined"
              @click="closeCompactNav"
            >
              <component
                :is="item.icon"
                class="h-[18px] w-[18px] shrink-0"
              />
              <span class="truncate">{{ item.label }}</span>
              <span
                v-if="item.path === '/tasks' && store.todoTaskCount"
                class="app-tag app-nav-badge ml-auto flex min-w-5 shrink-0 items-center justify-center rounded-full px-1.5 text-[10px] font-semibold leading-5"
                :title="`${store.todoTaskCount} 项待办任务`"
              >{{ store.todoTaskCount > 99 ? '99+' : store.todoTaskCount }}</span>
            </RouterLink>
          </nav>
        </div>

        <div class="border-t border-[color:var(--border-soft)] p-4">
          <div class="flex items-center justify-between gap-3">
            <div class="min-w-0">
              <p class="truncate text-sm font-semibold text-[color:var(--text-primary)]">
                {{ store.currentUser?.name }}
              </p>
              <p class="app-text-muted mt-0.5 truncate text-xs">
                {{ store.currentUser?.postName }} · {{ store.currentUser?.studentNo }}
              </p>
            </div>
            <span class="app-tag shrink-0 rounded-md px-2 py-1 text-[11px] font-medium">
              {{ store.roleLabel }}
            </span>
          </div>
          <div class="mt-4 grid grid-cols-2 gap-2">
            <button
              type="button"
              class="btn-secondary btn-action inline-flex items-center justify-center gap-2 rounded-md px-3 py-2.5 text-sm"
              @click="openPasswordModal"
            >
              <KeyRound class="h-4 w-4" />
              修改密码
            </button>
            <button
              type="button"
              class="btn-danger btn-action inline-flex items-center justify-center gap-2 rounded-md px-3 py-2.5 text-sm"
              @click="handleLogout"
            >
              <LogOut class="h-4 w-4" />
              退出登录
            </button>
          </div>
        </div>
      </aside>
    </div>

    <div
      v-if="showNotifications"
      class="fixed inset-0 z-[60] bg-slate-950/40"
      @click.self="showNotifications = false"
    >
      <aside class="app-panel absolute inset-y-0 right-0 flex w-full max-w-md flex-col rounded-none shadow-2xl">
        <header class="flex items-start justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-4 sm:px-5">
          <div>
            <h2 class="font-semibold text-[color:var(--text-primary)]">
              系统内通知
            </h2>
            <p class="app-text-muted mt-1 text-xs">
              未读 {{ store.unreadNotificationCount }} 条 · 点击通知可进入相关任务
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary h-9 w-9 shrink-0 rounded-md"
            aria-label="关闭通知"
            @click="showNotifications = false"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <p
          v-if="notificationError"
          class="m-3 rounded-md bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200"
          role="alert"
        >
          {{ notificationError }}
        </p>
        <div
          v-if="store.notifications.length"
          class="min-h-0 flex-1 overflow-y-auto p-3"
        >
          <button
            v-for="notification in store.notifications"
            :key="notification.id"
            type="button"
            class="mb-2 w-full rounded-lg border p-3 text-left transition"
            :class="notification.read ? 'border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] opacity-75' : 'border-blue-300 bg-blue-50 dark:border-blue-800 dark:bg-blue-950/25'"
            @click="openNotification(notification.id, notification.taskId)"
          >
            <div class="flex items-start justify-between gap-3">
              <strong class="text-sm font-medium text-[color:var(--text-primary)]">{{ displayBusinessText(notification.title) }}</strong>
              <span
                v-if="!notification.read"
                class="mt-1 size-2 shrink-0 rounded-full bg-blue-500"
              />
            </div>
            <p class="app-text-muted mt-1.5 text-xs leading-5">
              {{ displayBusinessText(notification.message) }}
            </p>
            <p class="app-text-soft mt-2 text-[11px]">
              {{ notification.createdAt }}
            </p>
          </button>
        </div>
        <div
          v-else
          class="flex min-h-0 flex-1 items-center justify-center px-6 text-center text-sm text-[color:var(--text-secondary)]"
        >
          当前没有系统内通知。
        </div>
      </aside>
    </div>

    <div
      v-if="showPasswordModal"
      class="fixed inset-0 z-[60] flex items-end justify-center bg-slate-950/45 px-0 sm:items-center sm:px-4"
      @click.self="closePasswordModal"
      @keydown.esc="closePasswordModal"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="password-dialog-title"
        class="app-panel max-h-[90vh] w-full max-w-md overflow-y-auto rounded-t-xl sm:rounded-lg"
      >
        <header class="flex items-start justify-between gap-3 border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2
              id="password-dialog-title"
              class="font-semibold text-[color:var(--text-primary)]"
            >
              修改密码
            </h2>
            <p class="app-text-muted mt-1 text-sm">
              请填写当前密码和新的登录密码。
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary btn-action inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md"
            aria-label="关闭修改密码弹窗"
            @click="closePasswordModal"
          >
            <X class="h-4 w-4" />
          </button>
        </header>

        <form
          class="p-5"
          @submit.prevent="submitPasswordChange"
        >
          <div class="space-y-4">
            <label class="block">
              <span class="app-text-muted mb-1.5 block text-sm">当前密码</span>
              <input
                v-model="passwordForm.currentPassword"
                type="password"
                autocomplete="current-password"
                class="app-input w-full rounded-md px-3 py-2.5 text-sm"
              >
            </label>
            <label class="block">
              <span class="app-text-muted mb-1.5 block text-sm">新密码</span>
              <input
                v-model="passwordForm.nextPassword"
                type="password"
                autocomplete="new-password"
                class="app-input w-full rounded-md px-3 py-2.5 text-sm"
              >
            </label>
            <label class="block">
              <span class="app-text-muted mb-1.5 block text-sm">确认新密码</span>
              <input
                v-model="passwordForm.confirmPassword"
                type="password"
                autocomplete="new-password"
                class="app-input w-full rounded-md px-3 py-2.5 text-sm"
              >
            </label>
          </div>

          <p
            v-if="passwordError"
            class="mt-4 text-sm text-rose-600 dark:text-rose-300"
          >
            {{ passwordError }}
          </p>
          <p
            v-if="passwordSuccess"
            class="mt-4 text-sm text-emerald-600 dark:text-emerald-300"
          >
            {{ passwordSuccess }}
          </p>

          <div class="mt-6 flex justify-end gap-2 border-t border-[color:var(--border-soft)] pt-4">
            <button
              type="button"
              class="btn-secondary btn-action rounded-md px-4 py-2.5 text-sm"
              @click="closePasswordModal"
            >
              取消
            </button>
            <button
              type="submit"
              class="btn-primary btn-action rounded-md px-4 py-2.5 text-sm"
            >
              保存密码
            </button>
          </div>
        </form>
      </section>
    </div>
  </div>
</template>
