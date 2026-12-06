// Mock data and a copy of the three allocation rules for the Warehouses page.
// The rules mirror ../src/main/java/.../fulfilment/strategy: if those change, this must change too.
// Replace the whole file's logic with real API calls when they are wired.

export type Strategy = 'NEAREST' | 'FEFO' | 'SPLIT'
export type Tier = 'PRIORITY' | 'STANDARD'
export type Sku = 'RICE-5KG' | 'MILK-1L'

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

// same coordinates as db/seed/R__dev_seed_warehouses.sql
export const WAREHOUSES: Warehouse[] = [
  { name: 'Colombo', lat: 6.9271, lon: 79.8612 },
  { name: 'Kandy', lat: 7.2906, lon: 80.6337 },
  { name: 'Galle', lat: 6.0535, lon: 80.221 },
]

export const DEFAULT_DELIVERY: Point = { lat: 7.2, lon: 81.7 }
export const SKUS: Sku[] = ['RICE-5KG', 'MILK-1L']
/** allocation.strategy.tier-defaults in application.properties */
export const TIER_DEFAULT: Record<Tier, Strategy> = { PRIORITY: 'NEAREST', STANDARD: 'FEFO' }
/** allocation.min-shelf-life-days */
const MIN_SHELF_LIFE_DAYS = 2

/** A date relative to today, so the demo stock never goes out of date. */
function inDays(days: number): string {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, '0')).join('-')
}

function batch(prefix: string, sku: Sku, warehouse: Warehouse['name'], days: number, available: number): Batch {
  const expiry = inDays(days)
  return { code: `${prefix}-${expiry.slice(0, 7)}`, sku, warehouse, expiry, available }
}

export const BATCHES: Batch[] = [
  batch('CMB', 'RICE-5KG', 'Colombo', 15, 80),
  batch('KAN', 'RICE-5KG', 'Kandy', 13, 70),
  batch('GLL', 'RICE-5KG', 'Galle', 14, 50),
  batch('CMB-A', 'MILK-1L', 'Colombo', 3, 15),
  batch('CMB-B', 'MILK-1L', 'Colombo', 20, 25),
  batch('KAN', 'MILK-1L', 'Kandy', 10, 100),
  batch('GLL', 'MILK-1L', 'Galle', 45, 30),
  batch('CMB-X', 'MILK-1L', 'Colombo', -2, 500), // expired: must never be shipped
]

export function isUsable(b: Batch): boolean {
  return b.available > 0 && b.expiry >= inDays(MIN_SHELF_LIFE_DAYS)
}

/** Haversine distance, as in Haversine.java */
export function distanceKm(a: Point, b: Point): number {
  const rad = (deg: number) => (deg * Math.PI) / 180
  const h =
    Math.sin(rad(b.lat - a.lat) / 2) ** 2 +
    Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(rad(b.lon - a.lon) / 2) ** 2
  return 2 * 6371 * Math.asin(Math.sqrt(h))
}

const byExpiry = (a: Batch, b: Batch) => a.expiry.localeCompare(b.expiry) || a.code.localeCompare(b.code)
const total = (batches: Batch[]) => batches.reduce((sum, b) => sum + b.available, 0)

/** Uses the batches in order until the quantity is covered. All or nothing. */
function take(ordered: Batch[], quantity: number): Line[] {
  if (total(ordered) < quantity) return []
  const lines: Line[] = []
  let remaining = quantity
  for (const b of ordered) {
    if (remaining === 0) break
    const taken = Math.min(remaining, b.available)
    lines.push({ batch: b, quantity: taken })
    remaining -= taken
  }
  return lines
}

export function planAll(sku: Sku, quantity: number, delivery: Point): Plan[] {
  const usable = BATCHES.filter((b) => b.sku === sku && isUsable(b))
  const distanceTo = (name: string) => distanceKm(delivery, WAREHOUSES.find((w) => w.name === name)!)
  const nearestFirst = [...WAREHOUSES].sort((a, b) => distanceTo(a.name) - distanceTo(b.name)).map((w) => w.name)
  const stockOf = (name: string) => usable.filter((b) => b.warehouse === name).sort(byExpiry)
  const shippingFrom = (lines: Line[]) => [...new Set(lines.map((l) => l.batch.warehouse))]
  const plan = (strategy: Strategy, lines: Line[], explanation: string): Plan => ({
    strategy,
    lines,
    distanceKm: Math.round(shippingFrom(lines).reduce((sum, name) => sum + distanceTo(name), 0)),
    explanation,
  })
  const tooLittle = `Only ${total(usable)} usable units across all warehouses.`

  // NEAREST: the closest warehouse that can supply the whole quantity on its own
  const single = nearestFirst.find((name) => total(stockOf(name)) >= quantity)
  const nearest = single
    ? plan('NEAREST', take(stockOf(single), quantity), `${single} is the closest warehouse that can supply all ${quantity}.`)
    : plan(
        'NEAREST',
        [],
        `${nearestFirst[0]} is nearest, but no single warehouse has ${quantity} units (most: ${Math.max(...WAREHOUSES.map((w) => total(stockOf(w.name))))}).`,
      )

  // FEFO: earliest expiry first across all warehouses, distance ignored
  const fefoLines = take([...usable].sort(byExpiry), quantity)
  const fefo = plan('FEFO', fefoLines, fefoLines.length ? 'Picked batches expiring soonest across all warehouses.' : tooLittle)

  // SPLIT: warehouses nearest first, topping up from the next one
  const splitLines = take(nearestFirst.flatMap(stockOf), quantity)
  const sources = shippingFrom(splitLines)
  const split = plan(
    'SPLIT',
    splitLines,
    sources.length > 1 ? `Split between ${sources.join(' & ')}.` : sources.length === 1 ? `One shipment from ${sources[0]}.` : tooLittle,
  )

  return [nearest, fefo, split]
}
