import { ChevronDownIcon, ChevronUpIcon } from './icons'
import styles from './NumberField.module.css'

interface Props {
  id: string
  label: string
  value: string // a string, so the field can be empty while the user is typing
  min: number
  max: number
  disabled: boolean
  className?: string
  onChange: (value: string) => void
}

export function NumberField({ id, label, value, min, max, disabled, className = '', onChange }: Props) {
  function step(by: number) {
    onChange(String(Math.min(max, Math.max(min, Number(value) + by))))
  }

  return (
    <div className={`${styles.field} ${className}`}>
      <label className={styles.label} htmlFor={id}>
        {label}
      </label>
      <div className={styles.inputBox}>
        <input
          id={id}
          type="number"
          required
          step={1}
          min={min}
          max={max}
          value={value}
          disabled={disabled}
          onChange={(e) => onChange(e.target.value)}
        />
        {/* mouse shortcut only: the keyboard arrows already step the input */}
        <span className={styles.steppers} aria-hidden="true">
          <button type="button" tabIndex={-1} disabled={disabled} onClick={() => step(1)}>
            <ChevronUpIcon size={16} />
          </button>
          <button type="button" tabIndex={-1} disabled={disabled} onClick={() => step(-1)}>
            <ChevronDownIcon size={16} />
          </button>
        </span>
      </div>
    </div>
  )
}
