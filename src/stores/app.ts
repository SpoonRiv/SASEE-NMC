import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  activities,
  calendarEntries,
  dashboardMetrics,
  groupWorkload,
  submissions,
  taskStatusBoard,
  tasks,
  users,
  workGroups,
  workHours,
  workflowStates,
} from '@/data/mockData'
import {
  createCalendarEntryApi,
  fetchBootstrap,
  loginByAccount,
  patchTaskStatus,
  reviewWorkHourApi,
  updateWorkHourApi,
  updateCalendarEntryApi,
} from '@/lib/api'
import type {
  CalendarEntry,
  DashboardMetric,
  OrganizationSummary,
  ReportItem,
  RoleMatrixRow,
  Task,
  TaskStatus,
  User,
  WorkHourRecord,
  WorkHourStatus,
  WorkflowState,
} from '@/types/demo'

type RoleCapabilities = {
  canPublishTask: boolean
  canManageCalendar: boolean
  canAssignGroup: boolean
  canAssignMember: boolean
  canReviewWorkHours: boolean
  canSubmitWorkHours: boolean
  canArchiveTasks: boolean
  canManageProgress: boolean
  canViewOrganization: boolean
  canViewReports: boolean
  canViewSettings: boolean
}

const defaultWorkflowStates: WorkflowState[] = workflowStates.map((item) => ({
  code: item.code,
  desc: item.desc,
})) as WorkflowState[]

const legacyStatusMap: Record<string, TaskStatus> = {
  待分配: '待分配',
  进行中: '进行中',
  待审核: '审核修改中',
  打回修改: '审核修改中',
  审核修改中: '审核修改中',
  待填工时: '待填报工时',
  待填报工时: '待填报工时',
  待整理归档: '待整理归档',
  已归档: '已完成',
  已完成: '已完成',
}

function normalizeTaskStatus(status: string): TaskStatus {
  return legacyStatusMap[status] ?? '进行中'
}

function normalizeTask(task: Task): Task {
  return {
    ...task,
    status: normalizeTaskStatus(task.status),
  }
}

function normalizeUser(user: User): User {
  return {
    ...user,
    identityTag: normalizeIdentityTag(user.identityTag, user.role, user.postName),
    phone: user.phone || '待补充',
    managedGroups: user.managedGroups ?? [],
    groupIds: user.groupIds ?? [],
  }
}

/** 将身份标签归一为最多 3 个字的展示文案。 */
function normalizeIdentityTag(identityTag: string | undefined, role: User['role'], postName: string) {
  const normalized = identityTag?.trim()
  if (normalized) {
    return normalized.slice(0, 3)
  }
  if (role === 'COUNSELOR') {
    return '辅导员'
  }
  if (role === 'MINISTER') {
    return postName.includes('主席') ? '主席' : '部长'
  }
  if (role === 'LEADER') {
    return '组长'
  }
  return '骨干'
}

function normalizeWorkflowStates(items: WorkflowState[]): WorkflowState[] {
  if (!items.length) {
    return [...defaultWorkflowStates]
  }

  const seen = new Set<TaskStatus>()
  const normalized = items
    .map((item) => ({
      code: normalizeTaskStatus(item.code),
      desc: item.desc,
    }))
    .filter((item) => {
      if (seen.has(item.code)) {
        return false
      }
      seen.add(item.code)
      return true
    })

  return normalized.length ? normalized : [...defaultWorkflowStates]
}

function buildTaskStatusBoard(items: Task[]): ReportItem[] {
  const order: TaskStatus[] = ['待分配', '进行中', '审核修改中', '待填报工时', '待整理归档', '已完成']
  return order.map((status) => ({
    label: status,
    value: items.filter((item) => item.status === status).length,
  }))
}

function buildGroupWorkload(items: Task[]): ReportItem[] {
  return Object.entries(
    items.reduce<Record<string, number>>((acc, item) => {
      acc[item.groupName] = (acc[item.groupName] ?? 0) + 1
      return acc
    }, {}),
  )
    .sort((a, b) => b[1] - a[1])
    .slice(0, 5)
    .map(([label, value]) => ({ label, value }))
}

function buildDashboardMetrics(items: Task[], workHourItems: WorkHourRecord[]): DashboardMetric[] {
  return [
    { label: '全部任务', value: String(items.length), trend: '覆盖当前活动周期内的全部任务' },
    { label: '进行中任务', value: String(items.filter((item) => item.status === '进行中').length), trend: '正在由工作组和成员推进' },
    {
      label: '待整理归档',
      value: String(items.filter((item) => item.status === '待整理归档').length),
      trend: '等待补齐发布链接或成果材料',
    },
    {
      label: '待审工时',
      value: String(workHourItems.filter((item) => item.reviewStatus === '待审核').length),
      trend: '审核后纳入成员工作量统计',
    },
  ]
}

function getRoleCapabilities(role?: User['role']): RoleCapabilities {
  switch (role) {
    case 'COUNSELOR':
      return {
        canPublishTask: true,
        canManageCalendar: true,
        canAssignGroup: false,
        canAssignMember: false,
        canReviewWorkHours: false,
        canSubmitWorkHours: false,
        canArchiveTasks: false,
        canManageProgress: false,
        canViewOrganization: true,
        canViewReports: true,
        canViewSettings: true,
      }
    case 'MINISTER':
      return {
        canPublishTask: false,
        canManageCalendar: true,
        canAssignGroup: true,
        canAssignMember: true,
        canReviewWorkHours: true,
        canSubmitWorkHours: true,
        canArchiveTasks: true,
        canManageProgress: true,
        canViewOrganization: true,
        canViewReports: true,
        canViewSettings: false,
      }
    case 'LEADER':
      return {
        canPublishTask: false,
        canManageCalendar: false,
        canAssignGroup: false,
        canAssignMember: true,
        canReviewWorkHours: false,
        canSubmitWorkHours: true,
        canArchiveTasks: false,
        canManageProgress: true,
        canViewOrganization: false,
        canViewReports: false,
        canViewSettings: false,
      }
    default:
      return {
        canPublishTask: false,
        canManageCalendar: false,
        canAssignGroup: false,
        canAssignMember: false,
        canReviewWorkHours: false,
        canSubmitWorkHours: true,
        canArchiveTasks: false,
        canManageProgress: true,
        canViewOrganization: false,
        canViewReports: false,
        canViewSettings: false,
      }
  }
}

export const useAppStore = defineStore('app', () => {
  const currentUserId = ref<number | null>(null)
  const booting = ref(false)
  const initialized = ref(false)
  const usingRemote = ref(false)
  const usersRef = ref<User[]>([...users])
  const activitiesRef = ref([...activities])
  const calendarEntriesRef = ref<CalendarEntry[]>([...calendarEntries])
  const taskItems = ref([...tasks])
  const workHourItems = ref([...workHours])
  const submissionsRef = ref([...submissions])
  const workGroupsRef = ref([...workGroups])
  const workflowStatesRef = ref([...workflowStates])
  const dashboardMetricsRef = ref([...dashboardMetrics])
  const taskStatusBoardRef = ref([...taskStatusBoard])
  const groupWorkloadRef = ref([...groupWorkload])
  const organizationSummaries = ref<OrganizationSummary[]>([
    {
      name: '本科学生会',
      description: '根据演示成员数据梳理为主席、部长、组长和骨干，覆盖新闻、摄影、节庆、机动、专栏、设计 6 个工作组。',
      departments: ['学生会主席', '宣传一部部长', '宣传二部部长'],
    },
  ])
  const roleMatrix = ref<RoleMatrixRow[]>([
    { role: '辅导员', post: '学院老师', scope: '全部组织、全部任务、全部工时', actions: '组织配置、权限分发、导出统计、终审工时' },
    { role: '主席和部长', post: '学生会主席、宣传一部部长、宣传二部部长', scope: '分管部门与工作组', actions: '活动创建、任务分派、成果审核、工时审核' },
    { role: '组长', post: '宣传一部副部长、宣传二部副部长', scope: '本组和本人负责任务', actions: '骨干分配、初审成果、进度跟进' },
    { role: '骨干', post: '执行成员', scope: '本人参与任务', actions: '提交成果、填写工时、查看进度' },
  ])

  const currentUser = computed(() => usersRef.value.find((item) => item.id === currentUserId.value) ?? null)
  const roleCapabilities = computed(() => getRoleCapabilities(currentUser.value?.role))
  const roleLabel = computed(() => {
    return currentUser.value?.identityTag ?? '骨干'
  })
  const roleSummary = computed(() => {
    switch (currentUser.value?.role) {
      case 'COUNSELOR':
        return '关注全部任务待办与完成情况，可直接发布任务。'
      case 'MINISTER':
        return '负责分配任务组、指派执行人，也可自己参与任务、填报工时和整理归档。'
      case 'LEADER':
        return '负责给骨干分配任务、跟进进度，也可自己执行任务并填报工时。'
      default:
        return '聚焦我的任务进度和工时填报。'
    }
  })

  const visibleTaskItems = computed(() => {
    const user = currentUser.value
    if (!user) {
      return taskItems.value
    }
    if (user.role === 'COUNSELOR') {
      return taskItems.value
    }
    if (user.role === 'MINISTER') {
      return taskItems.value.filter(
        (task) =>
          user.managedGroups.includes(task.groupName) ||
          task.reviewerName === user.name ||
          task.assigneeName === user.name,
      )
    }
    if (user.role === 'LEADER') {
      return taskItems.value.filter(
        (task) =>
          user.managedGroups.includes(task.groupName) ||
          task.assigneeName === user.name ||
          task.reviewerName === user.name,
      )
    }
    return taskItems.value.filter((task) => task.assigneeName === user.name || task.reviewerName === user.name)
  })

  const pendingTasks = computed(() =>
    visibleTaskItems.value.filter((task) => task.status !== '已完成'),
  )

  const pendingWorkHours = computed(() =>
    workHourItems.value.filter((item) => item.reviewStatus === '待审核'),
  )

  const visibleWorkHours = computed(() => {
    const user = currentUser.value
    if (!user) {
      return workHourItems.value
    }
    if (user.role === 'COUNSELOR' || user.role === 'MINISTER') {
      return workHourItems.value
    }
    return workHourItems.value.filter((item) => item.userName === user.name)
  })

  const todoTaskCount = computed(() => pendingTasks.value.length)
  const completedTaskCount = computed(() => visibleTaskItems.value.filter((task) => task.status === '已完成').length)

  function getJoinedGroups(user: User) {
    const explicitGroups = workGroupsRef.value
      .filter((group) => user.groupIds.includes(group.id))
      .map((group) => group.name)

    const combined = [...explicitGroups, ...user.managedGroups]
    return [...new Set(combined)]
  }

  const assignableUsers = computed(() => {
    const user = currentUser.value
    if (!user) {
      return []
    }

    if (user.role === 'COUNSELOR') {
      return usersRef.value.filter((item) => item.role !== 'COUNSELOR')
    }

    if (user.role === 'MINISTER') {
      const allowedGroups = new Set(getJoinedGroups(user))
      return usersRef.value.filter((item) => {
        if (item.id === user.id) {
          return true
        }
        if (item.organization !== user.organization) {
          return false
        }
        return getJoinedGroups(item).some((groupName) => allowedGroups.has(groupName))
      })
    }

    if (user.role === 'LEADER') {
      const allowedGroups = new Set(getJoinedGroups(user))
      return usersRef.value.filter((item) => {
        if (item.id === user.id) {
          return true
        }
        if (item.role !== 'CORE_MEMBER') {
          return false
        }
        return getJoinedGroups(item).some((groupName) => allowedGroups.has(groupName))
      })
    }

    return [user]
  })

  function getUserRelatedTasks(user: User) {
    return taskItems.value.filter((task) => {
      if (task.assigneeName === user.name || task.reviewerName === user.name) {
        return true
      }
      const joinedGroups = getJoinedGroups(user)
      return joinedGroups.includes(task.groupName)
    })
  }

  function getUserPendingTasks(user: User) {
    return getUserRelatedTasks(user).filter((task) => task.status !== '已完成')
  }

  function refreshDerivedState() {
    dashboardMetricsRef.value = buildDashboardMetrics(taskItems.value, workHourItems.value)
    taskStatusBoardRef.value = buildTaskStatusBoard(taskItems.value)
    groupWorkloadRef.value = buildGroupWorkload(taskItems.value)
  }

  /** 返回下一个宣传日历条目编号。 */
  function getNextCalendarEntryId() {
    return Math.max(...calendarEntriesRef.value.map((item) => item.id), 1000) + 1
  }

  function applyBootstrapData(payload: Awaited<ReturnType<typeof fetchBootstrap>>) {
    usersRef.value = payload.users.map(normalizeUser)
    activitiesRef.value = payload.activities
    calendarEntriesRef.value = payload.calendarEntries
    taskItems.value = payload.tasks.map(normalizeTask)
    submissionsRef.value = payload.submissions
    workHourItems.value = payload.workHours
    workGroupsRef.value = payload.workGroups
    workflowStatesRef.value = normalizeWorkflowStates(payload.workflowStates)
    organizationSummaries.value = payload.organization.organizations
    roleMatrix.value = payload.organization.roleMatrix
    refreshDerivedState()
  }

  async function initialize() {
    if (initialized.value) {
      return
    }
    booting.value = true
    try {
      const payload = await fetchBootstrap()
      applyBootstrapData(payload)
      usingRemote.value = true
    } catch {
      usingRemote.value = false
    } finally {
      initialized.value = true
      booting.value = false
    }
  }

  async function login(account: string, password: string) {
    try {
      const response = await loginByAccount(account, password)
      if (!response.success || !response.user) {
        return false
      }
      const normalizedUser = normalizeUser(response.user)
      currentUserId.value = normalizedUser.id
      const exists = usersRef.value.find((item) => item.id === normalizedUser.id)
      if (!exists) {
        usersRef.value = [...usersRef.value, normalizedUser]
      }
      usingRemote.value = true
      return true
    } catch {
      return false
    }
  }

  function logout() {
    currentUserId.value = null
  }

  async function updateTaskStatus(taskId: number, status: TaskStatus) {
    if (usingRemote.value) {
      try {
        const updated = await patchTaskStatus(taskId, status)
        taskItems.value = taskItems.value.map((item) => (item.id === taskId ? normalizeTask(updated) : item))
        refreshDerivedState()
        return
      } catch {
        usingRemote.value = false
      }
    }
    const target = taskItems.value.find((item) => item.id === taskId)
    if (target) {
      target.status = status
      refreshDerivedState()
    }
  }

  async function reviewWorkHour(recordId: number, status: WorkHourStatus, comment: string) {
    if (usingRemote.value) {
      try {
        const updated = await reviewWorkHourApi(recordId, status, comment)
        workHourItems.value = workHourItems.value.map((item) => (item.id === recordId ? updated : item))
        refreshDerivedState()
        return
      } catch {
        usingRemote.value = false
      }
    }
    const target = workHourItems.value.find((item) => item.id === recordId)
    if (target) {
      target.reviewStatus = status
      target.reviewComment = comment
      refreshDerivedState()
    }
  }

  /** 审核前允许负责人修正工时数与说明。 */
  async function updateWorkHour(recordId: number, hours: number, comment: string) {
    if (usingRemote.value) {
      try {
        const updated = await updateWorkHourApi(recordId, hours, comment)
        workHourItems.value = workHourItems.value.map((item) => (item.id === recordId ? updated : item))
        refreshDerivedState()
        return
      } catch {
        usingRemote.value = false
      }
    }
    const target = workHourItems.value.find((item) => item.id === recordId)
    if (target) {
      target.hours = hours > 0 ? hours : target.hours
      target.reviewComment = comment || target.reviewComment
      refreshDerivedState()
    }
  }

  /** 创建宣传日历条目，仅允许辅导员和主席部长维护。 */
  async function createCalendarEntry(input: {
    publishDate: string
    activityTitle: string
    taskName: string
    groupName: string
    ownerName: string
    assigneeName: string
    status: TaskStatus
  }) {
    const operatorName = currentUser.value?.name ?? ''
    const operatorRole = currentUser.value?.role ?? ''
    if (usingRemote.value) {
      try {
        const created = await createCalendarEntryApi({
          ...input,
          operatorName,
          operatorRole,
        })
        calendarEntriesRef.value = [...calendarEntriesRef.value, created].sort((left, right) =>
          left.publishDate.localeCompare(right.publishDate),
        )
        return
      } catch {
        usingRemote.value = false
      }
    }

    calendarEntriesRef.value = [
      ...calendarEntriesRef.value,
      {
        id: getNextCalendarEntryId(),
        ...input,
        publishedBy: operatorName,
        publishedByRole: (operatorRole as User['role']) || 'COUNSELOR',
        updatedBy: operatorName,
        updatedAt: new Date().toISOString().slice(0, 16).replace('T', ' '),
      },
    ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
  }

  /** 更新宣传日历条目，仅允许辅导员和主席部长维护。 */
  async function updateCalendarEntry(entryId: number, input: {
    publishDate: string
    activityTitle: string
    taskName: string
    groupName: string
    ownerName: string
    assigneeName: string
    status: TaskStatus
  }) {
    const operatorName = currentUser.value?.name ?? ''
    const operatorRole = currentUser.value?.role ?? ''
    if (usingRemote.value) {
      try {
        const updated = await updateCalendarEntryApi(entryId, {
          ...input,
          operatorName,
          operatorRole,
        })
        calendarEntriesRef.value = calendarEntriesRef.value
          .map((item) => (item.id === entryId ? updated : item))
          .sort((left, right) => left.publishDate.localeCompare(right.publishDate))
        return
      } catch {
        usingRemote.value = false
      }
    }

    calendarEntriesRef.value = calendarEntriesRef.value
      .map((item) =>
        item.id === entryId
          ? {
              ...item,
              ...input,
              updatedBy: operatorName,
              updatedAt: new Date().toISOString().slice(0, 16).replace('T', ' '),
            }
          : item,
      )
      .sort((left, right) => left.publishDate.localeCompare(right.publishDate))
  }

  function publishTask(input: {
    activityId?: number
    taskName: string
    taskType: string
    groupName: string
    assigneeName?: string
    reviewerName?: string
    deadline: string
    priority: Task['priority']
  }) {
    const nextId = Math.max(...taskItems.value.map((item) => item.id), 200) + 1
    taskItems.value = [
      {
        id: nextId,
        activityId: input.activityId ?? activitiesRef.value[0]?.id ?? 101,
        taskName: input.taskName,
        taskType: input.taskType,
        groupName: input.groupName,
        assigneeName: input.assigneeName ?? '待指派',
        reviewerName: input.reviewerName ?? currentUser.value?.name ?? '辅导员',
        status: '待分配',
        deadline: input.deadline,
        needWorkHour: true,
        priority: input.priority,
      },
      ...taskItems.value,
    ]
    refreshDerivedState()
  }

  function assignTaskGroup(taskId: number, groupName: string) {
    const group = workGroupsRef.value.find((item) => item.name === groupName)
    taskItems.value = taskItems.value.map((task) =>
      task.id === taskId
        ? {
            ...task,
            groupName,
            reviewerName: group?.managerNames[0] ?? task.reviewerName,
          }
        : task,
    )
    refreshDerivedState()
  }

  function assignTaskMember(taskId: number, assigneeName: string) {
    taskItems.value = taskItems.value.map((task) =>
      task.id === taskId
        ? {
            ...task,
            assigneeName,
            status: task.status === '待分配' ? '进行中' : task.status,
          }
        : task,
    )
    refreshDerivedState()
  }

  function submitWorkHour(taskId: number, hours: number, comment: string) {
    const userName = currentUser.value?.name ?? '当前成员'
    const nextId = Math.max(...workHourItems.value.map((item) => item.id), 400) + 1
    const existing = workHourItems.value.find((item) => item.taskId === taskId && item.userName === userName)

    if (existing) {
      existing.hours = hours
      existing.reviewStatus = '待审核'
      existing.reviewComment = comment
    } else {
      workHourItems.value = [
        {
          id: nextId,
          taskId,
          userName,
          hours,
          workDate: new Date().toISOString().slice(0, 10),
          reviewStatus: '待审核',
          reviewComment: comment,
        },
        ...workHourItems.value,
      ]
    }

    const task = taskItems.value.find((item) => item.id === taskId)
    if (task && task.status === '待填报工时') {
      task.status = '待整理归档'
    }
    refreshDerivedState()
  }

  function saveArchive(taskId: number, archiveTitle: string, archiveLink: string) {
    taskItems.value = taskItems.value.map((task) =>
      task.id === taskId
        ? {
            ...task,
            archiveTitle,
            archiveLink,
            status: '已完成',
          }
        : task,
    )
    refreshDerivedState()
  }

  refreshDerivedState()

  return {
    activities: activitiesRef,
    calendarEntries: calendarEntriesRef,
    assignableUsers,
    booting,
    completedTaskCount,
    currentUser,
    createCalendarEntry,
    dashboardMetrics: dashboardMetricsRef,
    roleCapabilities,
    roleLabel,
    roleSummary,
    initialize,
    groupWorkload: groupWorkloadRef,
    login,
    logout,
    publishTask,
    organizationSummaries,
    pendingTasks,
    pendingWorkHours,
    reviewWorkHour,
    roleMatrix,
    assignTaskGroup,
    assignTaskMember,
    saveArchive,
    submissions: submissionsRef,
    taskItems,
    taskStatusBoard: taskStatusBoardRef,
    todoTaskCount,
    getJoinedGroups,
    getUserPendingTasks,
    submitWorkHour,
    updateWorkHour,
    updateCalendarEntry,
    updateTaskStatus,
    usingRemote,
    users: usersRef,
    visibleTaskItems,
    visibleWorkHours,
    workflowStates: workflowStatesRef,
    workGroups: workGroupsRef,
    workHourItems,
  }
})
