export type TagType = 'primary' | 'success' | 'warning' | 'danger' | 'info'

export interface StatusMeta {
  label: string
  type: TagType
}

export const EVENT_STATUS: Record<string, StatusMeta> = {
  PENDING_REVIEW: { label: '待审核', type: 'warning' },
  PUBLISHED: { label: '已发布', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  OFFLINE: { label: '已下架', type: 'info' },
  FINISHED: { label: '已结束', type: 'info' }
}

export const REG_STATUS: Record<string, StatusMeta> = {
  PENDING_PAYMENT: { label: '待支付', type: 'warning' },
  CONFIRMED: { label: '已报名', type: 'success' },
  CANCELLED: { label: '已取消', type: 'info' },
  WAITLISTED: { label: '候补中', type: 'primary' },
  EXPIRED: { label: '已过期', type: 'info' },
  REFUNDED: { label: '已退票', type: 'info' }
}

export const ORDER_STATUS: Record<string, StatusMeta> = {
  PENDING_PAYMENT: { label: '待支付', type: 'warning' },
  PAID: { label: '已支付', type: 'success' },
  CANCELLED: { label: '已取消', type: 'info' },
  REFUNDED: { label: '已退款', type: 'info' }
}

export const TICKET_STATUS: Record<string, StatusMeta> = {
  VALID: { label: '有效', type: 'success' },
  USED: { label: '已核验', type: 'primary' },
  VOID: { label: '已作废', type: 'info' }
}

export const ROLE_LABEL: Record<string, string> = {
  PARTICIPANT: '参与者',
  ORGANIZER: '活动组织者',
  VERIFIER: '现场核验员',
  ADMIN: '运营管理员'
}

export const ROLE_HOME: Record<string, string> = {
  PARTICIPANT: '/',
  ORGANIZER: '/organizer',
  VERIFIER: '/verifier',
  ADMIN: '/admin'
}

export const NOTIFY_TYPE: Record<string, { label: string; icon: string; color: string }> = {
  REGISTRATION_SUCCESS: { label: '报名成功', icon: '🎫', color: '#059669' },
  REGISTRATION_CANCELLED: { label: '报名取消', icon: '↩️', color: '#6b7280' },
  WAITLIST_JOINED: { label: '候补登记', icon: '⏳', color: '#2563eb' },
  WAITLIST_AVAILABLE: { label: '候补名额释放', icon: '🔔', color: '#d97706' },
  PAYMENT_SUCCESS: { label: '支付成功', icon: '💳', color: '#059669' },
  REFUND_SUCCESS: { label: '退票成功', icon: '💰', color: '#059669' },
  EVENT_CHANGED: { label: '活动变更', icon: '📣', color: '#7c3aed' },
  EVENT_REMINDER: { label: '开场提醒', icon: '⏰', color: '#dc2626' }
}

export function fmtTime(v?: string | null): string {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(0, 16) : s
}

export function fmtTimeSec(v?: string | null): string {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 19 ? s.slice(0, 19) : s
}

export function fmtDate(v?: string | null): string {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 10)
}

export function fmtRange(start?: string | null, end?: string | null): string {
  if (!start && !end) return '时间待定'
  const s = fmtTime(start)
  if (!end) return s
  const e = fmtTime(end)
  const sameDay = s.slice(0, 10) === e.slice(0, 10)
  return sameDay ? `${s} ~ ${e.slice(11)}` : `${s} ~ ${e}`
}

export function money(v?: number | string | null): string {
  if (v === null || v === undefined || v === '') return '—'
  const n = Number(v)
  if (Number.isNaN(n)) return '—'
  return n === 0 ? '免费' : `¥${n.toFixed(2)}`
}

export function pct(v?: number | null): string {
  if (v === null || v === undefined) return '—'
  return `${Number(v).toFixed(1)}%`
}

export function tagsOf(tags?: string | null): string[] {
  if (!tags) return []
  return tags.split(/[,，]/).map((t) => t.trim()).filter(Boolean)
}

export function uid(prefix = 'k'): string {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

export function initials(name?: string | null): string {
  if (!name) return 'U'
  return name.trim().slice(0, 1).toUpperCase()
}

export function categoryEmoji(cat?: string | null): string {
  const map: Record<string, string> = {
    讲座: '🎤', 演出: '🎵', 竞赛: '🏆', 社团: '🎪', 体育: '🏀', 志愿: '🤝', 培训: '📚', 展览: '🖼️'
  }
  return (cat && map[cat]) || '🎓'
}

export function categoryColor(cat?: string | null): string {
  const map: Record<string, string> = {
    讲座: 'linear-gradient(135deg,#4f46e5,#7c3aed)',
    演出: 'linear-gradient(135deg,#db2777,#f97316)',
    竞赛: 'linear-gradient(135deg,#0d9488,#2563eb)',
    社团: 'linear-gradient(135deg,#d97706,#eab308)',
    体育: 'linear-gradient(135deg,#0284c7,#06b6d4)'
  }
  return (cat && map[cat]) || 'linear-gradient(135deg,#475569,#64748b)'
}
