// All mock data for the Checkout saga page. States, status codes and reasons follow the saga in
// ../src/main/java/.../saga. Replace with real fetch calls when the API is wired.
// The real API has no item codes or names and uses UUIDs for ids; these are display values for the mock.

export type PaymentOutcome = 'approve' | 'decline' | 'timeout'

export type SagaStatus = 'PENDING' | 'RESERVED' | 'PAID' | 'CONFIRMED' | 'CANCELLED' | 'FAILED'

export const OUTCOMES: readonly { value: PaymentOutcome; label: string }[] = [
  { value: 'approve', label: 'Approve' },
  { value: 'decline', label: 'Decline' },
  { value: 'timeout', label: 'Time out' },
]

export interface MockItem {
  code: string
  name: string
  available: number
}

export interface Transition {
  time: string
  from: SagaStatus
  to: SagaStatus
  note: string
  /** How long after the previous row it appears on screen (slowed down so it can be watched). */
  delayMs: number
}

export interface MockCheckout {
  orderId: string
  idempotencyKey: string
  itemCode: string
  quantity: number
  outcome: PaymentOutcome
  stockBefore: number
  httpStatus: 201 | 402 | 409 | 502
  message: string
  transitions: Transition[]
}

export const initialItems: MockItem[] = [
  { code: 'ITM-1001', name: 'Laptop Sleeve', available: 50 },
  { code: 'ITM-1002', name: 'USB-C Hub', available: 12 },
  { code: 'ITM-1003', name: 'Webcam', available: 3 },
]

type Script = Pick<MockCheckout, 'httpStatus' | 'message' | 'transitions'>

export function unitsText(quantity: number): string {
  return `${quantity} ${quantity === 1 ? 'unit' : 'units'}`
}

/** times: one "HH:mm:ss.SSS" per transition */
function script(outcome: PaymentOutcome, quantity: number, enough: boolean, times: string[]): Script {
  const reserve: Transition = {
    time: times[0], from: 'PENDING', to: 'RESERVED', note: `Stock reserved (${unitsText(quantity)})`, delayMs: 600,
  }
  if (!enough) {
    return {
      httpStatus: 409,
      message: 'Not enough stock',
      transitions: [{ ...reserve, to: 'FAILED', note: 'Insufficient inventory, nothing reserved' }],
    }
  }
  switch (outcome) {
    case 'approve':
      return {
        httpStatus: 201,
        message: 'Paid and confirmed',
        transitions: [
          reserve,
          { time: times[1], from: 'RESERVED', to: 'PAID', note: 'Payment approved and recorded', delayMs: 800 },
          { time: times[2], from: 'PAID', to: 'CONFIRMED', note: 'Order confirmed', delayMs: 600 },
        ],
      }
    case 'decline':
      return {
        httpStatus: 402,
        message: 'Payment declined, stock released',
        transitions: [
          reserve,
          { time: times[1], from: 'RESERVED', to: 'CANCELLED', note: 'Payment declined, reservation released', delayMs: 900 },
        ],
      }
    case 'timeout':
      return {
        httpStatus: 502,
        message: 'Payment timed out, refund requested and stock released',
        transitions: [
          reserve,
          { time: times[1], from: 'RESERVED', to: 'CANCELLED', note: 'Payment timed out, reservation released', delayMs: 3000 },
        ],
      }
  }
}

function clock(date: Date): string {
  const pad = (n: number, size = 2) => String(n).padStart(size, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}.${pad(date.getMilliseconds(), 3)}`
}

export function createMockCheckout(item: MockItem, quantity: number, outcome: PaymentOutcome, sequence: number): MockCheckout {
  const now = new Date()
  const later = outcome === 'timeout' ? [0, 2060, 2060] : [0, 180, 300]
  const times = later.map((ms) => clock(new Date(now.getTime() + ms)))
  const day = [now.getFullYear(), now.getMonth() + 1, now.getDate()].map((n) => String(n).padStart(2, '0')).join('')

  return {
    orderId: `ord_${day}_${String(sequence).padStart(3, '0')}`,
    idempotencyKey: crypto.randomUUID(),
    itemCode: item.code,
    quantity,
    outcome,
    stockBefore: item.available,
    ...script(outcome, quantity, quantity <= item.available, times),
  }
}

function pastCheckout(
  sequence: number,
  itemCode: string,
  quantity: number,
  outcome: PaymentOutcome,
  stockBefore: number,
  idempotencyKey: string,
  times: string[],
): MockCheckout {
  const orderId = `ord_20261201_${String(sequence).padStart(3, '0')}`
  return { orderId, idempotencyKey, itemCode, quantity, outcome, stockBefore, ...script(outcome, quantity, true, times) }
}

/** Newest first: one confirmed, one declined, one timed out. */
export const initialCheckouts: MockCheckout[] = [
  pastCheckout(1, 'ITM-1001', 5, 'approve', 55, 'f47ac10b-58cc-4d9e-9f24-6b3e1c72e9d1', ['10:42:15.320', '10:42:15.480', '10:42:15.620']),
  pastCheckout(2, 'ITM-1002', 2, 'decline', 12, '9b2d6c1e-3f4a-4c8b-a1d7-52e09f6b3c84', ['10:40:22.110', '10:40:22.180']),
  pastCheckout(3, 'ITM-1003', 1, 'timeout', 3, '1c8e5a7f-6d02-4b39-8e45-a9f3d0c7b216', ['10:38:11.050', '10:38:13.110']),
]

export function finalStatus(checkout: MockCheckout): SagaStatus {
  return checkout.transitions[checkout.transitions.length - 1].to
}

/** Available and reserved stock of the item once an order has reached this status. */
export function stockAt(checkout: MockCheckout, status: SagaStatus) {
  const { stockBefore, quantity } = checkout
  if (status === 'RESERVED' || status === 'PAID') return { available: stockBefore - quantity, reserved: quantity }
  if (status === 'CONFIRMED') return { available: stockBefore - quantity, reserved: 0 }
  return { available: stockBefore, reserved: 0 }
}
