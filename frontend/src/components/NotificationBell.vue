<template>
  <el-popover placement="bottom-end" :width="380" trigger="click" popper-class="notify-popper" @show="onShow">
    <template #reference>
      <button class="bell-btn" type="button" aria-label="消息通知">
        <el-badge :value="notify.unread" :hidden="notify.unread === 0" :max="99">
          <el-icon :size="20"><Bell /></el-icon>
        </el-badge>
      </button>
    </template>
    <div class="notify-panel">
      <div class="notify-head">
        <b>消息通知</b>
        <el-button link type="primary" size="small" :disabled="notify.unread === 0" @click="onReadAll">全部已读</el-button>
      </div>
      <div v-if="notify.loading && !notify.items.length" class="notify-empty">加载中…</div>
      <div v-else-if="!notify.items.length" class="notify-empty">
        <div style="font-size: 26px">📭</div>
        <div>暂时没有新消息</div>
      </div>
      <div v-else class="notify-list">
        <div v-for="n in notify.items" :key="n.id" class="notify-item" :class="{ unread: !n.read }" @click="open(n)">
          <div class="notify-icon" :style="{ background: (NOTIFY_TYPE[n.type]?.color || '#8a819e') + '18', color: NOTIFY_TYPE[n.type]?.color || '#8a819e' }">
            {{ NOTIFY_TYPE[n.type]?.icon || '🔔' }}
          </div>
          <div class="grow">
            <div class="notify-title">
              <span>{{ n.title }}</span>
              <span class="notify-time">{{ fmtTime(n.createdAt) }}</span>
            </div>
            <div class="notify-content">{{ n.content }}</div>
          </div>
          <span v-if="!n.read" class="dot" />
        </div>
      </div>
      <div class="notify-foot">
        <el-button link type="primary" @click="goAll">查看全部消息 →</el-button>
      </div>
    </div>
  </el-popover>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Bell } from '@element-plus/icons-vue'
import { useNotifyStore } from '@/stores/notify'
import { NOTIFY_TYPE, fmtTime } from '@/utils/format'
import type { NotificationView } from '@/api/types'

const notify = useNotifyStore()
const router = useRouter()

function onShow() {
  notify.fetchLatest()
}

async function open(n: NotificationView) {
  if (!n.read) {
    try {
      await notify.markRead(n.id)
    } catch { /* 忽略 */ }
  }
  router.push('/notifications')
}

async function onReadAll() {
  try {
    await notify.markAllRead()
    ElMessage.success('已全部标记为已读')
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

function goAll() {
  router.push('/notifications')
}
</script>

<style scoped>
.bell-btn {
  width: 40px;
  height: 40px;
  border-radius: 14px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--ink-2);
  display: grid;
  place-items: center;
  cursor: pointer;
  transition: all 0.18s;
}

.bell-btn:hover {
  background: #f4f0ff;
  color: var(--brand);
}

.notify-panel {
  margin: -4px -4px;
}

.notify-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 4px 6px 10px;
  border-bottom: 1px solid var(--line);
}

.notify-list {
  max-height: 380px;
  overflow-y: auto;
  padding: 6px 0;
}

.notify-item {
  display: flex;
  gap: 10px;
  padding: 10px 8px;
  border-radius: 12px;
  cursor: pointer;
  position: relative;
  transition: background 0.15s;
}

.notify-item:hover {
  background: #faf8ff;
}

.notify-item.unread {
  background: #f5f1ff;
}

.notify-icon {
  width: 34px;
  height: 34px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  font-size: 16px;
  flex-shrink: 0;
}

.notify-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-weight: 600;
  font-size: 13px;
  color: var(--ink);
}

.notify-time {
  font-size: 11px;
  color: var(--muted);
  font-weight: 400;
  flex-shrink: 0;
}

.notify-content {
  font-size: 12px;
  color: var(--muted);
  line-height: 1.55;
  margin-top: 2px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--brand);
  position: absolute;
  right: 8px;
  bottom: 10px;
}

.notify-empty {
  text-align: center;
  color: var(--muted);
  padding: 30px 0;
  font-size: 13px;
}

.notify-foot {
  border-top: 1px solid var(--line);
  padding-top: 8px;
  text-align: center;
}
</style>
