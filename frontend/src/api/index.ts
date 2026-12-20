import { del, downloadFile, get, getToken, BizError, post, put } from './http'
import type {
  AdminOverviewView, AuthResponse, CheckinResult, ConfirmResult, ConversationView, EventDetailView,
  EventListItem, EventStatsView, InventoryAuditView, MessageView, NotificationView, OperationResult,
  OrganizerRegistrationView, PageResult, PayResult, PendingActionView, RefundResult, RegisterResult,
  RegistrationView, StaffAssignmentView, ToolLogView, UserView, VenueView, VerifierSessionView,
  WaitlistResult
} from './types'

// ------------------------------------------------------------------ 认证
export const authApi = {
  register: (data: any) => post<AuthResponse>('/auth/register', data),
  login: (data: { username: string; password: string }) => post<AuthResponse>('/auth/login', data),
  logout: () => post<void>('/auth/logout'),
  me: () => get<UserView>('/auth/me'),
  updateProfile: (data: any) => put<UserView>('/auth/profile', data),
  uploadAvatar: async (file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    const token = getToken()
    const res = await fetch('/api/auth/avatar', {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: fd
    })
    const body = await res.json().catch(() => null)
    if (!body || body.code !== 0) throw new BizError(body?.code ?? res.status, body?.message ?? '头像上传失败')
    return body.data as UserView
  }
}

// ------------------------------------------------------------------ 活动发现
export const eventApi = {
  list: (params: Record<string, any>) => get<PageResult<EventListItem>>('/events', params),
  categories: () => get<string[]>('/events/categories'),
  detail: (id: number | string) => get<EventDetailView>(`/events/${id}`),
  venues: (activeOnly = true) => get<VenueView[]>('/venues', { activeOnly })
}

// ------------------------------------------------------------------ 报名 / 订单 / 候补
export const regApi = {
  register: (data: { sessionId: number; ticketTypeId: number; idempotencyKey: string }) =>
    post<RegisterResult>('/registrations', data),
  my: (params: Record<string, any>) => get<PageResult<RegistrationView>>('/registrations/my', params),
  detail: (id: number) => get<RegistrationView>(`/registrations/${id}`),
  cancel: (id: number) => post<OperationResult>(`/registrations/${id}/cancel`, {}),
  refund: (id: number, reason: string) => post<RefundResult>(`/registrations/${id}/refund`, { reason }),
  pay: (orderNo: string, idempotencyKey: string) => post<PayResult>(`/orders/${orderNo}/pay`, { idempotencyKey }),
  joinWaitlist: (data: { sessionId: number; ticketTypeId: number }) => post<WaitlistResult>('/waitlist', data),
  cancelWaitlist: (id: number) => post<OperationResult>(`/waitlist/${id}/cancel`, {})
}

export const notifyApi = {
  list: (params: Record<string, any> = {}) => get<PageResult<NotificationView>>('/notifications', params),
  unreadCount: () => get<{ count: number }>('/notifications/unread-count'),
  markRead: (id: number) => post<void>(`/notifications/${id}/read`),
  markAllRead: () => post<{ updated: number }>('/notifications/read-all')
}

// ------------------------------------------------------------------ 核验员
export const verifierApi = {
  sessions: () => get<VerifierSessionView[]>('/verifier/sessions'),
  checkin: (data: { sessionId: number; qrContent?: string; ticketNo?: string; deviceInfo?: string }) =>
    post<CheckinResult>('/verifier/checkin', data)
}

// ------------------------------------------------------------------ 组织者
export const organizerApi = {
  events: (params: Record<string, any> = {}) => get<PageResult<EventListItem>>('/organizer/events', params),
  createEvent: (data: any) => post<EventDetailView>('/organizer/events', data),
  eventDetail: (id: number) => get<EventDetailView>(`/organizer/events/${id}`),
  updateEvent: (id: number, data: any) => put<EventDetailView>(`/organizer/events/${id}`, data),
  submitEvent: (id: number) => post<EventDetailView>(`/organizer/events/${id}/submit`),
  offlineEvent: (id: number) => post<EventDetailView>(`/organizer/events/${id}/offline`),
  notifyEvent: (id: number, data: { title: string; content: string }) =>
    post<{ notified: number }>(`/organizer/events/${id}/notify`, data),
  createSession: (eventId: number, data: any) => post(`/organizer/events/${eventId}/sessions`, data),
  updateSession: (sessionId: number, data: any) => put(`/organizer/sessions/${sessionId}`, data),
  deleteSession: (sessionId: number) => del<void>(`/organizer/sessions/${sessionId}`),
  createTicketType: (sessionId: number, data: any) => post(`/organizer/sessions/${sessionId}/ticket-types`, data),
  updateTicketType: (ticketTypeId: number, data: any) => put(`/organizer/ticket-types/${ticketTypeId}`, data),
  deleteTicketType: (ticketTypeId: number) => del<void>(`/organizer/ticket-types/${ticketTypeId}`),
  registrations: (eventId: number, params: Record<string, any>) =>
    get<PageResult<OrganizerRegistrationView>>(`/organizer/events/${eventId}/registrations`, params),
  exportCsv: (eventId: number) => downloadFile(`/api/organizer/events/${eventId}/registrations/export`, `event-${eventId}-registrations.csv`),
  stats: (eventId: number) => get<EventStatsView>(`/organizer/events/${eventId}/stats`),
  audits: (params: Record<string, any> = {}) => get<PageResult<InventoryAuditView>>('/organizer/audits', params)
}

// ------------------------------------------------------------------ 运营后台
export const adminApi = {
  overview: () => get<AdminOverviewView>('/admin/overview'),
  events: (params: Record<string, any> = {}) => get<PageResult<EventListItem>>('/admin/events', params),
  eventDetail: (id: number) => get<EventDetailView>(`/admin/events/${id}`),
  review: (id: number, data: { approved: boolean; reason?: string }) => post<EventDetailView>(`/admin/events/${id}/review`, data),
  offlineEvent: (id: number) => post<EventDetailView>(`/admin/events/${id}/offline`),
  users: (params: Record<string, any> = {}) => get<PageResult<UserView>>('/admin/users', params),
  createUser: (data: any) => post<UserView>('/admin/users', data),
  updateRole: (id: number, role: string) => put<UserView>(`/admin/users/${id}/role`, { role }),
  updateStatus: (id: number, status: string) => put<UserView>(`/admin/users/${id}/status`, { status }),
  assignments: (params: Record<string, any> = {}) => get<PageResult<StaffAssignmentView>>('/admin/staff-assignments', params),
  assignStaff: (data: { verifierId: number; sessionId: number }) => post<StaffAssignmentView>('/admin/staff-assignments', data),
  removeAssignment: (id: number) => del<void>(`/admin/staff-assignments/${id}`),
  audits: (params: Record<string, any> = {}) => get<PageResult<InventoryAuditView>>('/admin/audits', params),
  venues: () => get<VenueView[]>('/admin/venues'),
  createVenue: (data: any) => post<VenueView>('/admin/venues', data),
  updateVenue: (id: number, data: any) => put<VenueView>(`/admin/venues/${id}`, data)
}

// ------------------------------------------------------------------ AI 智能体
export interface SseHandlers {
  onToken?: (content: string) => void
  onMessage?: (msg: { conversationId: number; messageId: number; content: string; toolsUsed: string[]; pendingActionId: number | null }) => void
  onPendingAction?: (action: PendingActionView) => void
  onError?: (err: { code: number; message: string; conversationId: number | null }) => void
  onDone?: (done: { conversationId: number | null; success: boolean }) => void
}

export async function streamChat(
  payload: { conversationId?: number | null; message: string },
  handlers: SseHandlers,
  signal?: AbortSignal
): Promise<void> {
  const token = getToken()
  let res: Response
  try {
    res = await fetch('/api/agent/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: JSON.stringify(payload),
      signal
    })
  } catch (e: any) {
    if (e?.name === 'AbortError') return
    throw new BizError(-1, '无法连接 AI 服务，请确认后端已启动')
  }
  if (res.status === 401) {
    window.dispatchEvent(new CustomEvent('campus:unauthorized'))
    throw new BizError(401, '登录已过期，请重新登录')
  }
  if (!res.ok || !res.body) {
    let msg = `AI 服务请求失败（HTTP ${res.status}）`
    try {
      const body = await res.json()
      if (body?.message) msg = body.message
    } catch { /* ignore */ }
    throw new BizError(res.status, msg)
  }
  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  const dispatch = (block: string): boolean => {
    let event = 'message'
    const dataLines: string[] = []
    for (const rawLine of block.split(/\r?\n/)) {
      if (rawLine.startsWith('event:')) event = rawLine.slice(6).trim()
      else if (rawLine.startsWith('data:')) dataLines.push(rawLine.slice(5).trimStart())
    }
    if (!dataLines.length) return false
    const raw = dataLines.join('\n')
    let data: any
    try { data = JSON.parse(raw) } catch { data = raw }
    if (event === 'token') handlers.onToken?.(data?.content ?? '')
    else if (event === 'message') handlers.onMessage?.(data)
    else if (event === 'pendingAction') handlers.onPendingAction?.(data)
    else if (event === 'error') handlers.onError?.(data)
    else if (event === 'done') {
      handlers.onDone?.(data)
      return true
    }
    return false
  }
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    let idx: number
    while ((idx = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const match = /\r?\n\r?\n/.exec(buffer.slice(idx))!
      const block = buffer.slice(0, idx)
      buffer = buffer.slice(idx + match[0].length)
      // 收到 done 后主动取消底层流，不依赖服务端关闭连接（避免连接未正常 EOF 时一直挂起）
      if (block.trim() && dispatch(block)) {
        await reader.cancel().catch(() => {})
        return
      }
    }
  }
  buffer += decoder.decode()
  if (buffer.trim()) dispatch(buffer)
}

export const agentApi = {
  streamChat,
  conversations: () => get<ConversationView[]>('/agent/conversations'),
  messages: (id: number) => get<MessageView[]>(`/agent/conversations/${id}/messages`),
  deleteConversation: (id: number) => del<void>(`/agent/conversations/${id}`),
  pendingActions: () => get<PendingActionView[]>('/agent/pending-actions'),
  pendingAction: (id: number) => get<PendingActionView>(`/agent/pending-actions/${id}`),
  confirm: (id: number) => post<ConfirmResult>(`/agent/confirmations/${id}/confirm`),
  cancelConfirmation: (id: number) => post<OperationResult>(`/agent/confirmations/${id}/cancel`),
  toolLogs: (params: Record<string, any> = {}) => get<PageResult<ToolLogView>>('/agent/tool-logs', params)
}
