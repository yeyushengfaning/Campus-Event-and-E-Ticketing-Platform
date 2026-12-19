import { defineStore } from 'pinia'
import { authApi } from '@/api'
import { getToken, setToken } from '@/api/http'
import type { UserView } from '@/api/types'
import { ROLE_HOME } from '@/utils/format'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: getToken() as string | null,
    user: null as UserView | null
  }),
  getters: {
    isLoggedIn: (s) => !!s.token,
    role: (s) => s.user?.role || '',
    displayName: (s) => s.user?.nickname || s.user?.username || '同学',
    homePath: (s) => ROLE_HOME[s.user?.role || ''] || '/'
  },
  actions: {
    async login(username: string, password: string) {
      const res = await authApi.login({ username, password })
      this.token = res.token
      this.user = res.user
      setToken(res.token)
      return res.user
    },
    async register(payload: any) {
      const res = await authApi.register(payload)
      this.token = res.token
      this.user = res.user
      setToken(res.token)
      return res.user
    },
    async fetchMe() {
      if (!this.token) return null
      try {
        this.user = await authApi.me()
        return this.user
      } catch (e) {
        this.clear()
        throw e
      }
    },
    setUser(user: UserView) {
      this.user = user
    },
    clear() {
      this.token = null
      this.user = null
      setToken(null)
    },
    async logout() {
      try {
        await authApi.logout()
      } catch {
        /* 忽略退出接口异常 */
      }
      this.clear()
    }
  }
})
