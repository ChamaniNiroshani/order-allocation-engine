import { useEffect, useState } from 'react'
import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { DEFAULT_DELIVERY, TIER_DEFAULT } from '../../api/domain'
import type { Point, Sku, Tier } from '../../api/domain'
import { BATCHES, planAll } from '../../mocks/warehouses'
import { BatchesCard } from './BatchesCard'
import { MapCard } from './MapCard'
import { OrderCard } from './OrderCard'
import type { OrderForm } from './OrderCard'
import { StrategyCard } from './StrategyCard'
import styles from './WarehousesPage.module.css'

interface Compared {
  sku: Sku
  quantity: number
  tier: Tier
  delivery: Point
}

const DEFAULT_FORM: OrderForm = { sku: 'RICE-5KG', quantity: '120', tier: 'PRIORITY' }
const DEFAULT_COMPARED: Compared = { sku: 'RICE-5KG', quantity: 120, tier: 'PRIORITY', delivery: DEFAULT_DELIVERY }

export function WarehousesPage({ backendUp }: { backendUp: boolean }) {
  const [form, setForm] = useState(DEFAULT_FORM)
  const [delivery, setDelivery] = useState<Point>(DEFAULT_DELIVERY)
  const [compared, setCompared] = useState(DEFAULT_COMPARED) // what the result cards were computed from
  const [comparing, setComparing] = useState(false)

  // stands in for the request time; replace with the API call
  useEffect(() => {
    if (!comparing) return
    const timer = setTimeout(() => {
      setCompared({ sku: form.sku, quantity: Number(form.quantity), tier: form.tier, delivery })
      setComparing(false)
    }, 600)
    return () => clearTimeout(timer)
  }, [comparing, form, delivery])

  // a comparison is a dry run: it reserves nothing, so all three see the same stock
  const plans = planAll(compared.sku, compared.quantity, compared.delivery)
  const outdated =
    form.sku !== compared.sku ||
    Number(form.quantity) !== compared.quantity ||
    form.tier !== compared.tier ||
    delivery !== compared.delivery

  function reset() {
    setForm(DEFAULT_FORM)
    setDelivery(DEFAULT_DELIVERY)
    setCompared(DEFAULT_COMPARED)
  }

  return (
    <div className={styles.page}>
      <PageHeader title="Warehouse strategies" subtitle="NEAREST ships from one close warehouse, FEFO ships what expires first, SPLIT combines warehouses." />

      <div className={styles.columns}>
        {/* the pin is locked while a comparison runs, like the form */}
        <MapCard delivery={delivery} onChange={(point) => !comparing && backendUp && setDelivery(point)} />
        <div className={styles.right}>
          <OrderCard form={form} comparing={comparing} disabled={!backendUp} onChange={setForm} onCompare={() => setComparing(true)} onReset={reset} />
          {outdated && !comparing && (
            <p className={styles.outdated} role="status">
              The order changed. Compare strategies again to update the results below.
            </p>
          )}
          <div className={`${styles.results} ${outdated ? styles.faded : ''}`} aria-busy={comparing}>
            {plans.map((plan) => (
              <StrategyCard key={plan.strategy} plan={plan} isTierDefault={TIER_DEFAULT[compared.tier] === plan.strategy} />
            ))}
          </div>
          <BatchesCard batches={BATCHES.filter((batch) => batch.sku === form.sku)} />
        </div>
      </div>

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
