<script setup lang="ts">
import { MoonStar, SunMedium } from '@lucide/vue'
import { ref } from 'vue'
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

async function handleLogin() {
  if (!account.value.trim() || !password.value.trim()) {
    errorMessage.value = '请输入姓名或学号，并填写密码。'
    return
  }

  const success = await store.login(account.value, password.value)
  if (!success) {
    errorMessage.value = '登录失败，请核对姓名或学号、密码，或确认成员表已同步到系统。'
    return
  }
  errorMessage.value = ''
  router.push('/tasks')
}
</script>

<template>
  <div class="app-surface relative min-h-screen px-4 py-6 sm:px-6 sm:py-10">
    <div class="absolute inset-x-0 top-0">
      <div class="mx-auto flex max-w-[1600px] items-center justify-between px-3 py-3 sm:px-4 lg:px-6">
        <img
          :src="automationCollegeLogo"
          alt="自动化科学与电气工程学院"
          class="h-14 w-auto max-w-full object-contain sm:h-16"
        >

        <button
          class="btn-secondary btn-action inline-flex h-14 w-14 items-center justify-center rounded-2xl"
          @click="toggleTheme"
        >
          <component
            :is="isDark ? SunMedium : MoonStar"
            class="h-5 w-5"
          />
        </button>
      </div>
    </div>

    <div class="mx-auto flex min-h-[calc(100vh-3rem)] max-w-2xl items-center justify-center sm:min-h-[calc(100vh-5rem)]">
      <section class="app-panel w-full rounded-[32px] p-6 sm:p-8">
        <div>
          <h1 class="text-2xl font-semibold tracking-tight text-[color:var(--text-primary)] sm:text-3xl">
            学生工作新闻媒体中心管理系统
          </h1>
        </div>

        <form
          class="mt-8 space-y-5"
          @submit.prevent="handleLogin"
        >
          <label class="block">
            <span class="mb-2 block text-sm text-[color:var(--text-secondary)]">姓名或学号</span>
            <input
              v-model="account"
              class="app-input w-full rounded-2xl px-4 py-3 text-sm transition"
              placeholder="请输入姓名或学号"
            >
          </label>
          <label class="block">
            <span class="mb-2 block text-sm text-[color:var(--text-secondary)]">密码</span>
            <input
              v-model="password"
              type="password"
              class="app-input w-full rounded-2xl px-4 py-3 text-sm transition"
              placeholder="请输入密码"
            >
          </label>

          <p
            v-if="errorMessage"
            class="text-sm text-rose-500 dark:text-rose-300"
          >
            {{ errorMessage }}
          </p>

          <button
            type="submit"
            class="btn-primary btn-action w-full rounded-2xl px-4 py-3 text-sm font-medium transition"
          >
            登录并进入系统
          </button>
        </form>
      </section>
    </div>
  </div>
</template>
