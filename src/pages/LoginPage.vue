<script setup lang="ts">
import { CalendarDays, ListChecks, MoonStar, ShieldCheck, SunMedium } from '@lucide/vue'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppBrandHeader from '@/components/common/AppBrandHeader.vue'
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
  <div class="app-surface flex h-[100dvh] min-h-0 flex-col overflow-hidden">
    <AppBrandHeader>
      <template #leading>
        <span
          class="h-9 w-9 shrink-0 lg:hidden"
          aria-hidden="true"
        />
      </template>

      <template #actions>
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
      </template>
    </AppBrandHeader>

    <main class="flex min-h-0 flex-1 items-center justify-center overflow-y-auto px-4 py-5 sm:px-6 lg:px-8">
      <div class="app-panel grid w-full max-w-[440px] overflow-hidden lg:max-w-[960px] lg:grid-cols-[1.05fr_0.95fr]">
        <section class="hidden border-r border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-8 lg:flex lg:flex-col lg:justify-center">
          <p class="text-sm font-medium text-[color:var(--accent)]">
            SASEE · 协同工作台
          </p>
          <h1 class="mt-3 text-3xl font-semibold tracking-tight text-[color:var(--text-primary)]">
            学生工作新闻媒体中心
          </h1>
          <p class="app-text-muted mt-3 max-w-lg text-sm leading-7">
            将组织成员、宣传排期、任务执行、工作积分与归档统一到一套清晰的办公流程中。
          </p>
          <ul class="mt-7 grid gap-3 text-sm text-[color:var(--text-secondary)]">
            <li class="flex items-center gap-3">
              <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
                <ShieldCheck class="h-[18px] w-[18px]" />
              </span>
              管理组织成员与身份菜单
            </li>
            <li class="flex items-center gap-3">
              <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
                <CalendarDays class="h-[18px] w-[18px]" />
              </span>
              全员共享只读宣传日历
            </li>
            <li class="flex items-center gap-3">
              <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-[color:var(--accent-soft)] text-[color:var(--accent)]">
                <ListChecks class="h-[18px] w-[18px]" />
              </span>
              任务进度、工作积分与归档闭环
            </li>
          </ul>
        </section>

        <section class="flex min-w-0 flex-col justify-center">
          <header class="border-b border-[color:var(--border-soft)] px-5 py-5 sm:px-6">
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
            class="space-y-4 p-5 sm:p-6"
            @submit.prevent="handleLogin"
          >
            <label class="block">
              <span class="mb-1.5 block text-sm text-[color:var(--text-secondary)]">学号或工号</span>
              <input
                v-model="account"
                class="app-input h-11 w-full px-3 text-sm"
                autocomplete="username"
                placeholder="请输入学号或工号"
              >
            </label>
            <label class="block">
              <span class="mb-1.5 block text-sm text-[color:var(--text-secondary)]">密码</span>
              <input
                v-model="password"
                type="password"
                class="app-input h-11 w-full px-3 text-sm"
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
              class="btn-primary btn-action h-11 w-full rounded-md px-4 text-sm font-medium"
            >
              登录并进入系统
            </button>
          </form>
        </section>
      </div>
    </main>

    <footer class="app-text-soft shrink-0 px-4 pb-4 text-center text-xs">
      学生工作新闻媒体中心 · 内部协同系统
    </footer>
  </div>
</template>
