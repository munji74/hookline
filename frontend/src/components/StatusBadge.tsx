import type { DeliveryAttemptStatus, EventStatus } from '../api/types'

type StatusValue = EventStatus | DeliveryAttemptStatus

const STATUS_STYLES: Record<StatusValue, string> = {
  RECEIVED: 'border-zinc-300 bg-zinc-100 text-zinc-700',
  QUEUED: 'border-sky-300 bg-sky-50 text-sky-800',
  DELIVERED: 'border-emerald-300 bg-emerald-50 text-emerald-800',
  SUCCESS: 'border-emerald-300 bg-emerald-50 text-emerald-800',
  RETRYING: 'border-amber-300 bg-amber-50 text-amber-800',
  FAILED: 'border-rose-300 bg-rose-50 text-rose-800',
  DLQ: 'border-red-300 bg-red-50 text-red-800',
}

export function StatusBadge({ status }: { status: StatusValue }) {
  return (
    <span
      className={`inline-flex items-center rounded border px-1.5 py-0.5 font-mono text-[11px] font-medium tracking-tight ${STATUS_STYLES[status]}`}
    >
      {status}
    </span>
  )
}
