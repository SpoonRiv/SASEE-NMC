import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  activities,
  calendarEntries,
  dashboardMetrics,
  tasks,
  users,
  workGroups,
  workHours,
  workflowStates,
} from '@/mocks/demoData'
import {
  archiveTaskApi,
  createActivityApi,
  createCalendarPlanApi,
  createCalendarPlanBatchApi,
  createDraftApi,
  createDraftBatchApi,
  createWorkHourAppealApi,
  createWorkHourApi,
  emergencyEditWorkHourApi,
  fetchBootstrap,
  importPersonnelRosterApi,
  loginByAccount,
  markNotificationReadApi,
  patchTaskStatus,
  publishDraftApi,
  reopenTaskApi,
  reviewSubmissionApi,
  reviewWorkHourAppealApi,
  reviewWorkHourApi,
  spawnTaskFromCalendarApi,
  submitResultApi,
  updateActivityApi,
  updateCalendarPublishDateApi,
  updateRoleMenuPermissionsApi,
  updateTaskAssignmentApi,
} from '@/services/api'
import {
  buildDashboardMetrics,
  buildGroupWorkload,
  buildTaskStatusBoard,
  getDefaultMenuPermissions,
  getRoleCapabilities,
  MENU_PERMISSION_OPTIONS,
  normalizeTask,
  normalizeUser,
  normalizeWorkflowStates,
} from '@/stores/app/support'
import type {
  ActivityInput,
  CalendarEntry,
  MenuPermissionCode,
  Notification,
  OrganizationSummary,
  PerformanceItem,
  PersonnelImportResult,
  PublishTaskInput,
  ResultDecision,
  RoleMatrixRow,
  RolePermission,
  Submission,
  SubmitResultInput,
  Task,
  TaskParticipant,
  TaskStatus,
  User,
  UserRole,
  WorkHourAppeal,
  WorkHourStatus,
} from '@/types/domain'
import type { CreateCalendarPlanInput } from '@/services/api'

export const useAppStore = defineStore('app', () => {
  const currentUserId = ref<number | null>(null)
  const booting = ref(false)
  const initialized = ref(false)
  const usingRemote = ref(false)
  const connectionMessage = ref('')
  const usersRef = ref<User[]>(users.map(normalizeUser))
  const activitiesRef = ref([...activities])
  const calendarEntriesRef = ref<CalendarEntry[]>([...calendarEntries])
  const taskItems = ref(tasks.map(normalizeTask))
  const workHourItems = ref([...workHours])
  const submissionsRef = ref<Submission[]>([])
  const notificationsRef = ref<Notification[]>([])
  const workHourAppealsRef = ref<WorkHourAppeal[]>([])
  const performanceItemsRef = ref<PerformanceItem[]>([])
  const workGroupsRef = ref([...workGroups])
  const rolePermissionsRef = ref<RolePermission[]>(
    (['COUNSELOR', 'MINISTER', 'LEADER', 'CORE_MEMBER'] as UserRole[]).map((role) => ({
      role,
      menuPermissions: getDefaultMenuPermissions(role),
    })),
  )
  const workflowStatesRef = ref([...workflowStates])
  const dashboardMetricsRef = ref([...dashboardMetrics])
  const organizationSummaries = ref<OrganizationSummary[]>([
    {
      name: '本科学生会',
      description: '当前录入 40 名本科学生会成员，统一按主席部长、组长和骨干三类身份管理，分属 6 个工作组。',
      departments: ['副主席', '宣传一部', '宣传二部'],
    },
  ])
  const roleMatrix = ref<RoleMatrixRow[]>([
    { role: '辅导员', post: '学院老师', scope: '全部组织、全部任务、全部工作积分', actions: '宣传需求提交、组织配置、权限分发、只读监管与工作积分审核' },
    { role: '主席部长', post: '副主席、部长、负责人', scope: '本组织任务与人员，不参加工作组', actions: '需求受理、任务下发、进度管理、工作积分审核' },
    { role: '组长', post: '各工作组组长', scope: '负责的工作组和本人负责任务', actions: '骨干分配、任务推进、进度跟进' },
    { role: '骨干', post: '宣传一部、宣传二部骨干', scope: '本人参加工作组及参与任务', actions: '执行任务、更新进度、填写工作积分' },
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
        return '提交宣传需求、查看业务进度，并审核工作积分。'
      case 'MINISTER':
        return '可受理宣传需求、编排并发布任务、更新进度、审核工作积分和完成归档。'
      case 'LEADER':
        return '负责本组任务分工、执行推进和工作积分填报。'
      default:
        return '聚焦我的任务进度和工作积分填报。'
    }
  })

  function isTaskInOrganization(task: Task, organization: string) {
    const activity = activitiesRef.value.find((item) => item.id === task.activityId)
    return activity?.organization === organization
  }

  function taskParticipants(task: Task): TaskParticipant[] {
    if (task.participants?.length) {
      return task.participants
    }
    const legacyAssignee = usersRef.value.find((user) => user.name === task.assigneeName)
    if (!legacyAssignee || task.assigneeName === '待指派') {
      return []
    }
    return [{
      userId: legacyAssignee.id,
      userName: legacyAssignee.name,
      division: '任务执行',
      isPrimary: true,
    }]
  }

  function normalizeTaskRelations(task: Task): Task {
    const normalized = normalizeTask(task)
    const participants = taskParticipants(normalized)
    const primary = participants.find((participant) => participant.isPrimary) ?? participants[0]
    return {
      ...normalized,
      participants: participants.map((participant) => ({
        ...participant,
        isPrimary: participant.userId === primary?.userId,
      })),
      assigneeName: primary?.userName ?? normalized.assigneeName,
    }
  }

  function isTaskParticipant(task: Task, user: User) {
    return taskParticipants(task).some(
      (participant) => participant.userId === user.id,
    )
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
          isTaskParticipant(task, user) ||
          task.reviewerName === user.name,
      )
    }
    if (user.role === 'LEADER') {
      return taskItems.value.filter(
        (task) =>
          user.managedGroups.includes(task.groupName) ||
          isTaskParticipant(task, user) ||
          task.reviewerName === user.name,
      )
    }
    return taskItems.value.filter(
      (task) => isTaskParticipant(task, user) || task.reviewerName === user.name,
    )
  })

  const visibleActivities = computed(() => {
    const user = currentUser.value
    const pendingActivities = activitiesRef.value.filter((activity) => activity.status !== '已转任务')
    if (!user) {
      return pendingActivities
    }
    if (user.role === 'COUNSELOR') {
      return pendingActivities.filter((activity) => activity.createdById === user.id)
    }
    if (user.role === 'MINISTER') {
      const visibleActivityIds = new Set(visibleTaskItems.value.map((task) => task.activityId))
      return pendingActivities.filter(
        (activity) => activity.organization === user.organization || visibleActivityIds.has(activity.id),
      )
    }
    const visibleActivityIds = new Set(visibleTaskItems.value.map((task) => task.activityId))
    return pendingActivities.filter((activity) => visibleActivityIds.has(activity.id))
  })

  const pendingTasks = computed(() =>
    visibleTaskItems.value.filter((task) => task.status !== '已完成'),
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
      return workHourItems.value.filter((record) => {
        const task = taskItems.value.find((item) => item.id === record.taskId)
        if (task && isTaskInOrganization(task, user.organization)) {
          return true
        }
        const isOwner = record.userId ? record.userId === user.id : record.userName === user.name
        const isEditor = record.editedById ? record.editedById === user.id : record.editedBy === user.name
        return isOwner || isEditor
      })
    }
    if (user.role === 'LEADER') {
      const visibleTaskIds = new Set(visibleTaskItems.value.map((task) => task.id))
      return workHourItems.value.filter((item) => visibleTaskIds.has(item.taskId))
    }
    return workHourItems.value.filter((item) => item.userId ? item.userId === user.id : item.userName === user.name)
  })

  const visibleSubmissions = computed(() => {
    const visibleTaskIds = new Set(visibleTaskItems.value.map((task) => task.id))
    return submissionsRef.value.filter((submission) => visibleTaskIds.has(submission.taskId))
  })

  const visibleWorkHourAppeals = computed(() => {
    const user = currentUser.value
    if (!user) return workHourAppealsRef.value
    if (user.role === 'COUNSELOR' || user.role === 'MINISTER') return workHourAppealsRef.value
    return workHourAppealsRef.value.filter((appeal) =>
      appeal.applicantId ? appeal.applicantId === user.id : appeal.applicantName === user.name,
    )
  })

  const userNotifications = computed(() => {
    const userId = currentUser.value?.id
    if (!userId) return []
    return notificationsRef.value
      .filter((notification) => notification.userId === userId)
      .sort((left, right) => right.createdAt.localeCompare(left.createdAt))
  })

  const unreadNotificationCount = computed(() =>
    userNotifications.value.filter((notification) => !notification.read).length,
  )

  function latestSubmissionForTask(taskId: number) {
    return submissionsRef.value
      .filter((submission) => submission.taskId === taskId)
      .sort((left, right) => (right.versionNo ?? right.id) - (left.versionNo ?? left.id))[0] ?? null
  }

  function canUserReviewSubmission(task: Task, user: User) {
    const latestSubmission = latestSubmissionForTask(task.id)
    if (latestSubmission?.submitterName === user.name) return false
    if (user.role === 'MINISTER' && !isTaskInOrganization(task, user.organization)) return false
    if (task.reviewStage === '部长初审' || task.reviewStage === '组长初审') {
      return user.role === 'MINISTER' && user.postName.includes('部长')
    }
    if (task.reviewStage === '主席部长复审') {
      return user.role === 'MINISTER' && latestSubmission?.reviewedBy !== user.name
    }
    // counselorDecision 仅作为历史记录兼容；辅导员不再进入成果审核流程。
    return false
  }

  function canReviewSubmission(task: Task) {
    const user = currentUser.value
    return Boolean(user && canUserReviewSubmission(task, user))
  }

  const pendingWorkHours = computed(() =>
    visibleWorkHours.value.filter((item) => item.reviewStatus === '待审核'),
  )

  function isTaskActionableForUser(task: Task, user: User) {
    if (task.status === '已完成' || user.role === 'COUNSELOR') {
      return false
    }

    const participants = taskParticipants(task)
    const userIsParticipant = participants.some((participant) =>
      participant.userId === user.id || participant.userName === user.name,
    )
    const assignmentIncomplete = !task.groupName || !participants.length ||
      participants.filter((participant) => participant.isPrimary).length !== 1

    if (userIsParticipant && ['进行中', '审核修改中'].includes(task.status) &&
      ['待提交', '退回修改'].includes(task.reviewStage ?? '待提交')) {
      return true
    }

    if (userIsParticipant && task.status === '待填报工时') {
      const ownRecords = workHourItems.value.filter((record) =>
        record.taskId === task.id &&
        (record.userId ? record.userId === user.id : record.userName === user.name),
      )
      if (ownRecords.length === 0 || ownRecords.some((record) => record.reviewStatus === '已驳回')) {
        return true
      }
    }

    if (user.role === 'MINISTER' && isTaskInOrganization(task, user.organization) &&
      workHourItems.value.some((record) =>
        record.taskId === task.id &&
        record.reviewStatus === '待审核' &&
        (record.userId ? record.userId !== user.id : record.userName !== user.name) &&
        (record.editedById ? record.editedById !== user.id : record.editedBy !== user.name),
      )) {
      return true
    }

    if (user.role === 'MINISTER') {
      return isTaskInOrganization(task, user.organization) &&
        (canUserReviewSubmission(task, user) || canArchiveTask(task) || assignmentIncomplete)
    }

    return user.role === 'LEADER' && user.managedGroups.includes(task.groupName) && assignmentIncomplete
  }

  function isTaskActionable(task: Task) {
    const user = currentUser.value
    return Boolean(user && isTaskActionableForUser(task, user))
  }

  function isTaskInPersonalCenter(task: Task, user: User) {
    if (user.role === 'COUNSELOR') {
      return true
    }
    return isTaskParticipant(task, user) ||
      task.reviewerName === user.name ||
      isTaskActionableForUser(task, user)
  }

  /**
   * 任务中心是个人工作台，不直接复用管理视角的可见范围。
   * 已参与、负责、创建或当前确有待办的任务才进入个人列表。
   */
  const taskCenterItems = computed(() => {
    const user = currentUser.value
    if (!user) {
      return []
    }
    return visibleTaskItems.value.filter((task) => isTaskInPersonalCenter(task, user))
  })

  const actionableTasks = computed(() =>
    taskCenterItems.value.filter((task) => isTaskActionable(task)),
  )
  const todoTaskCount = computed(() => actionableTasks.value.length)
  const completedTaskCount = computed(() => taskCenterItems.value.filter((task) => task.status === '已完成').length)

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
      return usersRef.value.filter((item) => item.role !== 'COUNSELOR')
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
          isTaskParticipant(task, user) ||
          task.reviewerName === user.name,
      )
    }
    if (user.role === 'LEADER') {
      return taskItems.value.filter(
        (task) =>
          user.managedGroups.includes(task.groupName) ||
          isTaskParticipant(task, user) ||
          task.reviewerName === user.name,
      )
    }
    return taskItems.value.filter(
      (task) => isTaskParticipant(task, user) || task.reviewerName === user.name,
    )
  }

  function getUserPendingTasks(user: User) {
    return getUserRelatedTasks(user).filter((task) => isTaskActionableForUser(task, user))
  }

  function refreshDerivedState() {
    dashboardMetricsRef.value = buildDashboardMetrics(taskItems.value, workHourItems.value)
  }

  const scopedTaskStatusBoard = computed(() => buildTaskStatusBoard(visibleTaskItems.value))
  const scopedGroupWorkload = computed(() => buildGroupWorkload(visibleTaskItems.value))

  const businessMetrics = computed(() => {
    const dispatchedTasks = visibleTaskItems.value
    const completed = dispatchedTasks.filter((task) => task.status === '已完成').length
    const today = new Date().toISOString().slice(0, 10)
    const overdueTasks = dispatchedTasks.filter(
      (task) => task.status !== '已完成' && task.deadline.slice(0, 10) < today,
    ).length
    const approvedHours = visibleWorkHours.value.filter((record) => record.reviewStatus === '已通过')
    const effectiveHours = approvedHours.reduce(
      (total, record) => total + (record.creditedHours ?? record.hours) + (record.editorCreditedHours ?? 0),
      0,
    )
    const archived = dispatchedTasks.filter((task) => task.status === '已完成' && task.archiveLink).length
    const passedResults = submissionsRef.value.filter((submission) => submission.status === '已通过').length
    const weightedPerformance = performanceItemsRef.value.length
      ? performanceItemsRef.value.reduce((total, item) => total + item.weightedPerformance, 0)
      : approvedHours.reduce((total, record) => {
          const task = taskItems.value.find((item) => item.id === record.taskId)
          const credited = (record.creditedHours ?? record.hours) + (record.editorCreditedHours ?? 0)
          return total + credited * (task?.performanceWeight ?? 1)
        }, 0)

    return {
      completionRate: dispatchedTasks.length ? completed / dispatchedTasks.length : 0,
      overdueTasks,
      effectiveHours,
      resultPassRate: submissionsRef.value.length ? passedResults / submissionsRef.value.length : 0,
      weightedPerformance,
      pendingAppeals: workHourAppealsRef.value.filter((item) => item.status === '待处理').length,
      archiveRate: dispatchedTasks.length ? archived / dispatchedTasks.length : 0,
    }
  })

  function allRequiredWorkHoursApproved(task: Task) {
    const participants = taskParticipants(task)
    if (!participants.length) {
      return false
    }
    return participants.every((participant) => {
      const records = workHourItems.value.filter(
        (record) => record.taskId === task.id &&
          (record.userId ? record.userId === participant.userId : record.userName === participant.userName),
      )
      return records.length > 0 && records.every((record) => record.reviewStatus === '已通过')
    })
  }

  function canArchiveTask(task: Task) {
    return task.status === '待整理归档' &&
      allRequiredWorkHoursApproved(task)
  }

  function canReopenTask(task: Task) {
    const user = currentUser.value
    const isPrimaryAssignee = Boolean(user && taskParticipants(task).some((participant) =>
      participant.isPrimary && (participant.userId === user.id || participant.userName === user.name),
    ))
    return task.status === '已完成' && isPrimaryAssignee
  }

  function applyBootstrapData(payload: Awaited<ReturnType<typeof fetchBootstrap>>) {
    usersRef.value = payload.users.map(normalizeUser)
    activitiesRef.value = payload.activities
    calendarEntriesRef.value = payload.calendarEntries
    taskItems.value = payload.tasks.map(normalizeTaskRelations)
    submissionsRef.value = (payload.submissions ?? []).map((submission, index) => ({
      ...submission,
      versionNo: submission.versionNo ?? index + 1,
      reviewStage: submission.reviewStage ?? '部长初审',
      counselorDecision: submission.counselorDecision ?? '未操作',
    }))
    workHourItems.value = payload.workHours.map((record) => ({
      ...record,
      description: record.description ?? record.reviewComment ?? '',
      creditedHours: record.creditedHours ?? record.hours,
      editorCreditedHours: record.editorCreditedHours ?? 0,
    }))
    workHourAppealsRef.value = payload.workHourAppeals ?? []
    notificationsRef.value = payload.notifications ?? []
    performanceItemsRef.value = payload.reports.performanceItems ?? []
    workGroupsRef.value = payload.workGroups
    workflowStatesRef.value = normalizeWorkflowStates(payload.workflowStates)
    organizationSummaries.value = payload.organization.organizations
    roleMatrix.value = payload.organization.roleMatrix
    if (payload.organization.rolePermissions?.length) {
      rolePermissionsRef.value = payload.organization.rolePermissions.map((item) => ({
        role: item.role,
        menuPermissions: [...item.menuPermissions],
      }))
    }
    refreshDerivedState()
  }

  async function refreshRemoteData() {
    try {
      applyBootstrapData(await fetchBootstrap())
    } catch {
      // 写操作已由服务端确认时，不因二次刷新失败误报为保存失败。
    }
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
      connectionMessage.value = ''
    } catch {
      usingRemote.value = false
      connectionMessage.value = '当前为离线演示视图，无法保存业务操作。'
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
      const exists = usersRef.value.some((item) => item.id === normalizedUser.id)
      usersRef.value = exists
        ? usersRef.value.map((item) => item.id === normalizedUser.id ? normalizedUser : item)
        : [...usersRef.value, normalizedUser]
      usingRemote.value = true
      connectionMessage.value = ''
      return true
    } catch {
      return false
    }
  }

  function logout() {
    currentUserId.value = null
  }

  function requireRemoteWrite() {
    if (!usingRemote.value) {
      throw new Error(connectionMessage.value || '当前未连接业务服务，操作未保存。')
    }
    const operator = currentUser.value
    if (!operator) {
      throw new Error('请先登录后再操作。')
    }
    return operator
  }

  function nextTaskStatus(task: Task): TaskStatus | null {
    if (task.status === '待分配') {
      return '进行中'
    }
    return null
  }

  async function updateTaskStatus(taskId: number, status: TaskStatus) {
    const operator = requireRemoteWrite()
    const task = visibleTaskItems.value.find((item) => item.id === taskId)
    if (!task || operator.role === 'COUNSELOR' || !roleCapabilities.value.canManageProgress) {
      throw new Error('当前账号不能更新该任务进度。')
    }
    if (nextTaskStatus(task) !== status) {
      throw new Error('请按任务流程顺序更新进度。')
    }
    const updated = await patchTaskStatus(taskId, status, operator.id)
    taskItems.value = taskItems.value.map((item) =>
      item.id === taskId ? normalizeTaskRelations(updated) : item,
    )
    refreshDerivedState()
  }

  async function reviewWorkHour(recordId: number, status: WorkHourStatus, comment: string) {
    const operator = requireRemoteWrite()
    if (!roleCapabilities.value.canReviewWorkHours) {
      throw new Error('当前账号不能审核工作积分。')
    }
    const updated = await reviewWorkHourApi(recordId, status, comment, operator.id)
    workHourItems.value = workHourItems.value.map((item) => (item.id === recordId ? updated : item))
    const relatedTask = taskItems.value.find((task) => task.id === updated.taskId)
    if (relatedTask?.status === '待填报工时' && allRequiredWorkHoursApproved(relatedTask)) {
      relatedTask.status = '待整理归档'
    }
    refreshDerivedState()
    await refreshRemoteData()
  }

  async function emergencyEditWorkHour(
    recordId: number,
    hours: number,
    description: string,
    reason: string,
  ) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER') {
      throw new Error('只有主席或部长可以在紧急情况下代改工作积分。')
    }
    if (!reason.trim()) {
      throw new Error('紧急代改必须填写原因。')
    }
    const updated = await emergencyEditWorkHourApi(
      recordId,
      hours,
      description.trim(),
      reason.trim(),
      operator.id,
    )
    workHourItems.value = workHourItems.value.map((item) => (item.id === recordId ? updated : item))
    refreshDerivedState()
  }

  async function createDraft(input: PublishTaskInput): Promise<Task> {
    const operator = requireRemoteWrite()
    if (!hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('当前账号没有创建任务权限。')
    }
    if (operator.role !== 'MINISTER') {
      throw new Error('任务由主席或部长创建。')
    }
    if (input.participants.length && input.participants.filter((item) => item.isPrimary).length !== 1) {
      throw new Error('参与人中必须且只能指定一名主要负责人。')
    }

    const published = await createDraftApi(input, operator.id)
    const normalizedTask = normalizeTaskRelations(published.task)
    taskItems.value = [
      normalizedTask,
      ...taskItems.value.filter((item) => item.id !== normalizedTask.id),
    ]
    const calendarEntry = published.calendarEntry
    if (calendarEntry) {
      calendarEntriesRef.value = [
        ...calendarEntriesRef.value.filter((item) => item.id !== calendarEntry.id),
        calendarEntry,
      ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
    }
    refreshDerivedState()
    return normalizedTask
  }

  async function createDraftBatch(input: PublishTaskInput, groupNames: string[]) {
    const operator = requireRemoteWrite()
    if (!hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('当前账号没有创建任务权限。')
    }
    if (operator.role !== 'MINISTER') {
      throw new Error('批量任务由主席或部长创建。')
    }
    const normalizedGroups = [...new Set(groupNames.map((name) => name.trim()).filter(Boolean))]
    if (normalizedGroups.length < 2) {
      throw new Error('批量创建至少需要选择两个工作组。')
    }
    if (input.participants.length) {
      throw new Error('多工作组任务需要创建后按子任务分别分配参与人。')
    }

    const created = (await createDraftBatchApi(input, normalizedGroups, operator.id))
      .map(normalizeTaskRelations)
    const createdIds = new Set(created.map((task) => task.id))
    taskItems.value = [...created, ...taskItems.value.filter((task) => !createdIds.has(task.id))]
    refreshDerivedState()
    return created
  }

  async function publishDraft(taskId: number) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER' || !hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('只有主席或部长可以发布任务。')
    }
    const result = await publishDraftApi(taskId, operator.id)
    const task = normalizeTaskRelations(result.task)
    taskItems.value = taskItems.value.map((item) => (item.id === taskId ? task : item))
    if (result.calendarEntry) {
      calendarEntriesRef.value = [
        ...calendarEntriesRef.value.filter((item) => item.id !== result.calendarEntry?.id),
        result.calendarEntry,
      ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
    }
    refreshDerivedState()
    await refreshRemoteData()
    return task
  }

  async function createCalendarPlan(input: CreateCalendarPlanInput) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER' || !hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('只有主席或部长可以制定宣传计划。')
    }
    const result = await createCalendarPlanApi(input, operator.id)
    calendarEntriesRef.value = [
      ...calendarEntriesRef.value.filter((item) => item.id !== result.calendarEntry.id),
      result.calendarEntry,
    ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
    activitiesRef.value = activitiesRef.value.map((item) =>
      item.id === result.activityId ? { ...item, status: '已转任务' } : item,
    )
    refreshDerivedState()
    await refreshRemoteData()
    return result.calendarEntry
  }

  async function createCalendarPlanBatch(input: CreateCalendarPlanInput, groupNames: string[]) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER' || !hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('只有主席或部长可以制定宣传计划。')
    }
    const results = await createCalendarPlanBatchApi(input, groupNames, operator.id)
    const createdIds = new Set(results.map((item) => item.calendarEntry.id))
    calendarEntriesRef.value = [
      ...results.map((item) => item.calendarEntry),
      ...calendarEntriesRef.value.filter((item) => !createdIds.has(item.id)),
    ].sort((left, right) => left.publishDate.localeCompare(right.publishDate))
    const activityId = results[0]?.activityId
    if (activityId) {
      activitiesRef.value = activitiesRef.value.map((item) =>
        item.id === activityId ? { ...item, status: '已转任务' } : item,
      )
    }
    refreshDerivedState()
    await refreshRemoteData()
    return results.map((item) => item.calendarEntry)
  }

  async function spawnTaskFromCalendar(entryId: number) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER' || !hasMenuPermission('PUBLISH_TASK')) {
      throw new Error('只有主席或部长可以生成执行任务。')
    }
    const task = normalizeTaskRelations(await spawnTaskFromCalendarApi(entryId, operator.id))
    taskItems.value = [task, ...taskItems.value.filter((item) => item.id !== task.id)]
    calendarEntriesRef.value = calendarEntriesRef.value.map((item) =>
      item.id === entryId ? { ...item, taskId: task.id, status: task.status, planStatus: '已执行' } : item,
    )
    refreshDerivedState()
    await refreshRemoteData()
    return task
  }

  async function updateRoleMenuPermissions(role: UserRole, permissionCodes: MenuPermissionCode[]) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'COUNSELOR') {
      throw new Error('只有辅导员可以配置身份权限。')
    }
    if (role === 'COUNSELOR') {
      throw new Error('辅导员权限为系统固定配置。')
    }

    const normalizedCodes = [
      ...new Set<MenuPermissionCode>([
        'ORGANIZATION',
        'CALENDAR',
        ...(role === 'MINISTER' ? ['PUBLISH_TASK' as const] : []),
        ...(role === 'LEADER' ? ['WORKHOURS' as const] : []),
        ...permissionCodes,
      ]),
    ]
    const updated = await updateRoleMenuPermissionsApi(role, normalizedCodes, operator.id)
    const normalizedPermission: RolePermission = {
      role: updated.role,
      menuPermissions: [...updated.menuPermissions],
    }
    rolePermissionsRef.value = rolePermissionsRef.value.map((item) =>
      item.role === role ? normalizedPermission : item,
    )
    usersRef.value = usersRef.value.map((item) =>
      item.role === role
        ? { ...item, menuPermissions: [...normalizedPermission.menuPermissions] }
        : item,
    )
  }

  async function importPersonnelRoster(file: File): Promise<PersonnelImportResult> {
    const operator = requireRemoteWrite()
    if (operator.role !== 'COUNSELOR') {
      throw new Error('只有辅导员可以覆盖导入人员名单。')
    }

    const result = await importPersonnelRosterApi(file, operator.id)
    try {
      applyBootstrapData(await fetchBootstrap())
    } catch {
      throw new Error('人员名册已导入，但页面数据刷新失败，请重新加载后再导出工作积分。')
    }
    return result
  }

  async function updateTaskAssignment(taskId: number, groupName: string, participants: TaskParticipant[]) {
    const operator = requireRemoteWrite()
    if (operator.role === 'COUNSELOR' || !roleCapabilities.value.canAssignMember) {
      throw new Error('当前账号不能分配执行人。')
    }
    const assignmentParticipants = participants
    if (!assignmentParticipants.length || assignmentParticipants.filter((item) => item.isPrimary).length !== 1) {
      throw new Error('请至少选择一名参与人，并指定唯一主要负责人。')
    }
    const updated = normalizeTaskRelations(
      await updateTaskAssignmentApi(taskId, groupName, assignmentParticipants, operator.id),
    )
    taskItems.value = taskItems.value.map((task) => (task.id === taskId ? updated : task))
    refreshDerivedState()
    await refreshRemoteData()
    return updated
  }

  async function submitResult(taskId: number, input: SubmitResultInput) {
    const operator = requireRemoteWrite()
    const task = taskItems.value.find((item) => item.id === taskId)
    if (!task || !isTaskParticipant(task, operator)) {
      throw new Error('只有任务参与人可以提交成果版本。')
    }
    const submission = await submitResultApi(taskId, input, operator.id)
    submissionsRef.value = [submission, ...submissionsRef.value]
    task.reviewStage = submission.reviewStage ?? '部长初审'
    task.status = '审核修改中'
    await refreshRemoteData()
    return submission
  }

  async function reviewSubmission(submissionId: number, decision: ResultDecision, comment: string) {
    const operator = requireRemoteWrite()
    const existing = submissionsRef.value.find((item) => item.id === submissionId)
    const task = existing ? taskItems.value.find((item) => item.id === existing.taskId) : null
    if (!task || !canReviewSubmission(task)) {
      throw new Error('当前账号不能办理此成果审核节点。')
    }
    if (!comment.trim()) {
      throw new Error('请填写审核意见。')
    }
    const submission = await reviewSubmissionApi(submissionId, decision, comment.trim(), operator.id)
    submissionsRef.value = submissionsRef.value.map((item) =>
      item.id === submissionId ? submission : item,
    )

    if (submission.reviewStage) {
      task.reviewStage = submission.reviewStage
      if (submission.reviewStage === '已通过') {
        task.status = '待填报工时'
      } else if (submission.reviewStage === '退回修改' ||
        submission.reviewStage === '部长初审' ||
        submission.reviewStage === '组长初审' ||
        submission.reviewStage === '主席部长复审') {
        task.status = '审核修改中'
      }
    }
    await refreshRemoteData()
    return submission
  }

  async function submitWorkHour(taskId: number, workDate: string, hours: number, description: string) {
    const operator = requireRemoteWrite()
    const task = taskItems.value.find((item) => item.id === taskId)
    if (!task || !isTaskParticipant(task, operator)) {
      throw new Error('工作积分只能关联本人参与的任务。')
    }
    if (!workDate || hours <= 0 || !description.trim()) {
      throw new Error('请完整填写工作日期、工作积分和工作说明。')
    }
    const record = await createWorkHourApi(taskId, workDate, hours, description.trim(), operator.id)
    workHourItems.value = [record, ...workHourItems.value.filter((item) => item.id !== record.id)]
    refreshDerivedState()
    await refreshRemoteData()
    return record
  }

  async function submitWorkHourAppeal(recordId: number, requestedHours: number, reason: string) {
    const operator = requireRemoteWrite()
    const record = workHourItems.value.find((item) => item.id === recordId)
    if (!record || (record.userId ? record.userId !== operator.id : record.userName !== operator.name) ||
      record.reviewStatus === '待审核') {
      throw new Error('只能对本人已审核的工作积分记录提交申诉。')
    }
    if (requestedHours <= 0 || !reason.trim()) {
      throw new Error('请填写申请工作积分和申诉原因。')
    }
    const appeal = await createWorkHourAppealApi(recordId, requestedHours, reason.trim(), operator.id)
    workHourAppealsRef.value = [appeal, ...workHourAppealsRef.value]
    await refreshRemoteData()
    return appeal
  }

  async function reviewWorkHourAppeal(
    appealId: number,
    status: '已通过' | '已驳回',
    comment: string,
  ) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'COUNSELOR' && operator.role !== 'MINISTER') {
      throw new Error('只有辅导员、主席或部长可以审批工作积分申诉。')
    }
    if (!comment.trim()) throw new Error('请填写审批意见。')
    const appeal = await reviewWorkHourAppealApi(appealId, status, comment.trim(), operator.id)
    workHourAppealsRef.value = workHourAppealsRef.value.map((item) =>
      item.id === appealId ? appeal : item,
    )
    if (status === '已通过') {
      workHourItems.value = workHourItems.value.map((record) =>
        record.id === appeal.workHourId ? { ...record, hours: appeal.requestedHours } : record,
      )
      refreshDerivedState()
    }
    await refreshRemoteData()
    return appeal
  }

  async function updateCalendarPublishDate(entryId: number, publishDate: string) {
    const operator = requireRemoteWrite()
    if (operator.role !== 'MINISTER') {
      throw new Error('当前账号只能查看宣传日历。')
    }
    const updated = await updateCalendarPublishDateApi(entryId, publishDate, operator.id)
    calendarEntriesRef.value = calendarEntriesRef.value
      .map((entry) => entry.id === entryId ? updated : entry)
      .sort((left, right) => left.publishDate.localeCompare(right.publishDate))
    return updated
  }

  async function markNotificationRead(notificationId: number) {
    const operator = requireRemoteWrite()
    const updated = await markNotificationReadApi(notificationId, operator.id)
    notificationsRef.value = notificationsRef.value.map((notification) =>
      notification.id === notificationId ? updated : notification,
    )
    return updated
  }

  async function saveArchive(taskId: number, archiveTitle: string, archiveLink: string) {
    const operator = requireRemoteWrite()
    const task = taskItems.value.find((item) => item.id === taskId)
    if (!task || operator.role !== 'MINISTER') {
      throw new Error('只有主席或部长可以完成归档。')
    }
    if (!canArchiveTask(task)) {
      throw new Error('任务进入待整理归档状态，且所有参与人工作积分均通过后才能归档。')
    }
    const updated = normalizeTaskRelations(
      await archiveTaskApi(taskId, archiveTitle.trim(), archiveLink.trim(), operator.id),
    )
    taskItems.value = taskItems.value.map((item) => (item.id === taskId ? updated : item))
    refreshDerivedState()
    return updated
  }

  async function reopenTask(taskId: number, reason: string) {
    const operator = requireRemoteWrite()
    const task = taskItems.value.find((item) => item.id === taskId)
    if (!task || !canReopenTask(task)) {
      throw new Error('只有任务主要负责人可以重新打开。')
    }
    if (!reason.trim()) {
      throw new Error('重新打开必须填写原因。')
    }
    const updated = normalizeTaskRelations(await reopenTaskApi(taskId, reason.trim(), operator.id))
    taskItems.value = taskItems.value.map((item) => (item.id === taskId ? updated : item))
    refreshDerivedState()
    return updated
  }

  async function saveActivity(input: ActivityInput, activityId?: number) {
    const operator = requireRemoteWrite()
    if (!roleCapabilities.value.canManageActivities) {
      throw new Error('当前账号只能查看活动。')
    }
    const updated = activityId
      ? await updateActivityApi(activityId, input, operator.id)
      : await createActivityApi(input, operator.id)
    activitiesRef.value = [
      updated,
      ...activitiesRef.value.filter((activity) => activity.id !== updated.id),
    ]
    return updated
  }

  refreshDerivedState()

  return {
    activities: activitiesRef,
    visibleActivities,
    actionableTasks,
    calendarEntries: calendarEntriesRef,
    assignableUsers,
    booting,
    connectionMessage,
    businessMetrics,
    canArchiveTask,
    canReviewSubmission,
    canReopenTask,
    completedTaskCount,
    currentUser,
    dashboardMetrics: dashboardMetricsRef,
    roleCapabilities,
    menuPermissionOptions,
    hasMenuPermission,
    roleLabel,
    roleSummary,
    initialize,
    importPersonnelRoster,
    groupWorkload: scopedGroupWorkload,
    login,
    logout,
    latestSubmissionForTask,
    isTaskActionable,
    markNotificationRead,
    notifications: userNotifications,
    unreadNotificationCount,
    performanceItems: performanceItemsRef,
    createCalendarPlan,
    createCalendarPlanBatch,
    createDraft,
    createDraftBatch,
    publishDraft,
    spawnTaskFromCalendar,
    organizationSummaries,
    pendingTasks,
    pendingWorkHours,
    reviewWorkHour,
    reviewSubmission,
    reviewWorkHourAppeal,
    emergencyEditWorkHour,
    roleMatrix,
    rolePermissions: rolePermissionsRef,
    updateTaskAssignment,
    saveActivity,
    saveArchive,
    reopenTask,
    nextTaskStatus,
    taskCenterItems,
    taskItems,
    taskStatusBoard: scopedTaskStatusBoard,
    taskParticipants,
    todoTaskCount,
    getJoinedGroups,
    getUserPendingTasks,
    submitWorkHour,
    submitResult,
    submitWorkHourAppeal,
    submissions: submissionsRef,
    visibleSubmissions,
    visibleWorkHourAppeals,
    workHourAppeals: workHourAppealsRef,
    updateCalendarPublishDate,
    updateTaskStatus,
    updateRoleMenuPermissions,
    usingRemote,
    users: usersRef,
    visibleTaskItems,
    visibleWorkHours,
    workflowStates: workflowStatesRef,
    workGroups: workGroupsRef,
    workHourItems,
  }
})
