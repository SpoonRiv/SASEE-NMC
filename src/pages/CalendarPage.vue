<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import PanelCard from '@/components/common/PanelCard.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { useAppStore } from '@/stores/app'
import type { CalendarEntry, TaskStatus } from '@/types/demo'

const store = useAppStore()
const editingId = ref<number | null>(null)
const submitting = ref(false)
const canManageCalendar = computed(() => store.roleCapabilities.canManageCalendar)
const calendarRows = computed<CalendarEntry[]>(() =>
  [...store.calendarEntries].sort((left, right) => left.publishDate.localeCompare(right.publishDate)),
)
const workflowOptions = computed<TaskStatus[]>(() => store.workflowStates.map((item) => item.code))
const form = reactive({
  publishDate: '',
  activityTitle: '',
  taskName: '',
  groupName: '',
  ownerName: '',
  assigneeName: '',
  status: '进行中' as TaskStatus,
})

/** 重置宣传日历表单。 */
function resetForm() {
  editingId.value = null
  form.publishDate = ''
  form.activityTitle = ''
  form.taskName = ''
  form.groupName = ''
  form.ownerName = ''
  form.assigneeName = ''
  form.status = workflowOptions.value[0] ?? '进行中'
}

/** 将指定条目加载到表单中进行编辑。 */
function startEdit(entry: CalendarEntry) {
  editingId.value = entry.id
  form.publishDate = entry.publishDate
  form.activityTitle = entry.activityTitle
  form.taskName = entry.taskName
  form.groupName = entry.groupName
  form.ownerName = entry.ownerName
  form.assigneeName = entry.assigneeName
  form.status = entry.status
}

/** 提交宣传日历表单到 store。 */
async function submitForm() {
  if (!form.publishDate || !form.activityTitle || !form.taskName || !form.groupName || !form.ownerName || !form.assigneeName) {
    return
  }
  submitting.value = true
  try {
    if (editingId.value === null) {
      await store.createCalendarEntry({ ...form })
    } else {
      await store.updateCalendarEntry(editingId.value, { ...form })
    }
    resetForm()
  } finally {
    submitting.value = false
  }
}

/** 返回表格右上角展示的任务总数文案。 */
function getCalendarSummary() {
  return `共 ${calendarRows.value.length} 项任务`
}
</script>

<template>
  <div class="space-y-6">
    <PanelCard
      v-if="canManageCalendar"
      :title="editingId === null ? '发布宣传日历' : '修改宣传日历'"
      subtitle="仅辅导员和主席部长可维护，数据写入数据库，其他身份默认只读查看"
    >
      <form
        class="grid gap-4 md:grid-cols-2 xl:grid-cols-4"
        @submit.prevent="submitForm"
      >
        <label class="space-y-2">
          <span class="app-text-muted text-sm">预计发布时间</span>
          <input
            v-model="form.publishDate"
            type="date"
            class="app-input h-12 w-full rounded-2xl px-4"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">所属活动</span>
          <input
            v-model="form.activityTitle"
            type="text"
            class="app-input h-12 w-full rounded-2xl px-4"
            placeholder="例如：学院品牌活动专题宣传"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">工作任务</span>
          <input
            v-model="form.taskName"
            type="text"
            class="app-input h-12 w-full rounded-2xl px-4"
            placeholder="例如：活动摄影直播图整理"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">工作组</span>
          <input
            v-model="form.groupName"
            type="text"
            class="app-input h-12 w-full rounded-2xl px-4"
            placeholder="例如：摄影组"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">负责人</span>
          <input
            v-model="form.ownerName"
            type="text"
            class="app-input h-12 w-full rounded-2xl px-4"
            placeholder="例如：演示主席"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">执行人</span>
          <input
            v-model="form.assigneeName"
            type="text"
            class="app-input h-12 w-full rounded-2xl px-4"
            placeholder="例如：演示成员01"
          >
        </label>
        <label class="space-y-2">
          <span class="app-text-muted text-sm">当前阶段</span>
          <select
            v-model="form.status"
            class="app-input h-12 w-full rounded-2xl px-4"
          >
            <option
              v-for="option in workflowOptions"
              :key="option"
              :value="option"
            >
              {{ option }}
            </option>
          </select>
        </label>
        <div class="flex items-end gap-3">
          <button
            type="submit"
            class="btn-primary h-12 rounded-2xl px-5"
            :disabled="submitting"
          >
            {{ submitting ? '保存中...' : editingId === null ? '发布日历' : '保存修改' }}
          </button>
          <button
            v-if="editingId !== null"
            type="button"
            class="btn-secondary h-12 rounded-2xl px-5"
            @click="resetForm"
          >
            取消编辑
          </button>
        </div>
      </form>
    </PanelCard>

    <PanelCard
      title="宣传日历"
      subtitle="所有身份均可查看，辅导员和主席部长负责发布与维护，数据由数据库统一管理"
    >
      <template #action>
        <span class="app-tag rounded-full px-3 py-1 text-xs">
          {{ getCalendarSummary() }}
        </span>
      </template>

      <div class="app-table-wrap">
        <table class="app-table text-sm">
          <thead>
            <tr>
              <th>预计发布时间</th>
              <th>所属活动</th>
              <th>工作任务</th>
              <th>工作组</th>
              <th>负责人</th>
              <th>执行人</th>
              <th>当前阶段</th>
              <th v-if="canManageCalendar">维护</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in calendarRows"
              :key="row.id"
            >
              <td>{{ row.publishDate }}</td>
              <td>{{ row.activityTitle }}</td>
              <td>{{ row.taskName }}</td>
              <td>{{ row.groupName }}</td>
              <td>{{ row.ownerName }}</td>
              <td>{{ row.assigneeName }}</td>
              <td>
                <StatusChip :label="row.status" />
              </td>
              <td v-if="canManageCalendar">
                <button
                  type="button"
                  class="btn-secondary h-9 rounded-xl px-3 text-xs"
                  @click="startEdit(row)"
                >
                  编辑
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </PanelCard>
  </div>
</template>
