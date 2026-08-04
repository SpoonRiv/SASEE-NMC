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

export type TaskPublicationStatus = '草稿' | '已发布'

export type TaskReviewStage =
  | '待提交'
  | '部长初审'
  | '组长初审'
  | '主席部长复审'
  | '已通过'
  | '退回修改'

export type ResultDecision = '通过' | '待定' | '不通过'

export interface TaskParticipant {
  userId: number
  userName: string
  division: string
  isPrimary: boolean
}

export interface User {
  id: number
  loginName: string
  name: string
  studentNo: string
  volunteerNo?: string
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

export interface ActivityInput {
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
  description?: string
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
  publicationStatus?: TaskPublicationStatus
  participants?: TaskParticipant[]
  reviewStage?: TaskReviewStage
  performanceWeight?: number
  createdByName?: string
  reopenReason?: string
  updatedAt?: string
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
  description: string
  taskType: string
  groupName: string
  assigneeName: string
  reviewerName: string
  deadline: string
  priority: Task['priority']
  needWorkHour: boolean
  publicationStatus: TaskPublicationStatus
  participants: TaskParticipant[]
  performanceWeight: number
}

export interface PublishTaskResult {
  task: Task
  calendarEntry?: CalendarEntry
}

export interface Submission {
  id: number
  taskId: number
  submitterName: string
  type: string
  submittedAt: string
  status: string
  fileName: string
  versionNo?: number
  link?: string
  reviewStage?: TaskReviewStage
  decision?: ResultDecision
  reviewComment?: string
  reviewedBy?: string
  counselorDecision?: '未操作' | '确认' | '待定' | '不通过'
  counselorComment?: string
  counselorReviewedBy?: string
  counselorReviewedAt?: string
  reviews?: SubmissionReview[]
}

export interface SubmissionReview {
  id: number
  stage: string
  reviewerId: number
  reviewerName: string
  decision: string
  comment: string
  reviewedAt: string
}

export interface SubmitResultInput {
  type: string
  fileName: string
  link?: string
}

export interface WorkHourRecord {
  id: number
  taskId: number
  userId?: number
  userName: string
  userStudentNo?: string
  userVolunteerNo?: string
  userOrganization?: string
  userPostName?: string
  hours: number
  workDate: string
  reviewStatus: WorkHourStatus
  reviewComment?: string
  description?: string
  editedById?: number
  editedBy?: string
  editorStudentNo?: string
  editorVolunteerNo?: string
  editorOrganization?: string
  editorPostName?: string
  editReason?: string
  creditedHours?: number
  editorCreditedHours?: number
}

export interface WorkHourAppeal {
  id: number
  workHourId: number
  taskId?: number
  applicantId?: number
  applicantName: string
  originalHours?: number
  requestedHours: number
  reason: string
  status: '待处理' | '已通过' | '已驳回'
  reviewComment?: string
  reviewedBy?: string
  createdAt?: string
  reviewedAt?: string
}

export interface Notification {
  id: number
  userId: number
  taskId?: number
  type: string
  title: string
  message: string
  read: boolean
  createdAt: string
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

export interface PerformanceItem {
  userId?: number
  userName: string
  effectiveHours: number
  weightedPerformance: number
  taskCount?: number
}

export interface RoleMatrixRow {
  role: string
  post: string
  scope: string
  actions: string
}

export interface RolePermission {
  role: UserRole
  menuPermissions: MenuPermissionCode[]
}

export interface PersonnelImportResult {
  importedCount: number
  insertedCount: number
  updatedCount: number
  deactivatedCount: number
  roleCounts: Record<string, number>
  groupNames: string[]
  warnings: string[]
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
  rolePermissions: RolePermission[]
}

export interface ReportsPayload {
  taskStatusBoard: ReportItem[]
  groupWorkload: ReportItem[]
  businessMetrics: {
    completionRate: number
    overdueTasks: number
    effectiveHours: number
    resultPassRate: number
    weightedPerformance?: number
    pendingAppeals?: number
    archiveRate: number
  }
  performanceItems: PerformanceItem[]
}

export interface BootstrapPayload {
  currentUser: User
  users: User[]
  activities: Activity[]
  calendarEntries: CalendarEntry[]
  tasks: Task[]
  submissions: Submission[]
  workHours: WorkHourRecord[]
  workHourAppeals: WorkHourAppeal[]
  workGroups: WorkGroup[]
  workflowStates: WorkflowState[]
  dashboard: DashboardOverview
  organization: OrganizationPayload
  reports: ReportsPayload
  notifications: Notification[]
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
