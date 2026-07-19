import type {
  ApiEnvelope,
  BootstrapPayload,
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
