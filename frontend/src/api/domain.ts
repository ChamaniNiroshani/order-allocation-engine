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

/** What one order request ended as: 201, 409, 503, or any other failure. */
export type Outcome = 'allocated' | 'rejected' | 'contention' | 'error'

export type Tally = Record<Outcome, number>

export interface RunSummary extends Tally {
  id: string
  config: RunConfig
  oversell: number
  durationMs: number
}

/** The run on screen: the orders in the order the responses arrive. */
export interface LiveRun {
  itemId: string
  config: RunConfig
  outcomes: Outcome[]
  durationMs: number
}

// ---- Checkout saga --------------------------------------------------------------------------------------------

export type PaymentOutcome = 'approve' | 'decline' | 'timeout'

export type SagaStatus = 'PENDING' | 'RESERVED' | 'PAID' | 'CONFIRMED' | 'CANCELLED' | 'FAILED'

export const OUTCOMES: readonly { value: PaymentOutcome; label: string }[] = [
  { value: 'approve', label: 'Approve' },
  { value: 'decline', label: 'Decline' },
  { value: 'timeout', label: 'Time out' },
]

export interface StockItem {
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

export interface Checkout {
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

export function unitsText(quantity: number): string {
  return `${quantity} ${quantity === 1 ? 'unit' : 'units'}`
}

export function finalStatus(checkout: Checkout): SagaStatus {
  return checkout.transitions[checkout.transitions.length - 1].to
}

// ---- Warehouses -----------------------------------------------------------------------------------------------

export type Strategy = 'NEAREST' | 'FEFO' | 'SPLIT'
export type Tier = 'PRIORITY' | 'STANDARD'
export type Sku = 'RICE-5KG' | 'MILK-1L'

export const SKUS: Sku[] = ['RICE-5KG', 'MILK-1L']
export const DEFAULT_DELIVERY: Point = { lat: 7.2, lon: 81.7 }
/** allocation.strategy.tier-defaults in application.properties */
export const TIER_DEFAULT: Record<Tier, Strategy> = { PRIORITY: 'NEAREST', STANDARD: 'FEFO' }

export interface Point {
  lat: number
  lon: number
}

export interface Warehouse extends Point {
  name: 'Colombo' | 'Kandy' | 'Galle'
}

export interface Batch {
  code: string
  sku: Sku
  warehouse: Warehouse['name']
  expiry: string // yyyy-mm-dd
  available: number
}

export interface Line {
  batch: Batch
  quantity: number
}

export interface Plan {
  strategy: Strategy
  lines: Line[] // empty when rejected
  distanceKm: number // sum over the warehouses that ship
  explanation: string
}
