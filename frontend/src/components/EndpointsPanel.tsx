import { useState } from 'react'
import { ApiError } from '../api/client'
import type { EndpointResponse, HooklineApiClient } from '../api/client'

interface EndpointsPanelProps {
  client: HooklineApiClient
  apiKey: string
  endpoints: EndpointResponse[]
  loading: boolean
  onEndpointCreated: () => void
}

export function EndpointsPanel({
  client,
  apiKey,
  endpoints,
  loading,
  onEndpointCreated,
}: EndpointsPanelProps) {
  const [url, setUrl] = useState('')
  const [eventTypesInput, setEventTypesInput] = useState('payment.succeeded')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    const trimmedUrl = url.trim()
    const parsedTypes = eventTypesInput
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)

    if (!trimmedUrl) {
      setError('Endpoint URL is required.')
      return
    }
    if (parsedTypes.length === 0) {
      setError('Provide at least one event type (or *).')
      return
    }

    setSubmitting(true)
    setError(null)
    try {
      await client.createEndpoint(apiKey, {
        url: trimmedUrl,
        eventTypes: parsedTypes,
      })
      setUrl('')
      onEndpointCreated()
    } catch (err) {
      setError(
        err instanceof ApiError ? err.message : 'Failed to register endpoint.',
      )
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="rounded border border-zinc-200 bg-white">
      <div className="flex items-center justify-between border-b border-zinc-200 px-4 py-3">
        <h2 className="text-xs font-semibold uppercase tracking-wider text-zinc-700">
          Webhook Endpoints
        </h2>
        <span className="font-mono text-xs text-zinc-500">
          {endpoints.length} registered
        </span>
      </div>

      <form
        onSubmit={handleSubmit}
        className="space-y-3 border-b border-zinc-200 bg-zinc-50/60 p-4"
      >
        <div className="space-y-1">
          <label
            htmlFor="endpoint-url-input"
            className="block text-xs font-medium text-zinc-700"
          >
            Target URL
          </label>
          <input
            id="endpoint-url-input"
            type="url"
            value={url}
            onChange={(e) => setUrl(e.target.value)}
            placeholder="https://example.com/webhooks"
            className="w-full rounded border border-zinc-300 bg-white px-2.5 py-1.5 font-mono text-xs text-zinc-900 placeholder:text-zinc-400 focus:border-zinc-500 focus:outline-none"
          />
        </div>

        <div className="flex flex-wrap items-end gap-2">
          <div className="min-w-0 flex-1 space-y-1">
            <label
              htmlFor="endpoint-events-input"
              className="block text-xs font-medium text-zinc-700"
            >
              Subscribed event types (comma-separated or *)
            </label>
            <input
              id="endpoint-events-input"
              type="text"
              value={eventTypesInput}
              onChange={(e) => setEventTypesInput(e.target.value)}
              placeholder="payment.succeeded, payment.failed"
              className="w-full rounded border border-zinc-300 bg-white px-2.5 py-1.5 font-mono text-xs text-zinc-900 placeholder:text-zinc-400 focus:border-zinc-500 focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={submitting}
            className="rounded border border-zinc-900 bg-zinc-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-zinc-800 disabled:opacity-50"
          >
            {submitting ? 'Adding...' : 'Add Endpoint'}
          </button>
        </div>

        {error && (
          <p role="alert" className="text-xs text-red-700">
            {error}
          </p>
        )}
      </form>

      <div className="divide-y divide-zinc-200">
        {loading && endpoints.length === 0 ? (
          <p className="px-4 py-6 text-xs text-zinc-500">
            Loading endpoints...
          </p>
        ) : endpoints.length === 0 ? (
          <p className="px-4 py-6 text-xs text-zinc-500">
            No webhook endpoints registered yet.
          </p>
        ) : (
          endpoints.map((ep) => (
            <div key={ep.id} className="space-y-1.5 px-4 py-3">
              <div className="flex items-center justify-between gap-2">
                <span className="truncate font-mono text-xs text-zinc-900">
                  {ep.url}
                </span>
                <span className="shrink-0 font-mono text-[11px] text-zinc-500">
                  {ep.active ? 'ACTIVE' : 'INACTIVE'}
                </span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {ep.eventTypes.map((type) => (
                  <span
                    key={type}
                    className="rounded border border-zinc-200 bg-zinc-50 px-1.5 py-0.5 font-mono text-[11px] text-zinc-700"
                  >
                    {type}
                  </span>
                ))}
              </div>
            </div>
          ))
        )}
      </div>
    </section>
  )
}
