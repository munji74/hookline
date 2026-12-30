import { useEffect, useState } from 'react'
import { ApiError, apiClient } from './api/client'
import type {
  EndpointResponse,
  EventResponse,
  HooklineApiClient,
} from './api/client'
import { EndpointsPanel } from './components/EndpointsPanel'
import { EventsInspector } from './components/EventsInspector'
import { TenantSessionBar } from './components/TenantSessionBar'
import { TriggerEventPanel } from './components/TriggerEventPanel'

const SESSION_STORAGE_KEY = 'hookline.apiKey'

interface AppProps {
  client?: HooklineApiClient
}

interface TenantDataState {
  apiKey: string
  nonce: number
  endpoints: EndpointResponse[]
  events: EventResponse[]
  error: string | null
}

export function App({ client = apiClient }: AppProps) {
  const [apiKey, setApiKey] = useState<string>(() => {
    try {
      return sessionStorage.getItem(SESSION_STORAGE_KEY) ?? ''
    } catch {
      return ''
    }
  })

  const [refreshNonce, setRefreshNonce] = useState(0)
  const [selectedEventId, setSelectedEventId] = useState<string | null>(null)
  const [tenantData, setTenantData] = useState<TenantDataState | null>(null)

  useEffect(() => {
    if (!apiKey) {
      return
    }

    let cancelled = false

    Promise.all([client.listEndpoints(apiKey), client.listEvents(apiKey)])
      .then(([loadedEndpoints, loadedEvents]) => {
        if (!cancelled) {
          setTenantData({
            apiKey,
            nonce: refreshNonce,
            endpoints: loadedEndpoints,
            events: loadedEvents,
            error: null,
          })
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setTenantData({
            apiKey,
            nonce: refreshNonce,
            endpoints: [],
            events: [],
            error:
              err instanceof ApiError
                ? `HTTP ${err.status}: ${err.message}`
                : 'Unable to reach Hookline API.',
          })
        }
      })

    return () => {
      cancelled = true
    }
  }, [apiKey, refreshNonce, client])

  const isCurrentData = tenantData !== null && tenantData.apiKey === apiKey
  const endpoints = isCurrentData ? tenantData.endpoints : []
  const events = isCurrentData ? tenantData.events : []
  const sessionError = isCurrentData ? tenantData.error : null
  const loading = Boolean(
    apiKey &&
      (!isCurrentData || tenantData.nonce !== refreshNonce),
  )

  function handleApiKeyChange(nextKey: string) {
    try {
      sessionStorage.setItem(SESSION_STORAGE_KEY, nextKey)
    } catch {
      // ignore storage errors in restricted environments
    }
    setApiKey(nextKey)
    setSelectedEventId(null)
  }

  function handleClearSession() {
    try {
      sessionStorage.removeItem(SESSION_STORAGE_KEY)
    } catch {
      // ignore storage errors
    }
    setApiKey('')
    setTenantData(null)
    setSelectedEventId(null)
  }

  function triggerRefresh() {
    setRefreshNonce((n) => n + 1)
  }

  return (
    <div className="min-h-screen bg-zinc-50 text-zinc-900">
      <TenantSessionBar
        client={client}
        apiKey={apiKey}
        onApiKeyChange={handleApiKeyChange}
        onClearSession={handleClearSession}
      />

      <main className="mx-auto max-w-7xl space-y-6 px-4 py-6 sm:px-6">
        {sessionError && (
          <div
            role="alert"
            className="rounded border border-red-300 bg-red-50 px-4 py-3 font-mono text-xs text-red-900"
          >
            {sessionError}
          </div>
        )}

        {!apiKey ? (
          <div className="rounded border border-zinc-200 bg-white px-6 py-10 text-center">
            <p className="font-mono text-sm font-medium text-zinc-900">
              No active tenant session
            </p>
            <p className="mt-1 text-xs text-zinc-500">
              Paste an existing <code className="font-mono">X-API-Key</code> or
              click{' '}
              <span className="font-medium text-zinc-700">New Tenant</span>{' '}
              above to start sending and inspecting webhook events.
            </p>
          </div>
        ) : (
          <>
            <div className="grid gap-6 lg:grid-cols-2">
              <EndpointsPanel
                client={client}
                apiKey={apiKey}
                endpoints={endpoints}
                loading={loading}
                onEndpointCreated={triggerRefresh}
              />

              <TriggerEventPanel
                client={client}
                apiKey={apiKey}
                onEventIngested={(eventId) => {
                  setSelectedEventId(eventId)
                  triggerRefresh()
                }}
              />
            </div>

            <EventsInspector
              client={client}
              apiKey={apiKey}
              events={events}
              selectedEventId={selectedEventId}
              loading={loading}
              onSelectEvent={setSelectedEventId}
              onRefresh={triggerRefresh}
            />
          </>
        )}
      </main>
    </div>
  )
}

export default App
