import { useEffect, useState } from 'react'
import { finalStatus } from '../../api/domain'
import type { Checkout, PaymentOutcome, SagaStatus, StockItem } from '../../api/domain'
import { createCheckout, initialCheckouts, initialItems, stockAt } from '../../mocks/checkout'

export type Phase = 'running' | 'done'

/** none: no retry yet. sending: retry in flight. replayed: a retry was answered. */
export type Retry = 'none' | 'sending' | 'replayed'

const RETRY_MS = 500

/** Plays a mock saga step by step. This is the part to replace with fetch calls later. */
export function useMockCheckout() {
  const [items, setItems] = useState<StockItem[]>(initialItems)
  const [checkouts, setCheckouts] = useState<Checkout[]>(initialCheckouts) // newest first
  const current = checkouts[0]
  const [shown, setShown] = useState(current.transitions.length) // transitions of `current` visible so far
  const [retry, setRetry] = useState<Retry>('none')

  const phase: Phase = shown < current.transitions.length ? 'running' : 'done'
  const transitions = current.transitions.slice(0, shown)
  const status: SagaStatus = transitions.at(-1)?.to ?? 'PENDING'

  // reveal the next transition after its delay
  useEffect(() => {
    if (shown >= current.transitions.length) return
    const timer = setTimeout(() => setShown(shown + 1), current.transitions[shown].delayMs)
    return () => clearTimeout(timer)
  }, [current, shown])

  useEffect(() => {
    if (retry !== 'sending') return
    const timer = setTimeout(() => setRetry('replayed'), RETRY_MS)
    return () => clearTimeout(timer)
  }, [retry])

  // the item list shows the stock as it is right now, including a reservation in progress
  const currentItems = items.map((item) =>
    phase === 'running' && item.code === current.itemCode
      ? { ...item, available: stockAt(current, status).available }
      : item,
  )

  function start(itemCode: string, quantity: number, outcome: PaymentOutcome) {
    const item = items.find((i) => i.code === itemCode)!
    const next = createCheckout(item, quantity, outcome, checkouts.length + 1)
    const final = stockAt(next, finalStatus(next))
    // the stored stock is the end result; while running, currentItems overrides it
    setItems(items.map((i) => (i.code === itemCode ? { ...i, available: final.available } : i)))
    setCheckouts([next, ...checkouts])
    setShown(0)
    setRetry('none')
  }

  /** Same key, same request: the backend returns the stored order and changes nothing. */
  function retrySameKey() {
    setRetry('sending')
  }

  return {
    items: currentItems,
    current,
    earlier: checkouts.slice(1),
    phase,
    transitions,
    status,
    retry,
    start,
    retrySameKey,
  }
}
