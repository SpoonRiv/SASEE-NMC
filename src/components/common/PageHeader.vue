<script setup lang="ts">
defineProps<{
  title: string
  subtitle?: string
  eyebrow?: string
}>()
</script>

<template>
  <header class="flex flex-col justify-between gap-3 border-b border-[color:var(--border-soft)] pb-3 sm:flex-row sm:items-end">
    <div class="min-w-0">
      <p
        v-if="eyebrow"
        class="app-text-soft mb-1.5 text-xs font-medium tracking-wide"
      >
        {{ eyebrow }}
      </p>
      <h1 class="text-xl font-semibold tracking-tight text-[color:var(--text-primary)] sm:text-2xl">
        {{ title }}
      </h1>
      <p
        v-if="subtitle"
        class="app-text-muted mt-1.5 max-w-3xl text-sm leading-6"
      >
        {{ subtitle }}
      </p>
    </div>
    <div
      v-if="$slots.actions"
      class="flex shrink-0 flex-wrap items-center gap-2"
    >
      <slot name="actions" />
    </div>
  </header>
</template>
