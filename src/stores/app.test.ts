import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAppStore } from '@/stores/app'

describe('app store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('supports login with real account and password from api', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          success: true,
          data: {
            success: true,
            message: '登录成功',
            user: {
              id: 14,
              loginName: 'DEMO0006',
              name: '演示成员01',
              studentNo: 'DEMO0006',
              phone: '13800000006',
              role: 'CORE_MEMBER',
              postName: '骨干',
              organization: '本科学生会',
              managedGroups: [],
              groupIds: [1, 2],
            },
          },
        }),
      }),
    )
    const store = useAppStore()
    const success = await store.login('演示成员01', '123456')

    expect(success).toBe(true)
    expect(store.currentUser?.studentNo).toBe('DEMO0006')
  })

  it('updates task status through workflow actions locally', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')))
    const store = useAppStore()
    await store.updateTaskStatus(203, '进行中')

    const task = store.taskItems.find((item) => item.id === 203)
    expect(task?.status).toBe('进行中')
  })

  it('loads bootstrap payload from api', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          success: true,
          data: {
            currentUser: {
              id: 2,
              loginName: 'DEMO0002',
              name: '演示主席',
              studentNo: 'DEMO0002',
              phone: '13800000002',
              role: 'MINISTER',
              postName: '本科学生会主席',
              organization: '本科学生会',
              managedGroups: ['新闻组'],
              groupIds: [],
            },
            users: [],
            activities: [],
            tasks: [
              {
                id: 999,
                activityId: 101,
                taskName: '旧状态兼容测试',
                taskType: '新闻稿',
                groupName: '新闻组',
                assigneeName: '演示主席',
                reviewerName: '王老师',
                status: '待审核',
                deadline: '2026-09-30 18:00',
                needWorkHour: true,
                priority: '高',
              },
            ],
            submissions: [],
            workHours: [],
            workGroups: [],
            workflowStates: [{ code: '待审核', desc: '旧版状态' }],
            dashboard: {
              currentUser: {
                id: 2,
                loginName: 'DEMO0002',
                name: '演示主席',
                studentNo: 'DEMO0002',
                phone: '13800000002',
                role: 'MINISTER',
                postName: '本科学生会主席',
                organization: '本科学生会',
                managedGroups: ['新闻组'],
                groupIds: [],
              },
              dashboardMetrics: [{ label: '本周活动', value: '2', trend: '+1' }],
              pendingTasks: [],
              pendingWorkHours: [],
              submissions: [],
              taskStatusBoard: [],
              groupWorkload: [],
            },
            organization: {
              organizations: [],
              workGroups: [],
              roleMatrix: [],
            },
            reports: {
              taskStatusBoard: [],
              groupWorkload: [],
            },
          },
        }),
      }),
    )
    const store = useAppStore()

    await store.initialize()

    expect(store.usingRemote).toBe(true)
    expect(store.currentUser).toBeNull()
    expect(store.dashboardMetrics[0]?.value).toBe('1')
    expect(store.taskItems[0]?.status).toBe('审核修改中')
    expect(store.workflowStates[0]?.code).toBe('审核修改中')
  })

  it('reviews work hours with comments locally', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')))
    const store = useAppStore()
    await store.reviewWorkHour(401, '已通过', '测试审核通过')

    const record = store.workHourItems.find((item) => item.id === 401)
    expect(record?.reviewStatus).toBe('已通过')
    expect(record?.reviewComment).toBe('测试审核通过')
  })
})
