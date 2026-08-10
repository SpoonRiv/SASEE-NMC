import { workflowStates as mockWorkflowStates } from '@/mocks/demoData'
import type {
  DashboardMetric,
  MenuPermissionCode,
  ReportItem,
  Task,
  TaskStatus,
  User,
  WorkHourRecord,
  WorkflowState,
} from '@/types/domain'

export interface RoleCapabilities {
  canCreateDraft: boolean
  canPublishTask: boolean
  canAssignGroup: boolean
  canAssignMember: boolean
  canReviewWorkHours: boolean
  canSubmitWorkHours: boolean
  canArchiveTasks: boolean
  canReopenTasks: boolean
  canManageProgress: boolean
  canManageActivities: boolean
  canViewOrganization: boolean
  canViewReports: boolean
  canViewSettings: boolean
}

export const MENU_PERMISSION_OPTIONS: Array<{
  code: MenuPermissionCode
  label: string
  description: string
}> = [
  { code: 'ORGANIZATION', label: '组织成员', description: '查看成员信息与身份菜单权限' },
  { code: 'ACTIVITIES', label: '宣传需求', description: '提交、受理与跟踪宣传需求' },
  { code: 'CALENDAR', label: '宣传日历', description: '预览全员共享的宣传排期' },
  { code: 'PUBLISH_TASK', label: '任务编排', description: '主席部长拆解需求并发布到宣传日历' },
  { code: 'TASKS', label: '任务中心', description: '查看和推进任务执行流程' },
  { code: 'WORKHOURS', label: '工作积分', description: '查看、填报或审核任务工作积分' },
  { code: 'REPORTS', label: '统计报表', description: '查看任务与工作量统计' },
  { code: 'SETTINGS', label: '流程配置', description: '查看流程节点和业务规则' },
]

export function getDefaultMenuPermissions(role: User['role']): MenuPermissionCode[] {
  switch (role) {
    case 'COUNSELOR':
      return ['ORGANIZATION', 'ACTIVITIES', 'CALENDAR', 'TASKS', 'WORKHOURS', 'REPORTS', 'SETTINGS']
    case 'MINISTER':
      return ['ORGANIZATION', 'ACTIVITIES', 'CALENDAR', 'PUBLISH_TASK', 'TASKS', 'WORKHOURS', 'REPORTS']
    case 'LEADER':
    case 'CORE_MEMBER':
      return ['ORGANIZATION', 'CALENDAR', 'TASKS', 'WORKHOURS']
    default:
      return ['CALENDAR', 'TASKS']
  }
}

const defaultWorkflowStates: WorkflowState[] = mockWorkflowStates.map(({ code, desc }) => ({
  code,
  desc,
}))

const legacyStatusMap: Record<string, TaskStatus> = {
  待分配: '待分配',
  进行中: '进行中',
  审核修改: '审核修改中',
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

/** 将人员身份归一为系统统一展示文案，具体岗位仍由 postName 展示。 */
function normalizeIdentityTag(identityTag: string | undefined, role: User['role']) {
  if (role === 'MINISTER') {
    return '主席部长'
  }
  const normalized = identityTag?.trim()
  if (normalized) {
    return normalized.slice(0, 3)
  }
  if (role === 'COUNSELOR') {
    return '辅导员'
  }
  if (role === 'LEADER') {
    return '组长'
  }
  return '骨干'
}

export function normalizeTask(task: Task): Task {
  const status = normalizeTaskStatus(task.status)
  return {
    ...task,
    description: task.description ?? '',
    status,
    publicationStatus: task.publicationStatus ?? '已发布',
    participants: task.participants ?? [],
    reviewStage: task.reviewStage ?? '待提交',
    performanceWeight: task.performanceWeight ?? 1,
    createdByName: task.createdByName ?? task.reviewerName,
    updatedAt: task.updatedAt ?? '',
  }
}

export function normalizeUser(user: User): User {
  const requiredPermissions: MenuPermissionCode[] = [
    'ORGANIZATION',
    'CALENDAR',
    ...(user.role === 'MINISTER' ? ['PUBLISH_TASK' as const] : []),
    ...(user.role === 'LEADER' ? ['WORKHOURS' as const] : []),
  ]
  return {
    ...user,
    identityTag: normalizeIdentityTag(user.identityTag, user.role),
    phone: user.phone || '待补充',
    managedGroups: user.managedGroups ?? [],
    groupIds: user.groupIds ?? [],
    menuPermissions: user.menuPermissions?.length
      ? [...new Set<MenuPermissionCode>([...requiredPermissions, ...user.menuPermissions])]
      : getDefaultMenuPermissions(user.role),
  }
}

export function normalizeWorkflowStates(items: WorkflowState[]): WorkflowState[] {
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

export function buildTaskStatusBoard(items: Task[]): ReportItem[] {
  const order: TaskStatus[] = ['待分配', '进行中', '审核修改中', '待填报工时', '待整理归档', '已完成']
  return order.map((status) => ({
    label: status,
    value: items.filter((item) => item.status === status).length,
  }))
}

export function buildGroupWorkload(items: Task[]): ReportItem[] {
  return Object.entries(
    items.reduce<Record<string, number>>((accumulator, item) => {
      accumulator[item.groupName] = (accumulator[item.groupName] ?? 0) + 1
      return accumulator
    }, {}),
  )
    .sort((left, right) => right[1] - left[1])
    .slice(0, 5)
    .map(([label, value]) => ({ label, value }))
}

export function buildDashboardMetrics(
  items: Task[],
  workHourItems: WorkHourRecord[],
): DashboardMetric[] {
  return [
    {
      label: '全部任务',
      value: String(items.length),
      trend: '覆盖当前活动周期内的全部任务',
    },
    {
      label: '进行中任务',
      value: String(items.filter((item) => item.status === '进行中').length),
      trend: '正在由工作组和成员推进',
    },
    {
      label: '待整理归档',
      value: String(items.filter((item) => item.status === '待整理归档').length),
      trend: '等待补齐任务归档信息',
    },
    {
      label: '待审工作积分',
      value: String(workHourItems.filter((item) => item.reviewStatus === '待审核').length),
      trend: '审核后纳入成员工作量统计',
    },
  ]
}

export function getRoleCapabilities(role?: User['role']): RoleCapabilities {
  switch (role) {
    case 'COUNSELOR':
      return {
        canCreateDraft: false,
        canPublishTask: false,
        canAssignGroup: false,
        canAssignMember: false,
        canReviewWorkHours: true,
        canSubmitWorkHours: false,
        canArchiveTasks: false,
        canReopenTasks: false,
        canManageProgress: false,
        canManageActivities: true,
        canViewOrganization: true,
        canViewReports: true,
        canViewSettings: true,
      }
    case 'MINISTER':
      return {
        canCreateDraft: true,
        canPublishTask: true,
        canAssignGroup: true,
        canAssignMember: true,
        canReviewWorkHours: true,
        canSubmitWorkHours: true,
        canArchiveTasks: true,
        canReopenTasks: true,
        canManageProgress: true,
        canManageActivities: true,
        canViewOrganization: true,
        canViewReports: true,
        canViewSettings: false,
      }
    case 'LEADER':
      return {
        canCreateDraft: false,
        canPublishTask: false,
        canAssignGroup: false,
        canAssignMember: true,
        canReviewWorkHours: false,
        canSubmitWorkHours: true,
        canArchiveTasks: false,
        canReopenTasks: false,
        canManageProgress: true,
        canManageActivities: false,
        canViewOrganization: true,
        canViewReports: false,
        canViewSettings: false,
      }
    default:
      return {
        canCreateDraft: false,
        canPublishTask: false,
        canAssignGroup: false,
        canAssignMember: false,
        canReviewWorkHours: false,
        canSubmitWorkHours: true,
        canArchiveTasks: false,
        canReopenTasks: false,
        canManageProgress: true,
        canManageActivities: false,
        canViewOrganization: role === 'CORE_MEMBER',
        canViewReports: false,
        canViewSettings: false,
      }
  }
}
