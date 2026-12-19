<template>
  <router-view />
</template>

<script setup lang="ts">
import { onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useNotifyStore } from '@/stores/notify'

const router = useRouter()
const auth = useAuthStore()
const notify = useNotifyStore()
let lastAt = 0

function onUnauthorized() {
  if (!auth.token) return
  auth.clear()
  notify.reset()
  const now = Date.now()
  if (now - lastAt > 2000) {
    lastAt = now
    ElMessage.warning('登录已过期，请重新登录')
  }
  const cur = router.currentRoute.value
  if (cur.path !== '/login') {
    router.replace({ path: '/login', query: cur.fullPath !== '/' ? { redirect: cur.fullPath } : {} })
  }
}

onMounted(() => window.addEventListener('campus:unauthorized', onUnauthorized))
onBeforeUnmount(() => window.removeEventListener('campus:unauthorized', onUnauthorized))
</script>
