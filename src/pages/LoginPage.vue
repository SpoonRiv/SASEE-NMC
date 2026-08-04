<script setup lang="ts">
import { CalendarDays, ListChecks, MoonStar, ShieldCheck, SunMedium } from '@lucide/vue'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import automationCollegeLogo from '@/assets/branding/automation-college-logo.png'
import { useTheme } from '@/composables/useTheme'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const store = useAppStore()
const { isDark, toggleTheme } = useTheme()
const account = ref('')
const password = ref('')
const errorMessage = ref('')
const themeToggleLabel = computed(() => (isDark.value ? '切换浅色' : '切换深色'))

async function handleLogin() {
  if (!account.value.trim() || !password.value.trim()) {
    errorMessage.value = '请输入账号（学号或工号），并填写密码。'
    return
  }

  const success = await store.login(account.value, password.value)
  if (!success) {
    errorMessage.value = '登录失败，请核对学号或工号、密码，或确认成员表已同步到系统。'
    return
  }
  errorMessage.value = ''
  router.push('/tasks')
}
</script>

<template>
  <div class="app-surface flex min-h-screen flex-col">
    <header class="app-topbar">
      <div class="mx-auto flex h-16 w-full max-w-[1200px] items-center justify-between gap-4 px-4 sm:px-6">
        <img
          :src="automationCollegeLogo"
          alt="自动化科学与电气工程学院"
          class="h-10 w-auto max-w-[240px] object-contain"
        >
        <button
          type="button"
          :title="themeToggleLabel"
          :aria-label="themeToggleLabel"
          class="btn-secondary btn-action inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md"
          @click="toggleTheme"
        >
          <component
            :is="isDark ? SunMedium : MoonStar"
            class="h-[18px] w-[18px]"
          />
        </button>
      </div>
    </header>

    <main class="mx-auto grid w-full max-w-[1000px] flex-1 items-center gap-10 px-4 py-8 sm:px-6 lg:grid-cols-[1fr_420px]">
      <section class="hidden lg:block">
        <p class="text-sm font-medium text-[color:var(--accent)]">
          SASEE · 协同工作台
        </p>
        <h1 class="mt-3 text-3xl font-semibold tracking-tight text-[color:var(--text-primary)]">
          学生工作新闻媒体中心
        </h1>
        <p class="app-text-muted mt-3 max-w-lg text-sm leading-7">
          将组织权限、宣传排期、任务执行、工时与归档统一到一套清晰的办公流程中。
        </p>
        <ul class="mt-7 grid gap-3 text-sm text-[color:var(--text-secondary)]">
          <li class="flex items-center gap-3">
            <ShieldCheck class="h-5 w-5 text-[color:var(--accent)]" />
            按身份配置菜单与组织权限
          </li>
          <li class="flex items-center gap-3">
            <CalendarDays class="h-5 w-5 text-[color:var(--accent)]" />
            全员共享只读宣传日历
          </li>
          <li class="flex items-center gap-3">
            <ListChecks class="h-5 w-5 text-[color:var(--accent)]" />
            任务进度、工时与归档闭环
          </li>
        </ul>
      </section>

      <section class="app-panel w-full overflow-hidden">
        <header class="border-b border-[color:var(--border-soft)] px-5 py-4">
          <p class="app-text-soft text-xs font-medium tracking-wide">
            账号登录
          </p>
          <h2 class="mt-1 text-xl font-semibold tracking-tight text-[color:var(--text-primary)]">
            欢迎进入工作台
          </h2>
          <p class="app-text-muted mt-1 text-sm">
            使用已录入的学号或工号登录。
          </p>
        </header>

        <form
          class="space-y-4 p-5"
          @submit.prevent="handleLogin"
        >
          <label class="block">
            <span class="mb-1.5 block text-sm text-[color:var(--text-secondary)]">学号或工号</span>
            <input
              v-model="account"
              class="app-input h-10 w-full px-3 text-sm"
              autocomplete="username"
              placeholder="请输入学号或工号"
            >
          </label>
          <label class="block">
            <span class="mb-1.5 block text-sm text-[color:var(--text-secondary)]">密码</span>
            <input
              v-model="password"
              type="password"
              class="app-input h-10 w-full px-3 text-sm"
              autocomplete="current-password"
              placeholder="请输入密码"
            >
          </label>

          <p
            v-if="errorMessage"
            class="rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-600 dark:border-rose-900/60 dark:bg-rose-950/30 dark:text-rose-200"
            role="alert"
          >
            {{ errorMessage }}
          </p>

          <button
            type="submit"
            class="btn-primary btn-action h-10 w-full rounded-md px-4 text-sm font-medium"
          >
            登录并进入系统
          </button>
        </form>
      </section>
    </main>

    <footer class="app-text-soft px-4 pb-5 text-center text-xs">
      学生工作新闻媒体中心 · 内部协同系统
    </footer>
  </div>
</template>
