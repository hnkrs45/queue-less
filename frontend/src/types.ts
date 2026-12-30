export type StaffRole = 'ADMIN' | 'OPERATOR'
export type QueueStatus = 'OPEN' | 'PAUSED' | 'CLOSED' | 'FINALIZED'
export type TicketStatus =
  | 'WAITING'
  | 'CALLED'
  | 'IN_SERVICE'
  | 'COMPLETED'
  | 'MISSED'
  | 'CANCELLED'

export interface StaffAssignment {
  id: string
  userId: string
  organizationId: string
  departmentId: string | null
  role: StaffRole
}

export interface UserProfile {
  id: string
  email: string
  displayName: string
  assignments: StaffAssignment[]
}

export interface AuthResponse {
  token: string
  expiresAt: string
  user: UserProfile
}

export interface Department {
  id: string
  organizationId: string
  name: string
}

export interface ServiceSummary {
  id: string
  departmentId: string
  departmentName: string
  name: string
  prefix: string
  openingTime: string
  closingTime: string
  dailyCapacity: number
  graceSeconds: number
  defaultServiceMinutes: number
}

export interface QueueSnapshot {
  id: string
  serviceId: string
  localDate: string
  status: QueueStatus
  pauseReason: string | null
  nextNumber: number
  issuedCount: number
  dailyCapacity: number
  revision: number
  openingTime: string
  closingTime: string
  graceSeconds: number
  defaultServiceMinutes: number
  waitingCount: number
  calledCount: number
  inServiceCount: number
  openedAt: string
  finalizedAt: string | null
}

export interface ServicePublicResponse extends ServiceSummary {
  withinOperatingHours: boolean
  currentLocalDate: string
  todayQueue: QueueSnapshot | null
  waitingCount: number
  openCounterCount: number
  estimatedWaitLabel: string | null
  estimatedWaitMinutes: number | null
}

export interface TicketResponse {
  id: string
  queueId: string
  serviceId: string
  serviceName: string
  departmentName: string
  localDate: string
  number: number
  code: string
  status: TicketStatus
  enteredAt: string
  counterId: string | null
  counterName: string | null
  calledAt: string | null
  startedAt: string | null
  endedAt: string | null
  missDeadlineAt: string | null
  recallCount: number
  queueRevision: number
  queueStatus: QueueStatus
  peopleAhead: number | null
  estimatedWaitMinutes: number | null
  estimatedWaitLabel: string | null
  feedbackRating: number | null
  feedbackComment: string | null
  serverTime: string
}

export interface BoardCounterEntry {
  counterName: string
  ticketCode: string | null
  ticketStatus: string
}

export interface PublicBoardResponse {
  queueId: string
  serviceName: string
  prefix: string
  status: QueueStatus
  pauseReason: string | null
  revision: number
  waitingCount: number
  counters: BoardCounterEntry[]
  waitingCodes: string[]
  serverTime: string
}

export interface QueueEventView {
  id: string
  queueId: string
  action: string
  actorId: string
  actorDisplayName: string
  occurredAt: string
  reason: string | null
}

export interface DeskCounterView {
  id: string
  serviceId: string
  serviceName: string
  departmentName: string
  name: string
  open: boolean
  currentOperatorId: string | null
  currentOperatorName: string | null
  todayQueueId: string | null
  todayQueueStatus: QueueStatus | null
  todayQueueRevision: number
  waitingCount: number
  activeTicket: TicketResponse | null
  missedTickets: TicketResponse[]
}

export interface UserView {
  id: string
  email: string
  displayName: string
}

export interface ReportResponse {
  serviceId: string
  serviceName: string
  from: string
  to: string
  counterId: string | null
  issuedTickets: number
  completedTickets: number
  finalMissedTickets: number
  cancelledTickets: number
  meanWaitMinutes: number | null
  meanServiceMinutes: number | null
  dayEndAbandonmentRate: number | null
  completedByCounter: Record<string, number>
  joinsByLocalHour: Record<string, number>
}

export interface ProblemError {
  status: number
  code: string
  detail: string
}

export interface AlertSettings {
  emailAvailable: boolean
  email: string
  emailVerified: boolean
  emailEnabled: boolean
  pushAvailable: boolean
  pushPublicKey: string | null
  pushDevices: number
}
