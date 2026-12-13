import { useState } from 'react'
import { useRetryCountdown } from '../../api/useRetryCountdown'
import { ErrorBanner, NoticeBanner } from '../../components/ErrorBanner'
import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { DEFAULT_DELIVERY } from '../../api/domain'
import type { Point, Strategy } from '../../api/domain'
import { BatchesCard } from './BatchesCard'
import { MapCard } from './MapCard'
import { OrderCard } from './OrderCard'
import type { OrderForm } from './OrderCard'
import { batchNames } from './labels'
import { StrategyCard } from './StrategyCard'
import { useWarehouses } from './useWarehouses'
import styles from './WarehousesPage.module.css'

const STRATEGIES: Strategy[] = ['NEAREST', 'FEFO', 'SPLIT']
const DEFAULT_FORM: OrderForm = { sku: 'MILK-1L', quantity: '60', tier: 'PRIORITY' }

export function WarehousesPage({ backendUp }: { backendUp: boolean }) {
  const [form, setForm] = useState(DEFAULT_FORM)
  const [delivery, setDelivery] = useState<Point>(DEFAULT_DELIVERY)
  const data = useWarehouses()
  const busy = data.busy !== 'idle'
  const waitSeconds = useRetryCountdown(data.error)
  const names = batchNames(data.batches)

  // the SKU in the form, or the first one the backend has when that one does not exist
  const sku = data.skus.includes(form.sku) ? form.sku : (data.skus[0] ?? '')
  const outdated =
    data.compared !== null &&
    (sku !== data.compared.sku ||
      Number(form.quantity) !== data.compared.quantity ||
      form.tier !== data.compared.tier ||
      delivery !== data.compared.delivery)

  function compare() {
    void data.compare({ sku, quantity: Number(form.quantity), tier: form.tier, delivery })
  }

  async function reset() {
    setForm(DEFAULT_FORM)
    setDelivery(DEFAULT_DELIVERY)
    await data.reset()
  }

  return (
    <div className={styles.page}>
      <PageHeader title="Warehouse strategies" subtitle="NEAREST ships from one close warehouse, FEFO ships what expires first, SPLIT combines warehouses." />

      <div className={styles.columns}>
        {/* the pin is locked while the backend is asked, like the form */}
        <MapCard warehouses={data.warehouses} plans={data.plans} delivery={delivery} onChange={(point) => !busy && backendUp && setDelivery(point)} />
        <div className={styles.right}>
          <OrderCard
            form={{ ...form, sku }}
            skus={data.skus}
            comparing={busy}
            disabled={!backendUp}
            waiting={waitSeconds > 0}
            onChange={setForm}
            onCompare={compare}
            onReset={reset}
          />
          {data.busy === 'comparing' && (
            <p className={styles.outdated} role="status">
              {data.progress}
            </p>
          )}
          {data.error !== null && <ErrorBanner error={data.error} />}
          {data.loaded && data.warehouses.length === 0 && data.error === null && (
            <NoticeBanner>No warehouses yet. Start the backend with the demo profile to load the demo data.</NoticeBanner>
          )}
          {outdated && !busy && (
            <p className={styles.outdated} role="status">
              The order changed. Compare strategies again to update the results below.
            </p>
          )}
          <div className={`${styles.results} ${outdated ? styles.faded : ''}`} aria-busy={busy}>
            {STRATEGIES.map((strategy) => (
              <StrategyCard key={strategy} strategy={strategy} plan={data.plans?.find((plan) => plan.strategy === strategy) ?? null} batchNames={names} />
            ))}
          </div>
          {data.plans && (
            <p className={styles.caption}>
              Each strategy was asked on the same fresh stock: the demo data is reset before every call and once more at the end, so
              the table below shows the stock the comparison started from.
            </p>
          )}
          <BatchesCard batches={data.batches.filter((batch) => batch.sku === sku)} warehouses={data.warehouses} batchNames={names} />
        </div>
      </div>

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
