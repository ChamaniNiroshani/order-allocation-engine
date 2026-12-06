// The types the screens work with, and the few pure helpers that go with them.
// Wire shapes (what the backend sends) are in ./types.ts; these are what the UI shows.
import type { LockingMode } from './types'

// ---- Concurrency ----------------------------------------------------------------------------------------------

export interface RunConfig {
  startingStock: number
  orders: number
  quantity: number
  strategy: LockingMode
}

/** How the orders of a run ended: 201 allocated, 409 rejected, 503 gave up under contention, anything else an error. */
export interface Tally {
  allocated: number
  rejected: number
  contention: number
  error: number
}

/** What a finished run reports. remaining is what the item really has left, read after the run. */
export interface RunResult {
  itemId: string
  counts: Tally
  remaining: number
  oversell: number
  durationMs: number
}

export interface RunSummary extends Tally {
  id: string
  config: RunConfig
  oversell: number
  durationMs: number
}

// ---- Checkout saga --------------------------------------------------------------------------------------------

export type PaymentOutcome = 'approve' | 'decline' | 'timeout'

export const OUTCOMES: readonly { value: PaymentOutcome; label: string }[] = [
  { value: 'approve', label: 'Approve' },
  { value: 'decline', label: 'Decline' },
  { value: 'timeout', label: 'Time out' },
]

/** The saga states an order passes through (OrderStatus.java). */
export type SagaStatus = 'PENDING' | 'RESERVED' | 'PAID' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED' | 'FAILED'

export interface StockLevel {
  available: number
  reserved: number
}

export interface StockItem extends StockLevel {
  itemId: string
}

/** One row of the order's audit trail that changed its status. */
export interface Transition {
  time: string
  from: SagaStatus
  to: SagaStatus
  note: string
}

export interface Checkout {
  orderId: string
  idempotencyKey: string
  itemId: string
  quantity: number
  /** What the console asked the payment to do. */
  outcome: PaymentOutcome
  stockBefore: StockLevel
  stockAfter: StockLevel
  httpStatus: number
  message: string
  transitions: Transition[]
}

export function unitsText(quantity: number): string {
  return `${quantity} ${quantity === 1 ? 'unit' : 'units'}`
}

/** An id is long: the first 8 characters tell two apart on screen. */
export function shortId(id: string): string {
  return id.slice(0, 8)
}

/** Batch ids of the demo seed share their first digits, so a batch is told apart by its last ones. */
export function batchLabel(id: string): string {
  return id.slice(-6)
}

export function finalStatus(checkout: Checkout): SagaStatus {
  return checkout.transitions.length > 0 ? checkout.transitions[checkout.transitions.length - 1].to : 'PENDING'
}

// ---- Warehouses -----------------------------------------------------------------------------------------------

export type { CustomerTier as Tier, StrategyType as Strategy } from './types'

export interface Point {
  lat: number
  lon: number
}

/** Between Colombo and Kandy, nearer to Colombo: the scenario the dev seed is written for (db/seed). */
export const DEFAULT_DELIVERY: Point = { lat: 7.05, lon: 80.2 }

export interface Warehouse extends Point {
  id: string
  name: string
}

export interface Batch {
  id: string
  sku: string
  warehouseId: string
  /** yyyy-mm-dd, or null for stock that never expires */
  expiry: string | null
  available: number
}

export interface PlanLine {
  warehouseName: string
  batchId: string
  expiry: string | null
  quantity: number
}

/** What one strategy did with the order, as the backend answered it. */
export interface Plan {
  strategy: import('./types').StrategyType
  allocated: boolean
  /** Empty when rejected: a rejected order takes nothing. */
  lines: PlanLine[]
  /** Summed over the warehouses that ship. Shown for orientation: the backend does not return a distance. */
  distanceKm: number
  explanation: string
  /** True for the strategy the customer tier picks when a request names none (the backend says which). */
  isTierDefault: boolean
}
