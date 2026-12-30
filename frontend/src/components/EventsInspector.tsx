import { useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import type {
  DeliveryAttemptResponse,
  EventResponse,
  HooklineApiClient,
} from '../api/client'
import { StatusBadge } from './StatusBadge'

interface EventsInspectorProps {
  client: HooklineApiClient
  apiKey: string
  events: EventResponse[]
  selectedEventId: string | null
  loading: boolean
  onSelectEvent: (eventId: string) => void
  onRefresh: () => void
}

interface AttemptsState {
  eventId: string
  nonce: number
  data: DeliveryAttemptResponse[]
  error: string | null
}

function formatTimestamp(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  return date.toLocaleString(undefined, {
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  })
}

export function EventsInspector({
  client,
  apiKey,
  events,
  selectedEventId,
  loading,
  onSelectEvent,
  onRefresh,
}: EventsInspectorProps) {
  const [attemptsState, setAttemptsState] = useState<AttemptsState | null>(null)
  const [replaying, setReplaying] = useState(false)
  const [replayNotice, setReplayNotice] = useState<string | null>(null)
  const [attemptsReloadNonce, setAttemptsReloadNonce] = useState(0)

  const selectedEvent =
    events.find((e) => e.id === selectedEventId) ?? events[0] ?? null
  const activeEventId = selectedEvent?.id ?? null

  useEffect(() => {
    if (!apiKey || !activeEventId) {
      return
    }

    let cancelled = false

    client
      .listEventAttempts(apiKey, activeEventId)
      .then((data) => {
        if (!cancelled) {
          setAttemptsState({
            eventId: activeEventId,
            nonce: attemptsReloadNonce,
            data,
            error: null,
          })
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setAttemptsState({
            eventId: activeEventId,
            nonce: attemptsReloadNonce,
            data: [],
            error:
              err instanceof ApiError
                ? err.message
                : 'Failed to load delivery attempts.',
          })
        }
      })

    return () => {
      cancelled = true
    }
  }, [client, apiKey, activeEventId, attemptsReloadNonce])

  const isCurrentAttempts =
    attemptsState !== null && attemptsState.eventId === activeEventId
  const attempts = isCurrentAttempts ? attemptsState.data : []
  const attemptsError = isCurrentAttempts ? attemptsState.error : null
  const attemptsLoading = Boolean(
    apiKey &&
      activeEventId &&
      (!isCurrentAttempts || attemptsState.nonce !== attemptsReloadNonce),
  )

  async function handleReplay() {
    if (!selectedEvent) return
    setReplaying(true)
    setReplayNotice(null)
    try {
      const updated = await client.replayEvent(apiKey, selectedEvent.id)
      setReplayNotice(`Replay queued (${updated.status}).`)
      onRefresh()
      setAttemptsReloadNonce((n) => n + 1)
    } catch (err) {
      setReplayNotice(
        err instanceof ApiError ? err.message : 'Replay request failed.',
      )
    } finally {
      setReplaying(false)
    }
  }

  const canReplay =
    selectedEvent !== null &&
    (selectedEvent.status === 'DLQ' || selectedEvent.status === 'FAILED')

  return (
    <section className="rounded border border-zinc-200 bg-white">
      <div className="flex items-center justify-between border-b border-zinc-200 px-4 py-3">
        <div className="flex items-center gap-3">
          <h2 className="text-xs font-semibold uppercase tracking-wider text-zinc-700">
            Events &amp; Delivery Logs
          </h2>
          <span className="font-mono text-xs text-zinc-500">
            {events.length} total
          </span>
        </div>

        <button
          type="button"
          onClick={() => {
            onRefresh()
            setAttemptsReloadNonce((n) => n + 1)
          }}
          disabled={loading}
          className="rounded border border-zinc-300 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
        >
          {loading ? 'Refreshing...' : 'Refresh'}
        </button>
      </div>

      <div className="grid divide-y divide-zinc-200 lg:grid-cols-12 lg:divide-x lg:divide-y-0">
        <div className="overflow-x-auto lg:col-span-7">
          {events.length === 0 ? (
            <p className="px-4 py-8 text-xs text-zinc-500">
              No events ingested for this tenant yet.
            </p>
          ) : (
            <table className="w-full border-collapse text-left text-xs">
              <thead>
                <tr className="border-b border-zinc-200 bg-zinc-50 text-[11px] font-medium uppercase tracking-wider text-zinc-500">
                  <th className="px-4 py-2">Status</th>
                  <th className="px-4 py-2">Event Type</th>
                  <th className="px-4 py-2">Event ID</th>
                  <th className="px-4 py-2">Idempotency Key</th>
                  <th className="px-4 py-2">Created</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-200">
                {events.map((event) => {
                  const isSelected = event.id === activeEventId
                  return (
                    <tr
                      key={event.id}
                      onClick={() => {
                        setReplayNotice(null)
                        onSelectEvent(event.id)
                      }}
                      className={`cursor-pointer transition-colors ${
                        isSelected ? 'bg-zinc-100' : 'hover:bg-zinc-50'
                      }`}
                    >
                      <td className="whitespace-nowrap px-4 py-2.5">
                        <StatusBadge status={event.status} />
                      </td>
                      <td className="whitespace-nowrap px-4 py-2.5 font-mono text-zinc-900">
                        {event.eventType}
                      </td>
                      <td className="whitespace-nowrap px-4 py-2.5 font-mono text-zinc-600">
                        {event.id.slice(0, 8)}
                      </td>
                      <td className="max-w-[160px] truncate px-4 py-2.5 font-mono text-zinc-600">
                        {event.idempotencyKey}
                      </td>
                      <td className="whitespace-nowrap px-4 py-2.5 font-mono text-[11px] text-zinc-500">
                        {formatTimestamp(event.createdAt)}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </div>

        <div className="p-4 lg:col-span-5">
          {!selectedEvent ? (
            <p className="text-xs text-zinc-500">
              Select an event to inspect its payload and delivery attempts.
            </p>
          ) : (
            <div className="space-y-4">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <StatusBadge status={selectedEvent.status} />
                    <span className="font-mono text-xs font-medium text-zinc-900">
                      {selectedEvent.eventType}
                    </span>
                  </div>
                  <p className="font-mono text-[11px] text-zinc-500">
                    {selectedEvent.id}
                  </p>
                </div>

                {canReplay && (
                  <button
                    type="button"
                    onClick={handleReplay}
                    disabled={replaying}
                    className="rounded border border-zinc-900 bg-zinc-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-zinc-800 disabled:opacity-50"
                  >
                    {replaying ? 'Replaying...' : 'Replay'}
                  </button>
                )}
              </div>

              {replayNotice && (
                <p className="rounded border border-zinc-300 bg-zinc-50 px-2.5 py-1.5 font-mono text-xs text-zinc-800">
                  {replayNotice}
                </p>
              )}

              <div className="space-y-1">
                <h3 className="text-[11px] font-semibold uppercase tracking-wider text-zinc-500">
                  Payload
                </h3>
                <pre className="max-h-48 overflow-auto rounded border border-zinc-200 bg-zinc-50 p-2.5 font-mono text-xs text-zinc-800">
                  {JSON.stringify(selectedEvent.payload, null, 2)}
                </pre>
              </div>

              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <h3 className="text-[11px] font-semibold uppercase tracking-wider text-zinc-500">
                    Delivery Attempts ({attempts.length})
                  </h3>
                  {attemptsLoading && (
                    <span className="font-mono text-[11px] text-zinc-400">
                      loading...
                    </span>
                  )}
                </div>

                {attemptsError && (
                  <p role="alert" className="text-xs text-red-700">
                    {attemptsError}
                  </p>
                )}

                {!attemptsLoading && attempts.length === 0 ? (
                  <p className="rounded border border-zinc-200 bg-zinc-50 px-3 py-2 text-xs text-zinc-500">
                    No delivery attempts recorded.
                  </p>
                ) : (
                  <div className="space-y-2">
                    {attempts.map((attempt) => (
                      <div
                        key={attempt.id}
                        className="rounded border border-zinc-200 bg-zinc-50/70 p-2.5 text-xs"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <span className="font-mono text-[11px] font-semibold text-zinc-700">
                              #{attempt.attemptNumber}
                            </span>
                            <StatusBadge status={attempt.status} />
                            <span className="font-mono text-[11px] text-zinc-700">
                              {attempt.responseStatus !== null
                                ? `HTTP ${attempt.responseStatus}`
                                : 'NO RESPONSE'}
                            </span>
                          </div>
                          <span className="font-mono text-[11px] text-zinc-500">
                            {attempt.latencyMs !== null
                              ? `${attempt.latencyMs} ms`
                              : '—'}
                          </span>
                        </div>

                        {attempt.errorMessage && (
                          <p className="mt-1.5 font-mono text-[11px] text-red-700">
                            {attempt.errorMessage}
                          </p>
                        )}

                        {attempt.responseBody && (
                          <pre className="mt-1.5 max-h-24 overflow-auto rounded border border-zinc-200 bg-white p-1.5 font-mono text-[11px] text-zinc-700">
                            {attempt.responseBody}
                          </pre>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    </section>
  )
}
