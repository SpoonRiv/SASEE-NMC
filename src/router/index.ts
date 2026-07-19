import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import ActivitiesPage from '@/pages/ActivitiesPage.vue'
import AppLayoutPage from '@/pages/AppLayoutPage.vue'
import CalendarPage from '@/pages/CalendarPage.vue'
import LoginPage from '@/pages/LoginPage.vue'
import OrganizationPage from '@/pages/OrganizationPage.vue'
import ReportsPage from '@/pages/ReportsPage.vue'
import SettingsPage from '@/pages/SettingsPage.vue'
import TasksPage from '@/pages/TasksPage.vue'
import WorkHoursPage from '@/pages/WorkHoursPage.vue'
import { useAppStore } from '@/stores/app'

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
    component: AppLayoutPage,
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
      },
      {
        path: 'activities',
        name: 'activities',
        component: ActivitiesPage,
      },
      {
        path: 'calendar',
        name: 'calendar',
        component: CalendarPage,
      },
      {
        path: 'tasks',
        name: 'tasks',
        component: TasksPage,
      },
      {
        path: 'workhours',
        name: 'workhours',
        component: WorkHoursPage,
      },
      {
        path: 'reports',
        name: 'reports',
        component: ReportsPage,
      },
      {
        path: 'settings',
        name: 'settings',
        component: SettingsPage,
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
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

  if (to.name === 'workhours' && store.currentUser?.role === 'CORE_MEMBER') {
    return { name: 'tasks' }
  }

  return true
})

export default router
