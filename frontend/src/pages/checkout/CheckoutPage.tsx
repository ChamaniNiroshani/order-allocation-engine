import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { CheckoutForm } from './CheckoutForm'
import { RecentCheckouts } from './RecentCheckouts'
import { ReplayBanner } from './ReplayBanner'
import { StockStrip } from './StockStrip'
import { TimelineCard } from './TimelineCard'
import { useMockCheckout } from './useMockCheckout'
import styles from './CheckoutPage.module.css'

export function CheckoutPage({ backendUp }: { backendUp: boolean }) {
  const { items, current, earlier, phase, transitions, status, retry, start, retrySameKey } = useMockCheckout()
  // a checkout joins the table once it has finished
  const finished = phase === 'done' ? [current, ...earlier] : earlier

  return (
    <div className={styles.page}>
      <PageHeader title="Checkout saga" subtitle="Each step commits on its own. If payment fails, the reservation is released." />

      <div className={styles.columns}>
        <CheckoutForm
          items={items}
          running={phase === 'running'}
          retrying={retry === 'sending'}
          disabled={!backendUp}
          idempotencyKey={current.idempotencyKey}
          onCheckout={start}
          onRetry={retrySameKey}
        />
        <TimelineCard current={current} earlier={earlier} phase={phase} status={status} transitions={transitions} retry={retry} />
      </div>

      {retry === 'replayed' && <ReplayBanner idempotencyKey={current.idempotencyKey} />}
      <StockStrip checkout={current} phase={phase} status={status} />
      <RecentCheckouts checkouts={finished.slice(0, 5)} />

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
