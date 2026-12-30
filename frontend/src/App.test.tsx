import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import type { HooklineApiClient } from './api/client'
import type {
  DeliveryAttemptResponse,
  EndpointResponse,
  EventResponse,
} from './api/types'

function createMockClient(
  overrides?: Partial<HooklineApiClient>,
): HooklineApiClient {
  return {
    baseUrl: 'http://localhost:8080',
    createTenant: vi.fn().mockResolvedValue({
      id: 'tenant-1',
      name: 'Acme Payments',
      apiKey: 'hl_live_testkey123',
      signingSecret: 'whsec_testsecret456',
      rateLimitPerMinute: 60,
      active: true,
      createdAt: '2026-12-30T10:00:00Z',
    }),
    listEndpoints: vi.fn().mockResolvedValue([] satisfies EndpointResponse[]),
    createEndpoint: vi.fn().mockResolvedValue({
      id: 'ep-1',
      url: 'https://hooks.acme.example/payments',
      eventTypes: ['payment.succeeded'],
      active: true,
      createdAt: '2026-12-30T10:00:00Z',
      updatedAt: '2026-12-30T10:00:00Z',
    }),
    ingestEvent: vi.fn().mockResolvedValue({
      httpStatus: 202,
      event: {
        id: 'evt-100',
        idempotencyKey: 'idem-100',
        eventType: 'payment.succeeded',
        payload: { amount: 4999 },
        status: 'QUEUED',
        createdAt: '2026-12-30T10:01:00Z',
      },
      idempotentReplayed: false,
      rateLimitRemaining: '59',
      rateLimitLimit: '60',
    }),
    listEvents: vi.fn().mockResolvedValue([] satisfies EventResponse[]),
    listEventAttempts: vi
      .fn()
      .mockResolvedValue([] satisfies DeliveryAttemptResponse[]),
    replayEvent: vi.fn().mockResolvedValue({
      id: 'evt-dlq',
      idempotencyKey: 'idem-dlq',
      eventType: 'payment.failed',
      payload: { reason: 'timeout' },
      status: 'QUEUED',
      createdAt: '2026-12-30T10:02:00Z',
    }),
    ...overrides,
  }
}

describe('Hookline Dashboard', () => {
  beforeEach(() => {
    sessionStorage.clear()
  })

  it('creates a tenant, displays one-time credentials, and triggers a test event', async () => {
    const user = userEvent.setup()
    const client = createMockClient()

    render(<App client={client} />)

    expect(screen.getByText(/no active tenant session/i)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'New Tenant' }))
    await user.type(screen.getByLabelText(/tenant name/i), 'Acme Payments')
    await user.click(screen.getByRole('button', { name: 'Create Tenant' }))

    expect(await screen.findByText('hl_live_testkey123')).toBeInTheDocument()
    expect(screen.getByText('whsec_testsecret456')).toBeInTheDocument()

    // Dashboard panels should now be visible
    expect(screen.getByText('Webhook Endpoints')).toBeInTheDocument()
    expect(screen.getByText('Trigger Test Event')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Send Event' }))

    const banner = await screen.findByTestId('ingest-response-banner')
    expect(banner).toHaveTextContent('HTTP 202 Accepted')
    expect(client.ingestEvent).toHaveBeenCalledTimes(1)
  })

  it('displays delivery attempts and replays a DLQ event', async () => {
    const user = userEvent.setup()
    sessionStorage.setItem('hookline.apiKey', 'hl_live_existing')

    const dlqEvent: EventResponse = {
      id: 'evt-dlq-1234',
      idempotencyKey: 'idem-dlq',
      eventType: 'payment.failed',
      payload: { reason: 'downstream_500' },
      status: 'DLQ',
      createdAt: '2026-12-30T10:02:00Z',
    }

    const attempts: DeliveryAttemptResponse[] = [
      {
        id: 'att-1',
        eventId: dlqEvent.id,
        endpointId: 'ep-1',
        attemptNumber: 1,
        responseStatus: 500,
        responseBody: '{"error":"boom"}',
        latencyMs: 84,
        errorMessage: 'Endpoint returned HTTP 500',
        status: 'FAILED',
        createdAt: '2026-12-30T10:02:01Z',
      },
    ]

    const client = createMockClient({
      listEvents: vi.fn().mockResolvedValue([dlqEvent]),
      listEventAttempts: vi.fn().mockResolvedValue(attempts),
    })

    render(<App client={client} />)

    expect(await screen.findByText('Endpoint returned HTTP 500')).toBeInTheDocument()
    expect(screen.getByText('84 ms')).toBeInTheDocument()

    const replayBtn = screen.getByRole('button', { name: 'Replay' })
    await user.click(replayBtn)

    await waitFor(() => {
      expect(client.replayEvent).toHaveBeenCalledWith(
        'hl_live_existing',
        dlqEvent.id,
      )
    })
  })
})
