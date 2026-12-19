import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import MainLayout from '@/layouts/MainLayout.vue'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: '登录 / 注册' }
  },
  {
    path: '/',
    component: MainLayout,
    children: [
      {
        path: '',
        name: 'home',
        component: () => import('@/views/participant/ParticipantHomeView.vue'),
        meta: { roles: ['PARTICIPANT'], title: '发现活动' }
      },
      {
        path: 'events/:id',
        name: 'event-detail',
        component: () => import('@/views/participant/EventDetailView.vue'),
        meta: { roles: ['PARTICIPANT'], title: '活动详情' }
      },
      {
        path: 'my/registrations',
        name: 'my-registrations',
        component: () => import('@/views/participant/MyRegistrationsView.vue'),
        meta: { roles: ['PARTICIPANT'], title: '我的报名' }
      },
      {
        path: 'agent',
        name: 'agent-chat',
        component: () => import('@/views/participant/AgentChatView.vue'),
        meta: { roles: ['PARTICIPANT'], title: 'AI 报名助手' }
      },
      {
        path: 'notifications',
        name: 'notifications',
        component: () => import('@/views/NotificationsView.vue'),
        meta: { title: '消息通知' }
      },
      {
        path: 'organizer',
        name: 'organizer-events',
        component: () => import('@/views/organizer/OrganizerEventsView.vue'),
        meta: { roles: ['ORGANIZER'], title: '活动管理' }
      },
      {
        path: 'organizer/events/new',
        name: 'organizer-event-new',
        component: () => import('@/views/organizer/OrganizerEventWorkspaceView.vue'),
        meta: { roles: ['ORGANIZER'], title: '创建活动' }
      },
      {
        path: 'organizer/events/:id',
        name: 'organizer-event-workspace',
        component: () => import('@/views/organizer/OrganizerEventWorkspaceView.vue'),
        meta: { roles: ['ORGANIZER'], title: '活动工作台' }
      },
      {
        path: 'verifier',
        name: 'verifier',
        component: () => import('@/views/verifier/VerifierCheckinView.vue'),
        meta: { roles: ['VERIFIER'], title: '现场核验' }
      },
      {
        path: 'admin',
        name: 'admin',
        component: () => import('@/views/admin/AdminConsoleView.vue'),
        meta: { roles: ['ADMIN'], title: '运营后台' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { public: true, title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(_to, _from, saved) {
    return saved || { top: 0 }
  }
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta.public) {
    if (to.path === '/login' && auth.token) {
      try {
        if (!auth.user) await auth.fetchMe()
        if (auth.user) return auth.homePath
      } catch {
        /* token 失效则留在登录页 */
      }
    }
    return true
  }
  if (!auth.token) {
    return { path: '/login', query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : {} }
  }
  if (!auth.user) {
    try {
      await auth.fetchMe()
    } catch {
      return { path: '/login' }
    }
  }
  const roles = to.meta.roles as string[] | undefined
  if (roles && !roles.includes(auth.user!.role)) {
    ElMessage.warning('当前账号无权访问该页面，已返回你的工作台')
    return auth.homePath
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 校园活动报名与电子票务平台` : '校园活动报名与电子票务平台'
})

export default router
