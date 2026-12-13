import type { SubmitEvent } from 'react'
import { Button } from '../../components/Button'
import { Card } from '../../components/Card'
import { ChevronDownIcon, ResetIcon, ScaleIcon } from '../../components/icons'
import { NumberField } from '../../components/NumberField'
import { Segmented } from '../../components/Segmented'
import type { Tier } from '../../api/domain'
import styles from './OrderCard.module.css'

const TIERS = [
  { value: 'PRIORITY', label: 'Priority' },
  { value: 'STANDARD', label: 'Standard' },
] as const

export interface OrderForm {
  sku: string
  quantity: string
  tier: Tier
}

interface Props {
  form: OrderForm
  skus: string[]
  comparing: boolean
  disabled: boolean
  /** Rate limited: nothing can be sent yet. */
  waiting: boolean
  onChange: (form: OrderForm) => void
  onCompare: () => void
  onReset: () => void
}

export function OrderCard({ form, skus, comparing, disabled, waiting, onChange, onCompare, onReset }: Props) {
  const locked = disabled || comparing

  function handleSubmit(event: SubmitEvent) {
    event.preventDefault()
    onCompare()
  }

  return (
    <Card label="Order" className={styles.card}>
      <h2>Order</h2>
      <form onSubmit={handleSubmit}>
        <div className={styles.fields}>
          <div className={styles.sku}>
            <label className={styles.label} htmlFor="sku">
              SKU
            </label>
            <div className={styles.select}>
              <select id="sku" value={form.sku} disabled={locked} onChange={(e) => onChange({ ...form, sku: e.target.value })}>
                {skus.map((sku) => (
                  <option key={sku}>{sku}</option>
                ))}
              </select>
              <ChevronDownIcon size={16} />
            </div>
          </div>
          <NumberField
            id="warehouse-quantity"
            label="Quantity"
            min={1}
            max={10000}
            value={form.quantity}
            disabled={locked}
            className={styles.quantity}
            onChange={(quantity) => onChange({ ...form, quantity })}
          />
          <Segmented
            name="tier"
            label="Customer Tier"
            options={TIERS}
            value={form.tier}
            disabled={locked}
            className={styles.tier}
            onChange={(tier) => onChange({ ...form, tier })}
          />
        </div>
        <div className={styles.actions}>
          <Button type="submit" loading={comparing} disabled={disabled || waiting || skus.length === 0} icon={<ScaleIcon size={18} />}>
            Compare strategies
          </Button>
          <Button variant="secondary" disabled={locked || waiting} onClick={onReset} icon={<ResetIcon size={18} />}>
            Reset demo data
          </Button>
        </div>
      </form>
    </Card>
  )
}
