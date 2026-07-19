<script setup lang="ts">
defineProps<{
  title: string
  subtitle?: string
}>()
</script>

<template>
  <section class="app-panel rounded-[28px] p-5 sm:p-6">
    <header class="mb-5 flex items-start justify-between gap-4">
      <div>
        <h2 class="text-lg font-semibold text-[color:var(--text-primary)]">
          {{ title }}
        </h2>
        <p
          v-if="subtitle"
          class="app-text-muted mt-1 text-sm"
        >
          {{ subtitle }}
        </p>
      </div>
      <slot name="action" />
    </header>
    <slot />
  </section>
</template>
