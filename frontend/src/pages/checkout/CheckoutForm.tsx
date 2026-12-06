import { useState } from 'react'
import type { SubmitEvent } from 'react'
import { Button } from '../../components/Button'
import { Card } from '../../components/Card'
import { CheckIcon, ChevronDownIcon, CopyIcon, PlayIcon, ResetIcon } from '../../components/icons'
import { NumberField } from '../../components/NumberField'
import { Segmented } from '../../components/Segmented'
import { OUTCOMES } from '../../mocks/checkout'
import type { MockItem, PaymentOutcome } from '../../mocks/checkout'
import styles from './CheckoutForm.module.css'

interface Props {
  items: MockItem[]
  running: boolean
  retrying: boolean
  disabled: boolean
  idempotencyKey: string
  onCheckout: (itemCode: string, quantity: number, outcome: PaymentOutcome) => void
  onRetry: () => void
}

export function CheckoutForm({ items, running, retrying, disabled, idempotencyKey, onCheckout, onRetry }: Props) {
  const [itemCode, setItemCode] = useState(items[0].code)
  const [quantity, setQuantity] = useState('5')
  const [outcome, setOutcome] = useState<PaymentOutcome>('approve')
  const [copiedKey, setCopiedKey] = useState<string | null>(null)
  const locked = disabled || running || retrying
  const item = items.find((i) => i.code === itemCode)!

  function handleSubmit(event: SubmitEvent) {
    event.preventDefault()
    onCheckout(itemCode, Number(quantity), outcome)
  }

  async function copyKey() {
    try {
      await navigator.clipboard.writeText(idempotencyKey)
      setCopiedKey(idempotencyKey)
    } catch {
      setCopiedKey(null) // clipboard blocked: the key is still on screen to select by hand
    }
  }

  return (
    <Card label="New checkout" className={styles.card}>
      <h2>New checkout</h2>
      <form className={styles.form} onSubmit={handleSubmit}>
        <div className={styles.field}>
          <label className={styles.label} htmlFor="item">
            Item
          </label>
          {/* the real <select> lies invisibly on top, so the box can show a stock pill */}
          <div className={styles.select}>
            <span className={styles.itemName}>
              {item.code} — {item.name}
            </span>
            <span className={styles.stock}>Stock: {item.available}</span>
            <ChevronDownIcon size={16} />
            <select id="item" value={itemCode} disabled={locked} onChange={(e) => setItemCode(e.target.value)}>
              {items.map((option) => (
                <option key={option.code} value={option.code}>
                  {option.code} — {option.name} (stock: {option.available})
                </option>
              ))}
            </select>
          </div>
        </div>

        <NumberField id="checkout-quantity" label="Quantity" min={1} max={1000} value={quantity} disabled={locked} onChange={setQuantity} />

        <Segmented name="outcome" label="Payment outcome" options={OUTCOMES} value={outcome} disabled={locked} className={styles.outcome} onChange={setOutcome} />

        <Button type="submit" loading={running} disabled={disabled || retrying} icon={<PlayIcon size={18} />}>
          Checkout
        </Button>
      </form>

      <div className={styles.keyBlock}>
        <span className={styles.label}>Idempotency-Key</span>
        <div className={styles.keyBox}>
          <code className="mono">{idempotencyKey}</code>
          <button type="button" aria-label="Copy Idempotency-Key" onClick={copyKey}>
            {copiedKey === idempotencyKey ? <CheckIcon size={18} /> : <CopyIcon size={18} />}
          </button>
        </div>
        {/* allowed while the checkout runs: that is the case the backend answers with 202 */}
        <Button variant="secondary" loading={retrying} disabled={disabled} icon={<ResetIcon size={18} />} onClick={onRetry}>
          Retry with same key
        </Button>
      </div>
    </Card>
  )
}
