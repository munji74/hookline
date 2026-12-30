import { useState } from 'react'
import { ApiError } from '../api/client'
import type { HooklineApiClient, IngestEventResult } from '../api/client'

interface TriggerEventPanelProps {
  client: HooklineApiClient
  apiKey: string
  onEventIngested: (eventId: string) => void
}

function generateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `evt_${crypto.randomUUID().slice(0, 12)}`
  }
  return `evt_${Date.now().toString(36)}`
}

const DEFAULT_PAYLOAD = JSON.stringify(
  {
    paymentId: 'pay_1042',
    amount: 4999,
    currency: 'USD',
  },
  null,
  2,
)

interface LastResponseState {
  httpStatus: number
  idempotentReplayed: boolean
  rateLimitRemaining: string | null
  retryAfter: string | null
  eventId: string | null
  eventStatus: string | null
  errorMessage: string | null
}

export function TriggerEventPanel({
  client,
  apiKey,
  onEventIngested,
}: TriggerEventPanelProps) {
  const [eventType, setEventType] = useState('payment.succeeded')
  const [idempotencyKey, setIdempotencyKey] = useState(generateIdempotencyKey)
  const [payloadText, setPayloadText] = useState(DEFAULT_PAYLOAD)
  const [submitting, setSubmitting] = useState(false)
  const [validationError, setValidationError] = useState<string | null>(null)
  const [lastResponse, setLastResponse] = useState<LastResponseState | null>(
    null,
  )

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setValidationError(null)

    const trimmedType = eventType.trim()
    const trimmedKey = idempotencyKey.trim()
    if (!trimmedType) {
      setValidationError('Event type is required.')
      return
    }
    if (!trimmedKey) {
      setValidationError('Idempotency-Key is required.')
      return
    }

    let parsedPayload: unknown
    try {
      parsedPayload = JSON.parse(payloadText)
    } catch {
      setValidationError('Payload must be valid JSON.')
      return
    }

    if (
      parsedPayload === null ||
      typeof parsedPayload !== 'object' ||
      Array.isArray(parsedPayload)
    ) {
      setValidationError('Payload must be a JSON object.')
      return
    }

    setSubmitting(true)
    try {
      const result: IngestEventResult = await client.ingestEvent(
        apiKey,
        trimmedKey,
        {
          eventType: trimmedType,
          payload: parsedPayload as Record<string, unknown>,
        },
      )
      setLastResponse({
        httpStatus: result.httpStatus,
        idempotentReplayed: result.idempotentReplayed,
        rateLimitRemaining: result.rateLimitRemaining,
        retryAfter: null,
        eventId: result.event.id,
        eventStatus: result.event.status,
        errorMessage: null,
      })
      onEventIngested(result.event.id)
    } catch (err) {
      if (err instanceof ApiError) {
        setLastResponse({
          httpStatus: err.status,
          idempotentReplayed: false,
          rateLimitRemaining: err.rateLimitRemaining,
          retryAfter: err.retryAfter,
          eventId: null,
          eventStatus: null,
          errorMessage: err.message,
        })
      } else {
        setValidationError('Network error while sending event.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="rounded border border-zinc-200 bg-white">
      <div className="flex items-center justify-between border-b border-zinc-200 px-4 py-3">
        <h2 className="text-xs font-semibold uppercase tracking-wider text-zinc-700">
          Trigger Test Event
        </h2>
        <span className="font-mono text-xs text-zinc-500">
          POST /api/v1/events
        </span>
      </div>

      <form onSubmit={handleSubmit} className="space-y-3 p-4">
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1">
            <label
              htmlFor="event-type-input"
              className="block text-xs font-medium text-zinc-700"
            >
              Event type
            </label>
            <input
              id="event-type-input"
              type="text"
              value={eventType}
              onChange={(e) => setEventType(e.target.value)}
              placeholder="payment.succeeded"
              className="w-full rounded border border-zinc-300 bg-white px-2.5 py-1.5 font-mono text-xs text-zinc-900 focus:border-zinc-500 focus:outline-none"
            />
          </div>

          <div className="space-y-1">
            <label
              htmlFor="idempotency-key-input"
              className="block text-xs font-medium text-zinc-700"
            >
              Idempotency-Key
            </label>
            <div className="flex gap-1.5">
              <input
                id="idempotency-key-input"
                type="text"
                value={idempotencyKey}
                onChange={(e) => setIdempotencyKey(e.target.value)}
                className="min-w-0 flex-1 rounded border border-zinc-300 bg-white px-2.5 py-1.5 font-mono text-xs text-zinc-900 focus:border-zinc-500 focus:outline-none"
              />
              <button
                type="button"
                onClick={() => setIdempotencyKey(generateIdempotencyKey())}
                className="rounded border border-zinc-300 bg-zinc-50 px-2.5 py-1.5 text-xs font-medium text-zinc-700 hover:bg-zinc-100"
              >
                New Key
              </button>
            </div>
          </div>
        </div>

        <div className="space-y-1">
          <label
            htmlFor="event-payload-input"
            className="block text-xs font-medium text-zinc-700"
          >
            JSON payload
          </label>
          <textarea
            id="event-payload-input"
            rows={5}
            value={payloadText}
            onChange={(e) => setPayloadText(e.target.value)}
            spellCheck={false}
            className="w-full rounded border border-zinc-300 bg-zinc-50 p-2.5 font-mono text-xs text-zinc-900 focus:border-zinc-500 focus:bg-white focus:outline-none"
          />
        </div>

        <div className="flex items-center justify-between gap-3">
          <button
            type="submit"
            disabled={submitting}
            className="rounded border border-zinc-900 bg-zinc-900 px-3.5 py-1.5 text-xs font-medium text-white hover:bg-zinc-800 disabled:opacity-50"
          >
            {submitting ? 'Sending...' : 'Send Event'}
          </button>

          {validationError && (
            <p role="alert" className="text-xs text-red-700">
              {validationError}
            </p>
          )}
        </div>

        {lastResponse && (
          <div
            data-testid="ingest-response-banner"
            className={`rounded border p-3 font-mono text-xs ${
              lastResponse.httpStatus === 429 || lastResponse.httpStatus >= 400
                ? 'border-red-300 bg-red-50 text-red-900'
                : lastResponse.idempotentReplayed
                  ? 'border-amber-300 bg-amber-50 text-amber-950'
                  : 'border-emerald-300 bg-emerald-50 text-emerald-950'
            }`}
          >
            <div className="flex flex-wrap items-center gap-2">
              <span className="font-semibold">
                HTTP {lastResponse.httpStatus}
                {lastResponse.httpStatus === 202
                  ? ' Accepted'
                  : lastResponse.httpStatus === 200
                    ? ' OK'
                    : lastResponse.httpStatus === 429
                      ? ' Too Many Requests'
                      : ''}
              </span>

              {lastResponse.idempotentReplayed && (
                <span className="rounded border border-amber-400 bg-white px-1.5 py-0.5 text-[11px]">
                  X-Idempotent-Replayed: true
                </span>
              )}

              {lastResponse.rateLimitRemaining !== null && (
                <span className="text-[11px] opacity-80">
                  remaining: {lastResponse.rateLimitRemaining}
                </span>
              )}

              {lastResponse.retryAfter && (
                <span className="rounded border border-red-400 bg-white px-1.5 py-0.5 text-[11px]">
                  Retry-After: {lastResponse.retryAfter}s
                </span>
              )}
            </div>

            {lastResponse.eventId && (
              <p className="mt-1 text-[11px]">
                event_id={lastResponse.eventId} status={lastResponse.eventStatus}
              </p>
            )}
            {lastResponse.errorMessage && (
              <p className="mt-1 text-[11px]">{lastResponse.errorMessage}</p>
            )}
          </div>
        )}
      </form>
    </section>
  )
}
