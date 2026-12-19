import axios, { type AxiosRequestConfig } from 'axios'

export const TOKEN_KEY = 'campus_token'

export class BizError extends Error {
  code: number
  data: any
  constructor(code: number, message: string, data?: any) {
    super(message)
    this.code = code
    this.data = data
  }
}

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

function fireUnauthorized() {
  window.dispatchEvent(new CustomEvent('campus:unauthorized'))
}

const http = axios.create({ baseURL: '/api', timeout: 20000 })

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return body.data as any
      if (body.code === 401 && !String(res.config.url).includes('/auth/login')) {
        fireUnauthorized()
      }
      return Promise.reject(new BizError(body.code, body.message || '请求失败', body.data))
    }
    return body
  },
  (err) => {
    const status = err?.response?.status
    const body = err?.response?.data
    if (status === 401) {
      fireUnauthorized()
      return Promise.reject(new BizError(401, '登录已过期，请重新登录'))
    }
    if (body && typeof body === 'object' && typeof body.code === 'number') {
      return Promise.reject(new BizError(body.code, body.message || '请求失败', body.data))
    }
    if (err?.code === 'ECONNABORTED') {
      return Promise.reject(new BizError(-1, '请求超时，请检查网络后重试'))
    }
    return Promise.reject(new BizError(status || -1, status ? `请求失败（HTTP ${status}）` : '网络异常，请确认后端服务已启动'))
  }
)

export const get = <T>(url: string, params?: Record<string, any>, config?: AxiosRequestConfig) =>
  http.get<any, T>(url, { params, ...config })
export const post = <T>(url: string, data?: any) => http.post<any, T>(url, data)
export const put = <T>(url: string, data?: any) => http.put<any, T>(url, data)
export const del = <T>(url: string) => http.delete<any, T>(url)

export async function downloadFile(url: string, fallbackName: string) {
  const token = getToken()
  const res = await fetch(url, { headers: token ? { Authorization: `Bearer ${token}` } : {} })
  if (!res.ok) throw new BizError(res.status, `下载失败（HTTP ${res.status}）`)
  const blob = await res.blob()
  const cd = res.headers.get('Content-Disposition') || ''
  const match = /filename="?([^";]+)"?/.exec(cd)
  const name = match ? match[1] : fallbackName
  const link = document.createElement('a')
  link.href = URL.createObjectURL(blob)
  link.download = name
  document.body.appendChild(link)
  link.click()
  URL.revokeObjectURL(link.href)
  link.remove()
  return name
}
