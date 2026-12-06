import type { LockingMode } from '../../api/types'

export const STRATEGIES: { value: LockingMode; label: string; hint: string }[] = [
  { value: 'PESSIMISTIC', label: 'Pessimistic', hint: 'Locks the stock row (SELECT ... FOR UPDATE); requests queue.' },
  { value: 'OPTIMISTIC', label: 'Optimistic', hint: 'Checks a version number and retries on conflict; can give up with 503.' },
  { value: 'ATOMIC_UPDATE', label: 'Atomic update', hint: 'One conditional UPDATE that only succeeds if enough stock is left.' },
]

export function strategyLabel(mode: LockingMode): string {
  return STRATEGIES.find((s) => s.value === mode)?.label ?? mode
}

export function seconds(ms: number): string {
  return `${(ms / 1000).toFixed(1)} s`
}
