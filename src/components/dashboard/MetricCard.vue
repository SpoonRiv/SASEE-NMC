<script setup lang="ts">
defineProps<{
  label: string
  value: string
  trend: string
}>()
</script>

<template>
  <article class="app-card rounded-[24px] p-5">
    <p class="app-text-muted text-sm">
      {{ label }}
    </p>
    <div class="mt-3 flex items-end justify-between gap-4">
      <span class="text-3xl font-semibold tracking-tight text-[color:var(--text-primary)]">{{ value }}</span>
      <span class="text-xs uppercase tracking-[0.24em] text-[color:var(--accent)]">live</span>
    </div>
    <p class="app-text-muted mt-3 text-sm">
      {{ trend }}
    </p>
  </article>
</template>
