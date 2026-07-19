<script setup lang="ts">
import {
  BadgeCheck,
  BellDot,
  BriefcaseBusiness,
  ChartColumnBig,
  FolderKanban,
  KeyRound,
  LayoutDashboard,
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
const { deviceLabel, isMobile } = useDevice()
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

const navItems = computed(() =>
  [
    { label: '工作台', path: '/dashboard', icon: markRaw(LayoutDashboard), visible: true },
    { label: '组织权限', path: '/organization', icon: markRaw(ShieldCheck), visible: store.roleCapabilities.canViewOrganization },
    { label: '活动管理', path: '/activities', icon: markRaw(BriefcaseBusiness), visible: store.currentUser?.role !== 'CORE_MEMBER' },
    { label: '任务中心', path: '/tasks', icon: markRaw(FolderKanban), visible: true },
    { label: '工时审核', path: '/workhours', icon: markRaw(TimerReset), visible: store.roleCapabilities.canReviewWorkHours },
    { label: '统计报表', path: '/reports', icon: markRaw(ChartColumnBig), visible: store.roleCapabilities.canViewReports },
    { label: '流程配置', path: '/settings', icon: markRaw(Settings2), visible: store.roleCapabilities.canViewSettings },
  ].filter((item) => item.visible),
)

const pageTitle = computed(() => navItems.value.find((item) => route.path.startsWith(item.path))?.label ?? '自动化科学与电气工程学院学生工作新闻媒体中心')
const headerSecondaryLabel = computed(() => (store.roleCapabilities.canReviewWorkHours ? '已完成' : '我的完成'))
const mobileNavItems = computed(() => {
  const preferredPaths =
    store.currentUser?.role === 'COUNSELOR'
      ? ['/dashboard', '/activities', '/tasks', '/reports']
      : store.currentUser?.role === 'MINISTER'
        ? ['/dashboard', '/activities', '/tasks', '/workhours']
        : ['/dashboard', '/activities', '/tasks', '/workhours']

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
        <div class="flex items-start justify-between gap-4">
          <div class="flex items-center gap-3">
            <img
              :src="automationCollegeLogo"
              alt="自动化科学与电气工程学院"
              class="h-11 w-auto max-w-full object-contain sm:h-12"
            >
            <div>
              <p class="text-xs uppercase tracking-[0.32em] text-[color:var(--accent)]">
                Automation School
              </p>
              <h1 class="mt-1 text-lg font-semibold tracking-tight text-[color:var(--text-primary)] sm:text-xl">
                自动化科学与电气工程学院学生工作新闻媒体中心
              </h1>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-end gap-3">
            <div class="app-card flex items-center gap-3 rounded-[22px] px-4 py-3">
              <div class="flex h-11 w-11 items-center justify-center rounded-full bg-[color:var(--accent-soft)] text-sm font-semibold text-[color:var(--accent)]">
                {{ store.currentUser?.name?.slice(0, 1) || '用' }}
              </div>
              <div class="text-sm">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="font-semibold text-[color:var(--text-primary)]">{{ store.currentUser?.name }}</span>
                  <span class="app-tag rounded-full px-3 py-1 text-xs">
                    {{ store.roleLabel }}
                  </span>
                  <span class="inline-flex items-center gap-1 text-xs text-[color:var(--accent)]">
                    <BadgeCheck class="h-3.5 w-3.5" />
                    {{ store.currentUser?.postName }}
                  </span>
                </div>
                <p class="app-text-muted mt-1">
                  学号 {{ store.currentUser?.studentNo }} · {{ store.currentUser?.organization }}
                </p>
              </div>
            </div>

            <button
              class="btn-secondary btn-action inline-flex items-center gap-2 rounded-2xl px-4 py-3 text-sm"
              @click="openPasswordModal"
            >
              <KeyRound class="h-4 w-4" />
              修改密码
            </button>
            <button
              class="btn-danger btn-action inline-flex items-center gap-2 rounded-2xl px-4 py-3 text-sm"
              @click="handleLogout"
            >
              <LogOut class="h-4 w-4" />
              退出登录
            </button>
            <button
              class="btn-secondary btn-action inline-flex items-center justify-center gap-2 rounded-2xl px-4 py-3 text-sm"
              @click="toggleTheme"
            >
              <component
                :is="isDark ? SunMedium : MoonStar"
                class="h-4 w-4"
              />
              {{ isDark ? '切换浅色' : '切换深色' }}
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
        <div class="app-card-strong rounded-[24px] p-5">
          <p class="text-xs uppercase tracking-[0.36em] text-white/72">
            使用范围
          </p>
          <h2 class="mt-3 text-2xl font-semibold tracking-tight">
            学院学生工作新闻宣传
          </h2>
          <p class="mt-3 text-sm leading-6 text-white/82">
            统一服务活动策划、任务执行、工时统计、成果归档和新闻发布链接沉淀。
          </p>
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

        <div class="app-card mt-auto rounded-[24px] p-4">
          <div class="flex items-center justify-between gap-3">
            <p class="app-text-soft text-xs uppercase tracking-[0.3em]">
              岗位说明
            </p>
            <span class="app-tag rounded-full px-3 py-1 text-xs">
              {{ store.roleLabel }}
            </span>
          </div>
          <div class="mt-3">
            <div class="text-lg font-medium text-[color:var(--text-primary)]">
              {{ store.currentUser?.postName }}
            </div>
            <div class="app-text-muted text-sm">
              {{ store.currentUser?.organization }}
            </div>
            <p class="app-text-muted mt-3 text-sm">
              {{ store.roleSummary }}
            </p>
          </div>
        </div>
      </aside>

      <main class="flex-1 pb-20 lg:pb-0">
        <header class="app-panel mb-4 rounded-[28px] px-4 py-4 sm:mb-6 sm:px-6 sm:py-5">
          <div class="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
            <div class="flex items-start justify-between gap-3 sm:items-center">
              <div>
                <p class="text-xs uppercase tracking-[0.32em] text-[color:var(--accent)]">
                  Automation School
                </p>
                <h2 class="mt-2 text-2xl font-semibold tracking-tight sm:text-3xl">
                  {{ pageTitle }}
                </h2>
                <p class="app-text-muted mt-2 text-sm">
                  面向自动化科学与电气工程学院学生工作新闻宣传业务，支持 {{ deviceLabel === 'mobile' ? '手机端' : deviceLabel === 'tablet' ? '平板端' : '桌面端' }} 协同处理。
                </p>
              </div>
            </div>

            <div class="flex flex-col gap-3 sm:flex-row">
              <div class="app-card inline-flex items-center gap-3 rounded-[24px] px-4 py-3">
                <BellDot class="h-5 w-5 text-amber-500 dark:text-amber-300" />
                <div class="text-sm">
                  <span class="app-text-muted">待办</span>
                  <span class="ml-2 font-semibold text-[color:var(--text-primary)]">{{ store.todoTaskCount }}</span>
                  <span class="app-text-muted ml-3">{{ headerSecondaryLabel }}</span>
                  <span class="ml-2 font-semibold text-[color:var(--text-primary)]">{{ store.completedTaskCount }}</span>
                </div>
              </div>

            </div>
          </div>

          <div
            v-if="isMobile && showMobileNav"
            class="app-card mt-4 grid grid-cols-2 gap-2 rounded-[24px] p-3"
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
        </header>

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
