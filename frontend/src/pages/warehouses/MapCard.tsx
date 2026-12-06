import type { KeyboardEvent, MouseEvent } from 'react'
import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import { WAREHOUSES } from '../../mocks/warehouses'
import type { Point } from '../../mocks/warehouses'
import { WAREHOUSE_COLOR } from './colors'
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

const LABELS = { Colombo: { dx: 10, dy: 1, w: 62 }, Kandy: { dx: 15, dy: -28, w: 50 }, Galle: { dx: 9, dy: -4, w: 44 } }

interface Props {
  delivery: Point
  onChange: (point: Point) => void
}

export function MapCard({ delivery, onChange }: Props) {
  const dx = x(delivery.lon)
  const dy = y(delivery.lat)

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
          {WAREHOUSES.map((w) => (
            <line key={w.name} x1={x(w.lon)} y1={y(w.lat) - 8} x2={dx} y2={dy - 8} stroke={WAREHOUSE_COLOR[w.name]} strokeWidth="1.3" strokeDasharray="5 4" />
          ))}
          {WAREHOUSES.map((w) => {
            const label = LABELS[w.name]
            return (
              <g key={w.name} transform={`translate(${x(w.lon)} ${y(w.lat)})`}>
                <path d={PIN} fill={WAREHOUSE_COLOR[w.name]} />
                <path d="M-5.5 -20.500 0 -25l5.500 4.500V-14h-11Z" fill="#fff" />
                <path d="M-2 -19h4v5h-4z" fill={WAREHOUSE_COLOR[w.name]} />
                <rect className={styles.labelBox} x={label.dx} y={label.dy} width={label.w} height="28" rx="6" />
                <text className={styles.label} x={label.dx + label.w / 2} y={label.dy + 18}>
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
          {WAREHOUSES.map((w) => (
            <li key={w.name}>
              <span style={{ background: WAREHOUSE_COLOR[w.name] }} />
              {w.name}
            </li>
          ))}
        </ul>
      </div>
      <p className={styles.note}>
        <Mark kind="info" size={18} />
        Click the map to set a delivery point
      </p>
    </Card>
  )
}
