import type { KeyboardEvent, MouseEvent } from 'react'
import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import type { Plan, Point, Strategy, Warehouse } from '../../api/domain'
import { STRATEGY_COLORS, warehouseColors } from './colors'
import styles from './MapCard.module.css'

// simplified coastline as [lon, lat], enough to recognise the island; not for measuring
const COAST: [number, number][] = [
  [80.23, 9.83], [80.45, 9.66], [80.62, 9.5], [80.8, 9.33], [80.93, 9.08], [81.02, 8.93], [81.17, 8.7], [81.22, 8.56],
  [81.31, 8.52], [81.25, 8.42], [81.38, 8.42], [81.43, 8.18], [81.6, 7.95], [81.7, 7.74], [81.73, 7.65], [81.82, 7.4],
  [81.87, 7.17], [81.88, 6.9], [81.83, 6.68], [81.7, 6.46], [81.52, 6.31], [81.3, 6.21], [81.12, 6.12], [80.86, 6.03],
  [80.68, 5.96], [80.59, 5.92], [80.42, 5.96], [80.22, 6.03], [80.1, 6.14], [80.01, 6.34], [79.96, 6.57], [79.88, 6.8],
  [79.85, 6.95], [79.83, 7.2], [79.8, 7.52], [79.78, 7.85], [79.73, 8.08], [79.7, 8.22], [79.76, 8.24], [79.8, 8.04],
  [79.84, 8.2], [79.82, 8.42], [79.91, 8.55], [79.9, 8.8], [79.93, 8.98], [80.06, 9.1], [80.11, 9.28], [80.13, 9.4],
  [80.3, 9.46], [80.42, 9.55], [80.2, 9.55], [80.08, 9.5], [79.95, 9.63], [79.97, 9.78],
]
const WIDTH = 285
const HEIGHT = 508
const SCALE = 119.4 // pixels per degree of latitude
const LON_SCALE = SCALE * 0.991 // cos(7.8°)

const x = (lon: number) => 16 + (lon - 79.7) * LON_SCALE
const y = (lat: number) => 28 + (9.83 - lat) * SCALE
const clamp = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v))
const toPoint = (px: number, py: number): Point => ({
  lon: clamp(79.7 + (px - 16) / LON_SCALE, 79.7, 81.9),
  lat: clamp(9.83 - (py - 28) / SCALE, 5.92, 9.83),
})

const PIN = 'M0 0C-3 -7 -11 -12 -11 -19A11 11 0 1 1 11 -19C11 -12 3 -7 0 0Z'

const STRATEGIES: Strategy[] = ['NEAREST', 'FEFO', 'SPLIT']
/** Lines of different strategies that share a warehouse are drawn this many pixels apart, so none hides another. */
const LINE_GAP = 3.5

interface Props {
  warehouses: Warehouse[]
  /** What each strategy decided; null until compared. Only the warehouses an ALLOCATED plan used get a line. */
  plans: Plan[] | null
  delivery: Point
  onChange: (point: Point) => void
}

export function MapCard({ warehouses, plans, delivery, onChange }: Props) {
  const colors = warehouseColors(warehouses)
  const dx = x(delivery.lon)
  const dy = y(delivery.lat)

  // one line per strategy and warehouse it shipped from, shifted sideways by the strategy's place so overlaps stay visible
  const routes = STRATEGIES.flatMap((strategy, index) => {
    const plan = plans?.find((p) => p.strategy === strategy)
    if (!plan?.allocated) return []
    const used = new Set(plan.lines.map((line) => line.warehouseName))
    return warehouses
      .filter((w) => used.has(w.name))
      .map((w) => {
        const x1 = x(w.lon)
        const y1 = y(w.lat) - 8
        const length = Math.hypot(dx - x1, dy - 8 - y1) || 1
        const shift = (index - 1) * LINE_GAP
        const ox = (-(dy - 8 - y1) / length) * shift
        const oy = ((dx - x1) / length) * shift
        return { key: `${strategy}-${w.id}`, strategy, x1: x1 + ox, y1: y1 + oy, x2: dx + ox, y2: dy - 8 + oy }
      })
  })

  function handleClick(event: MouseEvent<SVGSVGElement>) {
    const box = event.currentTarget.getBoundingClientRect()
    const unit = WIDTH / box.width
    onChange(toPoint((event.clientX - box.left) * unit, (event.clientY - box.top) * unit))
  }

  function handleKey(event: KeyboardEvent) {
    const moves: Record<string, [number, number]> = { ArrowLeft: [-6, 0], ArrowRight: [6, 0], ArrowUp: [0, -6], ArrowDown: [0, 6] }
    const move = moves[event.key]
    if (!move) return
    event.preventDefault()
    onChange(toPoint(dx + move[0], dy + move[1]))
  }

  return (
    <Card label="Sri Lanka Warehouses" className={styles.card}>
      <h2 className={styles.title}>Sri Lanka Warehouses</h2>
      <div className={styles.mapBox}>
        <svg
          className={styles.map}
          viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
          tabIndex={0}
          role="application"
          aria-label={`Map. Delivery point at ${delivery.lat.toFixed(2)}, ${delivery.lon.toFixed(2)}. Click or use the arrow keys to move it.`}
          onClick={handleClick}
          onKeyDown={handleKey}
        >
          <polygon className={styles.coast} points={COAST.map(([lon, lat]) => `${x(lon)},${y(lat)}`).join(' ')} />
          {routes.map((r) => (
            <line key={r.key} x1={r.x1} y1={r.y1} x2={r.x2} y2={r.y2} stroke={STRATEGY_COLORS[r.strategy]} strokeWidth="1.8" strokeDasharray="5 4" />
          ))}
          {warehouses.map((w) => {
            const labelWidth = w.name.length * 7 + 16
            return (
              <g key={w.id} transform={`translate(${x(w.lon)} ${y(w.lat)})`}>
                <path d={PIN} fill={colors.get(w.id)} />
                <path d="M-5.5 -20.500 0 -25l5.500 4.500V-14h-11Z" fill="#fff" />
                <path d="M-2 -19h4v5h-4z" fill={colors.get(w.id)} />
                <rect className={styles.labelBox} x="12" y="-12" width={labelWidth} height="26" rx="6" />
                <text className={styles.label} x={12 + labelWidth / 2} y="5">
                  {w.name}
                </text>
              </g>
            )
          })}
          <g transform={`translate(${dx} ${dy})`}>
            <path d={PIN} fill="#e64543" />
            <circle cy="-19" r="4" fill="#fff" />
            {/* kept inside the map when the pin is near an edge */}
            <g transform={`translate(${clamp(0, 36 - dx, WIDTH - 36 - dx)} ${dy < 90 ? 52 : 0})`}>
              <rect className={styles.labelBox} x="-33" y="-75" width="66" height="42" rx="6" />
              <text className={styles.label} y="-58">Delivery</text>
              <text className={styles.label} y="-42">Point</text>
            </g>
          </g>
        </svg>
        <ul className={styles.legend}>
          {warehouses.map((w) => (
            <li key={w.id}>
              <span style={{ background: colors.get(w.id) }} />
              {w.name}
            </li>
          ))}
        </ul>
      </div>
      {plans !== null && (
        <ul className={styles.routes} aria-label="Line colours">
          {STRATEGIES.map((strategy) => (
            <li key={strategy}>
              <svg width="22" height="6" aria-hidden="true">
                <line x1="0" y1="3" x2="22" y2="3" stroke={STRATEGY_COLORS[strategy]} strokeWidth="2.2" strokeDasharray="5 3" />
              </svg>
              {strategy}
            </li>
          ))}
        </ul>
      )}
      <p className={styles.note}>
        <Mark kind="info" size={18} />
        Click the map to set a delivery point
      </p>
    </Card>
  )
}
