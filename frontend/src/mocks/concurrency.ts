// All mock data for the Concurrency page. Replace with real fetch calls when the API is wired.
import type { LockingMode } from '../api/types'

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

export interface MockRun {
  itemId: string
  config: RunConfig
  outcomes: Outcome[] // in the order the responses "arrive"
  durationMs: number
}

// 31 of 200 optimistic requests give up with 503. The other two modes queue instead.
const CONTENTION_SHARE: Record<LockingMode, number> = {
  PESSIMISTIC: 0,
  OPTIMISTIC: 31 / 200,
  ATOMIC_UPDATE: 0,
}

const MS_PER_200_ORDERS: Record<LockingMode, number> = {
  PESSIMISTIC: 3100,
  OPTIMISTIC: 2700,
  ATOMIC_UPDATE: 2900,
}

/** forceOversell lets the red verdict state be previewed; a correct backend never produces it. */
export function createMockRun(config: RunConfig, forceOversell = false): MockRun {
  const { startingStock, orders, quantity, strategy } = config
  const contention = Math.round(orders * CONTENTION_SHARE[strategy])
  let toAllocate = Math.floor(startingStock / quantity) + (forceOversell ? 3 : 0)

  const outcomes: Outcome[] = []
  for (let i = 0; i < orders; i++) {
    // spread the contention evenly over the run
    const isContention =
      Math.floor(((i + 1) * contention) / orders) > Math.floor((i * contention) / orders)
    if (isContention) {
      outcomes.push('contention')
    } else if (toAllocate > 0) {
      outcomes.push('allocated')
      toAllocate--
    } else {
      outcomes.push('rejected')
    }
  }

  const durationMs = Math.min(8000, Math.max(800, (MS_PER_200_ORDERS[strategy] * orders) / 200))
  return { itemId: crypto.randomUUID(), config, outcomes, durationMs }
}

export function tally(outcomes: Outcome[]): Tally {
  const counts: Tally = { allocated: 0, rejected: 0, contention: 0, error: 0 }
  for (const outcome of outcomes) counts[outcome]++
  return counts
}

export function summarize(run: MockRun): RunSummary {
  const counts = tally(run.outcomes)
  return {
    ...counts,
    id: run.itemId,
    config: run.config,
    oversell: Math.max(0, counts.allocated * run.config.quantity - run.config.startingStock),
    durationMs: run.durationMs,
  }
}

function pastRun(
  id: string,
  strategy: LockingMode,
  orders: number,
  contention: number,
  durationMs: number,
): RunSummary {
  const allocated = 100
  return {
    id,
    config: { startingStock: 100, orders, quantity: 1, strategy },
    allocated,
    rejected: orders - allocated - contention,
    contention,
    error: 0,
    oversell: 0,
    durationMs,
  }
}

export const initialHistory: RunSummary[] = [
  pastRun('run-3', 'PESSIMISTIC', 200, 0, 3100),
  pastRun('run-2', 'OPTIMISTIC', 200, 31, 2700),
  pastRun('run-1', 'ATOMIC_UPDATE', 200, 0, 2900),
]
