export type UserRole = 'COUNSELOR' | 'MINISTER' | 'LEADER' | 'CORE_MEMBER'

export type MenuPermissionCode =
  | 'ORGANIZATION'
  | 'ACTIVITIES'
  | 'CALENDAR'
  | 'PUBLISH_TASK'
  | 'TASKS'
  | 'WORKHOURS'
  | 'REPORTS'
  | 'SETTINGS'

export type TaskStatus =
  | '待分配'
  | '进行中'
  | '审核修改中'
  | '待填报工时'
  | '待整理归档'
  | '已完成'

export type WorkHourStatus = '待审核' | '已通过' | '已驳回'

export interface User {
  id: number
  loginName: string
  name: string
  studentNo: string
  phone: string
  role: UserRole
  postName: string
  identityTag?: string
  organization: string
  managedGroups: string[]
  groupIds: number[]
  menuPermissions: MenuPermissionCode[]
}

export interface WorkGroup {
  id: number
  name: string
  organization: string
  managerNames: string[]
  leaderName: string
  memberCount: number
}

export interface Activity {
  id: number
  title: string
  organization: string
  columnName: string
  status: string
  plannedPublishTime: string
  actualPublishTime?: string
  ownerName: string
  summary: string
}

export interface Task {
  id: number
  activityId: number
  taskName: string
  taskType: string
  groupName: string
  assigneeName: string
  reviewerName: string
  status: TaskStatus
  deadline: string
  needWorkHour: boolean
  priority: '高' | '中' | '低'
  archiveLink?: string
  archiveTitle?: string
}

export interface CalendarEntry {
  id: number
  publishDate: string
  activityTitle: string
  taskName: string
  groupName: string
  ownerName: string
  assigneeName: string
  status: TaskStatus
  publishedBy: string
  publishedByRole: UserRole
  updatedBy: string
  updatedAt: string
}

export interface PublishTaskInput {
  publishDate: string
  activityId: number
  taskName: string
  taskType: string
  groupName: string
  assigneeName: string
  reviewerName: string
  deadline: string
  priority: Task['priority']
}

export interface PublishTaskResult {
  task: Task
  calendarEntry: CalendarEntry
}

export interface Submission {
  id: number
  taskId: number
  submitterName: string
  type: string
  submittedAt: string
  status: '待审核' | '已通过' | '打回修改'
  fileName: string
}

export interface WorkHourRecord {
  id: number
  taskId: number
  userName: string
  hours: number
  workDate: string
  reviewStatus: WorkHourStatus
  reviewComment?: string
}

export interface DashboardMetric {
  label: string
  value: string
  trend: string
}

export interface ReportItem {
  label: string
  value: number
}

export interface RoleMatrixRow {
  role: string
  post: string
  scope: string
  actions: string
}

export interface OrganizationSummary {
  name: string
  description: string
  departments: string[]
}

export interface DashboardOverview {
  currentUser: User
  dashboardMetrics: DashboardMetric[]
  pendingTasks: Task[]
  pendingWorkHours: WorkHourRecord[]
  submissions: Submission[]
  taskStatusBoard: ReportItem[]
  groupWorkload: ReportItem[]
}

export interface WorkflowState {
  code: TaskStatus
  desc: string
}

export interface OrganizationPayload {
  organizations: OrganizationSummary[]
  workGroups: WorkGroup[]
  roleMatrix: RoleMatrixRow[]
}

export interface ReportsPayload {
  taskStatusBoard: ReportItem[]
  groupWorkload: ReportItem[]
}

export interface BootstrapPayload {
  currentUser: User
  users: User[]
  activities: Activity[]
  calendarEntries: CalendarEntry[]
  tasks: Task[]
  submissions: Submission[]
  workHours: WorkHourRecord[]
  workGroups: WorkGroup[]
  workflowStates: WorkflowState[]
  dashboard: DashboardOverview
  organization: OrganizationPayload
  reports: ReportsPayload
}

export interface LoginResponse {
  success: boolean
  message: string
  user: User | null
}

export interface ApiEnvelope<T> {
  success: boolean
  data: T
}
