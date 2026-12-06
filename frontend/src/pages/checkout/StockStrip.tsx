import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import { unitsText } from '../../api/domain'
import type { Checkout, SagaStatus, StockLevel } from '../../api/domain'
import type { Phase } from './useCheckoutFlow'
import styles from './StockStrip.module.css'

/** Compares the stock the backend reported before and after, so the check is a measurement and not arithmetic. */
function verdict(checkout: Checkout, status: SagaStatus): { text: string; ok: boolean } {
  const { stockBefore: before, stockAfter: after, quantity } = checkout
  const reservedBack = after.reserved === before.reserved
  if (status === 'CONFIRMED') {
    const sold = before.available - after.available
    return sold === quantity && reservedBack
      ? { text: `${unitsText(quantity)} sold, nothing left reserved`, ok: true }
      : { text: `Stock moved by ${sold} units, not ${quantity}`, ok: false }
  }
  const unchanged = after.available === before.available && reservedBack
  if (status === 'FAILED') {
    return unchanged ? { text: 'Nothing was reserved', ok: true } : { text: 'Stock changed although nothing was reserved', ok: false }
  }
  return unchanged ? { text: 'Compensation released everything', ok: true } : { text: 'Stock does not match what it was before', ok: false }
}

interface Props {
  checkout: Checkout | null
  stockBefore: StockLevel | null
  phase: Phase
  status: SagaStatus
}

export function StockStrip({ checkout, stockBefore, phase, status }: Props) {
  const done = phase === 'done' && checkout !== null
  const after = done ? checkout.stockAfter : null
  const result = done ? verdict(checkout, status) : null

  return (
    <Card label="Stock check" className={`${styles.strip} ${result?.ok ? styles.settled : ''}`}>
      <h2>Stock check</h2>
      <p className={styles.numbers}>
        <span>Stock before: {stockBefore?.available ?? '–'}</span>
        <span>after: {after?.available ?? '–'}</span>
        <span>reserved: {after?.reserved ?? '–'}</span>
      </p>
      <p className={`${styles.verdict} ${result?.ok ? '' : styles.pending}`} role="status">
        {result?.ok && <Mark kind="check" size={20} />}
        {result ? result.text : phase === 'running' ? 'Saga in progress…' : 'No checkout yet'}
      </p>
    </Card>
  )
}
