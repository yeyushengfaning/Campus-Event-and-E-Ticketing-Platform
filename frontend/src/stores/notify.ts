import { defineStore } from 'pinia'
import { notifyApi } from '@/api'
import type { NotificationView } from '@/api/types'

export const useNotifyStore = defineStore('notify', {
  state: () => ({
    unread: 0,
    items: [] as NotificationView[],
    loading: false,
    timer: 0 as number
  }),
  actions: {
    async refreshUnread() {
      try {
        const res = await notifyApi.unreadCount()
        this.unread = res.count
      } catch {
        /* 静默失败，不打断页面 */
      }
    },
    async fetchLatest() {
      this.loading = true
      try {
        const res = await notifyApi.list({ page: 1, size: 8 })
        this.items = res.records
        await this.refreshUnread()
      } finally {
        this.loading = false
      }
    },
    async markRead(id: number) {
      await notifyApi.markRead(id)
      const target = this.items.find((n) => n.id === id)
      if (target && !target.read) {
        target.read = true
        this.unread = Math.max(0, this.unread - 1)
      }
    },
    async markAllRead() {
      await notifyApi.markAllRead()
      this.items.forEach((n) => (n.read = true))
      this.unread = 0
    },
    startPolling() {
      this.stopPolling()
      this.refreshUnread()
      this.timer = window.setInterval(() => this.refreshUnread(), 30000)
    },
    stopPolling() {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = 0
      }
    },
    reset() {
      this.stopPolling()
      this.unread = 0
      this.items = []
    }
  }
})
