import type { Batch } from '../../api/domain'

/** "b1", "b2", … per SKU, in the order the batches are listed: short enough for the result cards. The full id is a tooltip. */
export function batchNames(batches: Batch[]): Map<string, string> {
  const names = new Map<string, string>()
  const perSku = new Map<string, number>()
  for (const batch of batches) {
    const count = (perSku.get(batch.sku) ?? 0) + 1
    perSku.set(batch.sku, count)
    names.set(batch.id, `b${count}`)
  }
  return names
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/** "2026-12-09" → "09 Dec". Read from the text, so no time zone can move the day. */
export function compactDate(isoDate: string): string {
  const [, month, day] = isoDate.split('-')
  return `${day} ${MONTHS[Number(month) - 1] ?? month}`
}
