import { useState } from 'react'
import type { SubmitEvent } from 'react'
import type { LockingMode } from '../../api/types'
import { Button } from '../../components/Button'
import { Card } from '../../components/Card'
import { InfoIcon, PlayIcon, ResetIcon } from '../../components/icons'
import { NumberField } from '../../components/NumberField'
import { Segmented } from '../../components/Segmented'
import type { RunConfig } from '../../api/domain'
import { STRATEGIES } from './strategies'
import styles from './SetupCard.module.css'

// Inputs are kept as strings so a field can be empty while the user is typing.
const DEFAULTS = { startingStock: '100', orders: '200', quantity: '1' }

const FIELDS = [
  { name: 'startingStock', label: 'Starting stock', min: 0, max: 100000 },
  { name: 'orders', label: 'Orders to fire', min: 1, max: 500 },
  { name: 'quantity', label: 'Quantity per order', min: 1, max: 1000 },
] as const

interface Props {
  running: boolean
  disabled: boolean
  /** Rate limited: the run cannot be started yet. */
  waiting: boolean
  onStart: (config: RunConfig) => void
  onReset: () => void
}

export function SetupCard({ running, disabled, waiting, onStart, onReset }: Props) {
  const [values, setValues] = useState(DEFAULTS)
  const [strategy, setStrategy] = useState<LockingMode>('PESSIMISTIC')
  const locked = running || disabled

  function handleSubmit(event: SubmitEvent) {
    event.preventDefault() // the browser has already checked min, max and required
    onStart({
      startingStock: Number(values.startingStock),
      orders: Number(values.orders),
      quantity: Number(values.quantity),
      strategy,
    })
  }

  function handleReset() {
    setValues(DEFAULTS)
    setStrategy('PESSIMISTIC')
    onReset()
  }

  return (
    <Card label="Setup">
      <form className={styles.form} onSubmit={handleSubmit}>
        {FIELDS.map((field) => (
          <NumberField
            key={field.name}
            id={field.name}
            label={field.label}
            min={field.min}
            max={field.max}
            value={values[field.name]}
            disabled={locked}
            className={styles[field.name]}
            onChange={(value) => setValues({ ...values, [field.name]: value })}
          />
        ))}

        <Segmented
          name="strategy"
          label="Locking strategy"
          options={STRATEGIES}
          value={strategy}
          disabled={locked}
          className={styles.strategy}
          onChange={setStrategy}
          extra={
            <span className={styles.info}>
              <button type="button" className={styles.infoButton} aria-label="About the locking strategies" aria-describedby="strategy-help">
                <InfoIcon size={16} />
              </button>
              <span className={styles.tooltip} role="tooltip" id="strategy-help">
                {STRATEGIES.map((option) => (
                  <span key={option.value}>
                    <strong>{option.label}:</strong> {option.hint}
                  </span>
                ))}
              </span>
            </span>
          }
        />

        <div className={styles.actions}>
          <Button type="submit" loading={running} disabled={disabled || waiting} icon={<PlayIcon size={18} />}>
            Create item &amp; fire
          </Button>
          <Button variant="secondary" onClick={handleReset} disabled={locked || waiting} icon={<ResetIcon size={18} />}>
            Reset
          </Button>
        </div>
      </form>
    </Card>
  )
}
