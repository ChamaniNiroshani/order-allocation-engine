import type { Point } from '../../api/domain'

/**
 * Straight-line distance, only to show "Total distance" on a result card. The backend decides what is nearest (Haversine.java);
 * this repeats the formula for display and never chooses anything.
 */
export function distanceKm(a: Point, b: Point): number {
  const rad = (deg: number) => (deg * Math.PI) / 180
  const h = Math.sin(rad(b.lat - a.lat) / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(rad(b.lon - a.lon) / 2) ** 2
  return 2 * 6371 * Math.asin(Math.sqrt(h))
}
