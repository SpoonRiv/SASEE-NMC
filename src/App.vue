<script setup lang="ts">
import { onMounted } from 'vue'
import { useAppStore } from '@/stores/app'

const store = useAppStore()

onMounted(() => {
  void store.initialize()
})
</script>

<template>
  <router-view />

  <div
    v-if="store.booting"
    class="fixed inset-0 z-50 flex items-center justify-center bg-white/72 px-4 backdrop-blur dark:bg-slate-950/56"
  >
    <div class="app-panel w-full max-w-sm rounded-[22px] px-5 py-5 text-center sm:rounded-[28px] sm:px-6">
      <p class="text-sm font-medium text-[color:var(--text-primary)]">
        正在加载业务数据
      </p>
      <p class="app-text-muted mt-2 text-sm">
        请稍候，系统正在整理任务、工作积分和归档信息。
      </p>
    </div>
  </div>
</template>
