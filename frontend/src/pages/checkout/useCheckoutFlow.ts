import { useCallback, useEffect, useState } from 'react'
import { api } from '../../api/client'
import type { Checkout, PaymentOutcome, SagaStatus, StockItem, StockLevel, Transition } from '../../api/domain'
import { unitsText } from '../../api/domain'
import { newKey } from '../../api/newKey'
import type { HistoryEntry, InventoryResponse } from '../../api/types'

export type Phase = 'idle' | 'running' | 'done'

/** none: no retry yet. sending: a retry is in flight. replayed: it was answered. */
export type Retry = 'none' | 'sending' | 'replayed'

/** The saga takes milliseconds, so the rows of the audit trail are shown one by one (cosmetic: their times are real). */
const REVEAL_MS = 450

const NEW_ITEM_STOCK = 50

const EXPECTED_STATUS: Record<PaymentOutcome, number> = { approve: 201, decline: 402, timeout: 502 }

const MESSAGES: Record<number, string> = {
  201: 'Paid and confirmed',
  202: 'Accepted, still in progress',
  402: 'Payment declined, stock released',
  409: 'Not enough stock',
  502: 'Payment timed out, refund requested and stock released',
}

interface Pending {
  key: string
  itemId: string
  quantity: number
  outcome: PaymentOutcome
  stockBefore: StockLevel
}

const toLevel = (item: InventoryResponse): StockLevel => ({ available: item.quantityAvailable, reserved: item.quantityReserved })

function formatTime(iso: string): string {
  const date = new Date(iso)
  const pad = (n: number, size = 2) => String(n).padStart(size, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}.${pad(date.getMilliseconds(), 3)}`
}

/** A short sentence for one status change, from what the audit log recorded. */
function noteFor(entry: HistoryEntry): string {
  const after = entry.afterState
  const reason = after?.reason
  switch (after?.status) {
    case 'RESERVED':
      return `Stock reserved (${unitsText(after.quantity)})`
    case 'PAID':
      return 'Payment approved and recorded'
    case 'CONFIRMED':
      return 'Order confirmed'
    case 'CANCELLED':
      if (reason?.startsWith('Payment timed out')) return 'Payment timed out, refund requested, reservation released'
      return `${reason ?? 'Cancelled'}, reservation released`
    case 'EXPIRED':
      return 'Reservation expired, stock released'
    case 'FAILED':
      return reason ?? 'Rejected'
    default:
      return entry.action
  }
}

/** Only the rows that changed the status ("RESERVED->PAID"); a payment refund is a different kind of row. */
function toTransitions(history: HistoryEntry[]): Transition[] {
  return history
    .filter((entry) => /^[A-Z]+->[A-Z]+$/.test(entry.action))
    .map((entry) => {
      const [from, to] = entry.action.split('->') as [SagaStatus, SagaStatus]
      return { time: formatTime(entry.timestamp), from, to, note: noteFor(entry) }
    })
}

/** The checkout saga against the real backend: items, the checkout itself, its audit trail and the stock around it. */
export function useCheckoutFlow() {
  const [items, setItems] = useState<StockItem[]>([])
  const [itemsLoaded, setItemsLoaded] = useState(false)
  const [pending, setPending] = useState<Pending | null>(null) // sent, no answer yet
  const [current, setCurrent] = useState<Checkout | null>(null)
  const [earlier, setEarlier] = useState<Checkout[]>([])
  const [shown, setShown] = useState(0) // rows of `current` on screen
  const [retry, setRetry] = useState<Retry>('none')
  const [retryStatus, setRetryStatus] = useState<number | null>(null)
  const [error, setError] = useState<unknown>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const refreshItems = useCallback(async () => {
    try {
      const page = await api.listItems(0, 50)
      setItems(page.items.map((item) => ({ itemId: item.itemId, available: item.quantityAvailable, reserved: item.quantityReserved })))
    } catch (failure) {
      setError(failure)
    } finally {
      setItemsLoaded(true)
    }
  }, [])

  useEffect(() => {
    // oxlint-disable-next-line react/set-state-in-effect -- loads on mount; the state is set after the response arrives
    void refreshItems()
  }, [refreshItems])

  // show the next row of the audit trail
  useEffect(() => {
    if (!current || shown >= current.transitions.length) return
    const timer = setTimeout(() => setShown(shown + 1), REVEAL_MS)
    return () => clearTimeout(timer)
  }, [current, shown])

  const revealing = current !== null && shown < current.transitions.length
  const phase: Phase = pending !== null || revealing ? 'running' : current ? 'done' : 'idle'
  const transitions = current ? current.transitions.slice(0, shown) : []
  const status: SagaStatus = transitions.length > 0 ? transitions[transitions.length - 1].to : 'PENDING'

  async function start(itemId: string, quantity: number, outcome: PaymentOutcome) {
    setError(null)
    setNotice(null)
    setRetry('none')
    setRetryStatus(null)
    if (current) setEarlier((previous) => [current, ...previous])
    setCurrent(null)
    setShown(0)

    const key = newKey() // a new checkout is a new key; "Retry with same key" reuses this one
    let stockBefore: StockLevel
    try {
      stockBefore = toLevel(await api.getItem(itemId))
    } catch (failure) {
      setError(failure)
      return
    }
    setPending({ key, itemId, quantity, outcome, stockBefore })

    try {
      const { status: httpStatus, order } = await api.checkout({ itemId, quantity, idempotencyKey: key, payment: outcome })
      const [history, after] = await Promise.all([api.orderHistory(order.orderId), api.getItem(itemId)])
      if (httpStatus !== 409 && httpStatus !== EXPECTED_STATUS[outcome]) {
        setNotice('The backend did not follow the payment outcome you chose. Start it with the demo profile to force one.')
      }
      setCurrent({
        orderId: order.orderId,
        idempotencyKey: key,
        itemId,
        quantity,
        outcome,
        stockBefore,
        stockAfter: toLevel(after),
        httpStatus,
        message: MESSAGES[httpStatus] ?? `HTTP ${httpStatus}`,
        transitions: toTransitions(history),
      })
      setShown(0)
      setPending(null)
      void refreshItems()
    } catch (failure) {
      setError(failure)
      setPending(null)
    }
  }

  /** The same request with the same key: the backend returns the stored order and changes nothing. */
  async function retrySameKey() {
    const source = current ?? pending
    if (!source) return
    const key = current ? current.idempotencyKey : pending!.key
    setError(null)
    setRetry('sending')
    try {
      const reply = await api.checkout({ itemId: source.itemId, quantity: source.quantity, idempotencyKey: key, payment: source.outcome })
      if (current && reply.order.orderId !== current.orderId) {
        setNotice('The retry returned a different order. That should never happen.')
      }
      setRetryStatus(reply.status)
      setRetry('replayed')
    } catch (failure) {
      setError(failure)
      setRetry('none')
    }
  }

  /** @returns the new item's id, so the form can select it */
  async function createItem(): Promise<string | undefined> {
    setError(null)
    try {
      const item = await api.createItem(NEW_ITEM_STOCK)
      await refreshItems()
      return item.itemId
    } catch (failure) {
      setError(failure)
      return undefined
    }
  }

  return {
    items,
    itemsLoaded,
    current,
    earlier,
    phase,
    transitions,
    status,
    retry,
    retryStatus,
    error,
    notice,
    idempotencyKey: current?.idempotencyKey ?? pending?.key ?? null,
    stockBefore: current?.stockBefore ?? pending?.stockBefore ?? null,
    newItemStock: NEW_ITEM_STOCK,
    start,
    retrySameKey,
    createItem,
  }
}
