<script setup lang="ts">
defineProps<{
  title: string
  subtitle?: string
}>()
</script>

<template>
  <section class="app-panel flex min-w-0 flex-col overflow-hidden rounded-lg">
    <header class="flex flex-col items-start justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-3.5 sm:flex-row sm:items-center sm:px-5 sm:py-4">
      <div class="min-w-0">
        <h2 class="text-base font-semibold text-[color:var(--text-primary)] sm:text-lg">
          {{ title }}
        </h2>
        <p
          v-if="subtitle"
          class="app-text-muted mt-1 text-sm leading-5"
        >
          {{ subtitle }}
        </p>
      </div>
      <div
        v-if="$slots.action"
        class="shrink-0"
      >
        <slot name="action" />
      </div>
    </header>
    <div class="min-h-0 flex-1 p-4 sm:p-5">
      <slot />
    </div>
  </section>
</template>
