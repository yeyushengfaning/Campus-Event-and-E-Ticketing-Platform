<template>
  <div class="conv">
    <el-button type="primary" class="new-btn" @click="$emit('create')">
      <el-icon><Plus /></el-icon> 新建对话
    </el-button>
    <div class="conv-scroll">
      <div v-if="!conversations.length" class="conv-empty">还没有历史会话</div>
      <div
        v-for="c in conversations"
        :key="c.id"
        class="conv-item"
        :class="{ active: c.id === activeId }"
        @click="$emit('select', c.id)"
      >
        <div class="conv-icon"><el-icon><ChatDotRound /></el-icon></div>
        <div class="grow">
          <div class="conv-title">{{ c.title || '新对话' }}</div>
          <div class="conv-time">{{ fmtTime(c.updatedAt || c.createdAt) }}</div>
        </div>
        <button type="button" class="del-btn" title="删除会话" @click.stop="$emit('remove', c)">
          <el-icon><Delete /></el-icon>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Plus, ChatDotRound, Delete } from '@element-plus/icons-vue'
import type { ConversationView } from '@/api/types'
import { fmtTime } from '@/utils/format'

defineProps<{ conversations: ConversationView[]; activeId: number | null }>()
defineEmits<{ (e: 'create'): void; (e: 'select', id: number): void; (e: 'remove', conv: ConversationView): void }>()
</script>

<style scoped>
.conv {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  padding: 14px 10px;
}

.new-btn {
  width: 100%;
  border-radius: 12px;
  background: linear-gradient(135deg, #4f46e5, #7c3aed);
  border: none;
  font-weight: 700;
}

.conv-scroll {
  flex: 1;
  overflow-y: auto;
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.conv-empty {
  color: var(--muted);
  font-size: 12px;
  text-align: center;
  padding: 26px 0;
}

.conv-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px;
  border-radius: 12px;
  cursor: pointer;
  position: relative;
  transition: background 0.15s;
}

.conv-item:hover {
  background: #f3f4f6;
}

.conv-item.active {
  background: var(--brand-soft);
}

.conv-icon {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  background: #fff;
  border: 1px solid var(--line);
  display: grid;
  place-items: center;
  color: var(--brand);
  flex-shrink: 0;
}

.conv-item.active .conv-icon {
  background: var(--brand);
  color: #fff;
  border-color: var(--brand);
}

.conv-title {
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 148px;
}

.conv-time {
  font-size: 11px;
  color: var(--muted);
}

.del-btn {
  border: none;
  background: transparent;
  color: #9ca3af;
  cursor: pointer;
  padding: 4px;
  border-radius: 8px;
  opacity: 0;
  transition: all 0.15s;
  flex-shrink: 0;
}

.conv-item:hover .del-btn {
  opacity: 1;
}

.del-btn:hover {
  background: #fee2e2;
  color: #dc2626;
}
</style>
