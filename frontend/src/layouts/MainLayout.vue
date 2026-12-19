<template>
  <div class="shell" :class="{ 'is-backend': !isParticipant }">
    <!-- ============ 参与者：顶部导航 ============ -->
    <template v-if="isParticipant">
      <header class="topnav">
        <div class="topnav-inner">
          <router-link to="/" class="brand">
            <span class="brand-mark">C</span>
            <span class="brand-text">
              <b>CampusPass</b>
              <small>校园活动报名与电子票务</small>
            </span>
          </router-link>
          <nav class="nav-links">
            <router-link to="/" class="nav-link" :class="{ active: route.path === '/' || route.path.startsWith('/events/') }">
              <el-icon><Compass /></el-icon><span>发现活动</span>
            </router-link>
            <router-link to="/my/registrations" class="nav-link" :class="{ active: route.path.startsWith('/my/registrations') }">
              <el-icon><Ticket /></el-icon><span>我的报名</span>
            </router-link>
            <router-link to="/agent" class="nav-link" :class="{ active: route.path === '/agent' }">
              <el-icon><MagicStick /></el-icon><span>AI 报名助手</span>
            </router-link>
          </nav>
          <div class="top-right">
            <NotificationBell />
            <UserMenu />
          </div>
        </div>
      </header>
      <main class="content">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" :key="route.fullPath.split('?')[0] + (route.fullPath.includes('/admin') ? '' : '')" />
          </transition>
        </router-view>
      </main>
    </template>

    <!-- ============ 后台角色：侧边栏 + 顶栏 ============ -->
    <template v-else>
      <aside class="sidebar">
        <router-link :to="auth.homePath" class="brand brand-side">
          <span class="brand-mark">C</span>
          <span class="brand-text">
            <b>CampusPass</b>
            <small>{{ ROLE_LABEL[auth.role] }}工作台</small>
          </span>
        </router-link>
        <div class="side-user">
          <div class="side-avatar">{{ initials(auth.displayName) }}</div>
          <div class="grow">
            <div class="side-name">{{ auth.displayName }}</div>
            <div class="side-role">{{ ROLE_LABEL[auth.role] }}</div>
          </div>
        </div>
        <nav class="side-nav">
          <router-link v-for="m in sideMenus" :key="m.key" :to="m.to" class="side-link" :class="{ active: activeMenu === m.key }">
            <el-icon><component :is="m.icon" /></el-icon><span>{{ m.label }}</span>
          </router-link>
        </nav>
        <div class="side-foot">
          <div class="side-tip">校园大型活动 · 名额防超卖 · 实时核验</div>
        </div>
      </aside>
      <div class="backend-main">
        <header class="backend-top">
          <div class="grow">
            <div class="backend-title">{{ pageTitle }}</div>
          </div>
          <div class="top-right">
            <NotificationBell />
            <UserMenu />
          </div>
        </header>
        <main class="backend-content">
          <router-view v-slot="{ Component }">
            <transition name="fade" mode="out-in">
              <component :is="Component" />
            </transition>
          </router-view>
        </main>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { Compass, Ticket, MagicStick, Calendar, Bell, User, Setting, DataAnalysis, List, Location, Memo, Stamp, Odometer } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useNotifyStore } from '@/stores/notify'
import { ROLE_LABEL, initials } from '@/utils/format'
import NotificationBell from '@/components/NotificationBell.vue'
import UserMenu from '@/components/UserMenu.vue'

const route = useRoute()
const auth = useAuthStore()
const notify = useNotifyStore()

const isParticipant = computed(() => auth.role === 'PARTICIPANT')

interface SideMenu { key: string; label: string; to: string; icon: any }

const sideMenus = computed<SideMenu[]>(() => {
  if (auth.role === 'ORGANIZER') {
    return [
      { key: 'events', label: '活动管理', to: '/organizer', icon: Calendar },
      { key: 'notifications', label: '消息通知', to: '/notifications', icon: Bell }
    ]
  }
  if (auth.role === 'VERIFIER') {
    return [
      { key: 'verifier', label: '现场核验', to: '/verifier', icon: Stamp },
      { key: 'notifications', label: '消息通知', to: '/notifications', icon: Bell }
    ]
  }
  if (auth.role === 'ADMIN') {
    return [
      { key: 'overview', label: '数据总览', to: '/admin?tab=overview', icon: Odometer },
      { key: 'events', label: '活动审核', to: '/admin?tab=events', icon: List },
      { key: 'users', label: '用户与角色', to: '/admin?tab=users', icon: User },
      { key: 'staff', label: '核验员分配', to: '/admin?tab=staff', icon: Stamp },
      { key: 'venues', label: '场地管理', to: '/admin?tab=venues', icon: Location },
      { key: 'audits', label: '名额审计', to: '/admin?tab=audits', icon: Memo },
      { key: 'notifications', label: '消息通知', to: '/notifications', icon: Bell }
    ]
  }
  return []
})

const activeMenu = computed(() => {
  if (route.path === '/notifications') return 'notifications'
  if (auth.role === 'ORGANIZER') return 'events'
  if (auth.role === 'VERIFIER') return 'verifier'
  if (auth.role === 'ADMIN') return String(route.query.tab || 'overview')
  return ''
})

const pageTitle = computed(() => String(route.meta.title || '工作台'))

onMounted(() => {
  notify.startPolling()
})
onBeforeUnmount(() => {
  notify.stopPolling()
})
</script>

<style scoped>
.shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

/* ---------------- 顶部导航 ---------------- */
.shell.is-backend {
  flex-direction: row;
  background: transparent;
}

.topnav {
  position: sticky;
  top: 0;
  z-index: 50;
  background: rgba(251, 247, 242, 0.82);
  backdrop-filter: blur(16px);
  border-bottom: 1px solid rgba(123, 108, 217, 0.08);
  box-shadow: 0 6px 24px rgba(123, 108, 217, 0.06);
}

.topnav-inner {
  max-width: 1240px;
  margin: 0 auto;
  height: 70px;
  padding: 0 24px;
  display: flex;
  align-items: center;
  gap: 22px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.brand-mark {
  width: 38px;
  height: 38px;
  border-radius: 14px;
  background: linear-gradient(135deg, #ffc9b8, #d9cff7);
  color: #4a3c6b;
  display: grid;
  place-items: center;
  font-weight: 800;
  font-size: 19px;
  box-shadow: 0 8px 18px rgba(123, 108, 217, 0.22);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.brand-text b {
  font-size: 16px;
  letter-spacing: 0.01em;
}

.brand-text small {
  font-size: 11px;
  color: var(--muted);
}

.nav-links {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 5px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.68);
  border: 1px solid rgba(123, 108, 217, 0.08);
  box-shadow: 0 6px 18px rgba(123, 108, 217, 0.08);
  flex: 0 1 auto;
  min-width: 0;
  overflow-x: auto;
  scrollbar-width: none;
}

.nav-links::-webkit-scrollbar {
  display: none;
}

.nav-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 16px;
  border-radius: 999px;
  color: var(--muted);
  font-weight: 600;
  font-size: 14px;
  white-space: nowrap;
  transition: all 0.18s;
}

.nav-link:hover {
  background: #f4f0ff;
  color: var(--brand);
}

.nav-link.active {
  background: #ffffff;
  color: var(--brand);
  box-shadow: 0 6px 14px rgba(123, 108, 217, 0.16);
}

.top-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  margin-left: auto;
}

.content {
  flex: 1;
  min-height: calc(100vh - 70px);
}

/* ---------------- 后台侧边栏 ---------------- */
.sidebar {
  width: 232px;
  flex-shrink: 0;
  position: sticky;
  top: 0;
  height: 100vh;
  background: rgba(255, 255, 255, 0.74);
  backdrop-filter: blur(16px);
  border-right: 1px solid rgba(123, 108, 217, 0.09);
  color: var(--ink);
  display: flex;
  flex-direction: column;
  padding: 24px 14px 18px;
}

.brand-side {
  padding: 0 8px 18px;
}

.brand-side .brand-text b {
  color: var(--ink);
}

.brand-side .brand-text small {
  color: var(--brand);
}

.side-user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  border-radius: 18px;
  background: linear-gradient(135deg, #f3eeff, #fff3ec);
  border: 1px solid rgba(123, 108, 217, 0.08);
  margin-bottom: 18px;
}

.side-avatar {
  width: 38px;
  height: 38px;
  border-radius: 14px;
  background: linear-gradient(135deg, #ffc9b8, #d9cff7);
  color: #4a3c6b;
  display: grid;
  place-items: center;
  font-weight: 800;
  font-size: 16px;
  flex-shrink: 0;
}

.side-name {
  font-weight: 700;
  font-size: 14px;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.side-role {
  font-size: 12px;
  color: var(--brand);
  font-weight: 600;
}

.side-nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
}

.side-link {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 14px;
  border-radius: 14px;
  color: #7a7191;
  font-weight: 600;
  font-size: 14px;
  transition: all 0.18s;
}

.side-link:hover {
  background: #f5f2ff;
  color: var(--brand);
}

.side-link.active {
  background: linear-gradient(135deg, #efe9ff, #fff1e6);
  color: #6b5fc7;
  font-weight: 700;
  box-shadow: inset 0 0 0 1px rgba(123, 108, 217, 0.14);
}

.side-foot {
  padding: 12px 8px 0;
  border-top: 1px solid rgba(123, 108, 217, 0.1);
}

.side-tip {
  font-size: 11px;
  color: #a69fbc;
  line-height: 1.6;
}

.backend-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.backend-top {
  height: 68px;
  padding: 0 28px;
  display: flex;
  align-items: center;
  background: rgba(251, 247, 242, 0.78);
  backdrop-filter: blur(14px);
  border-bottom: 1px solid rgba(123, 108, 217, 0.08);
  position: sticky;
  top: 0;
  z-index: 40;
}

.backend-title {
  font-size: 18px;
  font-weight: 800;
  color: var(--ink);
}

.backend-content {
  flex: 1;
  min-width: 0;
}

@media (max-width: 860px) {
  .topnav-inner {
    padding: 0 12px;
    gap: 10px;
  }
  .brand-text small {
    display: none;
  }
  .brand-text b {
    font-size: 14px;
  }
  .sidebar {
    width: 76px;
    padding: 16px 8px;
  }
  .sidebar .brand-text,
  .sidebar .side-user .grow,
  .sidebar .side-foot,
  .side-link span {
    display: none;
  }
  .side-link {
    justify-content: center;
    padding: 12px 0;
  }
  .side-user {
    justify-content: center;
    padding: 8px;
  }
  .backend-top {
    padding: 0 14px;
  }
}
</style>
