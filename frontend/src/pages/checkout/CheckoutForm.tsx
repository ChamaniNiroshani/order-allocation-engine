import { useState } from 'react'
import type { SubmitEvent } from 'react'
import { Button } from '../../components/Button'
import { Card } from '../../components/Card'
import { CheckIcon, ChevronDownIcon, CopyIcon, PlayIcon, ResetIcon } from '../../components/icons'
import { NumberField } from '../../components/NumberField'
import { Segmented } from '../../components/Segmented'
import { OUTCOMES, shortId } from '../../api/domain'
import type { PaymentOutcome, StockItem } from '../../api/domain'
import styles from './CheckoutForm.module.css'

interface Props {
  items: StockItem[]
  itemsLoaded: boolean
  running: boolean
  retrying: boolean
  disabled: boolean
  /** Rate limited: nothing can be sent yet. */
  waiting: boolean
  idempotencyKey: string | null
  newItemStock: number
  onCheckout: (itemId: string, quantity: number, outcome: PaymentOutcome) => void
  onRetry: () => void
  onNewItem: () => Promise<string | undefined>
}

export function CheckoutForm(props: Props) {
  const { items, itemsLoaded, running, retrying, disabled, waiting, idempotencyKey, newItemStock, onCheckout, onRetry, onNewItem } = props
  const [chosenId, setChosenId] = useState('')
  const [quantity, setQuantity] = useState('5')
  const [outcome, setOutcome] = useState<PaymentOutcome>('approve')
  const [copiedKey, setCopiedKey] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)
  const locked = disabled || running || retrying || creating

  // Newest first, as the backend lists them, but sold-out items go to the bottom (still selectable). Array.sort is stable.
  const sorted = [...items].sort((a, b) => Number(a.available === 0) - Number(b.available === 0))
  // the chosen item, or the newest one with stock until something is chosen (or the chosen one is gone)
  const item = sorted.find((i) => i.itemId === chosenId) ?? sorted[0]

  function handleSubmit(event: SubmitEvent) {
    event.preventDefault()
    if (item) onCheckout(item.itemId, Number(quantity), outcome)
  }

  async function handleNewItem() {
    setCreating(true)
    const id = await onNewItem()
    if (id) setChosenId(id)
    setCreating(false)
  }

  async function copyKey() {
    if (!idempotencyKey) return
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
          <div className={styles.labelRow}>
            <label className={styles.label} htmlFor="item">
              Item
            </label>
            <button type="button" className={styles.newItem} disabled={locked || waiting} onClick={handleNewItem}>
              + New item ({newItemStock} units)
            </button>
          </div>
          {/* the real <select> lies invisibly on top, so the box can show a stock pill */}
          <div className={styles.select}>
            <span className={`${styles.itemName} mono`}>{item ? item.itemId : itemsLoaded ? 'No items yet' : 'Loading items…'}</span>
            {item && <span className={`${styles.stock} ${item.available === 0 ? styles.soldOut : ''}`}>Stock: {item.available}</span>}
            <ChevronDownIcon size={16} />
            <select id="item" value={item?.itemId ?? ''} disabled={locked || items.length === 0} onChange={(e) => setChosenId(e.target.value)}>
              {sorted.map((option) => (
                <option key={option.itemId} value={option.itemId} className={option.available === 0 ? styles.soldOutOption : undefined}>
                  {shortId(option.itemId)} ({option.available === 0 ? 'sold out' : `stock: ${option.available}`})
                </option>
              ))}
            </select>
          </div>
        </div>

        <NumberField id="checkout-quantity" label="Quantity" min={1} max={1000} value={quantity} disabled={locked} onChange={setQuantity} />

        <Segmented name="outcome" label="Payment outcome" options={OUTCOMES} value={outcome} disabled={locked} className={styles.outcome} onChange={setOutcome} />

        <Button type="submit" loading={running} disabled={disabled || waiting || retrying || creating || !item} icon={<PlayIcon size={18} />}>
          Checkout
        </Button>
      </form>

      <div className={styles.keyBlock}>
        <span className={styles.label}>Idempotency-Key</span>
        <div className={styles.keyBox}>
          {idempotencyKey ? <code className="mono">{idempotencyKey}</code> : <span className={styles.muted}>Created when you check out.</span>}
          <button type="button" aria-label="Copy Idempotency-Key" disabled={!idempotencyKey} onClick={copyKey}>
            {copiedKey !== null && copiedKey === idempotencyKey ? <CheckIcon size={18} /> : <CopyIcon size={18} />}
          </button>
        </div>
        {/* allowed while the checkout runs: that is the case the backend answers with 202 */}
        <Button variant="secondary" loading={retrying} disabled={disabled || waiting || !idempotencyKey} icon={<ResetIcon size={18} />} onClick={onRetry}>
          Retry with same key
        </Button>
      </div>
    </Card>
  )
}
