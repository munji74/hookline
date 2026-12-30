export type EventStatus = 'RECEIVED' | 'QUEUED' | 'DELIVERED' | 'FAILED' | 'DLQ'

export type DeliveryAttemptStatus = 'SUCCESS' | 'RETRYING' | 'FAILED'

export interface CreateTenantRequest {
  name: string
  rateLimitPerMinute?: number
}

export interface CreateTenantResponse {
  id: string
  name: string
  apiKey: string
  signingSecret: string
  rateLimitPerMinute: number
  active: boolean
  createdAt: string
}

export interface CreateEndpointRequest {
  url: string
  eventTypes: string[]
}

export interface EndpointResponse {
  id: string
  url: string
  eventTypes: string[]
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface IngestEventRequest {
  eventType: string
  payload: Record<string, unknown>
}

export interface EventResponse {
  id: string
  idempotencyKey: string
  eventType: string
  payload: Record<string, unknown>
  status: EventStatus
  createdAt: string
}

export interface DeliveryAttemptResponse {
  id: string
  eventId: string
  endpointId: string
  attemptNumber: number
  responseStatus: number | null
  responseBody: string | null
  latencyMs: number | null
  errorMessage: string | null
  status: DeliveryAttemptStatus
  createdAt: string
}

export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
  retryAfterSeconds?: number
}

export interface IngestEventResult {
  httpStatus: number
  event: EventResponse
  idempotentReplayed: boolean
  rateLimitRemaining: string | null
  rateLimitLimit: string | null
}
