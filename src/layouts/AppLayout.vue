<script setup lang="ts">
import {
  BellDot,
  BriefcaseBusiness,
  CalendarDays,
  ChartColumnBig,
  FolderKanban,
  KeyRound,
  LogOut,
  Menu,
  MoonStar,
  Send,
  Settings2,
  ShieldCheck,
  SunMedium,
  TimerReset,
  X,
} from '@lucide/vue'
import { computed, markRaw, onUnmounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import automationCollegeLogo from '@/assets/branding/automation-college-logo.png'
import { useTheme } from '@/composables/useTheme'
import { useAppStore } from '@/stores/app'
import type { MenuPermissionCode } from '@/types/domain'

const route = useRoute()
const router = useRouter()
const store = useAppStore()
const { isDark, toggleTheme } = useTheme()
const showCompactNav = ref(false)
const showPasswordModal = ref(false)
const passwordError = ref('')
const passwordSuccess = ref('')
const passwordForm = reactive({
  currentPassword: '',
  nextPassword: '',
  confirmPassword: '',
})

const menuRegistry = [
  {
    label: '组织权限',
    path: '/organization',
    icon: markRaw(ShieldCheck),
    permission: 'ORGANIZATION',
  },
  {
    label: '活动管理',
    path: '/activities',
    icon: markRaw(BriefcaseBusiness),
    permission: 'ACTIVITIES',
  },
  {
    label: '宣传日历',
    path: '/calendar',
    icon: markRaw(CalendarDays),
    permission: 'CALENDAR',
  },
  {
    label: '发布任务',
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
    label: '工时管理',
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
const currentMenuItem = computed(() =>
  menuRegistry.find(
    (item) => route.path === item.path || route.path.startsWith(`${item.path}/`),
  ),
)
const themeToggleLabel = computed(() => (isDark.value ? '切换浅色' : '切换深色'))

watch(
  () => route.fullPath,
  () => {
    showCompactNav.value = false
  },
)

watch([showCompactNav, showPasswordModal], ([isNavigationOpen, isModalOpen]) => {
  document.body.style.overflow = isNavigationOpen || isModalOpen ? 'hidden' : ''
})

onUnmounted(() => {
  document.body.style.overflow = ''
})

function isMenuItemActive(path: string) {
  return route.path === path || route.path.startsWith(`${path}/`)
}

function closeCompactNav() {
  showCompactNav.value = false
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
  <div class="app-surface min-h-screen">
    <aside class="app-sidebar fixed inset-y-0 left-0 z-40 hidden w-60 flex-col lg:flex">
      <div class="flex h-16 items-center border-b border-[color:var(--border-soft)] px-5">
        <img
          :src="automationCollegeLogo"
          alt="自动化科学与电气工程学院"
          class="h-10 w-auto max-w-full object-contain"
        >
      </div>

      <div class="min-h-0 flex-1 overflow-y-auto px-3 py-4">
        <p class="app-text-soft px-3 pb-2 text-[11px] font-semibold tracking-[0.16em]">
          协同工作台
        </p>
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
          </RouterLink>
        </nav>
      </div>

      <div class="border-t border-[color:var(--border-soft)] px-4 py-4">
        <div class="flex items-center justify-between gap-3">
          <div class="min-w-0">
            <p class="truncate text-sm font-semibold text-[color:var(--text-primary)]">
              {{ store.currentUser?.name }}
            </p>
            <p class="app-text-muted mt-0.5 truncate text-xs">
              {{ store.currentUser?.studentNo }}
            </p>
          </div>
          <span class="app-tag shrink-0 rounded-md px-2 py-1 text-[11px] font-medium">
            {{ store.roleLabel }}
          </span>
        </div>
        <div class="app-text-muted mt-3 flex items-center gap-2 border-t border-[color:var(--border-soft)] pt-3 text-xs">
          <BellDot class="h-4 w-4 text-amber-500 dark:text-amber-300" />
          <span>当前待办</span>
          <strong class="ml-auto text-[color:var(--text-primary)]">{{ store.todoTaskCount }}</strong>
        </div>
      </div>
    </aside>

    <div class="min-h-screen min-w-0 lg:pl-60">
      <header class="app-topbar sticky top-0 z-30">
        <div class="flex h-16 items-center justify-between gap-3 px-4 sm:px-6 lg:px-8">
          <div class="flex min-w-0 items-center gap-3">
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
            <div class="min-w-0">
              <p class="truncate text-base font-semibold text-[color:var(--text-primary)]">
                {{ currentMenuItem?.label || '学生工作新闻媒体中心' }}
              </p>
              <p class="app-text-soft hidden truncate text-xs sm:block">
                任务、工时与宣传归档协同管理
              </p>
            </div>
          </div>

          <div class="flex shrink-0 items-center gap-2">
            <div class="mr-1 hidden text-right md:block">
              <p class="text-sm font-medium text-[color:var(--text-primary)]">
                {{ store.currentUser?.name }}
              </p>
              <p class="app-text-soft text-xs">
                {{ store.roleLabel }}
              </p>
            </div>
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
            <button
              title="修改密码"
              aria-label="修改密码"
              class="btn-secondary btn-action hidden h-9 w-9 items-center justify-center rounded-md lg:inline-flex"
              @click="openPasswordModal"
            >
              <KeyRound class="h-[18px] w-[18px]" />
            </button>
            <button
              title="退出登录"
              aria-label="退出登录"
              class="btn-danger btn-action hidden h-9 w-9 items-center justify-center rounded-md lg:inline-flex"
              @click="handleLogout"
            >
              <LogOut class="h-[18px] w-[18px]" />
            </button>
          </div>
        </div>
      </header>

      <main class="mx-auto min-h-[calc(100vh-64px)] w-full max-w-[1500px] px-4 py-5 sm:px-6 sm:py-6 lg:px-8">
        <router-view />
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
        <div class="flex h-16 items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4">
          <img
            :src="automationCollegeLogo"
            alt="自动化科学与电气工程学院"
            class="h-9 w-auto max-w-[230px] object-contain"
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

        <div class="min-h-0 flex-1 overflow-y-auto px-3 py-4">
          <p class="app-text-soft px-3 pb-2 text-[11px] font-semibold tracking-[0.16em]">
            协同工作台
          </p>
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
              <span>{{ item.label }}</span>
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
