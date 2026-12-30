import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, createApiClient } from './client'

describe('Hookline API client', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('sends POST /api/v1/tenants and returns created credentials', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          id: 't-1',
          name: 'Acme',
          apiKey: 'hl_live_abc',
          signingSecret: 'whsec_xyz',
          rateLimitPerMinute: 60,
          active: true,
          createdAt: '2026-12-30T10:00:00Z',
        }),
        { status: 201, headers: { 'Content-Type': 'application/json' } },
      ),
    )

    const client = createApiClient('http://localhost:8080')
    const created = await client.createTenant({
      name: 'Acme',
      rateLimitPerMinute: 60,
    })

    expect(fetchMock).toHaveBeenCalledWith(
      'http://localhost:8080/api/v1/tenants',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(created.apiKey).toBe('hl_live_abc')
    expect(created.signingSecret).toBe('whsec_xyz')
  })

  it('parses X-Idempotent-Replayed and rate limit headers on event ingestion', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          id: 'evt-1',
          idempotencyKey: 'idem-1',
          eventType: 'payment.succeeded',
          payload: { amount: 100 },
          status: 'QUEUED',
          createdAt: '2026-12-30T10:00:00Z',
        }),
        {
          status: 200,
          headers: {
            'Content-Type': 'application/json',
            'X-Idempotent-Replayed': 'true',
            'X-RateLimit-Remaining': '59',
            'X-RateLimit-Limit': '60',
          },
        },
      ),
    )

    const client = createApiClient('http://localhost:8080')
    const result = await client.ingestEvent('hl_live_abc', 'idem-1', {
      eventType: 'payment.succeeded',
      payload: { amount: 100 },
    })

    expect(result.httpStatus).toBe(200)
    expect(result.idempotentReplayed).toBe(true)
    expect(result.rateLimitRemaining).toBe('59')
    expect(result.event.id).toBe('evt-1')
  })

  it('throws ApiError with Retry-After and X-RateLimit-Remaining on 429', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          title: 'Too Many Requests',
          status: 429,
          detail: 'Rate limit exceeded. Retry after 42 seconds.',
          retryAfterSeconds: 42,
        }),
        {
          status: 429,
          headers: {
            'Content-Type': 'application/problem+json',
            'Retry-After': '42',
            'X-RateLimit-Remaining': '0',
          },
        },
      ),
    )

    const client = createApiClient('http://localhost:8080')

    await expect(
      client.ingestEvent('hl_live_abc', 'idem-2', {
        eventType: 'payment.succeeded',
        payload: {},
      }),
    ).rejects.toMatchObject({
      name: 'ApiError',
      status: 429,
      retryAfter: '42',
      rateLimitRemaining: '0',
    } satisfies Partial<ApiError>)
  })
})
