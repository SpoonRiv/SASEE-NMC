<script setup lang="ts">
defineProps<{
  title: string
}>()
</script>

<template>
  <header class="h-0 [&+*]:!mt-0">
    <h1 class="sr-only">
      {{ title }}
    </h1>
  </header>
</template>
