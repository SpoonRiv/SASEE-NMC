import type {
  Activity,
  ActivityInput,
  ApiEnvelope,
  BootstrapPayload,
  CalendarEntry,
  LoginResponse,
  MenuPermissionCode,
  Notification,
  PersonnelImportResult,
  PublishTaskInput,
  PublishTaskResult,
  ResultDecision,
  RolePermission,
  Submission,
  SubmitResultInput,
  Task,
  TaskParticipant,
  TaskStatus,
  UserRole,
  WorkHourAppeal,
  WorkHourRecord,
  WorkHourStatus,
} from '@/types/domain'
import { displayBusinessText } from '@/utils/display'

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    ...init,
  })

  const json = (await response.json()) as ApiEnvelope<T>
  if (!response.ok || !json.success) {
    const errorData = json.data as { message?: string } | undefined
    throw new Error(displayBusinessText(errorData?.message || `请求失败：${response.status}`))
  }

  return json.data
}

function responseFilename(response: Response) {
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const encodedMatch = disposition.match(/filename\*=UTF-8''([^;]+)/i)
  if (encodedMatch?.[1]) {
    try {
      return decodeURIComponent(encodedMatch[1])
    } catch {
      return encodedMatch[1]
    }
  }
  const plainMatch = disposition.match(/filename="?([^";]+)"?/i)
  return plainMatch?.[1]
}

export function fetchBootstrap() {
  return request<BootstrapPayload>('/api/dashboard/bootstrap')
}

export function loginByAccount(account: string, password: string) {
  return request<LoginResponse>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ account, password }),
  })
}

export function patchTaskStatus(taskId: number, status: TaskStatus, operatorId: number) {
  return request<Task>(`/api/tasks/${taskId}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status, operatorId }),
  })
}

function serializeParticipantSpec(participants: TaskParticipant[]) {
  return participants
    .map((participant) => `${participant.userId}~${participant.division.replace(/[|~]/g, ' ').trim()}`)
    .join('|')
}

function taskWritePayload(input: PublishTaskInput, operatorId: number) {
  const primary = input.participants.find((participant) => participant.isPrimary)
  return {
    ...input,
    assigneeName: primary?.userName ?? input.assigneeName,
    participantSpec: serializeParticipantSpec(input.participants),
    primaryAssigneeId: primary?.userId ?? 0,
    operatorId,
  }
}

export function createDraftApi(input: PublishTaskInput, operatorId: number) {
  return request<PublishTaskResult>('/api/tasks/drafts', {
    method: 'POST',
    body: JSON.stringify(taskWritePayload(input, operatorId)),
  })
}

export function createDraftBatchApi(input: PublishTaskInput, groupNames: string[], operatorId: number) {
  return request<Task[]>('/api/tasks/drafts/batch', {
    method: 'POST',
    body: JSON.stringify({
      ...taskWritePayload({ ...input, groupName: '', participants: [] }, operatorId),
      groupSpec: groupNames.join('|'),
    }),
  })
}

export function publishDraftApi(taskId: number, operatorId: number) {
  return request<PublishTaskResult>(`/api/tasks/${taskId}/publish`, {
    method: 'POST',
    body: JSON.stringify({ operatorId }),
  })
}

export function updateTaskAssignmentApi(
  taskId: number,
  groupName: string,
  participants: TaskParticipant[],
  operatorId: number,
) {
  const primary = participants.find((participant) => participant.isPrimary)
  return request<Task>(`/api/tasks/${taskId}/assignment`, {
    method: 'PATCH',
    body: JSON.stringify({
      groupName,
      participantSpec: serializeParticipantSpec(participants),
      primaryAssigneeId: primary?.userId ?? 0,
      operatorId,
    }),
  })
}

export function submitResultApi(taskId: number, input: SubmitResultInput, operatorId: number) {
  return request<Submission>(`/api/tasks/${taskId}/submissions`, {
    method: 'POST',
    body: JSON.stringify({ ...input, operatorId }),
  })
}

export function reviewSubmissionApi(
  submissionId: number,
  decision: ResultDecision,
  comment: string,
  operatorId: number,
) {
  return request<Submission>(`/api/submissions/${submissionId}/review`, {
    method: 'PATCH',
    body: JSON.stringify({ decision, status: decision, comment, operatorId }),
  })
}

export function archiveTaskApi(taskId: number, archiveTitle: string, archiveLink: string, operatorId: number) {
  return request<Task>(`/api/tasks/${taskId}/archive`, {
    method: 'POST',
    body: JSON.stringify({ archiveTitle, archiveLink, operatorId }),
  })
}

export function reopenTaskApi(taskId: number, reason: string, operatorId: number) {
  return request<Task>(`/api/tasks/${taskId}/reopen`, {
    method: 'POST',
    body: JSON.stringify({ reason, operatorId }),
  })
}

export function createWorkHourApi(
  taskId: number,
  workDate: string,
  hours: number,
  description: string,
  operatorId: number,
) {
  return request<WorkHourRecord>('/api/workhours', {
    method: 'POST',
    body: JSON.stringify({ taskId, workDate, hours: String(hours), description, operatorId }),
  })
}

export async function exportLeaderWorkPointsApi(operatorId: number) {
  const response = await fetch(`/api/work-points/export?operatorId=${encodeURIComponent(operatorId)}`, {
    headers: { Accept: 'text/csv' },
  })
  if (!response.ok) {
    let message = `导出失败：${response.status}`
    try {
      const json = (await response.json()) as ApiEnvelope<{ message?: string }>
      message = json.data?.message || message
    } catch {
      // 非 JSON 错误响应使用 HTTP 状态提示。
    }
    throw new Error(displayBusinessText(message))
  }
  return {
    blob: await response.blob(),
    filename: responseFilename(response),
  }
}

export function createWorkHourAppealApi(
  recordId: number,
  requestedHours: number,
  reason: string,
  operatorId: number,
) {
  return request<WorkHourAppeal>(`/api/workhours/${recordId}/appeals`, {
    method: 'POST',
    body: JSON.stringify({ requestedHours: String(requestedHours), reason, operatorId }),
  })
}

export function reviewWorkHourAppealApi(
  appealId: number,
  status: '已通过' | '已驳回',
  comment: string,
  operatorId: number,
) {
  return request<WorkHourAppeal>(`/api/workhour-appeals/${appealId}/review`, {
    method: 'PATCH',
    body: JSON.stringify({ status, comment, operatorId }),
  })
}

export function updateRoleMenuPermissionsApi(
  role: UserRole,
  permissionCodes: MenuPermissionCode[],
  operatorId: number,
) {
  return request<RolePermission>(`/api/roles/${role}/permissions`, {
    method: 'PATCH',
    body: JSON.stringify({
      permissionCodes: permissionCodes.join('|'),
      operatorId,
    }),
  })
}

export function importPersonnelRosterApi(file: File, operatorId: number) {
  return request<PersonnelImportResult>(`/api/organizations/personnel/import?operatorId=${operatorId}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    },
    body: file,
  })
}

export function reviewWorkHourApi(recordId: number, status: WorkHourStatus, comment: string, operatorId: number) {
  return request<WorkHourRecord>(`/api/workhours/${recordId}/review`, {
    method: 'PATCH',
    body: JSON.stringify({ status, comment, operatorId }),
  })
}

/** 紧急情况下由主席或部长代改，并由后端按 50/50 记录计入工作积分。 */
export function emergencyEditWorkHourApi(
  recordId: number,
  hours: number,
  description: string,
  reason: string,
  operatorId: number,
) {
  return request<WorkHourRecord>(`/api/workhours/${recordId}/emergency-edit`, {
    method: 'PATCH',
    body: JSON.stringify({ hours: String(hours), description, reason, operatorId }),
  })
}

export function createActivityApi(input: ActivityInput, operatorId: number) {
  return request<Activity>('/api/activities', {
    method: 'POST',
    body: JSON.stringify({ ...input, operatorId }),
  })
}

export function updateActivityApi(activityId: number, input: ActivityInput, operatorId: number) {
  return request<Activity>(`/api/activities/${activityId}`, {
    method: 'PATCH',
    body: JSON.stringify({ ...input, operatorId }),
  })
}

export interface CreateCalendarPlanInput {
  activityId: number
  publishDate: string
  taskName: string
  description: string
  taskType: string
  groupName: string
}

export function createCalendarPlanApi(input: CreateCalendarPlanInput, operatorId: number) {
  return request<{ calendarEntry: CalendarEntry; activityId: number }>('/api/calendar/plans', {
    method: 'POST',
    body: JSON.stringify({ ...input, operatorId }),
  })
}

export function createCalendarPlanBatchApi(input: CreateCalendarPlanInput, groupNames: string[], operatorId: number) {
  return request<{ calendarEntry: CalendarEntry; activityId: number }[]>('/api/calendar/plans/batch', {
    method: 'POST',
    body: JSON.stringify({
      ...input,
      groupName: '',
      groupSpec: groupNames.join('|'),
      operatorId,
    }),
  })
}

export function spawnTaskFromCalendarApi(entryId: number, operatorId: number) {
  return request<Task>(`/api/calendar/${entryId}/spawn`, {
    method: 'POST',
    body: JSON.stringify({ operatorId }),
  })
}

export function updateCalendarPublishDateApi(entryId: number, publishDate: string, operatorId: number) {
  return request<CalendarEntry>(`/api/calendar/${entryId}`, {
    method: 'PATCH',
    body: JSON.stringify({ publishDate, operatorId }),
  })
}

export function markNotificationReadApi(notificationId: number, operatorId: number) {
  return request<Notification>(`/api/notifications/${notificationId}/read`, {
    method: 'PATCH',
    body: JSON.stringify({ operatorId }),
  })
}
