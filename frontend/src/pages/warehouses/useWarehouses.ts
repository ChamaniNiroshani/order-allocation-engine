import { useCallback, useEffect, useState } from 'react'
import { api } from '../../api/client'
import { shortId } from '../../api/domain'
import type { Batch, Plan, Point, Strategy, Tier, Warehouse } from '../../api/domain'
import { newKey } from '../../api/newKey'
import type { BatchResponse, FulfilmentResponse, WarehouseResponse } from '../../api/types'
import { distanceKm } from './distance'

const STRATEGIES: Strategy[] = ['NEAREST', 'FEFO', 'SPLIT']

export interface Order {
  sku: string
  quantity: number
  tier: Tier
  delivery: Point
}

export type Busy = 'idle' | 'comparing' | 'resetting'

const toWarehouse = (w: WarehouseResponse): Warehouse => ({ id: w.id, name: w.name, lat: w.lat, lon: w.lon })
const toBatch = (b: BatchResponse): Batch => ({ id: b.id, sku: b.sku, warehouseId: b.warehouseId, expiry: b.expiryDate, available: b.qtyAvailable })

function explain(strategy: Strategy, response: FulfilmentResponse, sources: string[]): string {
  if (response.status === 'FAILED') return response.failureReason ?? 'Rejected.'
  if (sources.length > 1) return `Split between ${sources.join(' & ')}.`
  if (strategy === 'FEFO') return `Earliest expiry first: all from ${sources[0]}.`
  return `One shipment from ${sources[0]}.`
}

/** What the backend decided, laid out for the result card. The decision itself is the backend's. */
function toPlan(response: FulfilmentResponse, order: Order, warehouses: Warehouse[], batches: Batch[], isTierDefault: boolean): Plan {
  const lines = response.lines.map((line) => ({
    warehouseName: warehouses.find((w) => w.id === line.warehouseId)?.name ?? shortId(line.warehouseId),
    batchId: line.batchId,
    expiry: batches.find((b) => b.id === line.batchId)?.expiry ?? null,
    quantity: line.quantity,
  }))
  const sources = [...new Set(lines.map((line) => line.warehouseName))]
  const distance = sources.reduce((sum, name) => {
    const warehouse = warehouses.find((w) => w.name === name)
    return warehouse ? sum + distanceKm(order.delivery, warehouse) : sum
  }, 0)
  return {
    strategy: response.strategy,
    allocated: response.status === 'ALLOCATED',
    lines,
    distanceKm: Math.round(distance),
    explanation: explain(response.strategy, response, sources),
    isTierDefault,
  }
}

/** Warehouses and batches from the API, and the three strategies compared by really asking the backend. */
export function useWarehouses() {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [batches, setBatches] = useState<Batch[]>([])
  const [loaded, setLoaded] = useState(false)
  const [plans, setPlans] = useState<Plan[] | null>(null)
  const [compared, setCompared] = useState<Order | null>(null) // what the plans were computed for
  const [busy, setBusy] = useState<Busy>('idle')
  const [progress, setProgress] = useState('')
  const [error, setError] = useState<unknown>(null)

  const load = useCallback(async () => {
    try {
      const [loadedWarehouses, loadedBatches] = await Promise.all([api.listWarehouses(), api.listBatches()])
      setWarehouses(loadedWarehouses.map(toWarehouse))
      setBatches(loadedBatches.map(toBatch))
    } catch (failure) {
      setError(failure)
    } finally {
      setLoaded(true)
    }
  }, [])

  useEffect(() => {
    // oxlint-disable-next-line react/set-state-in-effect -- loads on mount; the state is set after the response arrives
    void load()
  }, [load])

  const skus = [...new Set(batches.map((b) => b.sku))].sort((a, b) => a.localeCompare(b))

  /**
   * One real call per strategy. A real allocation takes stock, so the demo data is reset before each call: all three start
   * from the same stock, and the stock shown afterwards is the seed again. The first call names no strategy, so the backend
   * says which one the customer tier picks.
   */
  async function compare(order: Order) {
    setError(null)
    setBusy('comparing')
    try {
      setProgress('Resetting the demo data…')
      await api.resetDemo()
      const [startWarehouses, startBatches] = await Promise.all([api.listWarehouses(), api.listBatches(order.sku)])
      const context = { warehouses: startWarehouses.map(toWarehouse), batches: startBatches.map(toBatch) }
      const request = { sku: order.sku, quantity: order.quantity, lat: order.delivery.lat, lon: order.delivery.lon, tier: order.tier }

      setProgress('Asking with the customer tier’s default strategy…')
      const first = await api.fulfil({ ...request, idempotencyKey: newKey() })
      const results = new Map<Strategy, Plan>()
      results.set(first.fulfilment.strategy, toPlan(first.fulfilment, order, context.warehouses, context.batches, true))

      for (const strategy of STRATEGIES.filter((s) => s !== first.fulfilment.strategy)) {
        setProgress(`Asking ${strategy}…`)
        await api.resetDemo()
        const answer = await api.fulfil({ ...request, strategy, idempotencyKey: newKey() })
        results.set(strategy, toPlan(answer.fulfilment, order, context.warehouses, context.batches, false))
      }

      await api.resetDemo()
      await load()
      setPlans(STRATEGIES.map((strategy) => results.get(strategy)!))
      setCompared(order)
    } catch (failure) {
      setError(failure)
      await load() // whatever happened, show the data as it is now
    } finally {
      setBusy('idle')
      setProgress('')
    }
  }

  async function reset() {
    setError(null)
    setBusy('resetting')
    try {
      await api.resetDemo()
      await load()
      setPlans(null)
      setCompared(null)
    } catch (failure) {
      setError(failure)
    } finally {
      setBusy('idle')
    }
  }

  return { warehouses, batches, skus, loaded, plans, compared, busy, progress, error, compare, reset }
}
