import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import ActivitiesPage from '@/pages/ActivitiesPage.vue'
import AppLayout from '@/layouts/AppLayout.vue'
import CalendarPage from '@/pages/CalendarPage.vue'
import LoginPage from '@/pages/LoginPage.vue'
import OrganizationPage from '@/pages/OrganizationPage.vue'
import PublishTaskPage from '@/pages/PublishTaskPage.vue'
import ReportsPage from '@/pages/ReportsPage.vue'
import SettingsPage from '@/pages/SettingsPage.vue'
import TasksPage from '@/pages/TasksPage.vue'
import WorkHoursPage from '@/pages/WorkHoursPage.vue'
import { useAppStore } from '@/stores/app'
import type { MenuPermissionCode } from '@/types/domain'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    redirect: '/login',
  },
  {
    path: '/login',
    name: 'login',
    component: LoginPage,
  },
  {
    path: '/',
    component: AppLayout,
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        redirect: '/tasks',
      },
      {
        path: 'organization',
        name: 'organization',
        component: OrganizationPage,
        meta: { permission: 'ORGANIZATION' },
      },
      {
        path: 'activities',
        name: 'activities',
        component: ActivitiesPage,
        meta: { permission: 'ACTIVITIES' },
      },
      {
        path: 'calendar',
        name: 'calendar',
        component: CalendarPage,
        meta: { permission: 'CALENDAR' },
      },
      {
        path: 'publish',
        name: 'publish',
        component: PublishTaskPage,
        meta: { permission: 'PUBLISH_TASK' },
      },
      {
        path: 'tasks',
        name: 'tasks',
        component: TasksPage,
        meta: { permission: 'TASKS' },
      },
      {
        path: 'workhours',
        name: 'workhours',
        component: WorkHoursPage,
        meta: { permission: 'WORKHOURS' },
      },
      {
        path: 'reports',
        name: 'reports',
        component: ReportsPage,
        meta: { permission: 'REPORTS' },
      },
      {
        path: 'settings',
        name: 'settings',
        component: SettingsPage,
        meta: { permission: 'SETTINGS' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach((to) => {
  const store = useAppStore()
  const isLoggedIn = Boolean(store.currentUser)

  if (to.name !== 'login' && !isLoggedIn) {
    return { name: 'login' }
  }

  if (to.name === 'login' && isLoggedIn) {
    return { name: 'tasks' }
  }

  const requiredPermission = to.meta.permission as MenuPermissionCode | undefined
  if (requiredPermission && !store.hasMenuPermission(requiredPermission)) {
    return store.hasMenuPermission('TASKS') ? { name: 'tasks' } : { name: 'calendar' }
  }

  return true
})

export default router
