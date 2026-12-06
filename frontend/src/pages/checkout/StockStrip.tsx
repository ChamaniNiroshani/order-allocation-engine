import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import { unitsText } from '../../api/domain'
import type { Checkout, SagaStatus } from '../../api/domain'
import { stockAt } from '../../mocks/checkout'
import type { Phase } from './useMockCheckout'
import styles from './StockStrip.module.css'

function verdict(checkout: Checkout, status: SagaStatus): string {
  if (status === 'CONFIRMED') return `${unitsText(checkout.quantity)} sold, nothing left reserved`
  if (status === 'FAILED') return 'Nothing was reserved'
  return 'Compensation released everything'
}

interface Props {
  checkout: Checkout
  phase: Phase
  status: SagaStatus
}

export function StockStrip({ checkout, phase, status }: Props) {
  const stock = stockAt(checkout, status)
  const done = phase === 'done'

  return (
    <Card label="Stock check" className={`${styles.strip} ${done ? styles.settled : ''}`}>
      <h2>Stock check</h2>
      <p className={styles.numbers}>
        <span>Stock before: {checkout.stockBefore}</span>
        <span>after: {stock.available}</span>
        <span>reserved: {stock.reserved}</span>
      </p>
      <p className={`${styles.verdict} ${done ? '' : styles.pending}`} role="status">
        {done && <Mark kind="check" size={20} />}
        {done ? verdict(checkout, status) : 'Saga in progress…'}
      </p>
    </Card>
  )
}
