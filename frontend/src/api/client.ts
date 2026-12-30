import type {
  CreateEndpointRequest,
  CreateTenantRequest,
  CreateTenantResponse,
  DeliveryAttemptResponse,
  EndpointResponse,
  EventResponse,
  IngestEventRequest,
  IngestEventResult,
  ProblemDetail,
} from './types'

export type * from './types'

export const DEFAULT_API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL?.replace(/\/$/, '') || 'http://localhost:8080'

export class ApiError extends Error {
  readonly status: number
  readonly retryAfter: string | null
  readonly rateLimitRemaining: string | null
  readonly problem: ProblemDetail | null

  constructor(
    status: number,
    message: string,
    options?: {
      retryAfter?: string | null
      rateLimitRemaining?: string | null
      problem?: ProblemDetail | null
    },
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.retryAfter = options?.retryAfter ?? null
    this.rateLimitRemaining = options?.rateLimitRemaining ?? null
    this.problem = options?.problem ?? null
  }
}

async function parseErrorResponse(response: Response): Promise<ApiError> {
  let problem: ProblemDetail | null = null
  try {
    problem = (await response.json()) as ProblemDetail
  } catch {
    // Non-JSON error response body
  }

  const message =
    problem?.detail ||
    problem?.title ||
    `Request failed with status ${response.status}`

  return new ApiError(response.status, message, {
    retryAfter: response.headers.get('Retry-After'),
    rateLimitRemaining: response.headers.get('X-RateLimit-Remaining'),
    problem,
  })
}

export function createApiClient(baseUrl = DEFAULT_API_BASE_URL) {
  const root = baseUrl.replace(/\/$/, '')

  return {
    baseUrl: root,

    async createTenant(req: CreateTenantRequest): Promise<CreateTenantResponse> {
      const response = await fetch(`${root}/api/v1/tenants`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(req),
      })
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as CreateTenantResponse
    },

    async listEndpoints(apiKey: string): Promise<EndpointResponse[]> {
      const response = await fetch(`${root}/api/v1/endpoints`, {
        headers: { 'X-API-Key': apiKey },
      })
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as EndpointResponse[]
    },

    async createEndpoint(
      apiKey: string,
      req: CreateEndpointRequest,
    ): Promise<EndpointResponse> {
      const response = await fetch(`${root}/api/v1/endpoints`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-API-Key': apiKey,
        },
        body: JSON.stringify(req),
      })
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as EndpointResponse
    },

    async ingestEvent(
      apiKey: string,
      idempotencyKey: string,
      req: IngestEventRequest,
    ): Promise<IngestEventResult> {
      const response = await fetch(`${root}/api/v1/events`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-API-Key': apiKey,
          'Idempotency-Key': idempotencyKey,
        },
        body: JSON.stringify(req),
      })
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      const event = (await response.json()) as EventResponse
      return {
        httpStatus: response.status,
        event,
        idempotentReplayed:
          response.headers.get('X-Idempotent-Replayed') === 'true',
        rateLimitRemaining: response.headers.get('X-RateLimit-Remaining'),
        rateLimitLimit: response.headers.get('X-RateLimit-Limit'),
      }
    },

    async listEvents(apiKey: string): Promise<EventResponse[]> {
      const response = await fetch(`${root}/api/v1/events`, {
        headers: { 'X-API-Key': apiKey },
      })
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as EventResponse[]
    },

    async listEventAttempts(
      apiKey: string,
      eventId: string,
    ): Promise<DeliveryAttemptResponse[]> {
      const response = await fetch(
        `${root}/api/v1/events/${encodeURIComponent(eventId)}/attempts`,
        {
          headers: { 'X-API-Key': apiKey },
        },
      )
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as DeliveryAttemptResponse[]
    },

    async replayEvent(apiKey: string, eventId: string): Promise<EventResponse> {
      const response = await fetch(
        `${root}/api/v1/events/${encodeURIComponent(eventId)}/replay`,
        {
          method: 'POST',
          headers: { 'X-API-Key': apiKey },
        },
      )
      if (!response.ok) {
        throw await parseErrorResponse(response)
      }
      return (await response.json()) as EventResponse
    },
  }
}

export type HooklineApiClient = ReturnType<typeof createApiClient>

export const apiClient = createApiClient()
