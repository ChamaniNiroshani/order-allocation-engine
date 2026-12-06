import { ErrorBanner, NoticeBanner } from '../../components/ErrorBanner'
import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { CheckoutForm } from './CheckoutForm'
import { RecentCheckouts } from './RecentCheckouts'
import { ReplayBanner } from './ReplayBanner'
import { StockStrip } from './StockStrip'
import { TimelineCard } from './TimelineCard'
import { useCheckoutFlow } from './useCheckoutFlow'
import styles from './CheckoutPage.module.css'

export function CheckoutPage({ backendUp }: { backendUp: boolean }) {
  const flow = useCheckoutFlow()
  const { current, earlier, phase, transitions, status, retry } = flow
  // a checkout joins the table once it has finished
  const finished = phase === 'done' && current ? [current, ...earlier] : earlier

  return (
    <div className={styles.page}>
      <PageHeader title="Checkout saga" subtitle="Each step commits on its own. If payment fails, the reservation is released." />

      <div className={styles.columns}>
        <CheckoutForm
          items={flow.items}
          itemsLoaded={flow.itemsLoaded}
          running={phase === 'running'}
          retrying={retry === 'sending'}
          disabled={!backendUp}
          idempotencyKey={flow.idempotencyKey}
          newItemStock={flow.newItemStock}
          onCheckout={flow.start}
          onRetry={flow.retrySameKey}
          onNewItem={flow.createItem}
        />
        <TimelineCard current={current} earlier={earlier} phase={phase} status={status} transitions={transitions} retryStatus={flow.retryStatus} />
      </div>

      {flow.error !== null && <ErrorBanner error={flow.error} />}
      {flow.notice && <NoticeBanner>{flow.notice}</NoticeBanner>}
      {retry === 'replayed' && flow.idempotencyKey && <ReplayBanner idempotencyKey={flow.idempotencyKey} />}
      <StockStrip checkout={current} stockBefore={flow.stockBefore} phase={phase} status={status} />
      <RecentCheckouts checkouts={finished.slice(0, 5)} />

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
