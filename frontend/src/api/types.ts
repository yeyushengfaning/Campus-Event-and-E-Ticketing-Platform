export type Role = 'PARTICIPANT' | 'ORGANIZER' | 'VERIFIER' | 'ADMIN'

export interface UserView {
  id: number
  username: string
  role: Role
  status: 'ACTIVE' | 'DISABLED'
  nickname?: string
  studentNo?: string
  phone?: string
  email?: string
  avatarUrl?: string
  orgName?: string
  createdAt?: string
}

export interface AuthResponse {
  token: string
  user: UserView
}

export interface PageResult<T> {
  records: T[]
  total: number
  current: number
  size: number
}

export interface EventListItem {
  id: number
  title: string
  category: string
  tags?: string
  location?: string
  organizerId?: number
  organizerName?: string
  organizerOrgName?: string
  coverUrl?: string
  description?: string
  status: string
  rejectReason?: string
  earliestStart?: string
  latestEnd?: string
  minPrice?: number
  totalQuota: number
  remainingQuota: number
  sessionCount: number
  createdAt?: string
}

export interface TicketTypeView {
  id: number
  sessionId: number
  name: string
  kind: 'FREE' | 'PAID'
  price: number
  totalQuota: number
  remainingQuota: number
  maxPerUser: number
  status: string
}

export interface SessionView {
  id: number
  eventId: number
  venueId: number
  venueName?: string
  venueLocation?: string
  venueCapacity?: number
  startTime: string
  endTime: string
  registrationDeadline: string
  status: string
  ticketTypes: TicketTypeView[]
}

export interface EventDetailView {
  id: number
  title: string
  category: string
  tags?: string
  location?: string
  organizerId?: number
  organizerName?: string
  organizerOrgName?: string
  organizerContact?: string
  coverUrl?: string
  description?: string
  notice?: string
  status: string
  rejectReason?: string
  createdAt?: string
  updatedAt?: string
  sessions: SessionView[]
}

export interface VenueView {
  id: number
  name: string
  location?: string
  capacity: number
  status: string
}

export interface RegisterResult {
  registrationId: number
  registrationNo: string
  status: string
  ticketNo?: string
  orderNo?: string
  orderStatus?: string
  orderAmount?: number
  orderExpireAt?: string
  qrContent?: string
  qrImageBase64?: string
  message?: string
}

export interface PayResult {
  orderNo: string
  status: string
  paymentNo: string
  ticketNo?: string
  qrContent?: string
  qrImageBase64?: string
  message?: string
}

export interface RefundResult {
  refundNo: string
  orderNo: string
  amount: number
  status: string
  message?: string
}

export interface OperationResult {
  status: string
  message?: string
}

export interface WaitlistResult {
  waitlistId: number
  registrationId?: number
  ticketTypeId: number
  position: number
  status: string
  message?: string
}

export interface RegistrationView {
  id: number
  registrationNo: string
  eventId: number
  eventTitle?: string
  eventCategory?: string
  eventCoverUrl?: string
  sessionId: number
  venueName?: string
  venueLocation?: string
  startTime?: string
  endTime?: string
  ticketTypeId: number
  ticketTypeName?: string
  kind?: 'FREE' | 'PAID'
  price?: number
  status: string
  orderNo?: string
  orderStatus?: string
  orderAmount?: number
  orderExpireAt?: string
  ticketId?: number
  ticketNo?: string
  ticketStatus?: string
  checkedInAt?: string
  qrContent?: string
  qrImageBase64?: string
  waitlistId?: number | null
  cancellable: boolean
  refundable: boolean
  createdAt?: string
}

export interface NotificationView {
  id: number
  type: string
  title: string
  content: string
  bizId?: number
  read: boolean
  readAt?: string
  createdAt?: string
}

export interface VerifierSessionView {
  assignmentId: number
  sessionId: number
  eventId: number
  eventTitle?: string
  eventCategory?: string
  venueId?: number
  venueName?: string
  venueLocation?: string
  startTime?: string
  endTime?: string
  confirmedCount: number
  checkedInCount: number
}

export interface CheckinResult {
  result: string
  message?: string
  ticketNo?: string
  ticketId?: number
  eventId?: number
  eventTitle?: string
  sessionId?: number
  venueId?: number
  venueName?: string
  sessionStartTime?: string
  ticketTypeName?: string
  participantName?: string
  orderId?: number
  paidAmount?: number
  checkedInAt?: string
  firstCheckedInAt?: string
}

export interface OrganizerRegistrationView {
  id: number
  registrationNo: string
  eventId: number
  sessionId: number
  sessionStartTime?: string
  sessionEndTime?: string
  venueName?: string
  ticketTypeId: number
  ticketTypeName?: string
  userId: number
  nickname?: string
  studentNoMasked?: string
  phoneMasked?: string
  status: string
  ticketNo?: string
  ticketStatus?: string
  checkedInAt?: string
  orderNo?: string
  orderStatus?: string
  orderAmount?: number
  createdAt?: string
}

export interface SessionStatsView {
  sessionId: number
  venueId?: number
  venueName?: string
  startTime?: string
  endTime?: string
  confirmedCount: number
  checkedInCount: number
}

export interface TicketTypeStatView {
  ticketTypeId: number
  ticketTypeName?: string
  kind?: string
  confirmedCount: number
  totalQuota: number
  remainingQuota: number
}

export interface EventStatsView {
  eventId: number
  title?: string
  status?: string
  confirmedCount: number
  checkedInCount: number
  attendanceRate: number
  waitlistCount: number
  totalQuota: number
  remainingQuota: number
  sessions: SessionStatsView[]
  ticketTypes: TicketTypeStatView[]
}

export interface StaffAssignmentView {
  id: number
  verifierId: number
  verifierName?: string
  sessionId: number
  eventId?: number
  eventTitle?: string
  startTime?: string
  endTime?: string
  venueName?: string
}

export interface InventoryAuditView {
  id: number
  ticketTypeId: number
  ticketTypeName?: string
  sessionId?: number
  eventTitle?: string
  oldTotalQuota?: number
  newTotalQuota?: number
  reason?: string
  operatorId?: number
  operatorName?: string
  createdAt?: string
}

export interface AdminOverviewView {
  userCount: number
  participantCount: number
  organizerCount: number
  verifierCount: number
  eventCount: number
  publishedEventCount: number
  pendingReviewCount: number
  registrationCount: number
  checkedInCount: number
}

export interface ConversationView {
  id: number
  title: string
  createdAt?: string
  updatedAt?: string
}

export interface MessageView {
  id: number
  role: 'user' | 'assistant'
  content: string
  createdAt?: string
}

export interface PendingActionView {
  id: number
  conversationId?: number
  eventId: number
  eventTitle?: string
  sessionId: number
  venueName?: string
  startTime?: string
  endTime?: string
  ticketTypeId: number
  ticketTypeName?: string
  kind?: 'FREE' | 'PAID'
  price?: number
  remainingQuota?: number
  summary?: string
  status: string
  expiresAt?: string
}

export interface ToolLogView {
  id: number
  conversationId?: number
  toolName: string
  argumentsSummary?: string
  resultSummary?: string
  success: boolean
  durationMs: number
  createdAt?: string
}

export interface ConfirmResult {
  pendingActionId: number
  status: string
  registrationId: number
  registrationNo?: string
  registrationStatus?: string
  ticketNo?: string
  orderNo?: string
  orderStatus?: string
  orderAmount?: number
  orderExpireAt?: string
  qrContent?: string
  qrImageBase64?: string
  message?: string
}
