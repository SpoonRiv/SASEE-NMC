import type {
  ApiEnvelope,
  BootstrapPayload,
  LoginResponse,
  MenuPermissionCode,
  PublishTaskInput,
  PublishTaskResult,
  Task,
  TaskStatus,
  User,
  WorkHourRecord,
  WorkHourStatus,
} from '@/types/domain'

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    ...init,
  })

  const json = (await response.json()) as ApiEnvelope<T>
  if (!response.ok) {
    const errorData = json.data as { message?: string } | undefined
    throw new Error(errorData?.message || `请求失败：${response.status}`)
  }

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

export function publishTaskApi(payload: PublishTaskInput & { operatorId: number }) {
  return request<PublishTaskResult>('/api/tasks/publish', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateUserMenuPermissionsApi(
  userId: number,
  permissionCodes: MenuPermissionCode[],
  operatorId: number,
) {
  return request<User>(`/api/users/${userId}/permissions`, {
    method: 'PATCH',
    body: JSON.stringify({
      permissionCodes: permissionCodes.join('|'),
      operatorId,
    }),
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
