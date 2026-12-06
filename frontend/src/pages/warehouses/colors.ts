import type { Strategy, Warehouse } from '../../api/domain'

const KNOWN: Record<string, string> = { Colombo: '#169a4d', Kandy: '#1d71fc', Galle: '#732acb' }
const SPARE = ['#e08a0b', '#0f9bb0', '#c2185b', '#5d6b82']

/** One colour per warehouse, the same on the map, the legend and the stock table. */
export function warehouseColors(warehouses: Warehouse[]): Map<string, string> {
  const colors = new Map<string, string>()
  let spare = 0
  for (const warehouse of warehouses) {
    colors.set(warehouse.id, KNOWN[warehouse.name] ?? SPARE[spare++ % SPARE.length])
  }
  return colors
}

/** One colour per strategy: the top border of its result card and its lines on the map. */
export const STRATEGY_COLORS: Record<Strategy, string> = { NEAREST: '#178d3d', FEFO: '#1457f8', SPLIT: '#732acb' }
