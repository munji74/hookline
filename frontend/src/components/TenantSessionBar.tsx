import { useState } from 'react'
import { ApiError } from '../api/client'
import type { CreateTenantResponse, HooklineApiClient } from '../api/client'

interface TenantSessionBarProps {
  client: HooklineApiClient
  apiKey: string
  onApiKeyChange: (apiKey: string) => void
  onClearSession: () => void
}

export function TenantSessionBar({
  client,
  apiKey,
  onApiKeyChange,
  onClearSession,
}: TenantSessionBarProps) {
  const [keyInput, setKeyInput] = useState(apiKey)
  const [showCreate, setShowCreate] = useState(false)
  const [tenantName, setTenantName] = useState('')
  const [rateLimit, setRateLimit] = useState('60')
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState<string | null>(null)
  const [createdTenant, setCreatedTenant] =
    useState<CreateTenantResponse | null>(null)
  const [copiedField, setCopiedField] = useState<'apiKey' | 'secret' | null>(
    null,
  )

  function handleConnectSubmit(e: React.FormEvent) {
    e.preventDefault()
    const trimmed = keyInput.trim()
    if (!trimmed) return
    onApiKeyChange(trimmed)
  }

  async function handleCreateTenant(e: React.FormEvent) {
    e.preventDefault()
    const trimmedName = tenantName.trim()
    if (!trimmedName) {
      setCreateError('Tenant name is required.')
      return
    }
    const parsedLimit = Number.parseInt(rateLimit, 10)
    if (Number.isNaN(parsedLimit) || parsedLimit < 1) {
      setCreateError('Rate limit must be a positive integer.')
      return
    }

    setCreating(true)
    setCreateError(null)
    try {
      const created = await client.createTenant({
        name: trimmedName,
        rateLimitPerMinute: parsedLimit,
      })
      setCreatedTenant(created)
      setKeyInput(created.apiKey)
      onApiKeyChange(created.apiKey)
      setTenantName('')
      setShowCreate(false)
    } catch (err) {
      setCreateError(
        err instanceof ApiError ? err.message : 'Failed to create tenant.',
      )
    } finally {
      setCreating(false)
    }
  }

  async function copyValue(field: 'apiKey' | 'secret', value: string) {
    try {
      await navigator.clipboard.writeText(value)
      setCopiedField(field)
      window.setTimeout(() => setCopiedField(null), 1500)
    } catch {
      setCopiedField(null)
    }
  }

  return (
    <header className="border-b border-zinc-200 bg-white">
      <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-4 py-3 sm:px-6">
        <div className="flex items-center gap-3">
          <span className="font-mono text-sm font-semibold tracking-tight text-zinc-950">
            hookline
          </span>
          <span className="hidden border-l border-zinc-200 pl-3 font-mono text-xs text-zinc-500 sm:inline">
            {client.baseUrl}
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <form
            onSubmit={handleConnectSubmit}
            className="flex items-center gap-2"
          >
            <label htmlFor="api-key-input" className="sr-only">
              X-API-Key
            </label>
            <input
              id="api-key-input"
              type="password"
              value={keyInput}
              onChange={(e) => setKeyInput(e.target.value)}
              placeholder="Paste X-API-Key (hl_live_...)"
              className="w-60 rounded border border-zinc-300 bg-zinc-50 px-2.5 py-1.5 font-mono text-xs text-zinc-900 placeholder:text-zinc-400 focus:border-zinc-500 focus:bg-white focus:outline-none"
            />
            <button
              type="submit"
              className="rounded border border-zinc-900 bg-zinc-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-zinc-800"
            >
              Connect
            </button>
          </form>

          {apiKey && (
            <button
              type="button"
              onClick={() => {
                setKeyInput('')
                setCreatedTenant(null)
                onClearSession()
              }}
              className="rounded border border-zinc-300 bg-white px-2.5 py-1.5 text-xs font-medium text-zinc-700 hover:bg-zinc-50"
            >
              Disconnect
            </button>
          )}

          <button
            type="button"
            onClick={() => {
              setShowCreate((prev) => !prev)
              setCreateError(null)
            }}
            className="rounded border border-zinc-300 bg-white px-3 py-1.5 text-xs font-medium text-zinc-800 hover:bg-zinc-50"
          >
            {showCreate ? 'Cancel' : 'New Tenant'}
          </button>
        </div>
      </div>

      {showCreate && (
        <div className="border-t border-zinc-200 bg-zinc-50">
          <form
            onSubmit={handleCreateTenant}
            className="mx-auto flex max-w-7xl flex-wrap items-end gap-3 px-4 py-3 sm:px-6"
          >
            <div className="flex flex-col gap-1">
              <label
                htmlFor="tenant-name-input"
                className="text-xs font-medium text-zinc-700"
              >
                Tenant name
              </label>
              <input
                id="tenant-name-input"
                type="text"
                value={tenantName}
                onChange={(e) => setTenantName(e.target.value)}
                placeholder="Acme Payments"
                className="w-60 rounded border border-zinc-300 bg-white px-2.5 py-1.5 text-xs text-zinc-900 focus:border-zinc-500 focus:outline-none"
              />
            </div>

            <div className="flex flex-col gap-1">
              <label
                htmlFor="tenant-rate-limit-input"
                className="text-xs font-medium text-zinc-700"
              >
                Rate limit / min
              </label>
              <input
                id="tenant-rate-limit-input"
                type="number"
                min={1}
                max={100000}
                value={rateLimit}
                onChange={(e) => setRateLimit(e.target.value)}
                className="w-28 rounded border border-zinc-300 bg-white px-2.5 py-1.5 font-mono text-xs text-zinc-900 focus:border-zinc-500 focus:outline-none"
              />
            </div>

            <button
              type="submit"
              disabled={creating}
              className="rounded border border-zinc-900 bg-zinc-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-zinc-800 disabled:opacity-50"
            >
              {creating ? 'Creating...' : 'Create Tenant'}
            </button>

            {createError && (
              <p role="alert" className="text-xs text-red-700">
                {createError}
              </p>
            )}
          </form>
        </div>
      )}

      {createdTenant && (
        <div className="border-t border-amber-200 bg-amber-50/70">
          <div className="mx-auto max-w-7xl px-4 py-3 sm:px-6">
            <div className="flex items-start justify-between gap-4">
              <div className="space-y-2">
                <p className="text-xs font-medium text-zinc-900">
                  Tenant{' '}
                  <span className="font-mono">{createdTenant.name}</span>{' '}
                  created. Copy these credentials now — they are only shown
                  once.
                </p>
                <div className="flex flex-wrap gap-3">
                  <div className="flex items-center gap-2 rounded border border-zinc-300 bg-white px-2.5 py-1">
                    <span className="text-[11px] font-medium text-zinc-500">
                      X-API-Key
                    </span>
                    <code className="font-mono text-xs text-zinc-900">
                      {createdTenant.apiKey}
                    </code>
                    <button
                      type="button"
                      onClick={() => copyValue('apiKey', createdTenant.apiKey)}
                      className="rounded border border-zinc-200 px-1.5 py-0.5 text-[11px] text-zinc-700 hover:bg-zinc-100"
                    >
                      {copiedField === 'apiKey' ? 'Copied' : 'Copy'}
                    </button>
                  </div>

                  <div className="flex items-center gap-2 rounded border border-zinc-300 bg-white px-2.5 py-1">
                    <span className="text-[11px] font-medium text-zinc-500">
                      Signing Secret
                    </span>
                    <code className="font-mono text-xs text-zinc-900">
                      {createdTenant.signingSecret}
                    </code>
                    <button
                      type="button"
                      onClick={() =>
                        copyValue('secret', createdTenant.signingSecret)
                      }
                      className="rounded border border-zinc-200 px-1.5 py-0.5 text-[11px] text-zinc-700 hover:bg-zinc-100"
                    >
                      {copiedField === 'secret' ? 'Copied' : 'Copy'}
                    </button>
                  </div>
                </div>
              </div>

              <button
                type="button"
                onClick={() => setCreatedTenant(null)}
                className="rounded border border-zinc-300 bg-white px-2 py-1 text-xs text-zinc-600 hover:bg-zinc-50"
              >
                Dismiss
              </button>
            </div>
          </div>
        </div>
      )}
    </header>
  )
}
