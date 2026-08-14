<script setup lang="ts">
import { computed } from 'vue'
import { displayBusinessText } from '@/utils/display'

const props = defineProps<{
  label: string
}>()

const displayLabel = computed(() => displayBusinessText(props.label))

const toneMap: Record<string, string> = {
  待分配: 'bg-slate-500/12 text-slate-700 ring-slate-400/20 dark:text-slate-200',
  进行中: 'bg-sky-500/12 text-sky-700 ring-sky-400/20 dark:text-sky-200',
  审核修改中: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  待填报工时: 'bg-violet-500/14 text-violet-700 ring-violet-400/24 dark:text-violet-200',
  待整理归档: 'bg-cyan-500/14 text-cyan-700 ring-cyan-400/24 dark:text-cyan-200',
  已完成: 'bg-emerald-500/14 text-emerald-700 ring-emerald-400/24 dark:text-emerald-200',
  已通过: 'bg-emerald-500/14 text-emerald-700 ring-emerald-400/24 dark:text-emerald-200',
  已发布: 'bg-blue-500/14 text-blue-700 ring-blue-400/24 dark:text-blue-200',
  待发布: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  草稿: 'bg-slate-500/12 text-slate-700 ring-slate-400/20 dark:text-slate-200',
  待提交: 'bg-slate-500/12 text-slate-700 ring-slate-400/20 dark:text-slate-200',
  尚未提交成果: 'bg-slate-500/12 text-slate-700 ring-slate-400/20 dark:text-slate-200',
  部长初审: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  组长初审: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  主席部长复审: 'bg-orange-500/14 text-orange-700 ring-orange-400/24 dark:text-orange-200',
  退回修改: 'bg-rose-500/14 text-rose-700 ring-rose-400/24 dark:text-rose-200',
  通过: 'bg-emerald-500/14 text-emerald-700 ring-emerald-400/24 dark:text-emerald-200',
  待定: 'bg-violet-500/14 text-violet-700 ring-violet-400/24 dark:text-violet-200',
  不通过: 'bg-rose-500/14 text-rose-700 ring-rose-400/24 dark:text-rose-200',
  待处理: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  待补充: 'bg-orange-500/14 text-orange-700 ring-orange-400/24 dark:text-orange-200',
  已受理: 'bg-sky-500/12 text-sky-700 ring-sky-400/20 dark:text-sky-200',
  已转任务: 'bg-blue-500/14 text-blue-700 ring-blue-400/24 dark:text-blue-200',
  待审核: 'bg-amber-500/14 text-amber-700 ring-amber-400/24 dark:text-amber-200',
  已驳回: 'bg-rose-500/14 text-rose-700 ring-rose-400/24 dark:text-rose-200',
}
</script>

<template>
  <span
    class="inline-flex shrink-0 items-center rounded-full px-3 py-1 text-xs font-medium whitespace-nowrap ring-1"
    :class="toneMap[props.label] ?? 'bg-slate-800/80 text-slate-200 ring-slate-700'"
  >
    {{ displayLabel }}
  </span>
</template>
