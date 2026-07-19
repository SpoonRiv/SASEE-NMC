import type {
  ApiEnvelope,
  BootstrapPayload,
  CalendarEntry,
  LoginResponse,
  Task,
  TaskStatus,
  WorkHourRecord,
  WorkHourStatus,
} from '@/types/demo'

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    ...init,
  })

  if (!response.ok) {
    throw new Error(`请求失败：${response.status}`)
  }

  const json = (await response.json()) as ApiEnvelope<T>
  return json.data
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

export function patchTaskStatus(taskId: number, status: TaskStatus) {
  return request<Task>(`/api/tasks/${taskId}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status }),
  })
}

export function reviewWorkHourApi(recordId: number, status: WorkHourStatus, comment: string) {
  return request<WorkHourRecord>(`/api/workhours/${recordId}/review`, {
    method: 'PATCH',
    body: JSON.stringify({ status, comment }),
  })
}

/** 审核前修改工时记录，供主席部长修正时长和说明。 */
export function updateWorkHourApi(recordId: number, hours: number, comment: string) {
  return request<WorkHourRecord>(`/api/workhours/${recordId}`, {
    method: 'PATCH',
    body: JSON.stringify({ hours: String(hours), comment }),
  })
}

/** 创建宣传日历条目。 */
export function createCalendarEntryApi(payload: {
  publishDate: string
  activityTitle: string
  taskName: string
  groupName: string
  ownerName: string
  assigneeName: string
  status: TaskStatus
  operatorName: string
  operatorRole: string
}) {
  return request<CalendarEntry>('/api/calendar', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

/** 更新宣传日历条目。 */
export function updateCalendarEntryApi(
  entryId: number,
  payload: {
    publishDate: string
    activityTitle: string
    taskName: string
    groupName: string
    ownerName: string
    assigneeName: string
    status: TaskStatus
    operatorName: string
    operatorRole: string
  },
) {
  return request<CalendarEntry>(`/api/calendar/${entryId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })
}
