import { useState } from 'react'
import { useRetryCountdown } from '../../api/useRetryCountdown'
import { ErrorBanner, NoticeBanner } from '../../components/ErrorBanner'
import { finalStatus } from '../../api/domain'
import type { Checkout, SagaStatus, Transition } from '../../api/domain'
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
  const { current, earlier, phase, retry } = flow
  const waitSeconds = useRetryCountdown(flow.error)
  // a checkout joins the table once it has finished
  const finished = phase === 'done' && current ? [current, ...earlier] : earlier
  const recent = finished.slice(0, 5)

  // The timeline shows one order: the one clicked in the table, otherwise the latest (the running one, or the last finished).
  const [pickedId, setPickedId] = useState<string | null>(null)
  const picked = recent.find((checkout) => checkout.orderId === pickedId)
  const showsOther = picked !== undefined && picked !== current
  const checkout: Checkout | null = showsOther ? picked : current
  const transitions: Transition[] = showsOther ? picked.transitions : flow.transitions
  const status: SagaStatus = showsOther ? finalStatus(picked) : flow.status
  const timelinePhase = showsOther ? 'done' : phase
  const selectedId = checkout?.orderId ?? null

  function start(...args: Parameters<typeof flow.start>) {
    setPickedId(null) // a new checkout selects the new order
    return flow.start(...args)
  }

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
          waiting={waitSeconds > 0}
          idempotencyKey={flow.idempotencyKey}
          newItemStock={flow.newItemStock}
          onCheckout={start}
          onRetry={flow.retrySameKey}
          onNewItem={flow.createItem}
        />
        <TimelineCard
          checkout={checkout}
          phase={timelinePhase}
          status={status}
          transitions={transitions}
          retryStatus={showsOther ? null : flow.retryStatus}
        />
      </div>

      {flow.error !== null && <ErrorBanner error={flow.error} />}
      {flow.notice && <NoticeBanner>{flow.notice}</NoticeBanner>}
      {retry === 'replayed' && flow.idempotencyKey && <ReplayBanner idempotencyKey={flow.idempotencyKey} />}
      <StockStrip checkout={current} stockBefore={flow.stockBefore} phase={phase} status={status} />
      <RecentCheckouts checkouts={recent} selectedId={selectedId} onSelect={setPickedId} />

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
