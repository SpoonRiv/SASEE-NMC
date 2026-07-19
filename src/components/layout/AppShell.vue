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
  SunMedium,
  Settings2,
  ShieldCheck,
  TimerReset,
  X,
} from '@lucide/vue'
import { computed, markRaw, reactive, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import automationCollegeLogo from '@/assets/branding/automation-college-logo.png'
import { useDevice } from '@/composables/useDevice'
import { useTheme } from '@/composables/useTheme'
import { useAppStore } from '@/stores/app'

const route = useRoute()
const router = useRouter()
const store = useAppStore()
const { isMobile } = useDevice()
const { isDark, toggleTheme } = useTheme()
const showMobileNav = ref(false)
const showPasswordModal = ref(false)
const passwordError = ref('')
const passwordSuccess = ref('')
const passwordForm = reactive({
  currentPassword: '',
  nextPassword: '',
  confirmPassword: '',
})

const workHourNavLabel = computed(() => (store.roleCapabilities.canReviewWorkHours ? '工时审核' : '工时填报'))
const navItems = computed(() =>
  [
    { label: '组织权限', path: '/organization', icon: markRaw(ShieldCheck), visible: store.roleCapabilities.canViewOrganization },
    { label: '活动管理', path: '/activities', icon: markRaw(BriefcaseBusiness), visible: store.currentUser?.role !== 'CORE_MEMBER' },
    { label: '宣传日历', path: '/calendar', icon: markRaw(CalendarDays), visible: true },
    { label: '任务中心', path: '/tasks', icon: markRaw(FolderKanban), visible: true },
    {
      label: workHourNavLabel.value,
      path: '/workhours',
      icon: markRaw(TimerReset),
      visible: store.roleCapabilities.canReviewWorkHours || store.currentUser?.role === 'LEADER',
    },
    { label: '统计报表', path: '/reports', icon: markRaw(ChartColumnBig), visible: store.roleCapabilities.canViewReports },
    { label: '流程配置', path: '/settings', icon: markRaw(Settings2), visible: store.roleCapabilities.canViewSettings },
  ].filter((item) => item.visible),
)

const themeToggleLabel = computed(() => (isDark.value ? '切换浅色' : '切换深色'))
const mobileNavItems = computed(() => {
  const preferredPaths =
    store.currentUser?.role === 'COUNSELOR'
      ? ['/calendar', '/organization', '/tasks', '/reports']
      : store.currentUser?.role === 'MINISTER'
        ? ['/calendar', '/activities', '/tasks', '/workhours']
        : store.currentUser?.role === 'LEADER'
          ? ['/calendar', '/tasks', '/workhours']
          : ['/calendar', '/tasks']

  return preferredPaths
    .map((path) => navItems.value.find((item) => item.path === path))
    .filter((item): item is NonNullable<typeof item> => Boolean(item))
    .slice(0, 4)
})

function openPasswordModal() {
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
}

function submitPasswordChange() {
  passwordError.value = ''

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

  passwordSuccess.value = '密码修改成功，请使用新密码重新登录。'
  passwordForm.currentPassword = ''
  passwordForm.nextPassword = ''
  passwordForm.confirmPassword = ''
}

async function handleLogout() {
  store.logout()
  showMobileNav.value = false
  await router.push('/login')
}
</script>

<template>
  <div class="app-surface min-h-screen">
    <header class="border-b border-[color:var(--border-soft)] bg-white/82 backdrop-blur dark:bg-slate-950/82">
      <div class="mx-auto flex max-w-[1600px] flex-col gap-4 px-3 py-3 sm:px-4 lg:px-6">
        <div class="flex items-center justify-between gap-4">
          <div class="flex items-center gap-4">
            <img
              :src="automationCollegeLogo"
              alt="自动化科学与电气工程学院"
              class="h-14 w-auto max-w-full shrink-0 object-contain sm:h-16"
            >
            <div>
              <h1 class="text-xl font-semibold tracking-tight text-[color:var(--text-primary)] sm:text-2xl">
                学生工作新闻媒体中心
              </h1>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-end gap-3">
            <button
              title="修改密码"
              aria-label="修改密码"
              class="btn-secondary btn-action inline-flex h-14 w-14 items-center justify-center rounded-2xl text-sm"
              @click="openPasswordModal"
            >
              <KeyRound class="h-5 w-5" />
            </button>
            <button
              title="退出登录"
              aria-label="退出登录"
              class="btn-danger btn-action inline-flex h-14 w-14 items-center justify-center rounded-2xl text-sm"
              @click="handleLogout"
            >
              <LogOut class="h-5 w-5" />
            </button>
            <button
              :title="themeToggleLabel"
              :aria-label="themeToggleLabel"
              class="btn-secondary btn-action inline-flex h-14 w-14 items-center justify-center rounded-2xl text-sm"
              @click="toggleTheme"
            >
              <component
                :is="isDark ? SunMedium : MoonStar"
                class="h-5 w-5"
              />
            </button>
            <button
              v-if="isMobile"
              class="btn-secondary btn-action inline-flex rounded-2xl p-3"
              @click="showMobileNav = !showMobileNav"
            >
              <Menu class="h-5 w-5" />
            </button>
          </div>
        </div>
      </div>
    </header>

    <div class="mx-auto flex min-h-[calc(100vh-96px)] max-w-[1600px] gap-6 px-3 py-3 sm:px-4 lg:px-6">
      <aside class="app-panel hidden w-[280px] shrink-0 rounded-[32px] p-6 lg:flex lg:flex-col">
        <div class="app-card rounded-[24px] p-5">
          <div class="min-w-0">
            <div class="flex flex-col justify-center gap-2">
              <div class="flex items-center justify-between gap-3">
                <span class="min-w-0 flex-1 truncate text-lg font-semibold text-[color:var(--text-primary)]">{{ store.currentUser?.name }}</span>
                <span class="app-tag inline-flex h-9 w-[68px] shrink-0 items-center justify-center rounded-full px-2 py-1 text-[13px] whitespace-nowrap">
                  {{ store.roleLabel }}
                </span>
              </div>
              <p class="app-text-muted text-sm leading-6 whitespace-nowrap">
                学号 {{ store.currentUser?.studentNo }}
              </p>
            </div>
          </div>
        </div>

        <div class="app-card mt-4 rounded-[24px] p-4">
          <div class="flex items-center gap-3">
            <BellDot class="h-5 w-5 text-amber-500 dark:text-amber-300" />
            <div class="text-sm">
              <span class="app-text-muted">待办</span>
              <span class="ml-2 font-semibold text-[color:var(--text-primary)]">{{ store.todoTaskCount }}</span>
            </div>
          </div>
        </div>

        <nav class="mt-6 space-y-2">
          <RouterLink
            v-for="item in navItems"
            :key="item.path"
            :to="item.path"
            class="flex items-center gap-3 rounded-2xl px-4 py-3 text-sm transition"
            :class="route.path.startsWith(item.path) ? 'app-card text-[color:var(--text-primary)]' : 'app-text-muted hover:bg-[var(--accent-soft)]'"
          >
            <component
              :is="item.icon"
              class="h-4 w-4"
            />
            <span>{{ item.label }}</span>
          </RouterLink>
        </nav>
      </aside>

      <main class="flex-1 pb-20 lg:pb-0">
        <div
          v-if="isMobile && showMobileNav"
          class="app-card mb-4 grid grid-cols-2 gap-2 rounded-[24px] p-3 sm:mb-6"
        >
          <RouterLink
            v-for="item in navItems"
            :key="item.path"
            :to="item.path"
            class="flex items-center gap-2 rounded-2xl px-3 py-3 text-sm"
            :class="route.path.startsWith(item.path) ? 'app-card-strong' : 'btn-secondary'"
            @click="showMobileNav = false"
          >
            <component
              :is="item.icon"
              class="h-4 w-4"
            />
            <span>{{ item.label }}</span>
          </RouterLink>
        </div>

        <section class="mb-4 grid gap-3 sm:gap-4 lg:hidden">
          <div class="app-card rounded-[24px] px-4 py-4">
            <div class="flex items-center justify-between gap-3">
              <div>
                <p class="app-text-soft text-xs uppercase tracking-[0.22em]">
                  当前登录
                </p>
                <p class="mt-2 font-semibold text-[color:var(--text-primary)]">
                  {{ store.currentUser?.name }}（{{ store.currentUser?.studentNo }}）
                </p>
                <p class="app-text-muted mt-1 text-sm">
                  {{ store.currentUser?.postName }} · {{ store.currentUser?.organization }}
                </p>
                <p class="app-text-muted mt-2 text-sm">
                  {{ store.roleSummary }}
                </p>
              </div>
              <div class="app-tag rounded-full px-3 py-1 text-xs">
                {{ store.roleLabel }}
              </div>
            </div>
          </div>
        </section>

        <slot />
      </main>
    </div>

    <nav
      v-if="isMobile"
      class="app-panel fixed inset-x-3 bottom-3 z-20 rounded-[24px] px-3 py-2 lg:hidden"
    >
      <div class="grid grid-cols-4 gap-1">
        <RouterLink
          v-for="item in mobileNavItems"
          :key="item.path"
          :to="item.path"
          class="flex flex-col items-center gap-1 rounded-2xl px-2 py-2 text-[11px]"
          :class="route.path.startsWith(item.path) ? 'app-card-strong' : 'app-text-muted'"
        >
          <component
            :is="item.icon"
            class="h-4 w-4"
          />
          <span>{{ item.label }}</span>
        </RouterLink>
      </div>
    </nav>

    <div
      v-if="showPasswordModal"
      class="fixed inset-0 z-40 flex items-center justify-center bg-slate-950/35 px-4 backdrop-blur-sm"
    >
      <div class="app-panel w-full max-w-md rounded-[28px] p-6">
        <div class="flex items-start justify-between gap-3">
          <div>
            <p class="text-sm font-medium text-[color:var(--text-primary)]">
              修改密码
            </p>
            <p class="app-text-muted mt-2 text-sm">
              请填写当前密码和新的登录密码。
            </p>
          </div>
          <button
            class="btn-secondary btn-action rounded-2xl p-2"
            @click="closePasswordModal"
          >
            <X class="h-4 w-4" />
          </button>
        </div>

        <div class="mt-6 space-y-4">
          <input
            v-model="passwordForm.currentPassword"
            type="password"
            class="app-input w-full rounded-2xl px-4 py-3 text-sm"
            placeholder="当前密码"
          >
          <input
            v-model="passwordForm.nextPassword"
            type="password"
            class="app-input w-full rounded-2xl px-4 py-3 text-sm"
            placeholder="新密码"
          >
          <input
            v-model="passwordForm.confirmPassword"
            type="password"
            class="app-input w-full rounded-2xl px-4 py-3 text-sm"
            placeholder="确认新密码"
          >
        </div>

        <p
          v-if="passwordError"
          class="mt-4 text-sm text-rose-500 dark:text-rose-300"
        >
          {{ passwordError }}
        </p>
        <p
          v-if="passwordSuccess"
          class="mt-4 text-sm text-emerald-600 dark:text-emerald-300"
        >
          {{ passwordSuccess }}
        </p>

        <div class="mt-6 flex justify-end gap-3">
          <button
            class="btn-secondary btn-action rounded-2xl px-4 py-3 text-sm"
            @click="closePasswordModal"
          >
            取消
          </button>
          <button
            class="btn-primary btn-action rounded-2xl px-4 py-3 text-sm"
            @click="submitPasswordChange"
          >
            保存密码
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
