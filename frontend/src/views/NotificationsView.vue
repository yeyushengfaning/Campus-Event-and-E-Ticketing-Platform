<template>
  <div class="page">
    <div class="page-head">
      <div>
        <div class="page-title">消息通知</div>
        <div class="page-sub">报名结果、候补名额释放、活动变更与开场提醒都会出现在这里</div>
      </div>
      <el-button :disabled="notify.unread === 0" @click="readAll">全部标为已读</el-button>
    </div>

    <div class="card card-pad">
      <el-tabs v-model="tab" @tab-change="onTabChange">
        <el-tab-pane label="全部消息" name="all" />
        <el-tab-pane :label="`未读消息${notify.unread ? `（${notify.unread}）` : ''}`" name="unread" />
      </el-tabs>

      <div v-loading="loading">
        <div v-if="!items.length" class="empty">
          <div style="font-size: 34px; margin-bottom: 8px">📭</div>
          {{ tab === 'unread' ? '没有未读消息' : '暂时还没有消息' }}
        </div>
        <div v-for="n in items" :key="n.id" class="msg" :class="{ unread: !n.read }" @click="read(n)">
          <div class="msg-icon" :style="{ background: (NOTIFY_TYPE[n.type]?.color || '#8a819e') + '16', color: NOTIFY_TYPE[n.type]?.color || '#8a819e' }">
            {{ NOTIFY_TYPE[n.type]?.icon || '🔔' }}
          </div>
          <div class="grow">
            <div class="row wrap" style="gap: 8px">
              <b class="msg-title">{{ n.title }}</b>
              <span class="chip gray">{{ NOTIFY_TYPE[n.type]?.label || n.type }}</span>
              <span v-if="!n.read" class="chip">未读</span>
            </div>
            <div class="msg-content">{{ n.content }}</div>
          </div>
          <div class="msg-time">{{ fmtTime(n.createdAt) }}</div>
        </div>
      </div>

      <el-pagination
        v-if="total > size"
        layout="prev, pager, next"
        :total="total"
        :page-size="size"
        :current-page="page"
        @current-change="onPage"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { notifyApi } from '@/api'
import type { NotificationView } from '@/api/types'
import { useNotifyStore } from '@/stores/notify'
import { NOTIFY_TYPE, fmtTime } from '@/utils/format'

const notify = useNotifyStore()
const tab = ref<'all' | 'unread'>('all')
const items = ref<NotificationView[]>([])
const page = ref(1)
const size = 10
const total = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await notifyApi.list({ unreadOnly: tab.value === 'unread', page: page.value, size })
    items.value = res.records
    total.value = res.total
    notify.refreshUnread()
  } catch (e: any) {
    ElMessage.error(e.message || '加载消息失败')
  } finally {
    loading.value = false
  }
}

function onTabChange() {
  page.value = 1
  load()
}

function onPage(p: number) {
  page.value = p
  load()
}

async function read(n: NotificationView) {
  if (n.read) return
  try {
    await notifyApi.markRead(n.id)
    n.read = true
    notify.refreshUnread()
    if (tab.value === 'unread') load()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function readAll() {
  try {
    const res = await notifyApi.markAllRead()
    ElMessage.success(`已将 ${res.updated} 条消息标为已读`)
    notify.refreshUnread()
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

onMounted(load)
</script>

<style scoped>
.msg {
  display: flex;
  gap: 14px;
  padding: 16px 14px;
  border-radius: 18px;
  cursor: pointer;
  transition: background 0.15s, transform 0.15s;
  border-bottom: 1px solid #f4f0fa;
}

.msg:last-child {
  border-bottom: none;
}

.msg:hover {
  background: #faf8ff;
}

.msg.unread {
  background: var(--brand-soft);
}

.msg-icon {
  width: 44px;
  height: 44px;
  border-radius: 16px;
  display: grid;
  place-items: center;
  font-size: 19px;
  flex-shrink: 0;
  box-shadow: 0 6px 14px rgba(123, 108, 217, 0.12);
}

.msg-title {
  font-size: 14px;
}

.msg-content {
  color: var(--ink-2);
  margin-top: 4px;
  line-height: 1.7;
}

.msg-time {
  color: var(--muted);
  font-size: 12px;
  white-space: nowrap;
  flex-shrink: 0;
}

@media (max-width: 640px) {
  .msg-time {
    display: none;
  }
}
</style>
