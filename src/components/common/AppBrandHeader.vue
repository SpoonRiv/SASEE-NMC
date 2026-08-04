<script setup lang="ts">
import automationCollegeLogo from '@/assets/branding/automation-college-logo.png'
</script>

<template>
  <header class="app-topbar sticky top-0 z-40 shrink-0">
    <div class="flex h-14 items-stretch">
      <div class="hidden w-60 shrink-0 items-center border-r border-[color:var(--border-soft)] px-4 lg:flex">
        <img
          :src="automationCollegeLogo"
          alt="自动化科学与电气工程学院"
          class="h-11 w-auto max-w-full object-contain dark:brightness-0 dark:invert dark:opacity-90"
        >
      </div>

      <div class="flex min-w-0 flex-1 items-center justify-between gap-3 px-4 sm:px-6 lg:px-6">
        <div class="flex min-w-0 items-center gap-3">
          <slot name="leading" />
          <div class="flex min-w-0 items-center gap-2.5">
            <p class="truncate text-[15px] font-semibold tracking-tight text-[color:var(--text-primary)] sm:text-base lg:text-lg">
              学生工作新闻媒体中心
            </p>
            <span class="app-tag hidden shrink-0 rounded-md px-1.5 py-0.5 text-[10px] font-medium sm:inline-flex">
              工作台
            </span>
          </div>
        </div>

        <div class="flex shrink-0 items-center gap-2">
          <slot name="actions" />
        </div>
      </div>
    </div>
  </header>
</template>
