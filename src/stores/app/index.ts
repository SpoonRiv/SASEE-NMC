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
} from '@/mocks/demoData'
import {
  fetchBootstrap,
  loginByAccount,
  patchTaskStatus,
  publishTaskApi,
  reviewWorkHourApi,
  updateUserMenuPermissionsApi,
  updateWorkHourApi,
} from '@/services/api'
import {
  buildDashboardMetrics,
  buildGroupWorkload,
  buildTaskStatusBoard,
  getRoleCapabilities,
  MENU_PERMISSION_OPTIONS,
  normalizeTask,
  normalizeUser,
  normalizeWorkflowStates,
} from '@/stores/app/support'
import type {
  CalendarEntry,
  MenuPermissionCode,
  OrganizationSummary,
  PublishTaskInput,
  PublishTaskResult,
  RoleMatrixRow,
  Task,
  TaskStatus,
  User,
  WorkHourStatus,
} from '@/types/domain'

export const useAppStore = defineStore('app', () => {
  const currentUserId = ref<number | null>(null)
  const booting = ref(false)
  const initialized = ref(false)
  const usingRemote = ref(false)
  const usersRef = ref<User[]>(users.map(normalizeUser))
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
      description: '当前录入 7 个真实测试账号。主席和部长按组织统筹，魏猛宇负责机动组，贾溪湍参加机动组。',
      departments: ['学生会主席', '宣传一部部长', '宣传二部部长'],
    },
  ])
  const roleMatrix = ref<RoleMatrixRow[]>([
    { role: '辅导员', post: '学院老师', scope: '全部组织、全部任务、全部工时', actions: '组织配置、权限分发、导出统计、终审工时' },
    { role: '主席和部长', post: '学生会主席、宣传一部部长、宣传二部部长', scope: '本组织任务与人员，不参加工作组', actions: '活动创建、任务分派、成果审核、工时审核' },
    { role: '组长', post: '机动组组长', scope: '负责的工作组和本人负责任务', actions: '骨干分配、初审成果、进度跟进' },
    { role: '骨干', post: '机动组骨干', scope: '本人参加工作组及参与任务', actions: '提交成果、填写工时、查看进度' },
  ])

  const currentUser = computed(() => usersRef.value.find((item) => item.id === currentUserId.value) ?? null)
  const roleCapabilities = computed(() => getRoleCapabilities(currentUser.value?.role))
  const menuPermissionOptions = MENU_PERMISSION_OPTIONS
  function hasMenuPermission(code: MenuPermissionCode) {
    return currentUser.value?.menuPermissions.includes(code) ?? false
  }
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

  function isTaskInOrganization(task: Task, organization: string) {
    const activity = activitiesRef.value.find((item) => item.id === task.activityId)
    return activity?.organization === organization
  }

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
          isTaskInOrganization(task, user.organization) ||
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
    if (user.role === 'COUNSELOR') {
      return workHourItems.value
    }
    if (user.role === 'MINISTER') {
      return workHourItems.value.filter((item) => {
        const task = taskItems.value.find((candidate) => candidate.id === item.taskId)
        return task ? isTaskInOrganization(task, user.organization) : item.userName === user.name
      })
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
      return usersRef.value.filter(
        (item) => item.organization === user.organization && item.role !== 'COUNSELOR',
      )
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
    if (user.role === 'COUNSELOR') {
      return taskItems.value
    }
    if (user.role === 'MINISTER') {
      return taskItems.value.filter(
        (task) =>
          isTaskInOrganization(task, user.organization) ||
          task.assigneeName === user.name ||
          task.reviewerName === user.name,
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
    return taskItems.value.filter(
      (task) => task.assigneeName === user.name || task.reviewerName === user.name,
    )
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

  async function publishTask(input: PublishTaskInput): Promise<PublishTaskResult> {
    const operator = currentUser.value
    if (!operator) {
      throw new Error('请先登录后再发布任务。')
    }
    if (!hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('当前账号没有发布任务权限。')
    }

    if (usingRemote.value) {
      const published = await publishTaskApi({
        ...input,
        operatorId: operator.id,
      })
      const normalizedTask = normalizeTask(published.task)
      taskItems.value = [
        normalizedTask,
        ...taskItems.value.filter((item) => item.id !== normalizedTask.id),
      ]
      calendarEntriesRef.value = [
        ...calendarEntriesRef.value.filter((item) => item.id !== published.calendarEntry.id),
        published.calendarEntry,
      ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
      refreshDerivedState()
      return {
        task: normalizedTask,
        calendarEntry: published.calendarEntry,
      }
    }

    const nextId = Math.max(...taskItems.value.map((item) => item.id), 200) + 1
    const activity = activitiesRef.value.find((item) => item.id === input.activityId)
    if (!activity) {
      throw new Error('请选择有效的所属活动。')
    }
    const task: Task = {
      id: nextId,
      activityId: input.activityId,
      taskName: input.taskName,
      taskType: input.taskType,
      groupName: input.groupName,
      assigneeName: input.assigneeName,
      reviewerName: input.reviewerName,
      status: '待分配',
      deadline: input.deadline,
      needWorkHour: true,
      priority: input.priority,
    }
    const calendarEntry: CalendarEntry = {
      id: getNextCalendarEntryId(),
      publishDate: input.publishDate,
      activityTitle: activity.title,
      taskName: input.taskName,
      groupName: input.groupName,
      ownerName: input.reviewerName,
      assigneeName: input.assigneeName,
      status: '待分配',
      publishedBy: operator.name,
      publishedByRole: operator.role,
      updatedBy: operator.name,
      updatedAt: new Date().toISOString().slice(0, 16).replace('T', ' '),
    }
    taskItems.value = [task, ...taskItems.value]
    calendarEntriesRef.value = [...calendarEntriesRef.value, calendarEntry].sort((left, right) =>
      left.publishDate.localeCompare(right.publishDate),
    )
    refreshDerivedState()
    return { task, calendarEntry }
  }

  async function updateUserMenuPermissions(userId: number, permissionCodes: MenuPermissionCode[]) {
    const operator = currentUser.value
    if (!operator || operator.role !== 'COUNSELOR') {
      throw new Error('只有辅导员可以配置学生权限。')
    }

    const normalizedCodes = [
      ...new Set<MenuPermissionCode>(['CALENDAR', ...permissionCodes]),
    ]
    if (usingRemote.value) {
      const updated = normalizeUser(
        await updateUserMenuPermissionsApi(userId, normalizedCodes, operator.id),
      )
      usersRef.value = usersRef.value.map((item) => (item.id === userId ? updated : item))
      return
    }

    const target = usersRef.value.find((item) => item.id === userId)
    if (!target || target.role === 'COUNSELOR') {
      throw new Error('该账号不能修改。')
    }
    target.menuPermissions = normalizedCodes
  }

  function assignTaskGroup(taskId: number, groupName: string) {
    const group = workGroupsRef.value.find((item) => item.name === groupName)
    taskItems.value = taskItems.value.map((task) =>
      task.id === taskId
        ? {
            ...task,
            groupName,
            reviewerName: group?.leaderName ?? task.reviewerName,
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
    dashboardMetrics: dashboardMetricsRef,
    roleCapabilities,
    menuPermissionOptions,
    hasMenuPermission,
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
    updateTaskStatus,
    updateUserMenuPermissions,
    usingRemote,
    users: usersRef,
    visibleTaskItems,
    visibleWorkHours,
    workflowStates: workflowStatesRef,
    workGroups: workGroupsRef,
    workHourItems,
  }
})
