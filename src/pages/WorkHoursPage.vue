<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { Clock3, Download, RotateCcw, Search, X } from '@lucide/vue'
import PageHeader from '@/components/common/PageHeader.vue'
import StatusChip from '@/components/common/StatusChip.vue'
import { exportLeaderWorkPointsApi } from '@/services/api'
import { useAppStore } from '@/stores/app'
import { downloadBlob, downloadCsv, excelText, localDateKey } from '@/utils/csv'
import { displayBusinessText } from '@/utils/display'
import type { User, WorkHourRecord, WorkHourStatus } from '@/types/domain'

const store = useAppStore()
const keyword = ref('')
const statusFilter = ref<WorkHourStatus | ''>('')
const startDate = ref('')
const endDate = ref('')
const reviewingRecordId = ref<number | null>(null)
const reviewComment = ref('')
const emergencyEdit = ref(false)
const emergencyHours = ref('')
const emergencyDescription = ref('')
const emergencyReason = ref('')
const feedback = ref('')
const errorMessage = ref('')
const busy = ref(false)
const exportBusy = ref(false)
const refillRecordId = ref<number | null>(null)
const appealRecordId = ref<number | null>(null)
const appealRequestedHours = ref('')
const appealReason = ref('')
const reviewingAppealId = ref<number | null>(null)
const appealReviewComment = ref('')
const hourDrafts = reactive<Record<number, { workDate: string; hours: string; description: string }>>({})

type WorkHourIdentity = {
  key: string
  systemUserId: number | ''
  userName: string
  studentNo: string
  volunteerNo: string
  organization: string
  postName: string
  currentGroupNames: string
}

const isLeaderExport = computed(() => store.currentUser?.role === 'LEADER')
const leaderManagedGroups = computed(() => {
  const managedGroupNames = new Set(store.currentUser?.managedGroups ?? [])
  return store.workGroups.filter((group) => managedGroupNames.has(group.name))
})
const leaderManagedGroupIds = computed(() => new Set(leaderManagedGroups.value.map((group) => group.id)))
const leaderCurrentMembers = computed(() =>
  store.users.filter((user) =>
    user.role === 'CORE_MEMBER' && user.groupIds.some((groupId) => leaderManagedGroupIds.value.has(groupId)),
  ),
)

function activeUser(userId: number | undefined, userName: string) {
  return store.users.find((user) => userId ? user.id === userId : user.name === userName) ?? null
}

function currentGroupNames(user: User | null) {
  if (!user) return ''
  const groups = isLeaderExport.value
    ? leaderManagedGroups.value.filter((group) => user.groupIds.includes(group.id)).map((group) => group.name)
    : store.getJoinedGroups(user)
  return groups.join('、')
}

function userIdentity(user: User): WorkHourIdentity {
  return {
    key: `id:${user.id}`,
    systemUserId: user.id,
    userName: user.name,
    studentNo: user.studentNo,
    volunteerNo: user.volunteerNo ?? '',
    organization: user.organization,
    postName: user.postName,
    currentGroupNames: currentGroupNames(user),
  }
}

function ownerIdentity(record: WorkHourRecord): WorkHourIdentity {
  const user = activeUser(record.userId, record.userName)
  const systemUserId = record.userId ?? user?.id ?? ''
  return {
    key: systemUserId === '' ? `name:${record.userName}` : `id:${systemUserId}`,
    systemUserId,
    userName: record.userName,
    studentNo: record.userStudentNo ?? user?.studentNo ?? '',
    volunteerNo: record.userVolunteerNo ?? user?.volunteerNo ?? '',
    organization: record.userOrganization ?? user?.organization ?? '',
    postName: record.userPostName ?? user?.postName ?? '',
    currentGroupNames: currentGroupNames(user),
  }
}

function editorIdentity(record: WorkHourRecord): WorkHourIdentity | null {
  if (!record.editedBy) return null
  const user = activeUser(record.editedById, record.editedBy)
  const systemUserId = record.editedById ?? user?.id ?? ''
  return {
    key: systemUserId === '' ? `name:${record.editedBy}` : `id:${systemUserId}`,
    systemUserId,
    userName: record.editedBy,
    studentNo: record.editorStudentNo ?? user?.studentNo ?? '',
    volunteerNo: record.editorVolunteerNo ?? user?.volunteerNo ?? '',
    organization: record.editorOrganization ?? user?.organization ?? '',
    postName: record.editorPostName ?? user?.postName ?? '',
    currentGroupNames: currentGroupNames(user),
  }
}

function isCurrentUserRecord(record: WorkHourRecord) {
  const user = store.currentUser
  return Boolean(user && (record.userId ? record.userId === user.id : record.userName === user.name))
}

function isCurrentUserEditor(record: WorkHourRecord) {
  const user = store.currentUser
  return Boolean(user && (record.editedById ? record.editedById === user.id : record.editedBy === user.name))
}

const dateRangeError = computed(() =>
  startDate.value && endDate.value && startDate.value > endDate.value
    ? '开始日期不能晚于结束日期。'
    : '',
)

const filteredRecords = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()
  return store.visibleWorkHours.filter((record) => {
    const task = store.taskItems.find((item) => item.id === record.taskId)
    const owner = ownerIdentity(record)
    const editor = editorIdentity(record)
    const matchesKeyword = !query || [
      owner.userName,
      owner.volunteerNo,
      owner.studentNo,
      owner.systemUserId === '' ? '' : String(owner.systemUserId),
      owner.postName,
      record.description ?? '',
      record.reviewComment ?? '',
      editor?.userName ?? '',
      editor?.volunteerNo ?? '',
      editor?.studentNo ?? '',
      task?.taskName ?? '',
    ].some((value) => value.toLocaleLowerCase().includes(query))
    const matchesDate = (!startDate.value || record.workDate >= startDate.value) &&
      (!endDate.value || record.workDate <= endDate.value)
    return matchesKeyword && matchesDate && (!statusFilter.value || record.reviewStatus === statusFilter.value)
  })
})

const leaderExportRecords = computed(() => {
  const memberIds = new Set(leaderCurrentMembers.value.map((user) => user.id))
  const memberNames = new Set(leaderCurrentMembers.value.map((user) => user.name))
  const managedGroupNames = new Set(leaderManagedGroups.value.map((group) => group.name))
  return store.workHourItems.filter((record) => {
    const isCurrentMember = record.userId ? memberIds.has(record.userId) : memberNames.has(record.userName)
    const task = store.taskItems.find((item) => item.id === record.taskId)
    return isCurrentMember && Boolean(task && managedGroupNames.has(task.groupName))
  })
})
const exportRecords = computed(() => isLeaderExport.value ? leaderExportRecords.value : filteredRecords.value)
const canExport = computed(() => isLeaderExport.value
  ? leaderManagedGroups.value.length > 0
  : !dateRangeError.value && filteredRecords.value.length > 0)

const pendingHourTasks = computed(() => {
  const user = store.currentUser
  if (!user) return []
  return store.visibleTaskItems.filter((task) =>
    task.needWorkHour &&
    task.publicationStatus !== '草稿' &&
    task.status === '待填报工时' &&
    store.taskParticipants(task).some((participant) => participant.userId === user.id),
  )
})
const reviewingRecord = computed(() =>
  store.workHourItems.find((item) => item.id === reviewingRecordId.value) ?? null,
)
const canIncludeEditorContribution = computed(() =>
  store.currentUser?.role === 'COUNSELOR' || store.currentUser?.role === 'MINISTER',
)
const totalEffectiveHours = computed(() =>
  filteredRecords.value
    .filter((item) => item.reviewStatus === '已通过')
    .reduce((total, item) => total + (item.creditedHours ?? item.hours) +
      (canIncludeEditorContribution.value ? item.editorCreditedHours ?? 0 : 0), 0),
)
const pendingReviewCount = computed(() =>
  filteredRecords.value.filter((item) => item.reviewStatus === '待审核').length,
)
const hasActiveFilters = computed(() => Boolean(
  keyword.value.trim() || statusFilter.value || startDate.value || endDate.value,
))
const canEmergencyEdit = computed(() => store.currentUser?.role === 'MINISTER')
const appealRecord = computed(() =>
  store.workHourItems.find((item) => item.id === appealRecordId.value) ?? null,
)
const reviewingAppeal = computed(() =>
  store.workHourAppeals.find((item) => item.id === reviewingAppealId.value) ?? null,
)
const canReviewAppeals = computed(() =>
  store.currentUser?.role === 'COUNSELOR' || store.currentUser?.role === 'MINISTER',
)
const dataScopeLabel = computed(() => {
  switch (store.currentUser?.role) {
    case 'COUNSELOR': return '全部组织的工作积分记录'
    case 'MINISTER': return '全部可见工作积分记录（主席部长权限）'
    case 'LEADER': return `当前负责组的现有成员（${leaderManagedGroups.value.map((group) => group.name).join('、') || '未配置工作组'}）`
    case 'CORE_MEMBER': return '本人填报的工作积分记录'
    default: return '当前权限范围'
  }
})
const exportButtonText = computed(() => isLeaderExport.value ? '导出当前成员工作积分' : '导出 CSV')
const exportButtonTitle = computed(() => {
  if (isLeaderExport.value) {
    return leaderManagedGroups.value.length
      ? '导出负责组全部当前成员的工作积分，包含零积分成员'
      : '当前账号未配置负责工作组'
  }
  return dateRangeError.value ||
    (!filteredRecords.value.length ? '当前筛选没有可导出的工作积分记录' : '导出当前筛选范围的工作积分汇总和明细')
})

function canReviewRecord(record: WorkHourRecord) {
  return store.roleCapabilities.canReviewWorkHours && record.reviewStatus === '待审核' &&
    !isCurrentUserRecord(record) && !isCurrentUserEditor(record)
}

function canReviewAppeal(appealId: number) {
  const appeal = store.workHourAppeals.find((item) => item.id === appealId)
  const sourceRecord = appeal
    ? store.workHourItems.find((item) => item.id === appeal.workHourId)
    : null
  return Boolean(canReviewAppeals.value && appeal && appeal.status === '待处理' &&
    (appeal.applicantId
      ? appeal.applicantId !== store.currentUser?.id
      : appeal.applicantName !== store.currentUser?.name) &&
    (!sourceRecord || !isCurrentUserEditor(sourceRecord)))
}

function taskName(record: WorkHourRecord) {
  return store.taskItems.find((item) => item.id === record.taskId)?.taskName ?? `任务 #${record.taskId}`
}

function draftFor(taskId: number) {
  hourDrafts[taskId] ??= {
    workDate: localDateKey(),
    hours: '',
    description: '',
  }
  return hourDrafts[taskId]
}

function resetFilters() {
  keyword.value = ''
  statusFilter.value = ''
  startDate.value = ''
  endDate.value = ''
}

type WorkHourSummary = {
  volunteerNo: string
  systemUserId: number | ''
  userName: string
  studentNo: string
  organization: string
  postName: string
  currentGroupNames: string
  submittedHours: number
  effectiveHours: number
  pendingHours: number
  rejectedHours: number
  recordCount: number
  taskIds: Set<number>
}

function summaryForIdentity(summaries: Map<string, WorkHourSummary>, identity: WorkHourIdentity) {
  const existing = summaries.get(identity.key)
  if (existing) return existing
  const summary: WorkHourSummary = {
    volunteerNo: identity.volunteerNo,
    systemUserId: identity.systemUserId,
    userName: identity.userName,
    studentNo: identity.studentNo,
    organization: identity.organization,
    postName: identity.postName,
    currentGroupNames: identity.currentGroupNames,
    submittedHours: 0,
    effectiveHours: 0,
    pendingHours: 0,
    rejectedHours: 0,
    recordCount: 0,
    taskIds: new Set<number>(),
  }
  summaries.set(identity.key, summary)
  return summary
}

const workPointSummaries = computed(() => {
  const summaries = new Map<string, WorkHourSummary>()
  if (isLeaderExport.value) {
    leaderCurrentMembers.value.forEach((user) => summaryForIdentity(summaries, userIdentity(user)))
  }
  exportRecords.value.forEach((record) => {
    const owner = summaryForIdentity(summaries, ownerIdentity(record))
    owner.submittedHours += record.hours
    owner.recordCount += 1
    owner.taskIds.add(record.taskId)
    if (record.reviewStatus === '已通过') {
      owner.effectiveHours += record.creditedHours ?? record.hours
      if (canIncludeEditorContribution.value && record.editedBy && (record.editorCreditedHours ?? 0) > 0) {
        const editor = editorIdentity(record)
        if (editor) {
          const editorSummary = summaryForIdentity(summaries, editor)
          editorSummary.effectiveHours += record.editorCreditedHours ?? 0
          editorSummary.taskIds.add(record.taskId)
        }
      }
    } else if (record.reviewStatus === '待审核') {
      owner.pendingHours += record.hours
    } else {
      owner.rejectedHours += record.hours
    }
  })
  return [...summaries.values()].sort((left, right) =>
    left.studentNo.localeCompare(right.studentNo, 'zh-CN') || left.userName.localeCompare(right.userName, 'zh-CN'),
  )
})

const actualRecordDateRange = computed(() => {
  const dates = exportRecords.value.map((record) => record.workDate).sort()
  return {
    start: dates[0] || '',
    end: dates[dates.length - 1] || '',
  }
})

function roundedHours(value: number) {
  return Number(value.toFixed(2))
}

function exportLocalLeaderWorkPointsCsv() {
  const rows: Array<Array<string | number | boolean>> = [
    ['工作组', '志愿者编号', '姓名', '学号/工号', '组织', '岗位', '累计填报工作积分', '累计有效工作积分', '待审核工作积分', '已驳回工作积分', '记录数', '参与任务数'],
  ]

  leaderManagedGroups.value.forEach((group) => {
    const groupMembers = leaderCurrentMembers.value
      .filter((user) => user.groupIds.includes(group.id))
      .sort((left, right) =>
        left.studentNo.localeCompare(right.studentNo, 'zh-CN') || left.id - right.id,
      )
    const groupTaskIds = new Set(
      store.taskItems.filter((task) => task.groupName === group.name).map((task) => task.id),
    )

    groupMembers.forEach((user) => {
      const memberRecords = store.workHourItems.filter((record) =>
        groupTaskIds.has(record.taskId) &&
        (record.userId ? record.userId === user.id : record.userName === user.name),
      )
      const submittedPoints = memberRecords.reduce((total, record) => total + record.hours, 0)
      const effectivePoints = memberRecords
        .filter((record) => record.reviewStatus === '已通过')
        .reduce((total, record) => total + (record.creditedHours ?? record.hours), 0)
      const pendingPoints = memberRecords
        .filter((record) => record.reviewStatus === '待审核')
        .reduce((total, record) => total + record.hours, 0)
      const rejectedPoints = memberRecords
        .filter((record) => record.reviewStatus === '已驳回')
        .reduce((total, record) => total + record.hours, 0)

      rows.push([
        group.name,
        excelText(user.volunteerNo),
        user.name,
        excelText(user.studentNo),
        user.organization,
        user.postName,
        roundedHours(submittedPoints),
        roundedHours(effectivePoints),
        roundedHours(pendingPoints),
        roundedHours(rejectedPoints),
        memberRecords.length,
        new Set(memberRecords.map((record) => record.taskId)).size,
      ])
    })
  })

  downloadCsv('SASEE-NMC_工作积分.csv', rows)
}

function exportLocalWorkPointsCsv() {
  if (!canExport.value || isLeaderExport.value) return
  const actualRange = actualRecordDateRange.value
  const filterStart = isLeaderExport.value ? '不限' : startDate.value || '不限'
  const filterEnd = isLeaderExport.value ? '不限' : endDate.value || '不限'
  const keywordFilter = isLeaderExport.value ? '不适用（导出全部当前成员）' : keyword.value.trim() || '无'
  const reviewStatusFilter = isLeaderExport.value ? '全部审核状态' : statusFilter.value || '全部审核状态'
  const rows: Array<Array<string | number | boolean>> = [
    ['SASEE-NMC 工作积分汇总与明细'],
    ['导出时间', new Date().toLocaleString('zh-CN')],
    ['数据范围', dataScopeLabel.value],
    ...(isLeaderExport.value ? [
      ['当前负责组', leaderManagedGroups.value.map((group) => group.name).join('、')],
      ['当前成员数', leaderCurrentMembers.value.length],
    ] : []),
    ['筛选开始日期', filterStart],
    ['筛选结束日期', filterEnd],
    ['实际首条日期', actualRange.start],
    ['实际末条日期', actualRange.end],
    ['关键词筛选', keywordFilter],
    ['审核状态筛选', reviewStatusFilter],
    ['导出记录数', exportRecords.value.length],
    [],
    ['志愿者编号', '姓名', '学号/工号', '所属组织', '岗位', '当前所属工作组', '筛选开始日期', '筛选结束日期', '累计填报工作积分', '累计有效工作积分', '待审核工作积分', '已驳回工作积分', '本人填报记录数', '参与任务数'],
    ...workPointSummaries.value.map((summary) => [
      excelText(summary.volunteerNo),
      summary.userName,
      excelText(summary.studentNo),
      summary.organization,
      summary.postName,
      summary.currentGroupNames,
      filterStart,
      filterEnd,
      roundedHours(summary.submittedHours),
      roundedHours(summary.effectiveHours),
      roundedHours(summary.pendingHours),
      roundedHours(summary.rejectedHours),
      summary.recordCount,
      summary.taskIds.size,
    ]),
    [],
    ['工作积分记录编号', '志愿者编号', '姓名', '学号/工号', '筛选开始日期', '筛选结束日期', '积分日期', '任务名称', '工作组', '本次填报工作积分', '本次有效工作积分', '代改人', '代改人志愿者编号', '代改人学号/工号', '代改人所属组织', '代改人岗位', '代改人有效工作积分', '紧急代改原因', '审核状态', '工作说明', '审核意见'],
    ...exportRecords.value.map((record) => {
      const owner = ownerIdentity(record)
      const editor = editorIdentity(record)
      const task = store.taskItems.find((item) => item.id === record.taskId)
      return [
        record.id,
        excelText(owner.volunteerNo),
        owner.userName,
        excelText(owner.studentNo),
        filterStart,
        filterEnd,
        record.workDate,
        task?.taskName ?? `任务 #${record.taskId}`,
        task?.groupName ?? '',
        roundedHours(record.hours),
        record.reviewStatus === '已通过' ? roundedHours(record.creditedHours ?? record.hours) : 0,
        editor?.userName ?? '',
        excelText(editor?.volunteerNo),
        excelText(editor?.studentNo),
        editor?.organization ?? '',
        editor?.postName ?? '',
        record.reviewStatus === '已通过' ? roundedHours(record.editorCreditedHours ?? 0) : 0,
        record.editReason ?? '',
        record.reviewStatus,
        record.description ?? '',
        record.reviewComment ?? '',
      ]
    }),
  ]
  const fileScope = isLeaderExport.value
    ? `${leaderManagedGroups.value.map((group) => group.name).join('_')}_当前成员`
    : `${filterStart}_${filterEnd}`
  downloadCsv(`SASEE-NMC_工作积分_${fileScope}.csv`, rows)
}

async function exportWorkPointsCsv() {
  if (!canExport.value || exportBusy.value) return
  const user = store.currentUser
  if (isLeaderExport.value && !store.usingRemote) {
    exportLocalLeaderWorkPointsCsv()
    feedback.value = '已导出当前成员工作积分（离线演示数据）。'
    return
  }
  if (!isLeaderExport.value || !user) {
    exportLocalWorkPointsCsv()
    feedback.value = '工作积分 CSV 已导出。'
    return
  }

  exportBusy.value = true
  errorMessage.value = ''
  try {
    const result = await exportLeaderWorkPointsApi(user.id)
    const fallbackFilename = `SASEE-NMC_${leaderManagedGroups.value.map((group) => group.name).join('_')}_当前成员工作积分_${localDateKey()}.csv`
    downloadBlob(result.filename || fallbackFilename, result.blob)
    feedback.value = '已导出负责组的当前成员工作积分。'
  } catch (error) {
    errorMessage.value = error instanceof Error
      ? displayBusinessText(error.message)
      : '当前成员工作积分导出失败，请稍后重试。'
  } finally {
    exportBusy.value = false
  }
}

function pendingAppealFor(recordId: number) {
  return store.workHourAppeals.find((item) => item.workHourId === recordId && item.status === '待处理')
}

function openAppeal(record: WorkHourRecord) {
  if (!isCurrentUserRecord(record) || record.reviewStatus === '待审核' || pendingAppealFor(record.id)) return
  appealRecordId.value = record.id
  appealRequestedHours.value = String(record.hours)
  appealReason.value = ''
  errorMessage.value = ''
}

function closeAppeal() {
  appealRecordId.value = null
  appealRequestedHours.value = ''
  appealReason.value = ''
  reviewingAppealId.value = null
  appealReviewComment.value = ''
  errorMessage.value = ''
}

async function submitAppeal() {
  const record = appealRecord.value
  if (!record || !Number(appealRequestedHours.value) || !appealReason.value.trim()) {
    errorMessage.value = '请填写申请工作积分和申诉原因。'
    return
  }
  busy.value = true
  try {
    await store.submitWorkHourAppeal(record.id, Number(appealRequestedHours.value), appealReason.value)
    feedback.value = '工作积分申诉已提交，等待辅导员或主席部长审批。'
    closeAppeal()
  } catch (error) {
    errorMessage.value = error instanceof Error ? displayBusinessText(error.message) : '申诉提交失败。'
  } finally {
    busy.value = false
  }
}

function openAppealReview(appealId: number) {
  if (!canReviewAppeal(appealId)) return
  reviewingAppealId.value = appealId
  appealReviewComment.value = ''
  errorMessage.value = ''
}

async function submitAppealReview(status: '已通过' | '已驳回') {
  if (!reviewingAppeal.value || !appealReviewComment.value.trim()) {
    errorMessage.value = '请填写申诉审批意见。'
    return
  }
  busy.value = true
  try {
    await store.reviewWorkHourAppeal(reviewingAppeal.value.id, status, appealReviewComment.value)
    feedback.value = status === '已通过' ? '申诉已通过并更新工作积分。' : '申诉已驳回。'
    closeAppeal()
  } catch (error) {
    errorMessage.value = error instanceof Error ? displayBusinessText(error.message) : '申诉审批失败。'
  } finally {
    busy.value = false
  }
}

function openReview(record: WorkHourRecord) {
  if (!canReviewRecord(record)) return
  reviewingRecordId.value = record.id
  reviewComment.value = ''
  emergencyEdit.value = false
  emergencyHours.value = String(record.hours)
  emergencyDescription.value = record.description ?? ''
  emergencyReason.value = ''
  errorMessage.value = ''
}

function closeReview() {
  reviewingRecordId.value = null
  reviewComment.value = ''
  emergencyEdit.value = false
  emergencyHours.value = ''
  emergencyDescription.value = ''
  emergencyReason.value = ''
  errorMessage.value = ''
}

async function prepareRefill(record: WorkHourRecord) {
  hourDrafts[record.taskId] = {
    workDate: record.workDate,
    hours: String(record.hours),
    description: record.description ?? '',
  }
  refillRecordId.value = record.id
  feedback.value = `已带入 ${record.workDate} 的退回记录，请修改后重新提交。`
  await nextTick()
  document.getElementById(`workhour-task-${record.taskId}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

async function submitReview(status: '已通过' | '已驳回') {
  const record = reviewingRecord.value
  if (!record || !reviewComment.value.trim()) {
    errorMessage.value = '请填写审核意见。'
    return
  }
  if (emergencyEdit.value && (!Number(emergencyHours.value) || !emergencyDescription.value.trim() || !emergencyReason.value.trim())) {
    errorMessage.value = '紧急代改必须完整填写工作积分、说明和代改原因。'
    return
  }
  busy.value = true
  errorMessage.value = ''
  try {
    if (emergencyEdit.value) {
      await store.emergencyEditWorkHour(
        record.id,
        Number(emergencyHours.value),
        emergencyDescription.value,
        emergencyReason.value,
      )
    }
    await store.reviewWorkHour(record.id, status, reviewComment.value)
    feedback.value = status === '已通过' ? '工作积分已审核通过。' : '工作积分已退回填报人修改。'
    closeReview()
  } catch (error) {
    errorMessage.value = error instanceof Error ? displayBusinessText(error.message) : '审核失败，请稍后重试。'
  } finally {
    busy.value = false
  }
}

async function submitHours(taskId: number) {
  const draft = draftFor(taskId)
  const hours = Number(draft.hours)
  if (!draft.workDate || !hours || !draft.description.trim()) {
    errorMessage.value = '请完整填写工作日期、工作积分和工作说明。'
    return
  }
  busy.value = true
  errorMessage.value = ''
  try {
    await store.submitWorkHour(taskId, draft.workDate, hours, draft.description)
    hourDrafts[taskId] = { workDate: localDateKey(), hours: '', description: '' }
    feedback.value = '工作积分已提交，等待审核。可继续按其他日期填报。'
    refillRecordId.value = null
  } catch (error) {
    errorMessage.value = error instanceof Error ? displayBusinessText(error.message) : '提交失败，请稍后重试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="space-y-3">
    <PageHeader title="工作积分" />

    <p
      v-if="feedback"
      class="rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-700 dark:bg-emerald-950/30 dark:text-emerald-200"
      role="status"
    >
      {{ feedback }}
    </p>
    <p
      v-if="errorMessage && !reviewingRecord"
      class="rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200"
      role="alert"
    >
      {{ errorMessage }}
    </p>

    <section class="app-panel overflow-hidden">
      <div class="border-b border-[color:var(--border-soft)]">
        <div class="grid gap-2 p-3 md:grid-cols-2 xl:grid-cols-[minmax(220px,1fr)_150px_158px_158px_auto]">
          <label class="relative min-w-0"><span class="sr-only">搜索工作积分记录</span><Search class="app-text-soft pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2" /><input
            v-model="keyword"
            type="search"
            class="app-input h-9 w-full pr-3 pl-9 text-sm"
            placeholder="搜索任务、成员、学号或编号"
          ></label>
          <select
            v-model="statusFilter"
            class="app-input h-9 min-w-0 w-full px-3 text-sm"
            aria-label="筛选审核状态"
          >
            <option value="">
              全部审核状态
            </option><option value="待审核">
              待审核
            </option><option value="已通过">
              已通过
            </option><option value="已驳回">
              已驳回
            </option>
          </select>
          <label class="relative min-w-0">
            <span class="app-text-soft pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-[10px]">开始</span>
            <input
              v-model="startDate"
              type="date"
              class="app-input h-9 min-w-0 w-full pr-2 pl-10 text-xs"
              aria-label="统计开始日期"
              :max="endDate || undefined"
            >
          </label>
          <label class="relative min-w-0">
            <span class="app-text-soft pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-[10px]">结束</span>
            <input
              v-model="endDate"
              type="date"
              class="app-input h-9 min-w-0 w-full pr-2 pl-10 text-xs"
              aria-label="统计结束日期"
              :min="startDate || undefined"
            >
          </label>
          <button
            type="button"
            class="btn-secondary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm md:col-span-2 xl:col-span-1"
            :disabled="!hasActiveFilters"
            @click="resetFilters"
          >
            <RotateCcw class="h-4 w-4" />重置
          </button>
        </div>
        <div class="flex flex-wrap items-center justify-between gap-2 border-t border-[color:var(--border-soft)] px-3 py-2.5">
          <div class="flex flex-wrap items-center gap-2 text-xs">
            <span class="app-tag rounded-md px-2.5 py-1.5">记录 {{ filteredRecords.length }}</span>
            <span class="app-tag rounded-md px-2.5 py-1.5">有效 {{ totalEffectiveHours.toFixed(1) }} 积分</span>
            <span class="app-tag rounded-md px-2.5 py-1.5">待审 {{ pendingReviewCount }}</span>
            <span
              v-if="dateRangeError"
              class="text-red-600 dark:text-red-300"
              role="alert"
            >{{ dateRangeError }}</span>
          </div>
          <button
            type="button"
            class="btn-primary inline-flex h-9 items-center justify-center gap-2 rounded-md px-3 text-sm"
            :disabled="!canExport || exportBusy"
            :title="exportButtonTitle"
            @click="exportWorkPointsCsv"
          >
            <Download class="h-4 w-4" />{{ exportBusy ? '导出中…' : exportButtonText }}
          </button>
        </div>
      </div>

      <div
        v-if="filteredRecords.length"
        class="hidden overflow-x-auto xl:block"
      >
        <table class="app-table min-w-[980px] text-sm">
          <thead>
            <tr>
              <th>任务</th><th class="w-[100px]">
                成员
              </th><th class="w-[110px]">
                日期
              </th><th class="w-[80px]">
                工作积分
              </th><th>工作说明</th><th class="w-[130px]">
                计入情况
              </th><th class="w-[110px]">
                状态
              </th><th class="w-[150px]">
                操作
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="record in filteredRecords"
              :key="record.id"
            >
              <td class="font-medium text-[color:var(--text-primary)]">
                {{ taskName(record) }}
              </td><td>{{ record.userName }}</td><td>{{ record.workDate }}</td><td>{{ record.hours }} 积分</td>
              <td class="max-w-[300px]">
                <p class="truncate">
                  {{ record.description || '暂未填写' }}
                </p><p
                  v-if="record.editedBy"
                  class="mt-1 text-xs text-amber-700 dark:text-amber-200"
                >
                  {{ record.editedBy }} 紧急代改：{{ record.editReason }}
                </p>
              </td>
              <td>
                <span
                  v-if="record.editedBy"
                  class="text-xs"
                >本人 {{ record.creditedHours ?? record.hours / 2 }} 积分 / 代改人 {{ record.editorCreditedHours ?? record.hours / 2 }} 积分</span><span v-else>{{ record.creditedHours ?? record.hours }} 积分</span>
              </td>
              <td><StatusChip :label="record.reviewStatus" /></td>
              <td>
                <div class="flex flex-wrap gap-1.5">
                  <button
                    v-if="record.reviewStatus === '已驳回' && isCurrentUserRecord(record)"
                    type="button"
                    class="btn-secondary h-8 rounded-md px-3 text-xs"
                    @click="prepareRefill(record)"
                  >
                    重填
                  </button>
                  <button
                    v-if="isCurrentUserRecord(record) && record.reviewStatus !== '待审核'"
                    type="button"
                    class="btn-secondary h-8 rounded-md px-3 text-xs"
                    :disabled="Boolean(pendingAppealFor(record.id))"
                    @click="openAppeal(record)"
                  >
                    {{ pendingAppealFor(record.id) ? '申诉中' : '申诉' }}
                  </button>
                  <button
                    v-if="canReviewRecord(record)"
                    type="button"
                    class="btn-secondary h-8 rounded-md px-3 text-xs"
                    @click="openReview(record)"
                  >
                    审核
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="filteredRecords.length"
        class="grid gap-2 p-3 xl:hidden"
      >
        <article
          v-for="record in filteredRecords"
          :key="record.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <p class="truncate text-sm font-medium">
                {{ taskName(record) }}
              </p><p class="app-text-muted mt-1 text-xs">
                {{ record.userName }} · {{ record.workDate }} · {{ record.hours }} 积分
              </p>
            </div><StatusChip :label="record.reviewStatus" />
          </div>
          <p class="app-text-muted mt-2 text-xs leading-5">
            {{ record.description || '暂未填写工作说明' }}
          </p>
          <div
            v-if="record.editedBy"
            class="mt-2 rounded-md bg-amber-50 px-2.5 py-2 text-xs text-amber-800 dark:bg-amber-950/30 dark:text-amber-200"
          >
            <p>{{ record.editedBy }} 紧急代改：{{ record.editReason }}</p><p class="mt-1">
              本人 {{ record.creditedHours ?? record.hours / 2 }} 积分，代改人 {{ record.editorCreditedHours ?? record.hours / 2 }} 积分
            </p>
          </div>
          <div class="mt-3 grid gap-2 sm:grid-cols-2">
            <button
              v-if="record.reviewStatus === '已驳回' && isCurrentUserRecord(record)"
              type="button"
              class="btn-secondary h-9 w-full rounded-md text-xs"
              @click="prepareRefill(record)"
            >
              修改并重新提交
            </button>
            <button
              v-if="isCurrentUserRecord(record) && record.reviewStatus !== '待审核'"
              type="button"
              class="btn-secondary h-9 w-full rounded-md text-xs"
              :disabled="Boolean(pendingAppealFor(record.id))"
              @click="openAppeal(record)"
            >
              {{ pendingAppealFor(record.id) ? '申诉处理中' : '提交申诉' }}
            </button>
            <button
              v-if="canReviewRecord(record)"
              type="button"
              class="btn-secondary h-9 w-full rounded-md text-xs"
              @click="openReview(record)"
            >
              审核记录
            </button>
          </div>
        </article>
      </div>
      <div
        v-if="!filteredRecords.length"
        class="px-4 py-12 text-center text-sm text-[color:var(--text-secondary)]"
      >
        没有匹配的工作积分记录。
      </div>
    </section>

    <section
      v-if="store.visibleWorkHourAppeals.length"
      class="app-panel overflow-hidden"
    >
      <header class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-3">
        <div>
          <h2 class="text-sm font-semibold">
            工作积分申诉
          </h2>
          <p class="app-text-muted mt-0.5 text-xs">
            本人可申请修订已审核工作积分；辅导员、主席或部长审批。
          </p>
        </div>
        <span class="app-tag rounded-md px-2 py-1 text-xs">{{ store.visibleWorkHourAppeals.filter((item) => item.status === '待处理').length }} 待处理</span>
      </header>
      <div class="grid gap-2 p-3 lg:grid-cols-2">
        <article
          v-for="appeal in store.visibleWorkHourAppeals"
          :key="appeal.id"
          class="rounded-lg border border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] p-3"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <strong class="text-sm">{{ appeal.applicantName }} · 申请 {{ appeal.requestedHours }} 积分</strong>
              <p class="app-text-muted mt-1 text-xs">
                {{ appeal.reason }}
              </p>
            </div>
            <StatusChip :label="appeal.status" />
          </div>
          <p
            v-if="appeal.reviewComment"
            class="app-text-muted mt-2 text-xs"
          >
            {{ appeal.reviewedBy || '审批人' }}：{{ appeal.reviewComment }}
          </p>
          <button
            v-if="canReviewAppeal(appeal.id)"
            type="button"
            class="btn-primary mt-3 h-9 w-full rounded-md text-xs"
            @click="openAppealReview(appeal.id)"
          >
            审批申诉
          </button>
        </article>
      </div>
    </section>

    <section class="app-panel overflow-hidden">
      <header class="flex items-center justify-between gap-3 border-b border-[color:var(--border-soft)] px-4 py-3">
        <div>
          <h2 class="text-sm font-semibold">
            按日期填报工作积分
          </h2><p class="app-text-muted mt-0.5 text-xs">
            同一任务可分多天提交，每条记录单独审核。
          </p>
        </div><span class="app-tag rounded-md px-2 py-1 text-xs">{{ pendingHourTasks.length }} 项</span>
      </header>
      <div
        v-if="pendingHourTasks.length"
        class="grid gap-3 p-3 xl:grid-cols-2"
      >
        <article
          v-for="task in pendingHourTasks"
          :id="`workhour-task-${task.id}`"
          :key="task.id"
          class="rounded-lg border border-[color:var(--border-soft)] p-3 sm:p-4"
        >
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h3 class="truncate text-sm font-medium">
                {{ task.taskName }}
              </h3><p class="app-text-muted mt-1 text-xs">
                {{ task.groupName }} · 截止 {{ task.deadline }}
              </p>
            </div><StatusChip :label="task.status" />
          </div>
          <div class="mt-3 grid gap-2 sm:grid-cols-[140px_100px_minmax(0,1fr)]">
            <input
              v-model="draftFor(task.id).workDate"
              type="date"
              class="app-input h-9 min-w-0 px-2 text-sm"
              :disabled="busy"
            >
            <input
              v-model="draftFor(task.id).hours"
              inputmode="decimal"
              class="app-input h-9 min-w-0 px-3 text-sm"
              placeholder="积分"
              :disabled="busy"
            >
            <input
              v-model="draftFor(task.id).description"
              class="app-input h-9 min-w-0 px-3 text-sm"
              placeholder="工作说明"
              :disabled="busy"
            >
          </div>
          <p
            v-if="refillRecordId && store.workHourItems.find((item) => item.id === refillRecordId)?.taskId === task.id"
            class="mt-2 text-xs text-amber-700 dark:text-amber-200"
          >
            正在修改被退回的记录；保持原日期即可重新提交同日工作积分。
          </p>
          <button
            type="button"
            class="btn-primary mt-2 h-9 w-full rounded-md text-sm"
            :disabled="busy"
            @click="submitHours(task.id)"
          >
            提交本次工作积分
          </button>
        </article>
      </div>
      <div
        v-else
        class="px-4 py-10 text-center text-sm text-[color:var(--text-secondary)]"
      >
        当前没有进入工作积分填报阶段的任务。
      </div>
    </section>

    <div
      v-if="appealRecord || reviewingAppeal"
      class="fixed inset-0 z-[72] flex items-end justify-center bg-slate-950/45 sm:items-center sm:px-4"
      @click.self="closeAppeal"
    >
      <form
        v-if="appealRecord"
        class="app-panel w-full max-w-lg rounded-t-xl sm:rounded-lg"
        @submit.prevent="submitAppeal"
      >
        <header class="flex items-start justify-between border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2 class="font-semibold">
              提交工作积分申诉
            </h2><p class="app-text-muted mt-1 text-xs">
              {{ taskName(appealRecord) }} · 原记录 {{ appealRecord.hours }} 积分
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary h-8 w-8 rounded-md"
            aria-label="关闭"
            @click="closeAppeal"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <div class="grid gap-4 p-5">
          <label><span class="app-text-muted mb-1.5 block text-xs">申请修订为（工作积分）</span><input
            v-model="appealRequestedHours"
            inputmode="decimal"
            class="app-input h-10 w-full px-3 text-sm"
          ></label>
          <label><span class="app-text-muted mb-1.5 block text-xs">申诉原因</span><textarea
            v-model="appealReason"
            class="app-input min-h-24 w-full px-3 py-2.5 text-sm"
          /></label>
          <p
            v-if="errorMessage"
            class="text-sm text-red-600 dark:text-red-300"
          >
            {{ errorMessage }}
          </p>
        </div>
        <footer class="flex justify-end gap-2 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3">
          <button
            type="button"
            class="btn-secondary h-9 rounded-md px-4 text-sm"
            :disabled="busy"
            @click="closeAppeal"
          >
            取消
          </button>
          <button
            type="submit"
            class="btn-primary h-9 rounded-md px-5 text-sm"
            :disabled="busy"
          >
            提交申诉
          </button>
        </footer>
      </form>
      <form
        v-else-if="reviewingAppeal"
        class="app-panel w-full max-w-lg rounded-t-xl sm:rounded-lg"
        @submit.prevent="submitAppealReview('已通过')"
      >
        <header class="flex items-start justify-between border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2 class="font-semibold">
              审批工作积分申诉
            </h2><p class="app-text-muted mt-1 text-xs">
              {{ reviewingAppeal.applicantName }} · 申请 {{ reviewingAppeal.requestedHours }} 积分
            </p>
          </div>
          <button
            type="button"
            class="btn-secondary h-8 w-8 rounded-md"
            aria-label="关闭"
            @click="closeAppeal"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <div class="grid gap-4 p-5">
          <p class="rounded-lg bg-[color:var(--surface-secondary)] p-3 text-sm">
            {{ reviewingAppeal.reason }}
          </p>
          <label><span class="app-text-muted mb-1.5 block text-xs">审批意见</span><textarea
            v-model="appealReviewComment"
            class="app-input min-h-24 w-full px-3 py-2.5 text-sm"
          /></label>
          <p
            v-if="errorMessage"
            class="text-sm text-red-600 dark:text-red-300"
          >
            {{ errorMessage }}
          </p>
        </div>
        <footer class="grid grid-cols-3 gap-2 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3">
          <button
            type="button"
            class="btn-secondary h-9 rounded-md text-sm"
            :disabled="busy"
            @click="closeAppeal"
          >
            取消
          </button>
          <button
            type="button"
            class="btn-danger h-9 rounded-md text-sm"
            :disabled="busy"
            @click="submitAppealReview('已驳回')"
          >
            驳回
          </button>
          <button
            type="submit"
            class="btn-success h-9 rounded-md text-sm"
            :disabled="busy"
          >
            通过
          </button>
        </footer>
      </form>
    </div>

    <div
      v-if="reviewingRecord"
      class="fixed inset-0 z-[70] flex items-end justify-center bg-slate-950/45 sm:items-center sm:px-4"
      @click.self="closeReview"
    >
      <form
        class="app-panel max-h-[92vh] w-full max-w-lg overflow-y-auto rounded-t-xl sm:rounded-lg"
        @submit.prevent="submitReview('已通过')"
      >
        <header class="flex items-start justify-between border-b border-[color:var(--border-soft)] px-5 py-4">
          <div>
            <h2 class="text-base font-semibold">
              审核工作积分
            </h2><p class="app-text-muted mt-1 text-xs">
              {{ taskName(reviewingRecord) }} · {{ reviewingRecord.userName }}
            </p>
          </div><button
            type="button"
            class="btn-secondary h-8 w-8 rounded-md"
            aria-label="关闭"
            @click="closeReview"
          >
            <X class="mx-auto h-4 w-4" />
          </button>
        </header>
        <div class="grid gap-4 p-5">
          <div class="rounded-lg bg-[color:var(--surface-secondary)] p-3 text-sm">
            <div class="flex items-center gap-2">
              <Clock3 class="h-4 w-4 text-[color:var(--accent)]" /><strong>{{ reviewingRecord.workDate }} · {{ reviewingRecord.hours }} 积分</strong>
            </div><p class="app-text-muted mt-2 text-xs leading-5">
              {{ reviewingRecord.description }}
            </p>
          </div>
          <label><span class="app-text-muted mb-1.5 block text-xs">审核意见（必填）</span><textarea
            v-model="reviewComment"
            class="app-input min-h-20 w-full resize-y px-3 py-2.5 text-sm"
          /></label>
          <label
            v-if="canEmergencyEdit"
            class="flex items-start gap-3 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2.5 text-sm text-amber-900 dark:border-amber-900/60 dark:bg-amber-950/30 dark:text-amber-100"
          ><input
            v-model="emergencyEdit"
            type="checkbox"
            class="mt-0.5 size-4"
          ><span><strong class="block font-medium">负责人无暇修改，启用紧急代改</strong><span class="mt-1 block text-xs opacity-80">必须填写原因；通过后本人和代改审核人各计 50% 工作量。</span></span></label>
          <div
            v-if="emergencyEdit"
            class="grid gap-3 rounded-lg border border-amber-200 p-3 dark:border-amber-900/60"
          >
            <label><span class="app-text-muted mb-1 block text-xs">代改后工作积分</span><input
              v-model="emergencyHours"
              inputmode="decimal"
              class="app-input h-9 w-full px-3 text-sm"
            ></label>
            <label><span class="app-text-muted mb-1 block text-xs">代改后工作说明</span><textarea
              v-model="emergencyDescription"
              class="app-input min-h-20 w-full px-3 py-2 text-sm"
            /></label>
            <label><span class="app-text-muted mb-1 block text-xs">紧急代改原因</span><textarea
              v-model="emergencyReason"
              class="app-input min-h-20 w-full px-3 py-2 text-sm"
            /></label>
          </div>
          <p
            v-if="errorMessage"
            class="rounded-md bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/30 dark:text-red-200"
            role="alert"
          >
            {{ errorMessage }}
          </p>
        </div>
        <footer class="grid grid-cols-3 gap-2 border-t border-[color:var(--border-soft)] bg-[color:var(--surface-secondary)] px-5 py-3">
          <button
            type="button"
            class="btn-secondary rounded-md px-3 py-2 text-sm"
            :disabled="busy"
            @click="closeReview"
          >
            取消
          </button><button
            type="button"
            class="btn-danger rounded-md px-3 py-2 text-sm"
            :disabled="busy"
            @click="submitReview('已驳回')"
          >
            退回
          </button><button
            type="submit"
            class="btn-primary rounded-md px-3 py-2 text-sm"
            :disabled="busy"
          >
            通过
          </button>
        </footer>
      </form>
    </div>
  </div>
</template>
